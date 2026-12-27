//! UniFFI bindings for the Shanti engine.
//!
//! Exposes `shanti_core::Engine` as a thread-safe `ShantiEngine` object with
//! typed records, enums, and errors. `shanti-core` itself remains pure Rust
//! with no FFI or Android dependencies.

use shanti_core::{Candidate, Engine, EngineState, KeyMode, KeyResult, VirtualKey};
use std::path::Path;
use std::sync::{Arc, Mutex, MutexGuard};

uniffi::setup_scaffolding!();

/// Result of processing a single key event.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum FfiKeyResult {
    Commit { text: String },
    Compose { text: String },
    ClearCompose,
    None,
}

impl From<KeyResult> for FfiKeyResult {
    fn from(value: KeyResult) -> Self {
        match value {
            KeyResult::Commit(text) => Self::Commit { text },
            KeyResult::Compose(text) => Self::Compose { text },
            KeyResult::ClearCompose => Self::ClearCompose,
            KeyResult::None => Self::None,
        }
    }
}

/// Virtual key input sent from the Android host layer.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiVirtualKey {
    BackSpace,
    Return,
    Space,
    Char { code_point: u32 },
}

/// Modifier layer for fixed-layout key lookups.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiKeyMode {
    Normal,
    AltGr,
}

/// A candidate suggestion returned by the engine.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiCandidate {
    pub index: u32,
    pub text: String,
}

impl From<&Candidate> for FfiCandidate {
    fn from(value: &Candidate) -> Self {
        Self {
            index: value.index as u32,
            text: value.text.clone(),
        }
    }
}

/// Snapshot of the current engine state.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiEngineState {
    pub active_layout: String,
    pub composing: String,
    pub candidates: Vec<FfiCandidate>,
    pub cursor_pos: u32,
}

impl From<&EngineState> for FfiEngineState {
    fn from(value: &EngineState) -> Self {
        Self {
            active_layout: value.active_layout.clone(),
            composing: value.composing.clone(),
            candidates: value.candidates.iter().map(FfiCandidate::from).collect(),
            cursor_pos: value.cursor_pos as u32,
        }
    }
}

/// Error returned across the UniFFI boundary.
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum ShantiError {
    #[error("{reason}")]
    Engine { reason: String },
    #[error("engine mutex poisoned")]
    LockPoisoned,
}

/// Thread-safe handle to the Shanti input engine.
#[derive(uniffi::Object)]
pub struct ShantiEngine {
    inner: Arc<Mutex<Engine>>,
}

impl ShantiEngine {
    fn lock(&self) -> Result<MutexGuard<'_, Engine>, ShantiError> {
        self.inner.lock().map_err(|_| ShantiError::LockPoisoned)
    }
}

#[uniffi::export]
impl ShantiEngine {
    #[uniffi::constructor]
    pub fn new(files_dir: String) -> Self {
        Self {
            inner: Arc::new(Mutex::new(Engine::new(Path::new(&files_dir)))),
        }
    }

    pub fn load_layout(&self, name: String, json: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.load_layout(&name, &json)
            .map_err(|reason| ShantiError::Engine { reason })
    }

    pub fn switch_layout(&self, name: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.switch_layout(&name)
            .map_err(|reason| ShantiError::Engine { reason })
    }

    pub fn key_down(&self, key: FfiVirtualKey) -> Result<FfiKeyResult, ShantiError> {
        let mut eng = self.lock()?;
        let vk = match key {
            FfiVirtualKey::BackSpace => VirtualKey::BackSpace,
            FfiVirtualKey::Return => VirtualKey::Return,
            FfiVirtualKey::Space => VirtualKey::Space,
            FfiVirtualKey::Char { code_point } => {
                VirtualKey::Char(char::from_u32(code_point).unwrap_or('\0'))
            }
        };
        Ok(FfiKeyResult::from(eng.key_down(vk)))
    }

    pub fn set_composing(&self, text: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_composing(text);
        Ok(())
    }

    pub fn commit_composing(&self) -> Result<Option<String>, ShantiError> {
        let mut eng = self.lock()?;
        Ok(eng.commit_composing())
    }

    pub fn state(&self) -> Result<FfiEngineState, ShantiError> {
        let eng = self.lock()?;
        Ok(FfiEngineState::from(eng.state()))
    }

