// SPDX-License-Identifier: GPL-3.0-or-later
//! Text translation with TinyTranslate. Nothing here may log text.

use crate::{persian, CoreError};
use std::sync::Arc;
use tinytranslate::TranslateOptions;

/// How to address the listener, where the target language distinguishes it.
#[derive(Debug, Clone, Copy, uniffi::Enum)]
pub enum Tone {
    Default,
    Informal,
    Formal,
}

/// Follows one translation. Called on the thread that asked for it.
#[uniffi::export(callback_interface)]
pub trait TranslationListener: Send + Sync {
    /// The translation so far. Returning false cancels.
    fn partial(&self, text: String) -> bool;
}

/// One direction, loaded. Dropping it (`close()` in Kotlin) frees the model.
#[derive(uniffi::Object)]
pub struct Translator(tinytranslate::Translator);

#[uniffi::export]
impl Translator {
    /// The five uncompressed `.ttpack` files of one direction.
    #[uniffi::constructor]
    pub fn load(
        core: String,
        source: String,
        source_input: String,
        target: String,
        target_output: String,
        threads: u32,
    ) -> Result<Arc<Self>, CoreError> {
        let mut inner = tinytranslate::Translator::load_files(core, source, source_input, target, target_output)
            .map_err(|e| CoreError::Model(e.to_string()))?;
        inner.set_threads(threads.clamp(1, 8) as usize);
        Ok(Arc::new(Self(inner)))
    }

    /// Translates `text`, reporting as it goes. Returns nothing if the listener cancelled.
    /// `beam` 4 is the best quality, 1 the fastest.
    pub fn translate(&self, text: String, tone: Tone, beam: u32, listener: Box<dyn TranslationListener>) -> Option<String> {
        // Lets a job cancelled while waiting skip the encoder.
        if !listener.partial(String::new()) {
            return None;
        }
        let text = if self.0.src_lang() == "fa" { persian::spoken_numbers(&text) } else { text };
        let options = TranslateOptions {
            beam: beam.clamp(1, 4) as usize,
            ctrl_mask: match tone {
                Tone::Default => 0,
                Tone::Informal => 1 << 1,
                Tone::Formal => 1 << 2,
            },
            ..Default::default()
        };
        let mut session = self.0.start_stream(&text, options);
        let mut translated = String::new();
        while let Some(partial) = session.next_step() {
            translated = partial;
            if !listener.partial(translated.clone()) {
                return None;
            }
        }
        Some(translated)
    }
}
