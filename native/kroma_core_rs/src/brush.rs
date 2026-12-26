//! Pure Rust Brush Stabilizer: exponential smoothing, lazy-string deadzone, and Force Fade.

/// Advances one stabilizer step toward `(raw_x, raw_y)` given state `[anchor_x, anchor_y, traveled]`.
/// Returns `Some((next_x, next_y, next_traveled))` or `None` when inside the lazy-string deadzone.
pub fn advance_stabilizer(
    anchor_x: f32,
    anchor_y: f32,
    traveled: f32,
    raw_x: f32,
    raw_y: f32,
    strength: f32,
    lazy_string_norm: f32,
) -> Option<(f32, f32, f32)> {
    let dx = raw_x - anchor_x;
    let dy = raw_y - anchor_y;
    let dist = dx.hypot(dy);

    let max_string_radius = lazy_string_norm.clamp(0.0, 1.0) * 0.09;
    let mut target_x = raw_x;
    let mut target_y = raw_y;

    if max_string_radius > 0.0005 {
        if dist <= max_string_radius {
            return None;
        }
        let pull = (dist - max_string_radius) / dist;
        target_x = anchor_x + dx * pull;
        target_y = anchor_y + dy * pull;
    }

    let s = strength.clamp(0.0, 0.96);
    let alpha = (1.0 - s * 0.88).clamp(0.10, 1.0);
    let next_x = anchor_x + (target_x - anchor_x) * alpha;
    let next_y = anchor_y + (target_y - anchor_y) * alpha;
    let step = (next_x - anchor_x).hypot(next_y - anchor_y);
    if step < 0.00025 {
        return None;
    }
    Some((next_x, next_y, traveled + step))
}

pub fn start_fade_factor(traveled_norm: f32, force_fade_enabled: bool, fade_length: f32) -> f32 {
    if !force_fade_enabled {
        return 1.0;
    }
    let ramp = (fade_length.clamp(0.05, 1.0) * 0.14).max(0.008);
    let t = (traveled_norm / ramp).clamp(0.0, 1.0);
    let smooth = t * t * (3.0 - 2.0 * t);
    0.18 + 0.82 * smooth
}

pub fn symmetric_fade_factor(progress01: f32, fade_length: f32) -> f32 {
    let edge = (fade_length.clamp(0.05, 0.5) * 0.5).max(0.01);
    let p = progress01.clamp(0.0, 1.0);
    let d = p.min(1.0 - p);
    let t = (d / edge).clamp(0.0, 1.0);
    let smooth = t * t * (3.0 - 2.0 * t);
    0.18 + 0.82 * smooth
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lazy_string_blocks_small_jitter() {
        assert!(advance_stabilizer(0.5, 0.5, 0.0, 0.51, 0.5, 0.5, 0.5).is_none());
        let moved = advance_stabilizer(0.5, 0.5, 0.0, 0.8, 0.5, 0.2, 0.5);
        assert!(moved.is_some());
    }
}
