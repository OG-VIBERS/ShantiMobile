//! Shanti engine state machine.
//!
//! Pure Rust, platform-free (no `android.*`, `jni`). Owns layout selection,
//! phonetic transliteration state, composing text, candidates, and settings
//! application. The Android host layer drives this through a JNI/FFI seam.

pub mod clipboard;
pub mod dictionary;
pub mod fixed;
pub mod grapheme;
pub mod joystick;

pub use clipboard::{ClipItem, ClipboardHistory};
pub use dictionary::parse_dictionary_json;
pub use fixed::{FixedEngine, FixedOptions};
pub use grapheme::last_cluster_code_points;
pub use joystick::{
    clamped_puck_offset, evaluate_drag, tap_zone, JoystickConfig, JoystickSample, NavDirection,
    PressureSensitivity, SpeedCurve,
};

use shanti_config::Config;
pub use shanti_keysyms::VirtualKey;
pub use shanti_layout::KeyMode;
use shanti_layout::LayoutFile;
use shanti_paths::Paths;
use std::collections::HashMap;
use std::path::Path;

/// Result of processing a single key event.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum KeyResult {
    /// Commit the given text to the application field (replaces composing region).
    Commit(String),
    /// Set composing (preedit) text shown inline while the user types.
    Compose(String),
    /// Clear any composing text without committing.
    ClearCompose,
    /// No visible change.
    None,
}

/// A candidate suggestion for the candidate bar.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Candidate {
    pub index: usize,
    pub text: String,
}

/// Current engine state observable by the host layer.
#[derive(Debug, Clone)]
pub struct EngineState {
    pub active_layout: String,
    pub composing: String,
    pub candidates: Vec<Candidate>,
    pub cursor_pos: usize,
}

/// The Shanti input engine.
///
/// Safe to send across threads (JNI calls may arrive on any thread). All
/// fields are `Send` + `Sync`, so no unsafe impls are needed.
pub struct Engine {
    config: Config,
    layouts: HashMap<String, LayoutFile>,
    state: EngineState,
    phonetic: PhoneticEngine,
    fixed: FixedEngine,
    dictionary: Vec<String>,
    arabic_dictionary: Vec<String>,
}

impl Engine {
    /// Create a new engine rooted at `files_dir` (Android `context.getFilesDir()`).
    pub fn new(files_dir: &Path) -> Self {
        let paths = Paths::new(files_dir);
        let config = Config::load(&paths.settings_file());
        let layouts = HashMap::new();
        let active = default_layout();
        Self {
            config,
            layouts,
            state: EngineState {
                active_layout: active.to_string(),
                composing: String::new(),
                candidates: Vec::new(),
                cursor_pos: 0,
            },
            phonetic: PhoneticEngine::new(),
            fixed: FixedEngine::new(),
            dictionary: Vec::new(),
            arabic_dictionary: Vec::new(),
        }
    }

    /// Load a bundled layout file (JSON text) into the engine.
    pub fn load_layout(&mut self, name: &str, json: &str) -> Result<(), String> {
        let lf = serde_json::from_str::<LayoutFile>(json)
            .map_err(|e| format!("failed to parse layout '{}': {}", name, e))?;
        self.layouts.insert(name.to_string(), lf);
        Ok(())
    }

    /// Switch the active layout by name.
    ///
    /// Phonetic layouts are driven by the transliteration engine rather than a
    /// fixed key map, so their bundled JSON (a rule file) is never loaded with
    /// `load_layout`. Accept their names directly.
    pub fn switch_layout(&mut self, name: &str) -> Result<(), String> {
        if self.layouts.contains_key(name) || is_phonetic_layout_name(name) {
            self.state.active_layout = name.to_string();
            self.state.composing.clear();
            self.state.candidates.clear();
            self.phonetic.clear();
            self.fixed.clear();
            Ok(())
        } else {
            Err(format!("layout not loaded: {}", name))
        }
    }

    /// Process a virtual key event, producing a `KeyResult`.
    pub fn key_down(&mut self, vk: VirtualKey) -> KeyResult {
        match vk {
            VirtualKey::BackSpace => self.handle_backspace(),
            VirtualKey::Return | VirtualKey::KP_Enter => self.handle_commit(),
            VirtualKey::Space => self.handle_space(),
            VirtualKey::Char(ch) => self.handle_char(ch),
            VirtualKey::Shift | VirtualKey::ShiftL | VirtualKey::ShiftR => {
                // Shift is handled by the host layer (case toggling).
                KeyResult::None
            }
            _ => KeyResult::None,
        }
    }

    /// Feed a composing string directly (used by phonetic transliteration).
    pub fn set_composing(&mut self, text: String) {
        self.phonetic.clear();
        self.fixed.clear();
        self.state.composing = text.clone();
        self.state.cursor_pos = text.len();
        self.state.candidates = self.suggest(&text);
    }

