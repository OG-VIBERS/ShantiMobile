//! Fixed-layout Bangla text composition and transforms (`T17`–`T21`).
//!
//! Pure Rust state machine implementing desktop Shanti fixed-layout rules:
//! - `T17` Auto vowel form: `্ + kar → vowel`, standalone `kar → vowel`,
//!   `consonant + ে + া → consonant + ো`, `consonant + ে + ৗ → consonant + ৌ`
//! - `T18` Auto chandra position: `consonant + ঁ + kar → consonant + kar + ঁ`
//! - `T19` Old reph: `র্` typed after a consonant cluster moves before it
//! - `T20` Traditional kar joining: `্ + ্ → ্ + ZWNJ (\u{200C})`
//! - `T21` Old kar order: pre-base kars (`ি`, `ে`, `ৈ`) typed before a
//!   consonant cluster move after the consonant/conjunct

const HASANTA: char = '\u{09CD}';
const CHANDRA: char = '\u{0981}';
const ANUSVARA: char = '\u{0982}';
const VISARGA: char = '\u{0983}';
const NUKTA: char = '\u{09BC}';
const E_KAR: char = '\u{09C7}';
const AA_KAR: char = '\u{09BE}';
const AU_LENGTH: char = '\u{09D7}';
const O_KAR: char = '\u{09CB}';
const AU_KAR: char = '\u{09CC}';
const ZWNJ: char = '\u{200C}';
const REPH: &str = "র্";

/// Configuration flags controlling fixed-layout Bangla transforms.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FixedOptions {
    pub auto_vowel_form: bool,
    pub auto_chandra_position: bool,
    pub old_reph: bool,
    pub traditional_kar_joining: bool,
    pub old_kar_order: bool,
}

impl Default for FixedOptions {
    fn default() -> Self {
        Self {
            auto_vowel_form: true,
            auto_chandra_position: true,
            old_reph: false,
            traditional_kar_joining: false,
            old_kar_order: false,
        }
    }
}

/// Pure-Rust composing buffer for fixed Bangla keyboard layouts.
#[derive(Debug, Default, Clone)]
pub struct FixedEngine {
    text: String,
    /// Pending pre-base kar (`ি`, `ে`, `ৈ`) when `old_kar_order` is enabled.
    pending_kar: Option<char>,
    /// Whether `pending_kar` is currently appended at the end of `text`.
    pending_in_text: bool,
    /// Tracks a pre-base kar that just moved behind a consonant in old-order
    /// mode so subsequent `্ + consonant` conjuncts keep shifting it right.
    moved_old_kar: Option<char>,
}

impl FixedEngine {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn text(&self) -> &str {
        &self.text
    }

    pub fn is_empty(&self) -> bool {
        self.text.is_empty() && self.pending_kar.is_none()
    }

    pub fn clear(&mut self) {
        self.text.clear();
        self.pending_kar = None;
        self.pending_in_text = false;
        self.moved_old_kar = None;
    }

    /// Pop one character from the composing buffer, keeping old-order state
    /// synchronized.
    pub fn backspace(&mut self) -> &str {
        if let Some(popped) = self.text.pop() {
            if self.pending_kar == Some(popped) && self.pending_in_text {
                self.pending_kar = None;
                self.pending_in_text = false;
            } else if popped == HASANTA && self.pending_kar.is_some() && !self.pending_in_text {
                if let Some(k) = self.pending_kar.take() {
                    if ends_with_consonant(&self.text) {
                        self.text.push(k);
                        self.moved_old_kar = Some(k);
                    }
                }
            } else {
                self.moved_old_kar = None;
                if self.pending_in_text {
                    self.pending_kar = None;
                    self.pending_in_text = false;
                }
            }
        } else {
            self.clear();
        }
        &self.text
    }

    /// Push a fixed-layout key output string and return the updated composing
    /// text.
    pub fn push(&mut self, input: &str, opts: FixedOptions) -> &str {
        if opts.old_reph && input == REPH {
            self.apply_old_reph();
            return &self.text;
        }
        for ch in input.chars() {
            self.push_char(ch, opts);
        }
        &self.text
    }

    fn apply_old_reph(&mut self) {
        if let Some(insert_at) = find_last_consonant_cluster_start(&self.text) {
            self.text.insert_str(insert_at, REPH);
        } else {
            self.pending_kar = None;
            self.pending_in_text = false;
            self.moved_old_kar = None;
            self.text.push_str(REPH);
        }
    }

