#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks every catalog hash and size against what Hugging Face lists for the pinned revision."""
import json, pathlib, re, sys, urllib.request

root = pathlib.Path(__file__).resolve().parent.parent
text = (root / "app/src/main/kotlin/org/example/dictation/models/PackCatalog.kt").read_text("utf-8")
revision = re.search(r'REVISION = "([0-9a-f]{40})"', text).group(1)
url = f"https://huggingface.co/api/models/TelegramMessenger/TinyASR/tree/{revision}/models"
with urllib.request.urlopen(url, timeout=60) as response:
    remote = {e["path"]: e for e in json.load(response)}
bad = []
packs = re.findall(r'Pack\(\s*"([^"]+)",\s*"([0-9a-f]{64})",\s*(\d+),', text)
for name, sha, size in packs:
    lfs = remote.get(f"models/{name}.tzf.gz", {}).get("lfs", {})
    if lfs.get("oid") != sha or lfs.get("size") != int(size):
        bad.append(name)
        print(f"{name}: catalog {sha} {size}, Hugging Face {lfs.get('oid')} {lfs.get('size')}")
print(f"checked {len(packs)} packs, {len(bad)} mismatches {bad}")
sys.exit(1 if bad or not packs else 0)
