#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Usage: scripts/update-tinyasr.sh <commit>   (then update rust/vendor/README.md)
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
git clone -q https://github.com/dkaraush/tinyasr "$tmp"
git -C "$tmp" checkout -q "${1:?commit required}"
rm -rf rust/vendor/tinyasr; mkdir -p rust/vendor/tinyasr
cp -r "$tmp"/{src,include,Cargo.toml,LICENSE,README.md} rust/vendor/tinyasr/