    fn push_char(&mut self, ch: char, opts: FixedOptions) {
        if opts.old_kar_order {
            self.push_char_old_kar_order(ch, opts);
            return;
        }
        self.pending_kar = None;
        self.pending_in_text = false;
        self.moved_old_kar = None;
        self.push_char_modern(ch, opts);
    }

    fn push_char_old_kar_order(&mut self, ch: char, opts: FixedOptions) {
        if ch == HASANTA {
            if let Some(k) = self.moved_old_kar.take() {
                if self.text.ends_with(k) {
                    self.text.pop();
                    self.text.push(HASANTA);
                    self.pending_kar = Some(k);
                    self.pending_in_text = false;
                    return;
                }
            }
            if opts.traditional_kar_joining && self.text.ends_with(HASANTA) {
                self.text.push(ZWNJ);
                return;
            }
            self.pending_kar = None;
            self.pending_in_text = false;
            self.moved_old_kar = None;
            self.text.push(HASANTA);
            return;
        }

        if is_consonant(ch) {
            self.moved_old_kar = None;
            if let Some(k) = self.pending_kar.take() {
                if self.pending_in_text && self.text.ends_with(k) {
                    self.text.pop();
                }
                self.pending_in_text = false;
                self.text.push(ch);
                self.text.push(k);
                self.moved_old_kar = Some(k);
            } else {
                self.text.push(ch);
            }
            return;
        }

        if is_pre_base_kar(ch) {
            if opts.auto_vowel_form && self.text.ends_with(HASANTA) && self.pending_kar.is_none() {
                self.text.pop();
                if let Some(vowel) = kar_to_vowel(ch) {
                    self.text.push(vowel);
                } else {
                    self.text.push(ch);
                }
                self.moved_old_kar = None;
                return;
            }
            self.moved_old_kar = None;
            self.pending_kar = Some(ch);
            self.pending_in_text = true;
            self.text.push(ch);
            return;
        }

        // Restore any lifted conjunct kar before non-consonant input if the
        // user abandoned the conjunct with a kar/vowel/punctuation.
        if !self.pending_in_text {
            if let Some(k) = self.pending_kar.take() {
                if opts.auto_vowel_form
                    && self.text.ends_with(HASANTA)
                    && kar_to_vowel(ch).is_some()
                {
                    self.text.pop();
                    self.text.push(k);
                }
            }
        }
        self.pending_kar = None;
        self.pending_in_text = false;
        self.moved_old_kar = None;
        self.push_char_modern(ch, opts);
    }

    fn push_char_modern(&mut self, ch: char, opts: FixedOptions) {
        if ch == HASANTA {
            if opts.traditional_kar_joining && self.text.ends_with(HASANTA) {
                self.text.push(ZWNJ);
            } else {
                self.text.push(HASANTA);
            }
            return;
        }

        if opts.auto_vowel_form {
            if ch == AA_KAR && ends_with_consonant_then_char(&self.text, E_KAR) {
                self.text.pop();
                self.text.push(O_KAR);
                return;
            }
            if ch == AU_LENGTH && ends_with_consonant_then_char(&self.text, E_KAR) {
                self.text.pop();
                self.text.push(AU_KAR);
                return;
            }
            if opts.auto_chandra_position
                && ch == AA_KAR
                && ends_with_consonant_e_chandra(&self.text)
            {
                self.text.pop(); // ঁ
                self.text.pop(); // ে
                self.text.push(O_KAR);
                self.text.push(CHANDRA);
                return;
            }
            if opts.auto_chandra_position
                && ch == AU_LENGTH
                && ends_with_consonant_e_chandra(&self.text)
            {
                self.text.pop(); // ঁ
                self.text.pop(); // ে
                self.text.push(AU_KAR);
                self.text.push(CHANDRA);
                return;
            }
        }

        if let Some(vowel) = kar_to_vowel(ch) {
            if opts.auto_vowel_form && self.text.ends_with(HASANTA) {
                self.text.pop();
                self.text.push(vowel);
                return;
            }
            if opts.auto_chandra_position && ends_with_consonant_then_char(&self.text, CHANDRA) {
                self.text.pop();
                self.text.push(ch);
                self.text.push(CHANDRA);
                return;
            }
            if ends_with_consonant(&self.text) {
                self.text.push(ch);
                return;
            }
            if opts.auto_vowel_form {
                self.text.push(vowel);
                return;
            }
        }

        self.text.push(ch);
    }
}

fn is_consonant(ch: char) -> bool {
    matches!(
        ch,
        '\u{0995}'..='\u{09B9}' | '\u{09DC}' | '\u{09DD}' | '\u{09DF}' | '\u{09F0}' | '\u{09F1}'
    )
}