    pub fn reset_composing(&self) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.reset_composing();
        Ok(())
    }

    pub fn layout_output(
        &self,
        layout_name: String,
        key_name: String,
        mode: FfiKeyMode,
    ) -> Result<Option<String>, ShantiError> {
        let eng = self.lock()?;
        let key_mode = match mode {
            FfiKeyMode::Normal => KeyMode::Normal,
            FfiKeyMode::AltGr => KeyMode::AltGr,
        };
        Ok(eng.layout_output(&layout_name, &key_name, key_mode))
    }

    pub fn set_dictionary(&self, words: Vec<String>) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_dictionary(words);
        Ok(())
    }

    pub fn set_arabic_dictionary(&self, words: Vec<String>) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_arabic_dictionary(words);
        Ok(())
    }

    pub fn get_setting(
        &self,
        section: String,
        key: String,
        default_value: String,
    ) -> Result<String, ShantiError> {
        let eng = self.lock()?;
        Ok(eng.get_setting(&section, &key, &default_value))
    }

    pub fn set_setting(
        &self,
        section: String,
        key: String,
        value: String,
    ) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_setting(&section, &key, &value);
        Ok(())
    }

    pub fn save_settings(&self) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.save_settings().map_err(|e| ShantiError::Engine {
            reason: e.to_string(),
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn compose_commit_and_dictionary_round_trip() {
        let eng = ShantiEngine::new("/tmp/shanti-uniffi-test".to_string());
        eng.set_dictionary(vec!["আমি".to_string(), "আমরা".to_string()])
            .unwrap();

        assert_eq!(
            eng.key_down(FfiVirtualKey::Char {
                code_point: 'a' as u32
            })
            .unwrap(),
            FfiKeyResult::Compose {
                text: "আ".to_string()
            }
        );
        assert_eq!(
            eng.key_down(FfiVirtualKey::Char {
                code_point: 'm' as u32
            })
            .unwrap(),
            FfiKeyResult::Compose {
                text: "আম".to_string()
            }
        );

        let st = eng.state().unwrap();
        assert_eq!(st.composing, "আম");
        assert_eq!(st.candidates.len(), 2);
        assert_eq!(st.candidates[0].text, "আমি");

        assert_eq!(
            eng.key_down(FfiVirtualKey::Char {
                code_point: 'i' as u32
            })
            .unwrap(),
            FfiKeyResult::Compose {
                text: "আমি".to_string()
            }
        );
        assert_eq!(
            eng.key_down(FfiVirtualKey::Space).unwrap(),
            FfiKeyResult::Commit {
                text: "আমি".to_string()
            }
        );
        assert!(eng.state().unwrap().composing.is_empty());
    }

    #[test]
    fn arabic_dictionary_and_kyo_layout() {
        let eng = ShantiEngine::new("/tmp/shanti-uniffi-arabic".to_string());
        eng.switch_layout("kyo".to_string()).unwrap();
        eng.set_arabic_dictionary(vec!["سلام".to_string(), "سماء".to_string()])
            .unwrap();

        let res = eng
            .key_down(FfiVirtualKey::Char {
                code_point: 's' as u32,
            })
            .unwrap();
        assert_eq!(
            res,
            FfiKeyResult::Compose {
                text: "س".to_string()
            }
        );
        let cands = eng.state().unwrap().candidates;
        assert_eq!(cands.len(), 2);
        assert_eq!(cands[0].text, "سلام");
    }

    #[test]
    fn fixed_layout_and_settings() {
        let dir = format!("/tmp/shanti-uniffi-cfg-{}", std::process::id());
        let eng = ShantiEngine::new(dir.clone());
        eng.load_layout(
            "Probhat".to_string(),
            r#"{"info":{"layout":{"name":"Probhat"}},"type":"fixed","layout":{"Key_a_Normal":"া"}}"#
                .to_string(),
        )
        .unwrap();
        eng.switch_layout("Probhat".to_string()).unwrap();
        assert_eq!(
            eng.layout_output("Probhat".to_string(), "a".to_string(), FfiKeyMode::Normal)
                .unwrap(),
            Some("া".to_string())
        );
        assert!(eng.switch_layout("Missing".to_string()).is_err());

        eng.set_setting(
            "Mobile".to_string(),
            "haptic_feedback".to_string(),
            "true".to_string(),
        )
        .unwrap();
        assert_eq!(
            eng.get_setting(
                "Mobile".to_string(),
                "haptic_feedback".to_string(),
                "false".to_string()
            )
            .unwrap(),
            "true"
        );
        eng.save_settings().unwrap();
        let _ = std::fs::remove_dir_all(dir);
    }
}
