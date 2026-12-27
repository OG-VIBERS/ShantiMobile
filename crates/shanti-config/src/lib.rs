//! INI-style settings for Shanti.
//!
//! Minimal INI reader/writer (no external crate) mirroring the desktop
//! `Shanti.conf` QSettings format. Reads/writes an INI file on Android via
//! `shanti-paths`. Typed getters/setters with sensible defaults.

use std::collections::HashMap;
use std::path::Path;

/// Sections in the settings INI file.
pub mod section {
    pub const GENERAL: &str = "General";
    pub const PHONETIC: &str = "Phonetic";
    pub const FIXED: &str = "Fixed";
    pub const MOBILE: &str = "Mobile";
    pub const UI: &str = "UI";
}

/// Individual settings keys.
pub mod key {
    pub const ENTER_CLOSES_PREVIEW_WINDOW: &str = "enter_closes_preview_window";
    pub const SMART_QUOTING: &str = "smart_quoting";
    pub const CANDIDATE_ORIENTATION: &str = "candidate_orientation";
    pub const INCLUDE_ENGLISH: &str = "include_english";
    pub const ENCODING: &str = "encoding";
    pub const SHOW_CANDIDATE_WINDOW: &str = "show_candidate_window";
    pub const SHOW_PREVIEW_WINDOW: &str = "show_preview_window";
    pub const AUTO_VOWEL_FORM: &str = "auto_vowel_form";
    pub const AUTO_CHANDRA_POSITION: &str = "auto_chandra_position";
    pub const OLD_REPH: &str = "old_reph";
    pub const TRADITIONAL_KAR_JOINING: &str = "traditional_kar_joining";
    pub const NUMBER_PAD: &str = "number_pad";
    pub const KAR_ORDER: &str = "kar_order";
    /// Mobile-only: keyboard theme.
    pub const THEME: &str = "theme";
    /// Mobile-only: key height in dp.
    pub const KEY_HEIGHT: &str = "key_height";
    /// Mobile-only: haptic feedback on keypress.
    pub const HAPTIC_FEEDBACK: &str = "haptic_feedback";
    /// Mobile-only: one-handed mode side ("left", "right", "none").
    pub const ONE_HANDED_MODE: &str = "one_handed_mode";
    /// Mobile-only: gesture/swipe typing enabled.
    pub const GESTURE_TYPING: &str = "gesture_typing";
}

/// Parsed INI document: section → (option → value). The `None` section holds
/// keys before any `[section]` header.
type IniDoc = HashMap<Option<String>, HashMap<String, String>>;

/// Parse INI text into a document.
fn parse_ini(text: &str) -> IniDoc {
    let mut doc: IniDoc = HashMap::new();
    let mut current: Option<String> = None;
    for raw in text.lines() {
        let line = raw.trim();
        if line.is_empty() {
            continue;
        }
        if line.starts_with('#') || line.starts_with(';') {
            continue;
        }
        if line.starts_with('[') && line.ends_with(']') {
            current = Some(line[1..line.len() - 1].trim().to_string());
            doc.entry(current.clone()).or_default();
            continue;
        }
        if let Some((eq_pos,)) = line.find('=').map(|p| (p,)) {
            let key = line[..eq_pos].trim().to_string();
            let value = line[eq_pos + 1..].trim().trim_matches('"').to_string();
            doc.entry(current.clone()).or_default().insert(key, value);
        }
    }
    doc
}

/// Serialize an INI document to text.
fn serialize_ini(doc: &IniDoc) -> String {
    let mut out = String::new();
    // Write the default (section-less) keys first, if any.
    if let Some(default) = doc.get(&None) {
        let mut keys: Vec<_> = default.iter().collect();
        keys.sort_by(|a, b| a.0.cmp(b.0));
        for (k, v) in keys {
            out.push_str(&format!("{} = {}\n", k, v));
        }
        if !default.is_empty() {
            out.push('\n');
        }
    }
    let mut sections: Vec<_> = doc.keys().filter_map(|s| s.clone()).collect();
    sections.sort();
    for section_name in sections {
        out.push_str(&format!("[{}]\n", section_name));
        if let Some(props) = doc.get(&Some(section_name.clone())) {
            let mut keys: Vec<_> = props.iter().collect();
            keys.sort_by(|a, b| a.0.cmp(b.0));
            for (k, v) in keys {
                out.push_str(&format!("{} = {}\n", k, v));
            }
        }
        out.push('\n');
    }
    out
}

/// Runtime settings handle backed by an INI file.
pub struct Config {
    doc: IniDoc,
    path: std::path::PathBuf,
    dirty: bool,
}

impl Config {
    /// Load (or create) settings from `path`.
    pub fn load(path: &Path) -> Self {
        let doc = if path.exists() {
            std::fs::read_to_string(path)
                .map(|t| parse_ini(&t))
                .unwrap_or_default()
        } else {
            HashMap::new()
        };
        Self {
            doc,
            path: path.to_path_buf(),
            dirty: false,
        }
    }

