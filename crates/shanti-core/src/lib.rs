//! Shanti engine state machine.
//!
//! Pure Rust, platform-free (no `android.*`, `jni`). Owns layout selection,
//! phonetic transliteration state, composing text, candidates, and settings
//! application. The Android host layer drives this through a JNI/FFI seam.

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
    dictionary: Vec<String>,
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
            dictionary: Vec::new(),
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
        self.state.composing = text.clone();
        self.state.cursor_pos = text.len();
        self.state.candidates = self.suggest(&text);
    }

    /// Commit current composing text and clear.
    pub fn commit_composing(&mut self) -> Option<String> {
        self.phonetic.clear();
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
    /// phonetic buffer. Used after candidate selection and field changes.
    pub fn reset_composing(&mut self) {
        self.phonetic.clear();
        self.state.composing.clear();
        self.state.cursor_pos = 0;
        self.state.candidates.clear();
    }

    // ---- internal handlers ----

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
        } else if !self.state.composing.is_empty() {
            self.state.composing.pop();
            self.state.cursor_pos = self.state.composing.len();
            self.state.candidates = self.suggest(&self.state.composing);
            KeyResult::Compose(self.state.composing.clone())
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
        if let Some(top) = self.state.candidates.first() {
            let text = top.text.clone();
            self.state.composing.clear();
            self.state.cursor_pos = 0;
            self.state.candidates.clear();
            self.phonetic.clear();
            KeyResult::Commit(text)
        } else {
            self.handle_commit()
        }
    }

    fn handle_char(&mut self, ch: char) -> KeyResult {
        // Phonetic layouts keep a raw Latin buffer and transliterate the whole
        // word on every keystroke. Avro rules are context-sensitive and
        // longest-match (e.g. "ni" -> "নি", not "ন" + "ই"), so converting a
        // single character at a time cannot reproduce the desktop engine.
        if self.is_phonetic_layout() {
            if self.state.active_layout == "khipro" {
                self.phonetic.set_method(PhoneticMethod::Khipro);
            } else {
                self.phonetic.set_method(PhoneticMethod::Avro);
            }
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

    /// Dictionary-backed candidate suggestions (prefix match).
    fn suggest(&self, text: &str) -> Vec<Candidate> {
        if text.is_empty() || self.dictionary.is_empty() {
            return Vec::new();
        }
        self.dictionary
            .iter()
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
/// key map. Their bundled JSON files are rule data, not `LayoutFile`s.
fn is_phonetic_layout_name(name: &str) -> bool {
    matches!(name, "avrophonetic" | "khipro")
}

/// Phonetic transliteration engine (Avro / Khipro).
///
/// Wraps the same `okkhor` rule engine the desktop `riti` method uses. It
/// keeps the raw Latin keystrokes for the current word and re-runs the
/// context-sensitive, longest-match conversion over the whole buffer each
/// time, so multi-character mappings and conjuncts match the desktop.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum PhoneticMethod {
    Avro,
    Khipro,
}

pub struct PhoneticEngine {
    avro: okkhor::parser::Parser,
    khipro: okkhor::khipro::KhiproPhonetic,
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
        }
    }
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
        assert!(eng.switch_layout("avrophonetic").is_ok());
        assert!(eng.switch_layout("Missing").is_err());
    }
}
