#!/usr/bin/env python3
"""Score transcripts (or translations) against references, to measure before and after a change.

Usage: accuracy.py pairs.tsv      one "reference<TAB>output" pair per line, UTF-8
       accuracy.py --self-test

For translations, trust the numbers score; word error rate against one reference is only a rough signal.
"""
import re
import sys
import unicodedata

# Arabic yeh and kaf count as Persian ones; a missing half-space is not an error.
LETTERS = str.maketrans({"\u064a": "\u06cc", "\u0649": "\u06cc", "\u0643": "\u06a9", "\u200c": None})
DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")


def normalise(text):
    text = unicodedata.normalize("NFKC", text).translate(LETTERS).translate(DIGITS).casefold()
    text = re.sub(r"(?<=\d)[,\u066c](?=\d{3})", "", text).replace("\u066b", ".")
    text = "".join(
        c if c.isalnum() or c == "." or unicodedata.category(c).startswith("M") else " " for c in text
    )
    return " ".join(re.sub(r"(?<!\d)\.|\.(?!\d)", " ", text).split())


def distance(a, b):
    row = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        diagonal, row[0] = row[0], i
        for j, y in enumerate(b, 1):
            diagonal, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, diagonal + (x != y))
    return row[-1]


def numbers(text):
    return sorted(re.findall(r"\d+(?:\.\d+)?", text))


def score(pairs):
    words = word_errors = chars = char_errors = with_numbers = numbers_right = 0
    for reference, output in pairs:
        r, o = normalise(reference), normalise(output)
        words += len(r.split())
        word_errors += distance(r.split(), o.split())
        chars += len(r.replace(" ", ""))
        char_errors += distance(r.replace(" ", ""), o.replace(" ", ""))
        if numbers(r) or numbers(o):
            with_numbers += 1
            numbers_right += numbers(r) == numbers(o)
    return {
        "lines": len(pairs),
        "wer": word_errors / max(words, 1),
        "cer": char_errors / max(chars, 1),
        "numbers_right": numbers_right,
        "with_numbers": with_numbers,
    }


def self_test():
    assert score([("سال ۱۳۹۹", "سال 1399")])["wer"] == 0
    assert score([("سال 1399", "سال 139")])["numbers_right"] == 0
    assert score([("a b c d", "a x c")])["wer"] == 0.5
    assert score([("\u0639\u0644\u06cc", "\u0639\u0644\u064a")])["wer"] == 0
    assert score([("می\u200cروم.", "میروم")])["wer"] == 0
    assert score([("1,250 and 3.5.", "1250 and 3.5")])["wer"] == 0
    print("self-test passed")


def main():
    if sys.argv[1:] == ["--self-test"]:
        return self_test()
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8-sig") as file:
        pairs = [line.rstrip("\n").split("\t", 1) for line in file if line.strip()]
    if any(len(pair) != 2 for pair in pairs):
        sys.exit("Every line needs a reference, a tab and an output.")
    result = score(pairs)
    print(f"lines {result['lines']}  WER {result['wer']:.1%}  CER {result['cer']:.1%}  "
          f"numbers right {result['numbers_right']}/{result['with_numbers']}")


if __name__ == "__main__":
    main()