    /// Process text from a fixed Bangla layout key press, applying fixed-layout
    /// transforms (`T17`–`T21`) per the active settings.
    pub fn push_fixed_text(&mut self, text: &str) -> KeyResult {
        if text.is_empty() {
            return KeyResult::None;
        }
        let opts = self.fixed_options();
        self.phonetic.clear();
        self.state.composing = self.fixed.push(text, opts).to_string();
        self.state.cursor_pos = self.state.composing.len();
        self.state.candidates = self.suggest(&self.state.composing);
        if self.state.composing.is_empty() {
            KeyResult::ClearCompose
        } else {
            KeyResult::Compose(self.state.composing.clone())
        }
    }

    /// Commit current composing text and clear.
    pub fn commit_composing(&mut self) -> Option<String> {
        self.phonetic.clear();
        self.fixed.clear();
        if self.state.composing.is_empty() {
            return None;
        }
        let text = std::mem::take(&mut self.state.composing);
        self.state.cursor_pos = 0;
        self.state.candidates.clear();
        Some(text)
    }

    /// Observe current engine state.
    pub fn state(&self) -> &EngineState {
        &self.state
    }

    /// Mutably observe current engine state.
    pub fn state_mut(&mut self) -> &mut EngineState {
        &mut self.state
    }

    /// Read a settings value.
    pub fn get_setting(&self, section: &str, key: &str, default: &str) -> String {
        self.config.get_str(section, key, default)
    }

    /// Write a settings value (dirties; call `save_settings` to persist).
    pub fn set_setting(&mut self, section: &str, key: &str, value: &str) {
        self.config.set_str(section, key, value);
    }

    /// Persist settings to disk.
    pub fn save_settings(&mut self) -> std::io::Result<()> {
        self.config.save()
    }

    /// Load dictionary words for candidate suggestions.
    pub fn set_dictionary(&mut self, words: Vec<String>) {
        self.dictionary = words;
    }

    /// Parse a dictionary JSON payload (grouped object or flat array) and
    /// load its words for candidate suggestions.
    pub fn load_dictionary_json(&mut self, json: &str) {
        self.set_dictionary(dictionary::parse_dictionary_json(json));
    }

    /// Load Arabic dictionary words for candidate suggestions.
    pub fn set_arabic_dictionary(&mut self, words: Vec<String>) {
        self.arabic_dictionary = words;
    }

    /// Parse a dictionary JSON payload and load its words for Arabic
    /// candidate suggestions.
    pub fn load_arabic_dictionary_json(&mut self, json: &str) {
        self.set_arabic_dictionary(dictionary::parse_dictionary_json(json));
    }

