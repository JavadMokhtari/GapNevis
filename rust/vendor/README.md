# Vendored sources

`tinyasr/` is an unmodified copy of `src/`, `include/`, `Cargo.toml`, `LICENSE` and `README.md`
from https://github.com/dkaraush/tinyasr at commit
`39021c5372df3d311c9968583c60331e03ab097b` (GPL-3.0-or-later).

Vendored because the repository also holds model files and prebuilt `.wasm` binaries that must
not enter an F-Droid build, and the crates.io release 0.1.0 has an older API.
Update with `scripts/update-tinyasr.sh`.

`tinytranslate/` is an unmodified copy of `src/`, `include/`, `Cargo.toml`, `LICENSE` and
`README.md` from https://github.com/dkaraush/tinytranslate at commit
`7a5531ca12c0712394664dd7dc9f94d888c9a6c5` (Apache-2.0). Its models are never committed.
Update with `scripts/update-tinytranslate.sh`.
