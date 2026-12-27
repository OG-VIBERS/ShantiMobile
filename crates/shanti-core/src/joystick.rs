//! Pure geometry helpers for the Inverted-T tap / swipe / joystick cluster.

/// Cursor navigation direction emitted by the Inverted-T arrow cluster.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NavDirection {
    Left,
    Right,
    Up,
    Down,
    UpLeft,
    UpRight,
    DownLeft,
    DownRight,
}

/// How strongly touch pressure modulates cursor repeat speed.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum PressureSensitivity {
    Off,
    Low,
    #[default]
    Medium,
    High,
}

/// Overall cursor repeat speed curve for joystick dragging.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub enum SpeedCurve {
    Gentle,
    #[default]
    Balanced,
    Fast,
}

/// User-configurable cursor joystick behavior.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct JoystickConfig {
    pub diagonal: bool,
    pub pressure_sensitivity: PressureSensitivity,
    pub deadzone_dp: f32,
    pub speed_curve: SpeedCurve,
}

impl Default for JoystickConfig {
    fn default() -> Self {
        Self {
            diagonal: true,
            pressure_sensitivity: PressureSensitivity::Medium,
            deadzone_dp: DEADZONE_DP,
            speed_curve: SpeedCurve::Balanced,
        }
    }
}

/// Active joystick drag output: direction and repeat interval in milliseconds.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct JoystickSample {
    pub direction: NavDirection,
    pub delay_ms: u64,
}

pub const DEADZONE_DP: f32 = 10.0;
pub const MEDIUM_DP: f32 = 20.0;
pub const FAST_DP: f32 = 36.0;

pub const DELAY_SLOW_MS: u64 = 260;
pub const DELAY_MEDIUM_MS: u64 = 130;
pub const DELAY_FAST_MS: u64 = 65;
pub const DELAY_VERTICAL_MS: u64 = 220;
pub const MIN_DELAY_MS: u64 = 25;

/// Evaluate a drag delta from pointer-down.
///
/// Returns `None` inside `config.deadzone_dp`. Horizontal drags scale repeat
/// speed by pull distance; vertical drags move line-by-line at a controlled
/// pace; diagonal drags (when `config.diagonal` is true) interpolate between
/// horizontal and vertical paces. All active drags are modulated by `pressure`
/// and `config.speed_curve`.
pub fn evaluate_drag(
    dx_px: f32,
    dy_px: f32,
    density: f32,
    pressure: f32,
    config: JoystickConfig,
) -> Option<JoystickSample> {
    let safe_density = if density > 0.0 { density } else { 1.0 };
    let dist_dp = (dx_px as f64).hypot(dy_px as f64) as f32 / safe_density;
    if dist_dp < config.deadzone_dp.max(0.0) {
        return None;
    }

    let direction = resolve_direction(dx_px, dy_px, config.diagonal);
    let horiz_base = if dist_dp > FAST_DP {
        DELAY_FAST_MS
    } else if dist_dp > MEDIUM_DP {
        DELAY_MEDIUM_MS
    } else {
        DELAY_SLOW_MS
    };
    let base_delay = match direction {
        NavDirection::Left | NavDirection::Right => horiz_base,
        NavDirection::Up | NavDirection::Down => DELAY_VERTICAL_MS,
        NavDirection::UpLeft
        | NavDirection::UpRight
        | NavDirection::DownLeft
        | NavDirection::DownRight => (horiz_base + DELAY_VERTICAL_MS) / 2,
    };

    let curve_factor = match config.speed_curve {
        SpeedCurve::Gentle => 1.35_f32,
        SpeedCurve::Balanced => 1.0_f32,
        SpeedCurve::Fast => 0.7_f32,
    };
    let pressure_factor = pressure_scale(pressure, config.pressure_sensitivity);
    let raw_delay = (base_delay as f32) * curve_factor * pressure_factor;
    let delay_ms = (raw_delay.round() as u64).max(MIN_DELAY_MS);

    Some(JoystickSample {
        direction,
        delay_ms,
    })
}