    /// Look up the mapped output for a fixed layout key.
    pub fn layout_output(
        &self,
        layout_name: &str,
        key_name: &str,
        mode: KeyMode,
    ) -> Option<String> {
        self.layouts
            .get(layout_name)?
            .layout
            .get_named(key_name, mode)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_string())
    }

    /// Discard the current word: composing text, candidates, and the raw
    /// phonetic/fixed buffers. Used after candidate selection and field changes.
    pub fn reset_composing(&mut self) {
        self.phonetic.clear();
        self.fixed.clear();
        self.state.composing.clear();
        self.state.cursor_pos = 0;
        self.state.candidates.clear();
    }

    // ---- internal handlers ----

    fn fixed_options(&self) -> FixedOptions {
        let kar_order = self.config_str(shanti_config::key::KAR_ORDER, "modern");
        FixedOptions {
            auto_vowel_form: self.config_bool(shanti_config::key::AUTO_VOWEL_FORM, true),
            auto_chandra_position: self
                .config_bool(shanti_config::key::AUTO_CHANDRA_POSITION, true),
            old_reph: self.config_bool(shanti_config::key::OLD_REPH, false),
            traditional_kar_joining: self
                .config_bool(shanti_config::key::TRADITIONAL_KAR_JOINING, false),
            old_kar_order: kar_order.eq_ignore_ascii_case("old") || kar_order == "true",
        }
    }

    fn config_bool(&self, key: &str, default: bool) -> bool {
        const UNSET: &str = "__shanti_unset__";
        for sec in [
            shanti_config::section::FIXED,
            shanti_config::section::GENERAL,
            "general",
            "fixed",
        ] {
            let val = self.config.get_str(sec, key, UNSET);
            if val != UNSET {
                return matches!(val.as_str(), "true" | "1" | "yes" | "on");
            }
        }
        default
    }

    fn config_str(&self, key: &str, default: &str) -> String {
        const UNSET: &str = "__shanti_unset__";
        for sec in [
            shanti_config::section::FIXED,
            shanti_config::section::GENERAL,
            "general",
            "fixed",
        ] {
            let val = self.config.get_str(sec, key, UNSET);
            if val != UNSET {
                return val;
            }
        }
        default.to_string()
    }

    fn handle_backspace(&mut self) -> KeyResult {
        // Phonetic input keeps the raw Latin keystrokes and re-converts the
        // whole word, so a backspace must remove a Latin character rather than
        // a Bangla glyph (which may be a kar or part of a conjunct).
        if self.is_phonetic_layout() && !self.phonetic.is_empty() {
            self.state.composing = self.phonetic.backspace();
            self.state.cursor_pos = self.state.composing.len();
            self.state.candidates = self.suggest(&self.state.composing);
            if self.state.composing.is_empty() {
                KeyResult::ClearCompose
            } else {
                KeyResult::Compose(self.state.composing.clone())
            }
        } else if !self.fixed.is_empty() {
            self.state.composing = self.fixed.backspace().to_string();
            self.state.cursor_pos = self.state.composing.len();
            self.state.candidates = self.suggest(&self.state.composing);
            if self.state.composing.is_empty() {
                KeyResult::ClearCompose
            } else {
                KeyResult::Compose(self.state.composing.clone())
            }
        } else if !self.state.composing.is_empty() {
            self.state.composing.pop();
            self.state.cursor_pos = self.state.composing.len();
            self.state.candidates = self.suggest(&self.state.composing);
            if self.state.composing.is_empty() {
                KeyResult::ClearCompose
            } else {
                KeyResult::Compose(self.state.composing.clone())
            }
        } else {
            KeyResult::ClearCompose
        }
    }

    fn handle_commit(&mut self) -> KeyResult {
        match self.commit_composing() {
            Some(t) => KeyResult::Commit(t),
            None => KeyResult::None,
        }
    }

    fn handle_space(&mut self) -> KeyResult {
        // On space, commit the top candidate if phonetic and candidates exist,
        // otherwise commit composing text as-is.
        if self.is_phonetic_layout() {
            if let Some(top) = self.state.candidates.first() {
                let text = top.text.clone();
                self.state.composing.clear();
                self.state.cursor_pos = 0;
                self.state.candidates.clear();
                self.phonetic.clear();
                self.fixed.clear();
                return KeyResult::Commit(text);
            }
        }
        self.handle_commit()
    }

    fn handle_char(&mut self, ch: char) -> KeyResult {
        // Phonetic layouts keep a raw Latin buffer and transliterate the whole
        // word on every keystroke. Avro rules are context-sensitive and
        // longest-match (e.g. "ni" -> "নি", not "ন" + "ই"), so converting a
        // single character at a time cannot reproduce the desktop engine.
        self.fixed.clear();
        if self.is_phonetic_layout() {
            let method = match self.state.active_layout.as_str() {
                "khipro" => PhoneticMethod::Khipro,
                "kyo" => PhoneticMethod::Kyo,
                _ => PhoneticMethod::Avro,
            };
            self.phonetic.set_method(method);
            self.state.composing = self.phonetic.push(ch);
        } else {
            self.state.composing.push(ch);
        }
        self.state.cursor_pos = self.state.composing.len();
        self.state.candidates = self.suggest(&self.state.composing);
        KeyResult::Compose(self.state.composing.clone())
    }

    fn is_phonetic_layout(&self) -> bool {
        is_phonetic_layout_name(&self.state.active_layout)
    }

    fn is_arabic_layout(&self) -> bool {
        matches!(self.state.active_layout.as_str(), "kyo" | "Arabic_Standard")
    }

    /// Dictionary-backed candidate suggestions (prefix match).
    fn suggest(&self, text: &str) -> Vec<Candidate> {
        let dict = if self.is_arabic_layout() {
            &self.arabic_dictionary
        } else {
            &self.dictionary
        };
        if text.is_empty() || dict.is_empty() {
            return Vec::new();
        }
        dict.iter()
            .enumerate()
            .filter(|(_, w)| w.starts_with(text))
            .take(8)
            .map(|(i, w)| Candidate {
                index: i,
                text: w.clone(),
            })
            .collect()
    }
}

fn default_layout() -> &'static str {
    "avrophonetic"
}

/// Names of layouts backed by the transliteration engine rather than a fixed
/// key map. Their bundled JSON files are rule/metadata data, not `LayoutFile`s.
fn is_phonetic_layout_name(name: &str) -> bool {
    matches!(name, "avrophonetic" | "khipro" | "kyo")
}

/// Phonetic transliteration engine (Avro / Khipro / Kyo).
///
/// Wraps the same `okkhor` rule engine the desktop `riti` method uses for
/// Bangla, plus `KyoPhonetic` for Arabic. It keeps the raw Latin keystrokes
/// for the current word and re-runs the context-sensitive, longest-match
/// conversion over the whole buffer each time, so multi-character mappings and
/// conjuncts/digraphs match cleanly.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum PhoneticMethod {
    Avro,
    Khipro,
    Kyo,
}

pub struct PhoneticEngine {
    avro: okkhor::parser::Parser,
    khipro: okkhor::khipro::KhiproPhonetic,
    kyo: KyoPhonetic,
    method: PhoneticMethod,
    /// Raw Latin keystrokes for the current word.
    raw: String,
}

