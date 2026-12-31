// SPDX-License-Identifier: GPL-3.0-or-later
//! Audio and inference core, exposed to Kotlin through UniFFI.
//! Nothing here may log audio or transcripts.

use std::fmt;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;
use std::time::Instant;

mod persian;
mod translate;

pub use translate::{Tone, TranslationListener, Translator};

uniffi::setup_scaffolding!();

#[derive(Debug, uniffi::Error)]
#[uniffi(flat_error)]
pub enum CoreError {
    Model(String),
    Recognition(String),
}

impl fmt::Display for CoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Model(e) => write!(f, "cannot load model: {e}"),
            Self::Recognition(e) => write!(f, "cannot transcribe: {e}"),
        }
    }
}

impl std::error::Error for CoreError {}

/// Feeds [`Engine::transcribe_stream`] and receives its text, so that a long recording is never
/// held in memory at once. Both methods are called on the thread that started the job.
#[uniffi::export(callback_interface)]
pub trait AudioStream: Send + Sync {
    /// The next stretch of 16 kHz mono signed 16-bit little-endian audio; empty at the end.
    fn read(&self) -> Vec<u8>;
    /// Newly decoded words, with their leading space if any. Returning false ends the job.
    fn text(&self, piece: String) -> bool;
}

/// Version of the tinyasr API and model format compiled into this library.
#[uniffi::export]
pub fn engine_version() -> u32 {
    tinyasr::version()
}

/// A loaded language pack. Dropping it (`close()` in Kotlin) frees the model.
#[derive(uniffi::Object)]
pub struct Engine {
    models: tinyasr::Models,
}

#[uniffi::export]
impl Engine {
    /// `model_path` is an uncompressed `.tzf` file, `vad_path` is `silero_vad.onnx`.
    #[uniffi::constructor]
    pub fn load(model_path: String, vad_path: String, threads: u32) -> Result<Arc<Self>, CoreError> {
        let mut models = tinyasr::Models::load_file(model_path, vad_path)
            .map_err(|e| CoreError::Model(e.to_string()))?;
        models.set_threads(threads.clamp(1, 8) as usize);
        Ok(Arc::new(Self { models }))
    }

    pub fn languages(&self) -> Vec<String> {
        self.models.langs().into_iter().map(String::from).collect()
    }

    /// Second-pass (full context) transcription of a finished recording.
    /// `pcm` is 16 kHz mono signed 16-bit little-endian, as `AudioRecord` delivers it.
    pub fn transcribe(&self, pcm: Vec<u8>, language: String) -> Result<String, CoreError> {
        let mut job = tinyasr::Transcription::new(&self.models, &language, tinyasr::DEFAULT_BEAM)
            .map_err(CoreError::Recognition)?;
        job.push(&pcm16le_to_f32(&pcm));
        job.finish();
        Ok(join_words(&job.flatten().collect::<Vec<_>>()))
    }

    /// Like [`Self::transcribe`], but pulls the audio piece by piece and hands the text over as
    /// soon as it is final.
    pub fn transcribe_stream(&self, language: String, stream: Box<dyn AudioStream>) -> Result<(), CoreError> {
        let mut job = tinyasr::Transcription::new(&self.models, &language, tinyasr::DEFAULT_BEAM)
            .map_err(CoreError::Recognition)?;
        let mut first = true;
        loop {
            let pcm = stream.read();
            let end = pcm.is_empty();
            if end {
                job.finish();
            } else {
                job.push(&pcm16le_to_f32(&pcm));
            }
            for words in &mut job {
                let piece = continuation(&words, first);
                if piece.is_empty() {
                    continue;
                }
                first = false;
                if !stream.text(piece) {
                    return Ok(());
                }
            }
            if end {
                return Ok(());
            }
        }
    }