    /// Get a string setting, returning `default` if absent.
    #[allow(clippy::useless_asref)]
    pub fn get_str(&self, section: &str, key: &str, default: &str) -> String {
        self.doc
            .get(&Some(section.to_string()))
            .and_then(|s| s.get(key))
            .cloned()
            .unwrap_or_else(|| default.to_string())
    }

    /// Get a boolean setting.
    #[allow(clippy::useless_asref)]
    pub fn get_bool(&self, section: &str, key: &str, default: bool) -> bool {
        match self
            .doc
            .get(&Some(section.to_string()))
            .and_then(|s| s.get(key))
        {
            Some(v) => matches!(v.as_str(), "true" | "1" | "yes" | "on"),
            None => default,
        }
    }

    /// Get an integer setting.
    #[allow(clippy::useless_asref)]
    pub fn get_int(&self, section: &str, key: &str, default: i64) -> i64 {
        match self
            .doc
            .get(&Some(section.to_string()))
            .and_then(|s| s.get(key))
        {
            Some(v) => v.parse::<i64>().unwrap_or(default),
            None => default,
        }
    }

    /// Set a string setting (marks dirty; persist with `save`).
    pub fn set_str(&mut self, section: &str, key: &str, value: &str) {
        self.doc
            .entry(Some(section.to_string()))
            .or_default()
            .insert(key.to_string(), value.to_string());
        self.dirty = true;
    }

    /// Set a boolean setting.
    pub fn set_bool(&mut self, section: &str, key: &str, value: bool) {
        self.set_str(section, key, &value.to_string());
    }

    /// Set an integer setting.
    pub fn set_int(&mut self, section: &str, key: &str, value: i64) {
        self.set_str(section, key, &value.to_string());
    }

    /// Persist pending changes to disk. Returns `Err` if write fails.
    pub fn save(&mut self) -> std::io::Result<()> {
        if !self.dirty {
            return Ok(());
        }
        if let Some(parent) = self.path.parent() {
            std::fs::create_dir_all(parent)?;
        }
        std::fs::write(&self.path, serialize_ini(&self.doc))?;
        self.dirty = false;
        Ok(())
    }

    /// All known sections and their key/value pairs (for inspection/debug).
    pub fn all(&self) -> HashMap<String, HashMap<String, String>> {
        let mut out = HashMap::new();
        for (sec, props) in self.doc.iter() {
            let name = sec.clone().unwrap_or_else(|| "DEFAULT".to_string());
            out.insert(name, props.clone());
        }
        out
    }
}

impl Default for Config {
    fn default() -> Self {
        Self::load(Path::new("/dev/null/shanti-settings.ini"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::Path;

    #[test]
    fn get_and_set_round_trip() {
        let mut cfg = Config::load(Path::new("/dev/null/shanti-test.ini"));
        cfg.set_str(section::GENERAL, key::CANDIDATE_ORIENTATION, "horizontal");
        assert_eq!(
            cfg.get_str(section::GENERAL, key::CANDIDATE_ORIENTATION, "vertical"),
            "horizontal"
        );
        cfg.set_bool(section::MOBILE, key::HAPTIC_FEEDBACK, true);
        assert!(cfg.get_bool(section::MOBILE, key::HAPTIC_FEEDBACK, false));
        cfg.set_int(section::UI, key::KEY_HEIGHT, 48);
        assert_eq!(cfg.get_int(section::UI, key::KEY_HEIGHT, 40), 48);
    }

    #[test]
    fn defaults_used_when_absent() {
        let cfg = Config::load(Path::new("/dev/null/shanti-empty.ini"));
        assert_eq!(
            cfg.get_str(section::GENERAL, key::ENCODING, "unicode"),
            "unicode"
        );
        assert!(!cfg.get_bool(section::MOBILE, key::GESTURE_TYPING, false));
    }

    #[test]
    fn parse_and_serialize_round_trip() {
        let input = "[General]\ncandidate_orientation = horizontal\nencoding = unicode\n\n[Mobile]\nhaptic_feedback = true\n";
        let doc = parse_ini(input);
        let out = serialize_ini(&doc);
        let doc2 = parse_ini(&out);
        assert_eq!(
            doc2.get(&Some("General".to_string()))
                .and_then(|s| s.get("candidate_orientation")),
            Some(&"horizontal".to_string())
        );
        assert_eq!(
            doc2.get(&Some("Mobile".to_string()))
                .and_then(|s| s.get("haptic_feedback")),
            Some(&"true".to_string())
        );
    }

    #[test]
    fn comments_and_blank_lines_ignored() {
        let input = "# comment\n; another\n\n[General]\nkey = value\n";
        let doc = parse_ini(input);
        assert_eq!(
            doc.get(&Some("General".to_string()))
                .and_then(|s| s.get("key")),
            Some(&"value".to_string())
        );
    }
}