impl Default for PhoneticEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl PhoneticEngine {
    pub fn new() -> Self {
        Self {
            avro: okkhor::parser::Parser::new_phonetic(),
            khipro: okkhor::khipro::KhiproPhonetic::new(),
            kyo: KyoPhonetic::new(),
            method: PhoneticMethod::Avro,
            raw: String::new(),
        }
    }

    /// Select the phonetic rule set, clearing any in-progress word when it
    /// changes.
    fn set_method(&mut self, method: PhoneticMethod) {
        if self.method != method {
            self.method = method;
            self.raw.clear();
        }
    }

    /// Append a raw Latin character and return the transliterated word.
    pub fn push(&mut self, ch: char) -> String {
        self.raw.push(ch);
        self.convert()
    }

    /// Remove the last raw Latin character and return the transliterated word.
    pub fn backspace(&mut self) -> String {
        self.raw.pop();
        self.convert()
    }

    /// Discard the in-progress word (after commit, layout switch, etc.).
    pub fn clear(&mut self) {
        self.raw.clear();
    }

    /// Whether there are raw keystrokes in the current word.
    pub fn is_empty(&self) -> bool {
        self.raw.is_empty()
    }

    fn convert(&self) -> String {
        match self.method {
            PhoneticMethod::Avro => self.avro.convert(&self.raw),
            PhoneticMethod::Khipro => self.khipro.convert(&self.raw),
            PhoneticMethod::Kyo => self.kyo.convert(&self.raw),
        }
    }
}

/// Pure-Rust rule-based Arabic phonetic transliterator ("Kyo").
///
/// Performs context-sensitive longest-match conversion over a raw Latin buffer,
/// supporting Arabic digraphs (`sh`, `kh`, `th`, `dh`, `gh`, `la`, `aa`, `ee`,
/// `oo`), emphatic uppercase consonants (`S`, `D`, `T`, `Z`, `H`, `A`),
/// Arabizi digits (`2`, `3`, `7`), hamza/diacritic suffixes, and common
/// Romanized Arabic word forms.
#[derive(Debug, Default)]
pub struct KyoPhonetic;

impl KyoPhonetic {
    pub fn new() -> Self {
        Self
    }

    pub fn convert(&self, raw: &str) -> String {
        if raw.is_empty() {
            return String::new();
        }
        if let Some(word) = lookup_kyo_word(raw) {
            return word.to_string();
        }

        let mut out = String::with_capacity(raw.len() * 2);
        let mut idx = 0;
        while idx < raw.len() {
            let rest = &raw[idx..];
            if let Some((consumed, replacement)) = match_kyo_rule(raw, idx, rest) {
                out.push_str(replacement);
                idx += consumed;
            } else {
                let ch = rest.chars().next().expect("non-empty slice");
                out.push(ch);
                idx += ch.len_utf8();
            }
        }
        out
    }
}

fn is_kyo_vowel(ch: char) -> bool {
    matches!(ch, 'a' | 'e' | 'i' | 'o' | 'u' | 'E' | 'I' | 'O' | 'U')
}

fn match_kyo_rule(full: &str, idx: usize, rest: &str) -> Option<(usize, &'static str)> {
    // 3-char context-sensitive rules (longest match first)
    if rest.starts_with("laa") {
        return Some((3, "لا"));
    }

    // 2-char digraphs and vowel/hamza combinations
    const DIGRAPHS: &[(&str, &str)] = &[
        ("sh", "ش"),
        ("kh", "خ"),
        ("th", "ث"),
        ("dh", "ذ"),
        ("gh", "غ"),
        ("ph", "ف"),
        ("ch", "تش"),
        ("aa", "ا"),
        ("ee", "ي"),
        ("ii", "ي"),
        ("oo", "و"),
        ("uu", "و"),
        ("ou", "و"),
        ("ei", "ي"),
        ("ey", "ي"),
        ("la", "لا"),
        ("a'", "أ"),
        ("i'", "إ"),
        ("u'", "ؤ"),
        ("y'", "ئ"),
        ("a~", "آ"),
        ("h'", "ة"),
        ("t'", "ة"),
        ("y~", "ى"),
    ];
    for &(pat, rep) in DIGRAPHS {
        if rest.starts_with(pat) {
            return Some((pat.len(), rep));
        }
    }

    // Context-sensitive single/digraph vowel handling:
    // Collapse redundant doubled vowels across mixed pairs like `ie` -> `ي`, `uo` -> `و`.
    if rest.starts_with("ie") {
        return Some((2, "ي"));
    }
    if rest.starts_with("uo") {
        return Some((2, "و"));
    }

    // Context-sensitive `a` after a word-initial `a` is already matched by `aa`;
    // if `a` immediately follows an emphatic or consonant + vowel boundary, map normally.
    let _ = (full, idx, is_kyo_vowel);

    // 1-char rules (case-sensitive for emphatic/hamza letters)
    let ch = rest.chars().next()?;
    let rep = match ch {
        'S' => "ص",
        'D' => "ض",
        'T' => "ط",
        'Z' => "ظ",
        'H' => "ح",
        'A' | '3' => "ع",
        '7' => "ح",
        '2' => "ء",
        'Y' => "ى",
        'E' => "ة",
        'I' => "إ",
        'O' => "أ",
        'U' => "ؤ",
        'a' => "ا",
        'b' | 'B' | 'p' | 'P' => "ب",
        'c' | 'C' | 'k' | 'K' => "ك",
        'd' => "د",
        'e' | 'i' | 'y' => "ي",
        'f' | 'F' | 'v' | 'V' => "ف",
        'g' | 'G' => "غ",
        'h' => "ه",
        'j' | 'J' => "ج",
        'l' | 'L' => "ل",
        'm' | 'M' => "م",
        'n' | 'N' => "ن",
        'o' | 'u' | 'w' | 'W' => "و",
        'q' | 'Q' => "ق",
        'r' | 'R' => "ر",
        's' => "س",
        't' => "ت",
        'x' | 'X' => "خ",
        'z' => "ز",
        ',' => "،",
        ';' => "؛",
        '?' => "؟",
        _ => return None,
    };
    Some((ch.len_utf8(), rep))
}

