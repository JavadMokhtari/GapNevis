// SPDX-License-Identifier: GPL-3.0-or-later
//! Writes Persian spoken numbers and times as digits before translation. The translation model
//! copies digits faithfully but often gets number words wrong.
//!
//! Only unambiguous phrases change: two or more number words that form one number, a single
//! word for 200 to 900, and quarter hours. Everything else is left exactly as it was.

#[derive(Clone, Copy, PartialEq)]
enum Kind {
    Unit,
    Teen,
    Ten,
    Hundred,
    Scale,
}

fn word(key: &str) -> Option<(u64, Kind)> {
    use Kind::*;
    Some(match key {
        "صفر" => (0, Unit),
        "یک" | "یه" => (1, Unit),
        "دو" => (2, Unit),
        "سه" => (3, Unit),
        "چهار" | "چار" => (4, Unit),
        "پنج" => (5, Unit),
        "شش" | "شیش" => (6, Unit),
        "هفت" => (7, Unit),
        "هشت" => (8, Unit),
        "نه" => (9, Unit),
        "ده" => (10, Teen),
        "یازده" => (11, Teen),
        "دوازده" => (12, Teen),
        "سیزده" => (13, Teen),
        "چهارده" | "چارده" => (14, Teen),
        "پانزده" | "پونزده" => (15, Teen),
        "شانزده" | "شونزده" => (16, Teen),
        "هفده" | "هیفده" | "هیوده" => (17, Teen),
        "هجده" | "هیجده" | "هژده" | "هیژده" => (18, Teen),
        "نوزده" | "نونزده" => (19, Teen),
        "بیست" => (20, Ten),
        "سی" => (30, Ten),
        "چهل" => (40, Ten),
        "پنجاه" => (50, Ten),
        "شصت" => (60, Ten),
        "هفتاد" => (70, Ten),
        "هشتاد" => (80, Ten),
        "نود" => (90, Ten),
        "صد" => (100, Hundred),
        "دویست" | "دویس" => (200, Hundred),
        "سیصد" => (300, Hundred),
        "چهارصد" | "چارصد" => (400, Hundred),
        "پانصد" | "پونصد" => (500, Hundred),
        "ششصد" | "شیشصد" | "شیصد" => (600, Hundred),
        "هفتصد" => (700, Hundred),
        "هشتصد" => (800, Hundred),
        "نهصد" => (900, Hundred),
        "هزار" => (1_000, Scale),
        "میلیون" | "ملیون" => (1_000_000, Scale),
        "میلیارد" | "ملیارد" => (1_000_000_000, Scale),
        _ => return None,
    })
}

/// A word with the punctuation around it and the space after it.
struct Token<'a> {
    lead: &'a str,
    core: &'a str,
    trail: &'a str,
    space: &'a str,
    key: String,
}

fn tokens(text: &str) -> Vec<Token<'_>> {
    let punctuation = |c: char| !c.is_alphanumeric() && c != '\u{200C}' && !('\u{064B}'..='\u{065F}').contains(&c);
    let mut out = Vec::new();
    let mut rest = text;
    while !rest.is_empty() {
        let end = rest.find(char::is_whitespace).unwrap_or(rest.len());
        let gap = rest[end..].find(|c: char| !c.is_whitespace()).unwrap_or(rest.len() - end);
        let chunk = &rest[..end];
        let start = chunk.find(|c| !punctuation(c)).unwrap_or(chunk.len());
        let stop = chunk.trim_end_matches(punctuation).len().max(start);
        let (start, stop) = if start == chunk.len() { (0, 0) } else { (start, stop) };
        let core = &chunk[start..stop];
        out.push(Token {
            lead: &chunk[..start],
            core,
            trail: &chunk[stop..],
            space: &rest[end..end + gap],
            key: core.chars().filter(|&c| c != '\u{200C}').map(arabic_to_persian).collect(),
        });
        rest = &rest[end + gap..];
    }
    out
}

fn arabic_to_persian(c: char) -> char {
    match c {
        'ي' => 'ی',
        'ك' => 'ک',
        c => c,
    }
}

/// A number found in the tokens: its value, how many tokens and number words it took, and what
/// was glued to its last word.
struct Number {
    value: u64,
    end: usize,
    words: usize,
    suffix: &'static str,
}

