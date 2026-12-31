// SPDX-License-Identifier: GPL-3.0-or-later
//! Transcribes the bundled sample with a real model: run scripts/fetch-test-model.sh first.

use dictation_core::{AudioStream, Engine};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};

/// The bytes of a WAV file's `data` chunk.
fn wav_pcm(wav: &[u8]) -> &[u8] {
    let mut at = 12;
    loop {
        let size = u32::from_le_bytes(wav[at + 4..at + 8].try_into().unwrap()) as usize;
        if &wav[at..at + 4] == b"data" {
            return &wav[at + 8..at + 8 + size];
        }
        at += 8 + size + (size & 1);
    }
}

#[test]
fn transcribes_the_sample_wav() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    let model = root.join("testmodels/en-ru-uk.tzf");
    assert!(model.exists(), "missing test model: run scripts/fetch-test-model.sh");
    let vad = root.join("app/src/main/assets/silero_vad.onnx");
    let wav = std::fs::read(root.join("app/src/androidTest/assets/jfk.wav")).unwrap();

    let path = |p: PathBuf| p.to_str().unwrap().to_owned();
    let engine = Engine::load(path(model), path(vad), 1).unwrap();
    let text = engine.transcribe(wav_pcm(&wav).to_vec(), "en".into()).unwrap();
    println!("transcript: {text}");

    let plain: String = text
        .to_lowercase()
        .chars()
        .filter(|c| c.is_alphanumeric() || *c == ' ')
        .collect();
    assert!(plain.contains("ask not what your country can do for you"), "got: {text}");
}

#[test]
fn previews_the_sample_while_it_streams() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    let path = |p: &str| root.join(p).to_str().unwrap().to_owned();
    let engine = Engine::load(path("testmodels/en-ru-uk.tzf"), path("app/src/main/assets/silero_vad.onnx"), 1).unwrap();
    let wav = std::fs::read(path("app/src/androidTest/assets/jfk.wav")).unwrap();
    let live = engine.live("en".into()).unwrap();
    // Twice real time, in the 50 ms pieces the recorder delivers.
    let mut text = String::new();
    for chunk in wav_pcm(&wav).chunks(1600) {
        text = live.push(chunk.to_vec());
        std::thread::sleep(std::time::Duration::from_millis(25));
    }
    let early = text.clone();
    for _ in 0..200 {
        if text.to_lowercase().contains("your country") {
            break;
        }
        std::thread::sleep(std::time::Duration::from_millis(50));
        text = live.push(vec![0; 1600]);
    }
    live.stop();
    println!("preview while streaming: {early}\npreview at the end: {text}");
    assert!(!early.is_empty(), "no text arrived while streaming");
    assert!(text.to_lowercase().contains("your country"), "got: {text}");
}

/// Hands out a buffer in pieces and collects what comes back.
struct Pieces {
    pcm: Vec<u8>,
    at: Mutex<usize>,
    text: Arc<Mutex<String>>,
}

impl AudioStream for Pieces {
    fn read(&self) -> Vec<u8> {
        let mut at = self.at.lock().unwrap();
        let end = (*at + 16_000).min(self.pcm.len());
        let chunk = self.pcm[*at..end].to_vec();
        *at = end;
        chunk
    }

    fn text(&self, piece: String) -> bool {
        self.text.lock().unwrap().push_str(&piece);
        true
    }
}

#[test]
fn streams_the_sample_in_pieces() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    let path = |p: &str| root.join(p).to_str().unwrap().to_owned();
    let engine = Engine::load(path("testmodels/en-ru-uk.tzf"), path("app/src/main/assets/silero_vad.onnx"), 1).unwrap();
    let wav = std::fs::read(path("app/src/androidTest/assets/jfk.wav")).unwrap();
    // The sample twice over, to cross a pause.
    let mut pcm = wav_pcm(&wav).to_vec();
    pcm.extend_from_slice(wav_pcm(&wav));
    let text = Arc::new(Mutex::new(String::new()));
    let pieces = Pieces { pcm, at: Mutex::new(0), text: text.clone() };
    engine.transcribe_stream("en".into(), Box::new(pieces)).unwrap();
    let text = text.lock().unwrap().to_lowercase();
    println!("streamed: {text}");
    assert_eq!(text.matches("your country").count(), 4, "got: {text}");
    assert!(!text.contains("  "), "got: {text}");
}

#[test]
fn finishing_a_preview_returns_audio_still_queued() {
    let root = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..");
    let path = |p: &str| root.join(p).to_str().unwrap().to_owned();
    let engine = Engine::load(path("testmodels/en-ru-uk.tzf"), path("app/src/main/assets/silero_vad.onnx"), 1).unwrap();
    let wav = std::fs::read(path("app/src/androidTest/assets/jfk.wav")).unwrap();
    let live = engine.live("en".into()).unwrap();
    // All at once, far faster than it can be decoded.
    for chunk in wav_pcm(&wav).chunks(1600) {
        live.push(chunk.to_vec());
    }
    let text = live.finish().to_lowercase();
    assert!(text.contains("what you can do for your country"), "got: {text}");
}