fn resolve_direction(dx_px: f32, dy_px: f32, diagonal: bool) -> NavDirection {
    if !diagonal {
        return if dx_px.abs() >= dy_px.abs() {
            if dx_px < 0.0 {
                NavDirection::Left
            } else {
                NavDirection::Right
            }
        } else if dy_px < 0.0 {
            NavDirection::Up
        } else {
            NavDirection::Down
        };
    }

    let angle_deg = (dy_px as f64).atan2(dx_px as f64).to_degrees();
    let wrapped = (angle_deg + 360.0 + 22.5).rem_euclid(360.0);
    let sector = ((wrapped / 45.0) as usize) % 8;
    match sector {
        0 => NavDirection::Right,
        1 => NavDirection::DownRight,
        2 => NavDirection::Down,
        3 => NavDirection::DownLeft,
        4 => NavDirection::Left,
        5 => NavDirection::UpLeft,
        6 => NavDirection::Up,
        _ => NavDirection::UpRight,
    }
}

fn pressure_scale(pressure: f32, sensitivity: PressureSensitivity) -> f32 {
    let gain = match sensitivity {
        PressureSensitivity::Off => return 1.0,
        PressureSensitivity::Low => 0.3_f32,
        PressureSensitivity::Medium => 0.6_f32,
        PressureSensitivity::High => 0.9_f32,
    };
    let clamped = pressure.clamp(0.0, 1.0);
    (1.0 - (clamped - 0.5) * gain).clamp(0.4, 1.5)
}

/// Map a normalized tap coordinate inside the Inverted-T cluster
/// (`rel_x`, `rel_y` in `0.0..=1.0`) to its directional zone.
pub fn tap_zone(rel_x: f32, rel_y: f32) -> NavDirection {
    if rel_x < 0.34 {
        NavDirection::Left
    } else if rel_x > 0.66 {
        NavDirection::Right
    } else if rel_y < 0.5 {
        NavDirection::Up
    } else {
        NavDirection::Down
    }
}