fn lookup_kyo_word(raw: &str) -> Option<&'static str> {
    let word = match raw {
        "salam" | "salaam" => "سلام",
        "shukran" | "shukraan" => "شكرا",
        "ahlan" => "اهلا",
        "marhaba" | "marHaba" => "مرحبا",
        "kitab" | "kitaab" => "كتاب",
        "allah" | "Allah" => "الله",
        "bismillah" => "بسم الله",
        "inshallah" | "inshaallah" => "ان شاء الله",
        "alhamdulillah" | "alHamduLillah" => "الحمد لله",
        "mashallah" => "ما شاء الله",
        "subhanallah" => "سبحان الله",
        "assalamu" | "assalam" => "السلام",
        "alaikum" | "alaykum" => "عليكم",
        "habibi" | "Habibi" | "7abibi" => "حبيبي",
        "habibti" | "Habibti" | "7abibti" => "حبيبتي",
        "sabah" | "SabaH" => "صباح",
        "masa" => "مساء",
        "masa2" => "مساء",
        "sama2" => "سماء",
        "ma2" => "ماء",
        "khair" | "khayr" => "خير",
        "tayyib" | "Tayyib" => "طيب",
        "tamam" => "تمام",
        "mumtaz" => "ممتاز",
        "jamil" => "جميل",
        "kabir" | "kabeer" => "كبير",
        "saghir" | "sagheer" | "Saghir" => "صغير",
        "qamar" => "قمر",
        "shams" => "شمس",
        "bayt" | "bait" => "بيت",
        "qalb" => "قلب",
        "islam" => "اسلام",
        "muslim" => "مسلم",
        "quran" => "قران",
        "muhammad" | "mohammed" | "mohammad" => "محمد",
        "ramadan" | "ramaDan" => "رمضان",
        "eid" => "عيد",
        "naam" | "na3am" | "naAm" => "نعم",
        "afwan" | "3afwan" | "Afwan" => "عفوا",
        "yalla" => "يلا",
        "khalas" | "khalaS" => "خلاص",
        "arabi" | "3arabi" | "Arabi" => "عربي",
        "madrasa" => "مدرسة",
        "maktab" => "مكتب",
        "sadiq" | "Sadiq" => "صديق",
        "sabr" | "Sabr" => "صبر",
        "rahma" | "raHma" => "رحمة",
        "baraka" => "بركة",
        "janna" => "جنة",
        "salat" | "Salat" => "صلاة",
        "zakat" => "زكاة",
        "hajj" | "Hajj" => "حج",
        "jumaa" => "جمعة",
        "shabab" => "شباب",
        "walad" => "ولد",
        "bint" => "بنت",
        "ustadh" => "استاذ",
        "talib" | "Talib" => "طالب",
        "jamia" => "جامعة",
        "madina" => "مدينة",
        "balad" => "بلد",
        "dunya" => "دنيا",
        "hayat" | "Hayat" => "حياة",
        "mawt" => "موت",
        "yawm" => "يوم",
        "layl" => "ليل",
        "shahr" => "شهر",
        "sana" => "سنة",
        "waqt" => "وقت",
        "kayfa" | "kayf" => "كيف",
        "ayna" => "اين",
        "mata" => "متى",
        "madha" => "ماذا",
        "limadha" => "لماذا",
        "hadha" => "هذا",
        "hadhihi" => "هذه",
        "nahnu" | "naHnu" => "نحن",
        "anta" | "anti" => "انت",
        "huwa" => "هو",
        "hiya" => "هي",
        "ism" => "اسم",
        "noor" | "nur" => "نور",
        "ilm" | "3ilm" => "علم",
        "amal" => "امل",
        "haqq" | "Haqq" => "حق",
        "shukr" => "شكر",
        "aman" => "امان",
        "karim" | "kareem" => "كريم",
        "rahim" | "raheem" | "raHim" => "رحيم",
        "rahman" | "raHman" => "رحمن",
        "aziz" | "3aziz" | "Aziz" => "عزيز",
        "hakim" | "Hakim" => "حكيم",
        "malik" => "ملك",
        "amir" => "امير",
        "sultan" | "SulTan" => "سلطان",
        _ => return None,
    };
    Some(word)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn compose_and_commit_cycle() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test"));
        assert_eq!(
            eng.key_down(VirtualKey::Char('a')),
            KeyResult::Compose("আ".into())
        );
        assert_eq!(eng.state().composing, "আ");
        assert_eq!(
            eng.key_down(VirtualKey::Char('m')),
            KeyResult::Compose("আম".into())
        );
        assert_eq!(
            eng.key_down(VirtualKey::Char('i')),
            KeyResult::Compose("আমি".into())
        );
        match eng.key_down(VirtualKey::Space) {
            KeyResult::Commit(t) => assert_eq!(t, "আমি"),
            other => panic!("expected Commit, got {:?}", other),
        }
        assert!(eng.state().composing.is_empty());
    }

    #[test]
    fn multi_char_avro_mappings_match_desktop() {
        // Avro rules are context-sensitive: these cannot be produced by a
        // single-character lookup table.
        let cases = [
            ("ni", "নি"),
            ("kotha", "কথা"),
            ("ami", "আমি"),
            ("kkhet", "ক্ষেত"),
            ("bangla", "বাংলা"),
            ("cch", "চ্ছ"),
        ];
        for (latin, expected) in cases {
            let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-avro"));
            let mut last = String::new();
            for ch in latin.chars() {
                match eng.key_down(VirtualKey::Char(ch)) {
                    KeyResult::Compose(t) | KeyResult::Commit(t) => last = t,
                    other => panic!("unexpected result for {:?}: {:?}", latin, other),
                }
            }
            assert_eq!(last, expected, "transliteration of {:?}", latin);
        }
    }

    #[test]
    fn phonetic_backspace_operates_on_latin_buffer() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-bs"));
        eng.key_down(VirtualKey::Char('n'));
        assert_eq!(
            eng.key_down(VirtualKey::Char('i')),
            KeyResult::Compose("নি".into())
        );
        // Backspace removes the Latin 'i', leaving the consonant only, rather
        // than removing a Bangla glyph.
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("ন".into())
        );
        assert_eq!(eng.key_down(VirtualKey::BackSpace), KeyResult::ClearCompose);
    }

    #[test]
    fn backspace_removes_last_char() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test2"));
        eng.key_down(VirtualKey::Char('a'));
        eng.key_down(VirtualKey::Char('b'));
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("আ".into())
        );
        assert_eq!(eng.state().composing, "আ");
    }

    #[test]
    fn switch_layout_persists() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test3"));
        eng.load_layout(
            "Probhat",
            r#"{"info":{"layout":{"name":"Probhat"}},"type":"fixed","layout":{}}"#,
        )
        .unwrap();
        assert!(eng.switch_layout("Probhat").is_ok());
        assert_eq!(eng.state().active_layout, "Probhat");
        assert!(eng.switch_layout("Missing").is_err());
    }

    #[test]
    fn settings_round_trip() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test4"));
        eng.set_setting(
            shanti_config::section::MOBILE,
            shanti_config::key::HAPTIC_FEEDBACK,
            "true",
        );
        assert_eq!(
            eng.get_setting(
                shanti_config::section::MOBILE,
                shanti_config::key::HAPTIC_FEEDBACK,
                "false"
            ),
            "true"
        );
    }

    #[test]
    fn dictionary_suggestions_prefix_match() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test5"));
        eng.set_dictionary(vec![
            "আমি".to_string(),
            "আমরা".to_string(),
            "আপনি".to_string(),
            "তুমি".to_string(),
        ]);
        eng.set_composing("আম".to_string());
        let cands = eng.state().candidates.clone();
        assert_eq!(cands.len(), 2);
        assert_eq!(cands[0].text, "আমি");
        assert_eq!(cands[1].text, "আমরা");
    }

    #[test]
    fn layout_output_reads_loaded_fixed_layout() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-output"));
        eng.load_layout(
            "Probhat",
            r#"{"info":{"layout":{"name":"Probhat"}},"type":"fixed","layout":{"Key_a_Normal":"া","Key_Z_Normal":"্য"}}"#,
        )
        .unwrap();
        assert_eq!(
            eng.layout_output("Probhat", "a", KeyMode::Normal),
            Some("া".into())
        );
        assert_eq!(
            eng.layout_output("Probhat", "Z", KeyMode::Normal),
            Some("্য".into())
        );
        assert_eq!(eng.layout_output("Probhat", "q", KeyMode::Normal), None);
        assert_eq!(eng.layout_output("Missing", "a", KeyMode::Normal), None);
    }

    #[test]
    fn reset_composing_clears_phonetic_buffer() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-reset"));
        eng.key_down(VirtualKey::Char('k'));
        assert!(
            !eng.phonetic.is_empty(),
            "raw buffer should hold the letter"
        );
        eng.reset_composing();
        assert!(eng.phonetic.is_empty());
        assert!(eng.state().composing.is_empty());
        assert!(eng.state().candidates.is_empty());
    }

    #[test]
    fn space_commit_has_no_trailing_space() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-space"));
        eng.key_down(VirtualKey::Char('a'));
        match eng.key_down(VirtualKey::Space) {
            KeyResult::Commit(text) => assert_eq!(text, "আ"),
            other => panic!("expected Commit, got {:?}", other),
        }
    }

    #[test]
    fn switch_layout_accepts_phonetic_names_without_files() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-phonetic-switch"));
        assert!(eng.switch_layout("khipro").is_ok());
        assert_eq!(eng.state().active_layout, "khipro");
        assert!(eng.switch_layout("kyo").is_ok());
        assert_eq!(eng.state().active_layout, "kyo");
        assert!(eng.switch_layout("avrophonetic").is_ok());
        assert!(eng.switch_layout("Missing").is_err());
    }

    #[test]
    fn kyo_transliterates_digraphs_emphatics_and_common_words() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-kyo-words"));
        eng.switch_layout("kyo").unwrap();

        let type_word = |eng: &mut Engine, latin: &str| -> String {
            eng.reset_composing();
            let mut last = String::new();
            for ch in latin.chars() {
                match eng.key_down(VirtualKey::Char(ch)) {
                    KeyResult::Compose(t) | KeyResult::Commit(t) => last = t,
                    other => panic!("unexpected result for {:?}: {:?}", latin, other),
                }
            }
            last
        };

        assert_eq!(type_word(&mut eng, "salam"), "سلام");
        assert_eq!(type_word(&mut eng, "shukran"), "شكرا");
        assert_eq!(type_word(&mut eng, "ahlan"), "اهلا");
        assert_eq!(type_word(&mut eng, "marhaba"), "مرحبا");
        assert_eq!(type_word(&mut eng, "kitab"), "كتاب");
        assert_eq!(type_word(&mut eng, "allah"), "الله");

        // Digraphs, long vowels, ligatures, emphatics, and Arabizi digits
        assert_eq!(type_word(&mut eng, "sh"), "ش");
        assert_eq!(type_word(&mut eng, "kh"), "خ");
        assert_eq!(type_word(&mut eng, "th"), "ث");
        assert_eq!(type_word(&mut eng, "dh"), "ذ");
        assert_eq!(type_word(&mut eng, "gh"), "غ");
        assert_eq!(type_word(&mut eng, "la"), "لا");
        assert_eq!(type_word(&mut eng, "aa"), "ا");
        assert_eq!(type_word(&mut eng, "ee"), "ي");
        assert_eq!(type_word(&mut eng, "oo"), "و");
        assert_eq!(type_word(&mut eng, "S"), "ص");
        assert_eq!(type_word(&mut eng, "D"), "ض");
        assert_eq!(type_word(&mut eng, "T"), "ط");
        assert_eq!(type_word(&mut eng, "Z"), "ظ");
        assert_eq!(type_word(&mut eng, "H"), "ح");
        assert_eq!(type_word(&mut eng, "A"), "ع");
        assert_eq!(type_word(&mut eng, "3"), "ع");
        assert_eq!(type_word(&mut eng, "7"), "ح");
        assert_eq!(type_word(&mut eng, "2"), "ء");
        assert_eq!(type_word(&mut eng, "3ali"), "عالي");
        assert_eq!(type_word(&mut eng, "7ub"), "حوب");
    }

    #[test]
    fn kyo_backspace_operates_on_raw_latin_buffer() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-kyo-bs"));
        eng.switch_layout("kyo").unwrap();

        assert_eq!(
            eng.key_down(VirtualKey::Char('s')),
            KeyResult::Compose("س".into())
        );
        // Typing 'h' turns 's' into the digraph 'sh' -> 'ش'.
        assert_eq!(
            eng.key_down(VirtualKey::Char('h')),
            KeyResult::Compose("ش".into())
        );
        // Backspace removes raw 'h', restoring 's' -> 'س'.
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("س".into())
        );
        assert_eq!(eng.key_down(VirtualKey::BackSpace), KeyResult::ClearCompose);
    }

    #[test]
    fn arabic_dictionary_suggestions_apply_to_arabic_layouts_only() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-ar-dict"));
        eng.set_dictionary(vec!["আমি".to_string(), "আমরা".to_string()]);
        eng.set_arabic_dictionary(vec![
            "سلام".to_string(),
            "سماء".to_string(),
            "شكرا".to_string(),
            "كتاب".to_string(),
        ]);

        // Bangla layout queries self.dictionary
        eng.set_composing("আম".to_string());
        assert_eq!(eng.state().candidates.len(), 2);
        assert_eq!(eng.state().candidates[0].text, "আমি");

        // Kyo layout queries self.arabic_dictionary
        eng.switch_layout("kyo").unwrap();
        eng.key_down(VirtualKey::Char('s'));
        let kyo_cands: Vec<&str> = eng
            .state()
            .candidates
            .iter()
            .map(|c| c.text.as_str())
            .collect();
        assert_eq!(kyo_cands, vec!["سلام", "سماء"]);

        // Arabic_Standard fixed layout also queries self.arabic_dictionary
        eng.load_layout(
            "Arabic_Standard",
            r#"{"info":{"layout":{"name":"Arabic Standard"}},"type":"fixed","layout":{"Key_a_Normal":"ش"}}"#,
        )
        .unwrap();
        eng.switch_layout("Arabic_Standard").unwrap();
        eng.set_composing("ش".to_string());
        let std_cands: Vec<&str> = eng
            .state()
            .candidates
            .iter()
            .map(|c| c.text.as_str())
            .collect();
        assert_eq!(std_cands, vec!["شكرا"]);

        // Switching back to Bangla stops returning Arabic candidates
        eng.switch_layout("avrophonetic").unwrap();
        eng.set_composing("س".to_string());
        assert!(eng.state().candidates.is_empty());
    }

    #[test]
    fn bundled_arabic_standard_and_dictionary_assets_load_cleanly() {
        let layout_json = include_str!("../../../app/src/main/assets/layouts/Arabic_Standard.json");
        let dict_json = include_str!("../../../app/src/main/assets/arabic_dictionary.json");
        let words: Vec<String> = serde_json::from_str(dict_json).expect("valid arabic dictionary");
        assert!(words.len() >= 150);

        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-ar-assets"));
        eng.load_layout("Arabic_Standard", layout_json)
            .expect("Arabic_Standard.json should parse as LayoutFile");
        eng.switch_layout("Arabic_Standard").unwrap();
        eng.set_arabic_dictionary(words);

        assert_eq!(
            eng.layout_output("Arabic_Standard", "q", KeyMode::Normal),
            Some("ض".into())
        );
        assert_eq!(
            eng.layout_output("Arabic_Standard", "b", KeyMode::Normal),
            Some("لا".into())
        );
        assert_eq!(
            eng.layout_output("Arabic_Standard", "0", KeyMode::Normal),
            Some("٠".into())
        );
        assert_eq!(
            eng.layout_output("Arabic_Standard", "H", KeyMode::Normal),
            Some("أ".into())
        );
    }

    #[test]
    fn engine_loads_dictionary_json_for_bangla_and_arabic() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-dict-json"));
        eng.load_dictionary_json(r#"{"a":["আমি","আমরা","আমি"]}"#);
        eng.set_composing("আম".to_string());
        let bn: Vec<&str> = eng
            .state()
            .candidates
            .iter()
            .map(|c| c.text.as_str())
            .collect();
        assert_eq!(bn, vec!["আমি", "আমরা"]);

        eng.load_arabic_dictionary_json(r#"["سلام","سماء"]"#);
        eng.switch_layout("kyo").unwrap();
        eng.key_down(VirtualKey::Char('s'));
        let ar: Vec<&str> = eng
            .state()
            .candidates
            .iter()
            .map(|c| c.text.as_str())
            .collect();
        assert_eq!(ar, vec!["سلام", "سماء"]);
    }

    #[test]
    fn fixed_bangla_transforms_and_backspace_sync_with_engine() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-fixed-engine"));
        eng.load_layout(
            "Probhat",
            r#"{"info":{"layout":{"name":"Probhat"}},"type":"fixed","layout":{"Key_a_Normal":"া"}}"#,
        )
        .unwrap();
        eng.switch_layout("Probhat").unwrap();
        eng.set_dictionary(vec!["আমি".to_string(), "আম".to_string()]);

        assert_eq!(eng.push_fixed_text("্"), KeyResult::Compose("্".into()));
        assert_eq!(eng.push_fixed_text("া"), KeyResult::Compose("আ".into()));
        assert_eq!(eng.state().composing, "আ");
        assert_eq!(eng.state().candidates[0].text, "আমি");

        // Space on fixed layout commits typed text as-is, not the first suggestion.
        assert_eq!(
            eng.key_down(VirtualKey::Space),
            KeyResult::Commit("আ".into())
        );
        assert!(eng.state().composing.is_empty());

        // Chandra position + backspace keeps fixed state synchronized.
        assert_eq!(eng.push_fixed_text("ক"), KeyResult::Compose("ক".into()));
        assert_eq!(eng.push_fixed_text("ঁ"), KeyResult::Compose("কঁ".into()));
        assert_eq!(eng.push_fixed_text("া"), KeyResult::Compose("কাঁ".into()));
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("কা".into())
        );
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("ক".into())
        );
        assert_eq!(eng.key_down(VirtualKey::BackSpace), KeyResult::ClearCompose);

        // Settings in "general" (Android Settings) control old kar order.
        eng.set_setting("general", "kar_order", "old");
        assert_eq!(eng.push_fixed_text("ি"), KeyResult::Compose("ি".into()));
        assert_eq!(eng.push_fixed_text("ক"), KeyResult::Compose("কি".into()));
    }
}
