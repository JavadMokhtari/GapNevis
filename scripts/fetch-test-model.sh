#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Downloads the models used by the tests (not committed, not shipped): the English/Russian/
# Ukrainian speech pack and the Persian-to-English translation files.
set -euo pipefail
cd "$(dirname "$0")/.."
commit=39021c5372df3d311c9968583c60331e03ab097b
sha=5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53
mkdir -p testmodels
curl -fL -C - -o testmodels/en-ru-uk.tzf.gz \
  "https://github.com/dkaraush/tinyasr/raw/$commit/models/en-ru-uk.tzf.gz"
echo "$sha  testmodels/en-ru-uk.tzf.gz" | sha256sum -c -
gunzip -f testmodels/en-ru-uk.tzf.gz

translation=https://raw.githubusercontent.com/dkaraush/tinytranslate/7a5531ca12c0712394664dd7dc9f94d888c9a6c5/models
mkdir -p testmodels/translate
while read -r name hash; do
  file=testmodels/translate/$name.ttpack
  curl -fL -o "$file.gz" "$translation/$name.ttpack.gz"
  echo "$hash  $file.gz" | sha256sum -c -
  gunzip -f "$file.gz"
done <<'LIST'
core 3c018c6c600e34404f85a8b31a82ffb93d2373e8672c84a063d5e667d8221d07
fa 4e54fa25064250fa130e72dd50092dc7fd685c1a941d633e08ba73c29dac1806
fa_in 7ada47eaf618a31552e59e5da13bacd062d81ac8d7248aad0fb1d2b242bdfdbc
en 86a555b72fd433fd9e113449ac5d7ba07de886238d8c4177b2783f7f8fbda34b
en_out ef7520183495692863a3308e9a60d87630ba10479b420b2e8e224f07fa6fc9a2
LIST
