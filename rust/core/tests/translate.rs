// SPDX-License-Identifier: GPL-3.0-or-later
//! Translates with real models: run scripts/fetch-test-model.sh first.

use dictation_core::{Tone, TranslationListener, Translator};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};

struct Listener {
    seen: Arc<Mutex<Vec<String>>>,
    stop_after: usize,
}

impl TranslationListener for Listener {
    fn partial(&self, text: String) -> bool {
        let mut seen = self.seen.lock().unwrap();
        seen.push(text);
        seen.len() <= self.stop_after
    }
}

fn persian_to_english() -> Arc<Translator> {
    let dir = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../testmodels/translate");
    let path = |name: &str| {
        let file = dir.join(format!("{name}.ttpack"));
        assert!(file.exists(), "missing test model: run scripts/fetch-test-model.sh");
        file.to_str().unwrap().to_owned()
    };
    Translator::load(path("core"), path("fa"), path("fa_in"), path("en"), path("en_out"), 2).unwrap()
}

#[test]
fn translates_persian_keeping_spoken_numbers_and_stops_when_told() {
    let translator = persian_to_english();
    let run = |stop_after| {
        let seen = Arc::new(Mutex::new(Vec::new()));
        let listener = Listener { seen: seen.clone(), stop_after };
        let result = translator.translate(
            "من پونصد هزار تومن بهش دادم.".into(),
            Tone::Default,
            4,
            Box::new(listener),
        );
        let seen = seen.lock().unwrap().len();
        (result, seen)
    };
    let (whole, updates) = run(usize::MAX);
    let whole = whole.unwrap();
    assert!(whole.contains("500,000") || whole.contains("500000"), "got: {whole}");
    assert!(updates > 3, "no streaming: {updates}");
    assert_eq!(run(2), (None, 3));
    assert_eq!(run(0), (None, 1));
}