fn is_pre_base_kar(ch: char) -> bool {
    matches!(ch, '\u{09BF}' | '\u{09C7}' | '\u{09C8}')
}

fn kar_to_vowel(ch: char) -> Option<char> {
    match ch {
        '\u{09BE}' => Some('\u{0986}'), // া -> আ
        '\u{09BF}' => Some('\u{0987}'), // ি -> ই
        '\u{09C0}' => Some('\u{0988}'), // ী -> ঈ
        '\u{09C1}' => Some('\u{0989}'), // ু -> উ
        '\u{09C2}' => Some('\u{098A}'), // ূ -> ঊ
        '\u{09C3}' => Some('\u{098B}'), // ৃ -> ঋ
        '\u{09C7}' => Some('\u{098F}'), // ে -> এ
        '\u{09C8}' => Some('\u{0990}'), // ৈ -> ঐ
        '\u{09CB}' => Some('\u{0993}'), // ো -> ও
        '\u{09CC}' => Some('\u{0994}'), // ৌ -> ঔ
        _ => None,
    }
}

fn strip_trailing_consonant(s: &str) -> Option<&str> {
    let mut chars = s.chars();
    let last = chars.next_back()?;
    if last == NUKTA {
        let base = chars.next_back()?;
        if is_consonant(base) {
            return Some(chars.as_str());
        }
        return None;
    }
    if is_consonant(last) {
        return Some(chars.as_str());
    }
    None
}

fn ends_with_consonant(s: &str) -> bool {
    strip_trailing_consonant(s).is_some()
}

fn ends_with_consonant_then_char(s: &str, marker: char) -> bool {
    s.strip_suffix(marker).is_some_and(ends_with_consonant)
}

fn ends_with_consonant_e_chandra(s: &str) -> bool {
    s.strip_suffix(CHANDRA)
        .and_then(|rest| rest.strip_suffix(E_KAR))
        .is_some_and(ends_with_consonant)
}