/// The number word at `i`, allowing a glued "تا" (of them) or, after "و", a spoken "ه" (is).
fn at(t: &[Token], i: usize, joined: bool) -> Option<(u64, Kind, &'static str)> {
    let key = t.get(i)?.key.as_str();
    if let Some((v, k)) = word(key) {
        return Some((v, k, ""));
    }
    if let Some((v, k)) = key.strip_suffix("تا").and_then(word) {
        return Some((v, k, " تا"));
    }
    let (v, k) = key.strip_suffix('ه').and_then(word)?;
    (joined && matches!(k, Kind::Unit | Kind::Ten)).then_some((v, k, " است"))
}

/// Whether nothing separates token `i - 1` from token `i`.
fn follows(t: &[Token], i: usize) -> bool {
    i < t.len() && t[i - 1].trail.is_empty() && t[i].lead.is_empty()
}

/// Reads one number starting at `from`, with parts in falling order: billions, millions,
/// thousands, hundreds, tens, units.
fn number(t: &[Token], from: usize) -> Option<Number> {
    let (mut total, mut group, mut words) = (0u64, 0u64, 0usize);
    let mut end = from;
    let mut suffix = "";
    // What the next part must be smaller than.
    let mut scale_limit = u64::MAX;
    let mut limit = Kind::Scale;
    let mut i = from;
    let mut joined = false;
    while let Some((value, kind, glued)) = at(t, i, joined) {
        if kind == Kind::Scale {
            // "هزار" alone or after "و" means one thousand; after a number it multiplies it.
            if value >= scale_limit || (joined && group != 0) {
                break;
            }
            total += group.max(1) * value;
            group = 0;
            scale_limit = value;
            limit = Kind::Scale;
        } else {
            // "سه صد" is three hundred.
            if !joined && kind == Kind::Hundred && value == 100 && (1..10).contains(&group) && limit == Kind::Unit {
                group *= 100;
                limit = Kind::Hundred;
            } else {
                let fits = match limit {
                    Kind::Scale => true,
                    Kind::Hundred => kind != Kind::Hundred,
                    Kind::Ten => kind == Kind::Unit,
                    Kind::Teen | Kind::Unit => false,
                };
                if !fits || (!joined && i != from) {
                    break;
                }
                group += value;
                limit = kind;
            }
        }
        words += 1;
        end = i + 1;
        suffix = glued;
        if !glued.is_empty() || !follows(t, i + 1) {
            break;
        }
        joined = t[i + 1].key == "و";
        i += if joined { 2 } else { 1 };
        if joined && (i > t.len() || !follows(t, i)) {
            break;
        }
    }
    (words > 0).then_some(Number { value: total + group, end, words, suffix })
}

/// The number goes on in a form that is not rewritten: "… و نیم", "… و هشتم", or another number
/// word with no "و" before it.
fn continues(t: &[Token], end: usize) -> bool {
    follows(t, end)
        && (word(&t[end].key).is_some()
            // "میلیون و سه ربع": the last part counts the fraction that follows.
            || t[end].key.starts_with("ربع")
            || t[end].key.starts_with("نیم")
            || t[end].key == "و" && t.get(end + 1).is_some_and(|next| word(&next.key).is_none() && in_number(&next.key)))
}

/// A number word, a fraction or an ordinal.
fn in_number(key: &str) -> bool {
    word(key).is_some()
        || key.starts_with("نیم")
        || key.starts_with("ربع")
        || ["مین", "ام", "م"]
            .iter()
            .filter_map(|ending| key.strip_suffix(ending))
            .any(|stem| word(stem).is_some() || stem == "سو")
}

/// The hour named at `i`, 1 to 12.
fn hour(t: &[Token], i: usize) -> Option<u64> {
    word(&t.get(i)?.key).map(|(v, _)| v).filter(|v| (1..=12).contains(v))
}

