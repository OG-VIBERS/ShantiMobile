//! UniFFI bindings for the Shanti engine.
//!
//! Exposes `shanti_core::Engine` as a thread-safe `ShantiEngine` object with
//! typed records, enums, and errors. `shanti-core` itself remains pure Rust
//! with no FFI or Android dependencies.

use shanti_core::{
    clamped_puck_offset as core_clamped_puck_offset, evaluate_drag as core_evaluate_drag,
    last_cluster_code_points as core_last_cluster_code_points,
    parse_dictionary_json as core_parse_dictionary_json, tap_zone as core_tap_zone, Candidate,
    ClipItem, ClipboardHistory, Engine, EngineState, JoystickConfig, JoystickSample, KeyMode,
    KeyResult, NavDirection, PressureSensitivity, SpeedCurve, VirtualKey,
};
use shanti_whisper::WhisperTranscriber;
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

    pub fn push_fixed_text(&self, text: String) -> Result<FfiKeyResult, ShantiError> {
        let mut eng = self.lock()?;
        Ok(FfiKeyResult::from(eng.push_fixed_text(&text)))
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

    pub fn load_dictionary_json(&self, json: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.load_dictionary_json(&json);
        Ok(())
    }

    pub fn set_arabic_dictionary(&self, words: Vec<String>) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_arabic_dictionary(words);
        Ok(())
    }

    pub fn load_arabic_dictionary_json(&self, json: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.load_arabic_dictionary_json(&json);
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

/// Cursor navigation direction emitted by the Inverted-T arrow cluster.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiNavDirection {
    Left,
    Right,
    Up,
    Down,
    UpLeft,
    UpRight,
    DownLeft,
    DownRight,
}

impl From<NavDirection> for FfiNavDirection {
    fn from(value: NavDirection) -> Self {
        match value {
            NavDirection::Left => Self::Left,
            NavDirection::Right => Self::Right,
            NavDirection::Up => Self::Up,
            NavDirection::Down => Self::Down,
            NavDirection::UpLeft => Self::UpLeft,
            NavDirection::UpRight => Self::UpRight,
            NavDirection::DownLeft => Self::DownLeft,
            NavDirection::DownRight => Self::DownRight,
        }
    }
}

/// How strongly touch pressure modulates cursor repeat speed.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiPressureSensitivity {
    Off,
    Low,
    Medium,
    High,
}

impl From<FfiPressureSensitivity> for PressureSensitivity {
    fn from(value: FfiPressureSensitivity) -> Self {
        match value {
            FfiPressureSensitivity::Off => Self::Off,
            FfiPressureSensitivity::Low => Self::Low,
            FfiPressureSensitivity::Medium => Self::Medium,
            FfiPressureSensitivity::High => Self::High,
        }
    }
}

/// Overall cursor repeat speed curve for joystick dragging.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiSpeedCurve {
    Gentle,
    Balanced,
    Fast,
}

impl From<FfiSpeedCurve> for SpeedCurve {
    fn from(value: FfiSpeedCurve) -> Self {
        match value {
            FfiSpeedCurve::Gentle => Self::Gentle,
            FfiSpeedCurve::Balanced => Self::Balanced,
            FfiSpeedCurve::Fast => Self::Fast,
        }
    }
}

/// User-configurable cursor joystick behavior.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct FfiJoystickConfig {
    pub diagonal: bool,
    pub pressure_sensitivity: FfiPressureSensitivity,
    pub deadzone_dp: f32,
    pub speed_curve: FfiSpeedCurve,
}

impl From<FfiJoystickConfig> for JoystickConfig {
    fn from(value: FfiJoystickConfig) -> Self {
        Self {
            diagonal: value.diagonal,
            pressure_sensitivity: value.pressure_sensitivity.into(),
            deadzone_dp: value.deadzone_dp,
            speed_curve: value.speed_curve.into(),
        }
    }
}

/// Active joystick drag output: direction and repeat interval in milliseconds.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct FfiJoystickSample {
    pub direction: FfiNavDirection,
    pub delay_ms: u64,
}

impl From<JoystickSample> for FfiJoystickSample {
    fn from(value: JoystickSample) -> Self {
        Self {
            direction: value.direction.into(),
            delay_ms: value.delay_ms,
        }
    }
}

/// 2D pixel offset for joystick HUD rendering.
#[derive(Debug, Clone, Copy, PartialEq, uniffi::Record)]
pub struct FfiOffset {
    pub x: f32,
    pub y: f32,
}

/// Single entry in the clipboard history panel.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiClipItem {
    pub id: u64,
    pub text: String,
    pub pinned: bool,
}

impl From<&ClipItem> for FfiClipItem {
    fn from(value: &ClipItem) -> Self {
        Self {
            id: value.id,
            text: value.text.clone(),
            pinned: value.pinned,
        }
    }
}

/// Thread-safe clipboard history manager exported over UniFFI.
#[derive(uniffi::Object)]
pub struct ShantiClipboard {
    inner: Arc<Mutex<ClipboardHistory>>,
}

impl ShantiClipboard {
    fn lock(&self) -> Result<MutexGuard<'_, ClipboardHistory>, ShantiError> {
        self.inner.lock().map_err(|_| ShantiError::LockPoisoned)
    }
}

#[uniffi::export]
impl ShantiClipboard {
    #[uniffi::constructor]
    pub fn new(max_items: u32) -> Self {
        Self {
            inner: Arc::new(Mutex::new(ClipboardHistory::new(max_items as usize))),
        }
    }

    pub fn add(&self, raw_text: String) -> Result<(), ShantiError> {
        self.lock()?.add(&raw_text);
        Ok(())
    }

