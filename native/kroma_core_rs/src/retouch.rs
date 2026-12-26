//! Pure Rust retouch, selection geometry, perspective quad validation/interpolation,
//! flood fill (BFS tolerance), and tone retouch (dodge/burn/sponge).

use std::collections::VecDeque;

/// Ray-casting even-odd point-in-polygon check. `poly_xy` is `[x0, y0, x1, y1, ...]`.
pub fn point_in_polygon(x: f32, y: f32, poly_xy: &[f32]) -> bool {
    let count = poly_xy.len() / 2;
    if count < 3 {
        return false;
    }
    let mut inside = false;
    let mut j = count - 1;
    for i in 0..count {
        let xi = poly_xy[i * 2];
        let yi = poly_xy[i * 2 + 1];
        let xj = poly_xy[j * 2];
        let yj = poly_xy[j * 2 + 1];
        let dy = if (yj - yi).abs() > 1e-6 { yj - yi } else { 1e-6 };
        let intersects = ((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / dy + xi);
        if intersects {
            inside = !inside;
        }
        j = i;
    }
    inside
}

/// Normalizes any angle in degrees into `(-180, 180]`.
pub fn normalize_angle_deg(deg: f32) -> f32 {
    let mut a = deg % 360.0;
    if a > 180.0 {
        a -= 360.0;
    }
    if a <= -180.0 {
        a += 360.0;
    }
    a
}

/// Snaps rotation to cardinal angles `(0, ±90, 180)` within `threshold_deg`.
pub fn snap_canvas_rotation(raw_deg: f32, threshold_deg: f32) -> (f32, bool) {
    let norm = normalize_angle_deg(raw_deg);
    for t in [0.0_f32, 90.0, -90.0, 180.0, -180.0] {
        if (norm - t).abs() <= threshold_deg {
            return (if t == -180.0 { 180.0 } else { t }, true);
        }
    }
    (norm, false)
}

pub fn rotate_point(px: f32, py: f32, pivot_x: f32, pivot_y: f32, deg: f32) -> (f32, f32) {
    if deg.abs() < 1e-4 {
        return (px, py);
    }
    let rad = (deg as f64).to_radians();
    let c = rad.cos() as f32;
    let s = rad.sin() as f32;
    let dx = px - pivot_x;
    let dy = py - pivot_y;
    (pivot_x + dx * c - dy * s, pivot_y + dx * s + dy * c)
}

/// Memory-safe render scale keeping tall webtoon strips readable.
pub fn compute_smart_preview_scale(doc_w: i32, doc_h: i32, max_dim: i32, max_pixels: i64) -> f32 {
    let sw = doc_w.max(1) as f32;
    let sh = doc_h.max(1) as f32;
    let aspect = sw.max(sh) / sw.min(sh);
    if aspect >= 2.2 {
        let px_scale = (max_pixels as f64 / (sw * sh) as f64).sqrt() as f32;
        px_scale.min(1.0)
    } else {
        let longest = sw.max(sh);
        if longest > max_dim as f32 {
            max_dim as f32 / longest
        } else {
            1.0
        }
    }
}

/// Strict clockwise convexity check for `[tlx, tly, trx, try, brx, bry, blx, bly]`.
pub fn is_convex_quad(pts: &[f32; 8]) -> bool {
    for i in 0..4 {
        let ax = pts[i * 2];
        let ay = pts[i * 2 + 1];
        let bi = (i + 1) % 4;
        let ci = (i + 2) % 4;
        let bx = pts[bi * 2];
        let by = pts[bi * 2 + 1];
        let cx = pts[ci * 2];
        let cy = pts[ci * 2 + 1];
        let cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx);
        if cross <= 0.002 {
            return false;
        }
    }
    true
}

/// Bilinear interpolation inside a normalized quad `[tl, tr, br, bl]`.
pub fn interpolate_quad(pts: &[f32; 8], u: f32, v: f32) -> (f32, f32) {
    let top_x = pts[0] + (pts[2] - pts[0]) * u;
    let top_y = pts[1] + (pts[3] - pts[1]) * u;
    let bot_x = pts[6] + (pts[4] - pts[6]) * u;
    let bot_y = pts[7] + (pts[5] - pts[7]) * u;
    (top_x + (bot_x - top_x) * v, top_y + (bot_y - top_y) * v)
}

/// In-place contiguous BFS flood fill with color tolerance `0..=255`. Returns filled pixel count.
pub fn flood_fill(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    start_x: usize,
    start_y: usize,
    fill_argb: i32,
    tolerance: i32,
    contiguous: bool,
) -> usize {
    if w == 0 || h == 0 || start_x >= w || start_y >= h || pixels.len() < w * h {
        return 0;
    }
    let seed = pixels[start_y * w + start_x] as u32;
    let sa = ((seed >> 24) & 0xFF) as i32;
    let sr = ((seed >> 16) & 0xFF) as i32;
    let sg = ((seed >> 8) & 0xFF) as i32;
    let sb = (seed & 0xFF) as i32;
    let tol = tolerance.clamp(0, 255);
    let matches = |px: i32| -> bool {
        let u = px as u32;
        (((u >> 24) & 0xFF) as i32 - sa).abs() <= tol
            && (((u >> 16) & 0xFF) as i32 - sr).abs() <= tol
            && (((u >> 8) & 0xFF) as i32 - sg).abs() <= tol
            && ((u & 0xFF) as i32 - sb).abs() <= tol
    };

    if !contiguous {
        let mut count = 0;
        for px in pixels.iter_mut() {
            if matches(*px) {
                *px = fill_argb;
                count += 1;
            }
        }
        return count;
    }

    let mut visited = vec![false; w * h];
    let mut queue = VecDeque::new();
    let start_idx = start_y * w + start_x;
    visited[start_idx] = true;
    queue.push_back((start_x, start_y));
    let mut filled = 0;

    while let Some((x, y)) = queue.pop_front() {
        let idx = y * w + x;
        if !matches(pixels[idx]) {
            continue;
        }
        pixels[idx] = fill_argb;
        filled += 1;
        if x > 0 && !visited[idx - 1] {
            visited[idx - 1] = true;
            queue.push_back((x - 1, y));
        }
        if x + 1 < w && !visited[idx + 1] {
            visited[idx + 1] = true;
            queue.push_back((x + 1, y));
        }
        if y > 0 && !visited[idx - w] {
            visited[idx - w] = true;
            queue.push_back((x, y - 1));
        }
        if y + 1 < h && !visited[idx + w] {
            visited[idx + w] = true;
            queue.push_back((x, y + 1));
        }
    }
    filled
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn polygon_and_quad_and_fill_work() {
        let square = [0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0];
        assert!(point_in_polygon(0.5, 0.5, &square));
        assert!(!point_in_polygon(1.5, 0.5, &square));
        assert!(is_convex_quad(&square));

        let mut img = vec![0xFFFFFFFFu32 as i32; 16];
        img[5] = 0xFF000000u32 as i32;
        let filled = flood_fill(&mut img, 4, 4, 0, 0, 0xFFFF0000u32 as i32, 8, true);
        assert_eq!(filled, 15);
        assert_eq!(img[5], 0xFF000000u32 as i32);
    }
}