/// Rewrites spoken numbers in `text` as digits.
pub fn spoken_numbers(text: &str) -> String {
    let t = tokens(text);
    let mut out = String::with_capacity(text.len());
    let mut i = 0;
    let put = |out: &mut String, first: usize, end: usize, new: &str| {
        out.push_str(t[first].lead);
        out.push_str(new);
        out.push_str(t[end - 1].trail);
        out.push_str(t[end - 1].space);
    };
    while i < t.len() {
        // "یک ربع به پنج" is 4:45.
        let quarter = if matches!(t[i].key.as_str(), "یک" | "یه") && follows(&t, i + 1) { i + 1 } else { i };
        // Not after a number: "سه ربع به پنج" is something else.
        let counted = quarter == i && i > 0 && word(&t[i - 1].key).is_some();
        if !counted && t[quarter].key == "ربع" && follows(&t, quarter + 1) && t[quarter + 1].key == "به" && follows(&t, quarter + 2) {
            if let Some(h) = hour(&t, quarter + 2) {
                let before = if h == 1 { 12 } else { h - 1 };
                put(&mut out, i, quarter + 3, &format!("{before}:45"));
                i = quarter + 3;
                continue;
            }
        }
        // "ساعت هشت و ربع" is 8:15.
        if i > 0 && t[i - 1].key == "ساعت" && follows(&t, i + 1) && t[i + 1].key == "و" && follows(&t, i + 2) && t[i + 2].key == "ربع" {
            if let Some(h) = hour(&t, i) {
                put(&mut out, i, i + 3, &format!("{h}:15"));
                i += 3;
                continue;
            }
        }
        if let Some(n) = number(&t, i) {
            let single_hundred = n.words == 1 && (200..1000).contains(&n.value) && at(&t, i, false).is_some_and(|w| w.1 == Kind::Hundred);
            if (n.words > 1 || single_hundred) && !continues(&t, n.end) {
                put(&mut out, i, n.end, &format!("{}{}", n.value, n.suffix));
                i = n.end;
                continue;
            }
            // Left as it is. If the number goes on, all of it is, so that no part is rewritten
            // on its own.
            let mut end = n.end;
            if continues(&t, end) {
                while follows(&t, end) && (t[end].key == "و" || in_number(&t[end].key)) {
                    end += 1;
                }
            }
            for token in &t[i..end] {
                for part in [token.lead, token.core, token.trail, token.space] {
                    out.push_str(part);
                }
            }
            i = end;
            continue;
        }
        for part in [t[i].lead, t[i].core, t[i].trail, t[i].space] {
            out.push_str(part);
        }
        i += 1;
    }
    out
}

#[cfg(test)]
mod tests {
    use super::spoken_numbers;

    #[track_caller]
    fn check(cases: &[(&str, &str)]) {
        for (said, written) in cases {
            assert_eq!(spoken_numbers(said), *written, "for {said}");
        }
    }

    #[test]
    fn writes_spoken_numbers_as_digits() {
        check(&[
            ("پونصد هزار تومن", "500000 تومن"),
            ("دو میلیون و پونصد هزار تومنه", "2500000 تومنه"),
            ("دویست و پنجاه و پنج نفر", "255 نفر"),
            ("شماره‌ی اتاق دویست و پنجاه و پنجه", "شماره‌ی اتاق 255 است"),
            ("سال هزار و سیصد و نود و نه", "سال 1399"),
            ("یک میلیارد و دویست میلیون.", "1200000000."),
            ("سیصد و شصت و پنج روز", "365 روز"),
            ("سه صد تا", "300 تا"),
            ("بیست و پنج‌تا بده", "25 تا بده"),
            ("پونصد تومن، بیست و نه تا", "500 تومن، 29 تا"),
        ]);
    }

    #[test]
    fn writes_quarter_hours_as_times() {
        check(&[
            ("ساعت یه ربع به پنج بیا", "ساعت 4:45 بیا"),
            ("ربع به یک", "12:45"),
            ("ساعت هشت و ربع.", "ساعت 8:15."),
        ]);
    }

    #[test]
    fn leaves_everything_else_alone() {
        for text in [
            "",
            "  سلام، خوبی؟ ",
            "نه، نمیام",
            "یه لحظه صبر کن",
            "دو سه تا بگیر",
            "اتاق دو و سه",
            "صد در صد",
            "هزار بار گفتم",
            "دو و نیم میلیون",
            "دو میلیون و نیم",
            "ساعت پنج و نیم",
            "بیست و هشتم اسفند",
            "صد و بیست و سوم",
            "پنج تا نون",
            "دویست پنجاه و پنج",
            "سه ربع به پنج",
            "دو میلیون و سه ربع",
            "the 25 apples",
        ] {
            assert_eq!(spoken_numbers(text), text);
        }
    }
}
