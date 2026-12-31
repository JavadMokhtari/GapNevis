#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Usage: scripts/update-tinytranslate.sh <commit>
# Then update rust/vendor/README.md and scripts/fetch-test-model.sh, and run
# scripts/gen-translation-catalog.py <commit>.
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
git clone -q --filter=blob:none --no-checkout https://github.com/dkaraush/tinytranslate "$tmp"
git -C "$tmp" sparse-checkout set --no-cone /src /include /Cargo.toml /LICENSE /README.md
git -C "$tmp" checkout -q "${1:?commit required}"
rm -rf rust/vendor/tinytranslate; mkdir -p rust/vendor/tinytranslate
cp -r "$tmp"/{src,include,Cargo.toml,LICENSE,README.md} rust/vendor/tinytranslate/
