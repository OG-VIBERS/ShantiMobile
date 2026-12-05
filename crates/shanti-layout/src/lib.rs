//! Layout JSON model for Shanti keyboard layouts.
//!
//! Deserializes the bundled `*.json` layout files (e.g. `avrophonetic.json`,
//! `Probhat.json`, `Avro_Easy.json`) and exposes them as typed structures.
//! Platform-free: no `android.*`, `jni`, or GUI dependencies.

use serde::{Deserialize, Serialize};

/// Top-level structure of a Shanti layout JSON file.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LayoutFile {
    pub info: LayoutInfo,
    #[serde(default)]
    pub layout: LayoutMap,
    #[serde(default)]
    pub r#type: LayoutType,
    #[serde(default)]
    pub version: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LayoutInfo {
    pub layout: LayoutMetadata,
    #[serde(default)]
    pub version: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LayoutMetadata {
    pub name: String,
    #[serde(default)]
    pub developer: DeveloperInfo,
    #[serde(default)]
    pub comment: String,
    #[serde(default)]
    pub image: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct DeveloperInfo {
    pub name: String,
    #[serde(default)]
    pub comment: String,
}

/// Fixed vs phonetic layout type.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum LayoutType {
    #[default]
    Fixed,
    Phonetic,
}

/// Key map: `Key_<code>_<mode>` → output string.
///
/// Mode is `Normal` or `AltGr` (plus phone-relevant variants).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct LayoutMap {
    #[serde(flatten)]
    pub entries: std::collections::HashMap<String, String>,
}

impl LayoutMap {
    /// Look up the output for a key in a given mode.
    pub fn get(&self, key_code: &str, mode: KeyMode) -> Option<&str> {
        self.entries
            .get(&format!("{}_{}", key_code, mode.as_str()))
            .map(|s| s.as_str())
    }

    /// Look up a desktop layout key by its bare name (e.g. `a`, `Z`,
    /// `Semicolon`), prefixing the `Key_` schema used by the layout files.
    pub fn get_named(&self, key_name: &str, mode: KeyMode) -> Option<&str> {
        self.get(&format!("Key_{}", key_name), mode)
    }
}

/// Modifier mode for a key.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum KeyMode {
    Normal,
    AltGr,
}

impl KeyMode {
    pub fn as_str(self) -> &'static str {
        match self {
            KeyMode::Normal => "Normal",
            KeyMode::AltGr => "AltGr",
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fixed_layout_round_trip() {
        let json = r#"{"info":{"layout":{"name":"Avro Easy","version":"3"},"version":"3"},"type":"fixed","layout":{"Key_0_Normal":"০","Key_0_AltGr":""}}"#;
        let lf: LayoutFile = serde_json::from_str(json).unwrap();
        assert_eq!(lf.info.layout.name, "Avro Easy");
        assert_eq!(lf.r#type, LayoutType::Fixed);
        assert_eq!(lf.layout.get("Key_0", KeyMode::Normal), Some("০"));
    }

    #[test]
    fn phonetic_layout_defaults_to_fixed_when_type_missing() {
        let json = r#"{"info":{"layout":{"name":"X"}},"layout":{}}"#;
        let lf: LayoutFile = serde_json::from_str(json).unwrap();
        assert_eq!(lf.r#type, LayoutType::Fixed);
    }

    #[test]
    fn get_named_prefixes_key() {
        let mut map = LayoutMap::default();
        map.entries
            .insert("Key_a_Normal".to_string(), "া".to_string());
        map.entries
            .insert("Key_A_Normal".to_string(), "অ".to_string());
        assert_eq!(map.get_named("a", KeyMode::Normal), Some("া"));
        assert_eq!(map.get_named("A", KeyMode::Normal), Some("অ"));
        assert_eq!(map.get_named("Z", KeyMode::Normal), None);
    }
}