/// Clamp a raw drag offset to a circular puck radius for HUD rendering.
pub fn clamped_puck_offset(dx_px: f32, dy_px: f32, max_radius_px: f32) -> (f32, f32) {
    let dist = (dx_px as f64).hypot(dy_px as f64) as f32;
    if dist <= max_radius_px || dist == 0.0 {
        return (dx_px, dy_px);
    }
    let angle = (dy_px as f64).atan2(dx_px as f64);
    let r = dist.min(max_radius_px) as f64;
    ((angle.cos() * r) as f32, (angle.sin() * r) as f32)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn deadzone_returns_none() {
        let cfg = JoystickConfig::default();
        assert_eq!(evaluate_drag(0.0, 0.0, 1.0, 0.5, cfg), None);
        assert_eq!(evaluate_drag(9.0, 0.0, 1.0, 0.5, cfg), None);
        assert_eq!(evaluate_drag(0.0, -9.0, 1.0, 0.5, cfg), None);
    }

    #[test]
    fn custom_deadzone_is_respected() {
        let strict = JoystickConfig {
            deadzone_dp: 18.0,
            ..JoystickConfig::default()
        };
        assert_eq!(evaluate_drag(15.0, 0.0, 1.0, 0.5, strict), None);
        assert_eq!(
            evaluate_drag(20.0, 0.0, 1.0, 0.5, strict)
                .unwrap()
                .direction,
            NavDirection::Right
        );
    }

    #[test]
    fn horizontal_drag_scales_speed() {
        let cfg = JoystickConfig::default();
        let slow = evaluate_drag(12.0, 0.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(slow.direction, NavDirection::Right);
        assert_eq!(slow.delay_ms, DELAY_SLOW_MS);

        let med = evaluate_drag(-25.0, 2.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(med.direction, NavDirection::Left);
        assert_eq!(med.delay_ms, DELAY_MEDIUM_MS);

        let fast = evaluate_drag(45.0, 0.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(fast.direction, NavDirection::Right);
        assert_eq!(fast.delay_ms, DELAY_FAST_MS);
    }

    #[test]
    fn vertical_drag_uses_controlled_pace() {
        let cfg = JoystickConfig::default();
        let up = evaluate_drag(2.0, -30.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(up.direction, NavDirection::Up);
        assert_eq!(up.delay_ms, DELAY_VERTICAL_MS);

        let down = evaluate_drag(0.0, 15.0, 1.0, 0.5, cfg).unwrap();
        assert_eq!(down.direction, NavDirection::Down);
        assert_eq!(down.delay_ms, DELAY_VERTICAL_MS);
    }

    #[test]
    fn eight_way_diagonal_sectors_resolve_when_enabled() {
        let cfg = JoystickConfig::default();
        assert_eq!(
            evaluate_drag(20.0, -20.0, 1.0, 0.5, cfg).unwrap().direction,
            NavDirection::UpRight
        );
        assert_eq!(
            evaluate_drag(-20.0, -20.0, 1.0, 0.5, cfg)
                .unwrap()
                .direction,
            NavDirection::UpLeft
        );
        assert_eq!(
            evaluate_drag(20.0, 20.0, 1.0, 0.5, cfg).unwrap().direction,
            NavDirection::DownRight
        );
        assert_eq!(
            evaluate_drag(-20.0, 20.0, 1.0, 0.5, cfg).unwrap().direction,
            NavDirection::DownLeft
        );

        assert_eq!(
            evaluate_drag(30.0, 5.0, 1.0, 0.5, cfg).unwrap().direction,
            NavDirection::Right
        );
        assert_eq!(
            evaluate_drag(-5.0, -30.0, 1.0, 0.5, cfg).unwrap().direction,
            NavDirection::Up
        );

        let cardinal_only = JoystickConfig {
            diagonal: false,
            ..JoystickConfig::default()
        };
        assert_eq!(
            evaluate_drag(25.0, -20.0, 1.0, 0.5, cardinal_only)
                .unwrap()
                .direction,
            NavDirection::Right
        );
        assert_eq!(
            evaluate_drag(20.0, -25.0, 1.0, 0.5, cardinal_only)
                .unwrap()
                .direction,
            NavDirection::Up
        );
    }

    #[test]
    fn pressure_scaling_modulates_repeat_delay() {
        let cfg = JoystickConfig::default();
        let low_p = evaluate_drag(25.0, 0.0, 1.0, 0.1, cfg).unwrap();
        let mid_p = evaluate_drag(25.0, 0.0, 1.0, 0.5, cfg).unwrap();
        let high_p = evaluate_drag(25.0, 0.0, 1.0, 0.95, cfg).unwrap();
        assert!(low_p.delay_ms > mid_p.delay_ms);
        assert!(high_p.delay_ms < mid_p.delay_ms);

        let high_sens = evaluate_drag(
            25.0,
            0.0,
            1.0,
            0.95,
            JoystickConfig {
                pressure_sensitivity: PressureSensitivity::High,
                ..cfg
            },
        )
        .unwrap();
        let low_sens = evaluate_drag(
            25.0,
            0.0,
            1.0,
            0.95,
            JoystickConfig {
                pressure_sensitivity: PressureSensitivity::Low,
                ..cfg
            },
        )
        .unwrap();
        let off_sens = evaluate_drag(
            25.0,
            0.0,
            1.0,
            0.95,
            JoystickConfig {
                pressure_sensitivity: PressureSensitivity::Off,
                ..cfg
            },
        )
        .unwrap();
        assert!(high_sens.delay_ms < low_sens.delay_ms);
        assert_eq!(off_sens.delay_ms, DELAY_MEDIUM_MS);
    }

    #[test]
    fn speed_curve_orders_repeat_delay() {
        let cfg = JoystickConfig::default();
        let gentle = evaluate_drag(
            25.0,
            0.0,
            1.0,
            0.5,
            JoystickConfig {
                speed_curve: SpeedCurve::Gentle,
                ..cfg
            },
        )
        .unwrap();
        let balanced = evaluate_drag(25.0, 0.0, 1.0, 0.5, cfg).unwrap();
        let fast = evaluate_drag(
            25.0,
            0.0,
            1.0,
            0.5,
            JoystickConfig {
                speed_curve: SpeedCurve::Fast,
                ..cfg
            },
        )
        .unwrap();
        assert!(fast.delay_ms < balanced.delay_ms);
        assert!(balanced.delay_ms < gentle.delay_ms);
    }

    #[test]
    fn tap_zone_maps_to_inverted_t_regions() {
        assert_eq!(tap_zone(0.15, 0.5), NavDirection::Left);
        assert_eq!(tap_zone(0.85, 0.5), NavDirection::Right);
        assert_eq!(tap_zone(0.5, 0.25), NavDirection::Up);
        assert_eq!(tap_zone(0.5, 0.75), NavDirection::Down);
    }

    #[test]
    fn clamped_puck_offset_respects_radius() {
        let (x, y) = clamped_puck_offset(100.0, 0.0, 22.0);
        assert!((x - 22.0).abs() < 0.01);
        assert!(y.abs() < 0.01);

        let (dx, dy) = clamped_puck_offset(30.0, 40.0, 20.0);
        assert!((dx as f64).hypot(dy as f64) <= 20.01);
    }
}