fn find_last_consonant_cluster_start(s: &str) -> Option<usize> {
    let mut rest = s;
    // Skip optional trailing nasalization/modifier marks.
    while let Some(last) = rest.chars().next_back() {
        if matches!(last, CHANDRA | ANUSVARA | VISARGA) {
            rest = &rest[..rest.len() - last.len_utf8()];
        } else {
            break;
        }
    }
    // Skip an optional trailing kar.
    if let Some(last) = rest.chars().next_back() {
        if kar_to_vowel(last).is_some() || last == AU_LENGTH {
            rest = &rest[..rest.len() - last.len_utf8()];
        }
    }
    // Must end with a consonant (optionally followed by nukta).
    rest = strip_trailing_consonant(rest)?;
    // Walk backwards across any `consonant + ্` conjunct links.
    while let Some(before_hasanta) = rest.strip_suffix(HASANTA) {
        if let Some(before_consonant) = strip_trailing_consonant(before_hasanta) {
            rest = before_consonant;
        } else {
            break;
        }
    }
    Some(rest.len())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn type_seq(inputs: &[&str], opts: FixedOptions) -> String {
        let mut engine = FixedEngine::new();
        for &inp in inputs {
            engine.push(inp, opts);
        }
        engine.text().to_string()
    }

    #[test]
    fn hasanta_plus_all_ten_kars_produce_independent_vowels() {
        let opts = FixedOptions::default();
        let cases = [
            ("া", "আ"),
            ("ি", "ই"),
            ("ী", "ঈ"),
            ("ু", "উ"),
            ("ূ", "ঊ"),
            ("ৃ", "ঋ"),
            ("ে", "এ"),
            ("ৈ", "ঐ"),
            ("ো", "ও"),
            ("ৌ", "ঔ"),
        ];
        for (kar, vowel) in cases {
            assert_eq!(type_seq(&["্", kar], opts), vowel, "্ + {}", kar);
        }
    }

    #[test]
    fn standalone_kar_converts_to_independent_vowel() {
        let opts = FixedOptions::default();
        assert_eq!(type_seq(&["া"], opts), "আ");
        assert_eq!(type_seq(&["ি"], opts), "ই");
        assert_eq!(type_seq(&["অ", "া"], opts), "অআ");
        assert_eq!(type_seq(&["ক", "া", "া"], opts), "কাআ");
    }

    #[test]
    fn consonant_plus_kar_attaches_normally() {
        let opts = FixedOptions::default();
        assert_eq!(type_seq(&["ক", "া"], opts), "কা");
        assert_eq!(type_seq(&["ক", "ি"], opts), "কি");
        assert_eq!(type_seq(&["ক", "ে", "া"], opts), "কো");
        assert_eq!(type_seq(&["ক", "ে", "ৗ"], opts), "কৌ");
    }

    #[test]
    fn conjuncts_work_with_hasanta_and_following_kar() {
        let opts = FixedOptions::default();
        assert_eq!(type_seq(&["ক", "্", "ষ"], opts), "ক্ষ");
        assert_eq!(type_seq(&["ক", "্", "ষ", "া"], opts), "ক্ষা");
        assert_eq!(type_seq(&["ক", "্", "ষ", "্", "ণ"], opts), "ক্ষ্ণ");
    }

    #[test]
    fn auto_vowel_form_disabled_leaves_kars_unconverted() {
        let opts = FixedOptions {
            auto_vowel_form: false,
            ..Default::default()
        };
        assert_eq!(type_seq(&["্", "া"], opts), "্া");
        assert_eq!(type_seq(&["া"], opts), "া");
        assert_eq!(type_seq(&["ক", "ে", "া"], opts), "কো");
    }

    #[test]
    fn auto_chandra_position_moves_chandra_after_kar() {
        let opts = FixedOptions::default();
        assert_eq!(type_seq(&["ক", "ঁ", "া"], opts), "কাঁ");
        assert_eq!(type_seq(&["ক", "ঁ", "ি"], opts), "কিঁ");
        assert_eq!(type_seq(&["ক", "ঁ", "ে", "া"], opts), "কোঁ");
        assert_eq!(type_seq(&["ক", "ঁ", "ে", "ৗ"], opts), "কৌঁ");
        assert_eq!(type_seq(&["ক", "্", "ষ", "ঁ", "া"], opts), "ক্ষাঁ");
    }

    #[test]
    fn old_kar_order_moves_pre_base_kars_after_consonants_and_conjuncts() {
        let opts = FixedOptions {
            old_kar_order: true,
            ..Default::default()
        };
        assert_eq!(type_seq(&["ি", "ক"], opts), "কি");
        assert_eq!(type_seq(&["ে", "ক"], opts), "কে");
        assert_eq!(type_seq(&["ৈ", "ক"], opts), "কৈ");
        assert_eq!(type_seq(&["ক", "ি", "ম"], opts), "কমি");
        assert_eq!(type_seq(&["ি", "ক", "্", "ষ"], opts), "ক্ষি");
        assert_eq!(type_seq(&["ে", "ক", "া"], opts), "কো");
        assert_eq!(type_seq(&["ে", "ক", "ৗ"], opts), "কৌ");
        assert_eq!(type_seq(&["্", "ি"], opts), "ই");
    }

    #[test]
    fn old_reph_moves_reph_before_consonant_cluster() {
        let opts = FixedOptions {
            old_reph: true,
            ..Default::default()
        };
        assert_eq!(type_seq(&["ক", "র্"], opts), "র্ক");
        assert_eq!(type_seq(&["ক", "্", "ষ", "র্"], opts), "র্ক্ষ");
        assert_eq!(type_seq(&["ক", "া", "র্"], opts), "র্কা");
        assert_eq!(type_seq(&["আ", "ম", "র্"], opts), "আর্ম");
    }

    #[test]
    fn traditional_kar_joining_inserts_zwnj_on_double_hasanta() {
        let opts = FixedOptions {
            traditional_kar_joining: true,
            ..Default::default()
        };
        assert_eq!(type_seq(&["ক", "্", "্", "ষ"], opts), "ক্\u{200C}ষ");
    }

    #[test]
    fn backspace_updates_composing_and_old_kar_state() {
        let opts = FixedOptions::default();
        let mut engine = FixedEngine::new();
        engine.push("ক", opts);
        engine.push("া", opts);
        assert_eq!(engine.text(), "কা");
        assert_eq!(engine.backspace(), "ক");
        assert_eq!(engine.backspace(), "");
        assert!(engine.is_empty());

        let old_opts = FixedOptions {
            old_kar_order: true,
            ..Default::default()
        };
        engine.clear();
        engine.push("ি", old_opts);
        engine.push("ক", old_opts);
        assert_eq!(engine.text(), "কি");
        engine.push("্", old_opts);
        assert_eq!(engine.backspace(), "কি");
        assert_eq!(engine.backspace(), "ক");
        assert_eq!(engine.backspace(), "");
    }
}
