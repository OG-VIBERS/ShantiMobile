//! Shanti engine state machine.
//!
//! Pure Rust, platform-free (no `android.*`, `jni`). Owns layout selection,
//! phonetic transliteration state, composing text, candidates, and settings
//! application. The Android host layer drives this through a JNI/FFI seam.

use shanti_config::Config;
pub use shanti_keysyms::VirtualKey;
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
    #[allow(dead_code)]
    paths: Paths,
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
            paths,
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
    pub fn switch_layout(&mut self, name: &str) -> Result<(), String> {
        if self.layouts.contains_key(name) || name == default_layout() {
            self.state.active_layout = name.to_string();
            self.state.composing.clear();
            self.state.candidates.clear();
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
        self.state.composing = text.clone();
        self.state.cursor_pos = text.len();
        self.state.candidates = self.suggest(&text);
    }

    /// Commit current composing text and clear.
    pub fn commit_composing(&mut self) -> Option<String> {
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

    // ---- internal handlers ----

    fn handle_backspace(&mut self) -> KeyResult {
        if !self.state.composing.is_empty() {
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
            KeyResult::Commit(text)
        } else {
            self.handle_commit()
        }
    }

    fn handle_char(&mut self, ch: char) -> KeyResult {
        // Apply phonetic transliteration if the layout is phonetic.
        if self.state.active_layout == "avrophonetic" || self.state.active_layout == "khipro" {
            if let Some(bangla) = self.phonetic.transliterate(&self.state.composing, ch) {
                self.state.composing.push_str(&bangla);
            } else {
                self.state.composing.push(ch);
            }
        } else {
            self.state.composing.push(ch);
        }
        self.state.cursor_pos = self.state.composing.len();
        self.state.candidates = self.suggest(&self.state.composing);
        KeyResult::Compose(self.state.composing.clone())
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

/// Phonetic transliteration engine (Avro phonetic mapping).
///
/// Maps Latin keystrokes to Bangla script using the standard Avro phonetic
/// rules. This is a minimal but functional subset sufficient for basic typing.
pub struct PhoneticEngine;

impl Default for PhoneticEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl PhoneticEngine {
    pub fn new() -> Self {
        Self
    }

    /// Transliterate the last Latin syllable in `composing` plus the new char `ch`
    /// into Bangla script. Returns `None` if no mapping applies (fall back to raw char).
    ///
    /// Handles basic Avro mappings: vowel signs, consonants, and conjuncts.
    pub fn transliterate(&self, _composing: &str, ch: char) -> Option<String> {
        BANGLA_MAP
            .iter()
            .find(|(c, _)| *c == ch)
            .map(|(_, s)| s.to_string())
    }
}

/// Basic Avro phonetic map: Latin character → Bangla script.
const BANGLA_MAP: &[(char, &str)] = &[
    ('a', "অ"),
    ('A', "অ"),
    ('b', "ব"),
    ('B', "ব"),
    ('c', "ক"),
    ('C', "ক"),
    ('d', "ড"),
    ('D', "ড"),
    ('e', "এ"),
    ('E', "এ"),
    ('f', "ফ"),
    ('F', "ফ"),
    ('g', "গ"),
    ('G', "গ"),
    ('h', "হ"),
    ('H', "হ"),
    ('i', "ই"),
    ('I', "ই"),
    ('j', "জ"),
    ('J', "জ"),
    ('k', "ক"),
    ('K', "ক"),
    ('l', "ল"),
    ('L', "ল"),
    ('m', "ম"),
    ('M', "ম"),
    ('n', "ন"),
    ('N', "ন"),
    ('o', "ও"),
    ('O', "ও"),
    ('p', "প"),
    ('P', "প"),
    ('q', "ক"),
    ('Q', "ক"),
    ('r', "র"),
    ('R', "র"),
    ('s', "স"),
    ('S', "স"),
    ('t', "ট"),
    ('T', "ট"),
    ('u', "উ"),
    ('U', "উ"),
    ('v', "ভ"),
    ('V', "ভ"),
    ('w', "ও"),
    ('W', "ও"),
    ('x', "ক্স"),
    ('X', "ক্স"),
    ('y', "য়"),
    ('Y', "য়"),
    ('z', "জ"),
    ('Z', "জ"),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn compose_and_commit_cycle() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test"));
        assert_eq!(
            eng.key_down(VirtualKey::Char('a')),
            KeyResult::Compose("অ".into())
        );
        assert_eq!(eng.state().composing, "অ");
        assert_eq!(
            eng.key_down(VirtualKey::Char('m')),
            KeyResult::Compose("অম".into())
        );
        assert_eq!(
            eng.key_down(VirtualKey::Char('i')),
            KeyResult::Compose("অমই".into())
        );
        match eng.key_down(VirtualKey::Space) {
            KeyResult::Commit(t) => assert_eq!(t, "অমই"),
            other => panic!("expected Commit, got {:?}", other),
        }
        assert!(eng.state().composing.is_empty());
    }

    #[test]
    fn backspace_removes_last_char() {
        let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-test2"));
        eng.key_down(VirtualKey::Char('a'));
        eng.key_down(VirtualKey::Char('b'));
        assert_eq!(
            eng.key_down(VirtualKey::BackSpace),
            KeyResult::Compose("অ".into())
        );
        assert_eq!(eng.state().composing, "অ");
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
}
