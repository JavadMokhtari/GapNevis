// SPDX-License-Identifier: GPL-3.0-or-later
//! Prints the language codes of a model: `pack_langs model.tzf silero_vad.onnx`.

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let models = tinyasr::Models::load_file(&args[0], &args[1]).expect("cannot load");
    println!("{}", models.langs().join(","));
}