    pub fn toggle_pin(&self, id: u64) -> Result<(), ShantiError> {
        self.lock()?.toggle_pin(id);
        Ok(())
    }

    pub fn remove(&self, id: u64) -> Result<(), ShantiError> {
        self.lock()?.remove(id);
        Ok(())
    }

    pub fn clear_unpinned(&self) -> Result<(), ShantiError> {
        self.lock()?.clear_unpinned();
        Ok(())
    }

    pub fn items(&self) -> Result<Vec<FfiClipItem>, ShantiError> {
        let guard = self.lock()?;
        Ok(guard.items().iter().map(FfiClipItem::from).collect())
    }
}

/// Thread-safe on-device Whisper speech-to-text transcriber exported over UniFFI.
#[derive(uniffi::Object)]
pub struct ShantiWhisper {
    inner: Arc<WhisperTranscriber>,
}

#[uniffi::export]
impl ShantiWhisper {
    #[uniffi::constructor]
    pub fn new() -> Arc<Self> {
        Arc::new(Self {
            inner: Arc::new(WhisperTranscriber::new()),
        })
    }

    pub fn preload(&self, model_path: String) -> Result<(), ShantiError> {
        self.inner
            .preload(Path::new(&model_path))
            .map_err(|e| ShantiError::Engine {
                reason: e.to_string(),
            })
    }

    pub fn transcribe(
        &self,
        model_path: String,
        language: String,
        pcm_samples: Vec<f32>,
    ) -> Result<String, ShantiError> {
        self.inner
            .transcribe(Path::new(&model_path), &language, &pcm_samples)
            .map_err(|e| ShantiError::Engine {
                reason: e.to_string(),
            })
    }

    pub fn unload(&self) {
        self.inner.unload();
    }
}

/// Parse a dictionary JSON payload (grouped object or flat array) into a
/// trimmed, deduplicated word list preserving file order.
#[uniffi::export]
pub fn parse_dictionary_json(json: String) -> Vec<String> {
    core_parse_dictionary_json(&json)
}

/// Return the number of Unicode code points in the last extended grapheme
/// cluster of `text`.
#[uniffi::export]
pub fn last_cluster_code_points(text: String) -> u32 {
    core_last_cluster_code_points(&text)
}

/// Evaluate a cursor-joystick drag delta from pointer-down.
#[uniffi::export]
pub fn evaluate_joystick_drag(
    dx_px: f32,
    dy_px: f32,
    density: f32,
    pressure: f32,
    config: FfiJoystickConfig,
) -> Option<FfiJoystickSample> {
    core_evaluate_drag(dx_px, dy_px, density, pressure, config.into()).map(FfiJoystickSample::from)
}

/// Map a normalized tap coordinate inside the Inverted-T cluster to a direction.
#[uniffi::export]
pub fn joystick_tap_zone(rel_x: f32, rel_y: f32) -> FfiNavDirection {
    core_tap_zone(rel_x, rel_y).into()
}

/// Clamp a raw drag offset to a circular puck radius for HUD rendering.
#[uniffi::export]
pub fn clamped_puck_offset(dx_px: f32, dy_px: f32, max_radius_px: f32) -> FfiOffset {
    let (x, y) = core_clamped_puck_offset(dx_px, dy_px, max_radius_px);
    FfiOffset { x, y }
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
        assert_eq!(
            eng.push_fixed_text("্".to_string()).unwrap(),
            FfiKeyResult::Compose {
                text: "্".to_string()
            }
        );
        assert_eq!(
            eng.push_fixed_text("া".to_string()).unwrap(),
            FfiKeyResult::Compose {
                text: "আ".to_string()
            }
        );
        assert_eq!(
            eng.key_down(FfiVirtualKey::BackSpace).unwrap(),
            FfiKeyResult::ClearCompose
        );
        eng.save_settings().unwrap();
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn ffi_dictionary_grapheme_joystick_and_clipboard() {
        assert_eq!(
            parse_dictionary_json(r#"{"d":["দ","দু"],"k":["ক","দু"]}"#.to_string()),
            vec!["দ", "দু", "ক"]
        );
        assert_eq!(last_cluster_code_points("কি".to_string()), 2);
        assert_eq!(last_cluster_code_points("a\u{1F600}".to_string()), 1);

        let cfg = FfiJoystickConfig {
            diagonal: true,
            pressure_sensitivity: FfiPressureSensitivity::Medium,
            deadzone_dp: 10.0,
            speed_curve: FfiSpeedCurve::Balanced,
        };
        assert_eq!(evaluate_joystick_drag(5.0, 0.0, 1.0, 0.5, cfg), None);
        let sample = evaluate_joystick_drag(25.0, 0.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(sample.direction, FfiNavDirection::Right);
        assert_eq!(sample.delay_ms, 130);
        assert_eq!(joystick_tap_zone(0.15, 0.5), FfiNavDirection::Left);
        let offset = clamped_puck_offset(100.0, 0.0, 22.0);
        assert!((offset.x - 22.0).abs() < 0.01);
        assert!(offset.y.abs() < 0.01);

        let cb = ShantiClipboard::new(2);
        cb.add("one".to_string()).unwrap();
        let one_id = cb.items().unwrap()[0].id;
        cb.toggle_pin(one_id).unwrap();
        cb.add("two".to_string()).unwrap();
        cb.add("three".to_string()).unwrap();
        let items = cb.items().unwrap();
        assert_eq!(items.len(), 2);
        assert!(items.iter().any(|i| i.text == "one" && i.pinned));
        cb.clear_unpinned().unwrap();
        assert_eq!(cb.items().unwrap().len(), 1);
    }
}