    /// Starts a live preview of a recording. It is cheap and rough (greedy, streaming): the text to
    /// insert comes from `transcribe` on the whole recording afterwards.
    pub fn live(self: Arc<Self>, language: String) -> Result<Arc<LiveSession>, CoreError> {
        let (audio, chunks) = mpsc::channel::<Vec<u8>>();
        let (ready, started) = mpsc::channel::<Result<(), String>>();
        let text = Arc::new(Mutex::new(String::new()));
        let stopping = Arc::new(AtomicBool::new(false));
        let (shared, stop) = (text.clone(), stopping.clone());
        // tinyasr's session borrows the models, so it lives on a thread that holds the engine.
        let worker = std::thread::spawn(move || {
            let start = Instant::now();
            let options = tinyasr::Options {
                clock: Some(Box::new(move || start.elapsed().as_secs_f64())),
                beam: 1,
                low_cpu: true,
                ..Default::default()
            };
            let mut session = match tinyasr::Session::new(&self.models, &language, options) {
                Ok(session) => {
                    let _ = ready.send(Ok(()));
                    session
                }
                Err(e) => {
                    let _ = ready.send(Err(e));
                    return;
                }
            };
            let mut committed = Vec::new();
            let mut open_words = Vec::new();
            let mut publish = |events: Vec<tinyasr::Event>| {
                for event in events {
                    match event {
                        tinyasr::Event::Commit(words) => committed.extend(words),
                        tinyasr::Event::Replace(words) => committed = words,
                        tinyasr::Event::Partial { open, tail } => {
                            open_words = open;
                            open_words.extend(tail);
                        }
                        tinyasr::Event::Eou { .. } => {}
                    }
                }
                let words: Vec<_> = committed.iter().chain(&open_words).cloned().collect();
                *shared.lock().unwrap() = join_words(&words);
            };
            while let Ok(mut pcm) = chunks.recv() {
                if stop.load(Ordering::Relaxed) {
                    break;
                }
                // Catch up in one step if decoding fell behind.
                while let Ok(more) = chunks.try_recv() {
                    pcm.extend(more);
                }
                publish(session.push(&pcm16le_to_f32(&pcm)));
            }
            if !stop.load(Ordering::Relaxed) {
                // `finish` commits every word, so the open ones must not be kept as well.
                publish(vec![tinyasr::Event::Partial { open: Vec::new(), tail: Vec::new() }]);
                publish(session.finish());
            }
        });
        started
            .recv()
            .map_err(|_| CoreError::Recognition("the preview thread stopped".into()))?
            .map_err(CoreError::Recognition)?;
        Ok(Arc::new(LiveSession {
            audio: Mutex::new(Some(audio)),
            text,
            stopping,
            worker: Mutex::new(Some(worker)),
        }))
    }
}

/// A running preview. Dropping it stops it.
#[derive(uniffi::Object)]
pub struct LiveSession {
    audio: Mutex<Option<Sender<Vec<u8>>>>,
    text: Arc<Mutex<String>>,
    stopping: Arc<AtomicBool>,
    worker: Mutex<Option<JoinHandle<()>>>,
}

#[uniffi::export]
impl LiveSession {
    /// Queues audio without waiting and returns the text heard so far.
    pub fn push(&self, pcm: Vec<u8>) -> String {
        if let Some(audio) = self.audio.lock().unwrap().as_ref() {
            let _ = audio.send(pcm);
        }
        self.text.lock().unwrap().clone()
    }

    /// Decodes the audio still queued, ends the session and returns everything it heard.
    pub fn finish(&self) -> String {
        self.audio.lock().unwrap().take();
        if let Some(worker) = self.worker.lock().unwrap().take() {
            let _ = worker.join();
        }
        self.text.lock().unwrap().clone()
    }

    /// Stops and waits for the decoder, so that the second pass has the processor to itself.
    pub fn stop(&self) {
        self.stopping.store(true, Ordering::Relaxed);
        self.audio.lock().unwrap().take();
        if let Some(worker) = self.worker.lock().unwrap().take() {
            let _ = worker.join();
        }
    }
}

impl Drop for LiveSession {
    fn drop(&mut self) {
        self.stop();
    }
}

fn pcm16le_to_f32(pcm: &[u8]) -> Vec<f32> {
    pcm.chunks_exact(2)
        .map(|b| f32::from(i16::from_le_bytes([b[0], b[1]])) / 32768.0)
        .collect()
}

/// `join` marks words written without a preceding space (Chinese, Khmer).
fn join_words(words: &[tinyasr::Word]) -> String {
    let mut out = String::new();
    for word in words {
        if !out.is_empty() && !word.join {
            out.push(' ');
        }
        out.push_str(&word.text);
    }
    out
}

/// A later piece of a transcript, spaced so that it can be appended to what came before.
fn continuation(words: &[tinyasr::Word], first: bool) -> String {
    let text = join_words(words);
    let spaced = !first && !text.is_empty() && words.first().is_some_and(|w| !w.join);
    if spaced { format!(" {text}") } else { text }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn word(text: &str, join: bool) -> tinyasr::Word {
        tinyasr::Word { text: text.into(), start: 0.0, end: 0.0, join }
    }

    #[test]
    fn joins_words_by_script_rules() {
        assert_eq!(join_words(&[word("a", false), word("b", false)]), "a b");
        assert_eq!(join_words(&[word("中", false), word("文", true)]), "中文");
    }

    #[test]
    fn spaces_later_pieces_but_not_joined_scripts() {
        assert_eq!(continuation(&[word("a", false)], true), "a");
        assert_eq!(continuation(&[word("b", false)], false), " b");
        assert_eq!(continuation(&[word("文", true)], false), "文");
        assert_eq!(continuation(&[], false), "");
    }

    #[test]
    fn converts_pcm_and_ignores_a_trailing_byte() {
        assert_eq!(pcm16le_to_f32(&[0x00, 0x80, 0x00, 0x40, 0x7f]), [-1.0, 0.5]);
    }
}
