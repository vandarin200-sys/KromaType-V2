//! Pure Rust implementation of all 10 KromaType V2 Studio Filters:
//! 0 Gaussian Blur, 1 Motion Blur, 2 Zoom Blur, 3 Unsharp Mask, 4 Emboss,
//! 5 Mosaic, 6 Chromatic Aberration, 7 Glow/Bloom, 8 Extract LineArt, 9 Halftone.

#[inline]
fn argb_parts(c: i32) -> (u32, u32, u32, u32) {
    let u = c as u32;
    ((u >> 24) & 0xFF, (u >> 16) & 0xFF, (u >> 8) & 0xFF, u & 0xFF)
}

#[inline]
fn pack(a: f32, r: f32, g: f32, b: f32) -> i32 {
    let ia = a.clamp(0.0, 255.0) as u32;
    let ir = r.clamp(0.0, 255.0) as u32;
    let ig = g.clamp(0.0, 255.0) as u32;
    let ib = b.clamp(0.0, 255.0) as u32;
    ((ia << 24) | (ir << 16) | (ig << 8) | ib) as i32
}

#[inline]
fn luma(r: u32, g: u32, b: u32) -> f32 {
    0.299 * r as f32 + 0.587 * g as f32 + 0.114 * b as f32
}

#[inline]
fn sample_clamped(src: &[i32], w: usize, h: usize, x: i32, y: i32) -> i32 {
    let cx = x.clamp(0, w.saturating_sub(1) as i32) as usize;
    let cy = y.clamp(0, h.saturating_sub(1) as i32) as usize;
    src[cy * w + cx]
}

/// Applies StudioFilterKind ordinal `0..=9` to ARGB pixel buffer `src`.
pub fn apply_filter(
    src: &[i32],
    w: usize,
    h: usize,
    kind_ordinal: i32,
    p1: f32,
    p2: f32,
    p3: f32,
    selection_mask: Option<&[u8]>,
) -> Vec<i32> {
    let n = w * h;
    if n == 0 || src.len() < n {
        return src.to_vec();
    }
    let a1 = p1.clamp(0.0, 1.0);
    let a2 = p2.clamp(0.0, 1.0);
    let a3 = p3.clamp(0.0, 1.0);

    let mut out = match kind_ordinal {
        0 => gaussian_blur(src, w, h, (1.0 + a1 * 39.0).round().clamp(1.0, 40.0) as usize),
        1 => motion_blur(
            src,
            w,
            h,
            (2.0 + a1 * 58.0).round().clamp(2.0, 60.0) as usize,
            a2 * 180.0,
        ),
        2 => zoom_blur(src, w, h, 0.05 + a1 * 0.45),
        3 => unsharp_mask(
            src,
            w,
            h,
            0.1 + a1 * 2.4,
            (1.0 + a2 * 7.0).round().clamp(1.0, 8.0) as usize,
        ),
        4 => emboss(src, w, h, 0.3 + a1 * 2.4, a2 * 360.0),
        5 => mosaic(src, w, h, (2.0 + a1 * 46.0).round().clamp(2.0, 48.0) as usize),
        6 => chromatic_aberration(
            src,
            w,
            h,
            (1.0 + a1 * 23.0).round().clamp(1.0, 24.0) as i32,
            a2 * 180.0,
        ),
        7 => glow_bloom(
            src,
            w,
            h,
            0.1 + a1 * 1.4,
            (2.0 + a2 * 30.0).round().clamp(2.0, 32.0) as usize,
            a3,
        ),
        8 => extract_lineart(src, w, h, a1, a2, a3),
        9 => halftone(src, w, h, (3.0 + a1 * 17.0).clamp(3.0, 20.0), a2 * 90.0),
        _ => src[..n].to_vec(),
    };

    if let Some(mask) = selection_mask {
        let len = mask.len().min(n);
        for i in 0..len {
            if mask[i] == 0 {
                out[i] = src[i];
            }
        }
    }
    out
}

pub fn gaussian_blur(src: &[i32], w: usize, h: usize, radius: usize) -> Vec<i32> {
    let r = radius.max(1).min(40);
    // 2-pass separable box blur approximation of Gaussian (fast & artifact-free).
    let mut tmp = vec![0i32; w * h];
    let mut dst = vec![0i32; w * h];
    box_blur_h(src, &mut tmp, w, h, r);
    box_blur_v(&tmp, &mut dst, w, h, r);
    box_blur_h(&dst, &mut tmp, w, h, r);
    box_blur_v(&tmp, &mut dst, w, h, r);
    dst
}

fn box_blur_h(src: &[i32], dst: &mut [i32], w: usize, h: usize, r: usize) {
    let win = (r * 2 + 1) as f32;
    let inv = 1.0 / win;
    for y in 0..h {
        let row = y * w;
        let (mut sa, mut sr, mut sg, mut sb) = (0u32, 0u32, 0u32, 0u32);
        for dx in -(r as isize)..=(r as isize) {
            let cx = dx.clamp(0, (w - 1) as isize) as usize;
            let (a, rv, g, b) = argb_parts(src[row + cx]);
            sa += a;
            sr += rv;
            sg += g;
            sb += b;
        }
        for x in 0..w {
            dst[row + x] = pack(sa as f32 * inv, sr as f32 * inv, sg as f32 * inv, sb as f32 * inv);
            let out_x = (x as isize - r as isize).clamp(0, (w - 1) as isize) as usize;
            let in_x = (x as isize + r as isize + 1).clamp(0, (w - 1) as isize) as usize;
            let (oa, or, og, ob) = argb_parts(src[row + out_x]);
            let (ia, ir, ig, ib) = argb_parts(src[row + in_x]);
            sa = sa + ia - oa;
            sr = sr + ir - or;
            sg = sg + ig - og;
            sb = sb + ib - ob;
        }
    }
}

fn box_blur_v(src: &[i32], dst: &mut [i32], w: usize, h: usize, r: usize) {
    let win = (r * 2 + 1) as f32;
    let inv = 1.0 / win;
    for x in 0..w {
        let (mut sa, mut sr, mut sg, mut sb) = (0u32, 0u32, 0u32, 0u32);
        for dy in -(r as isize)..=(r as isize) {
            let cy = dy.clamp(0, (h - 1) as isize) as usize;
            let (a, rv, g, b) = argb_parts(src[cy * w + x]);
            sa += a;
            sr += rv;
            sg += g;
            sb += b;
        }
        for y in 0..h {
            dst[y * w + x] = pack(sa as f32 * inv, sr as f32 * inv, sg as f32 * inv, sb as f32 * inv);
            let out_y = (y as isize - r as isize).clamp(0, (h - 1) as isize) as usize;
            let in_y = (y as isize + r as isize + 1).clamp(0, (h - 1) as isize) as usize;
            let (oa, or, og, ob) = argb_parts(src[out_y * w + x]);
            let (ia, ir, ig, ib) = argb_parts(src[in_y * w + x]);
            sa = sa + ia - oa;
            sr = sr + ir - or;
            sg = sg + ig - og;
            sb = sb + ib - ob;
        }
    }
}

fn motion_blur(src: &[i32], w: usize, h: usize, distance: usize, angle_deg: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let rad = angle_deg.to_radians();
    let dx = rad.cos();
    let dy = rad.sin();
    let half = (distance / 2) as isize;
    let samples = (half * 2 + 1) as f32;
    let inv = 1.0 / samples;
    for y in 0..h {
        for x in 0..w {
            let (mut sa, mut sr, mut sg, mut sb) = (0f32, 0f32, 0f32, 0f32);
            for k in -half..=half {
                let sx = (x as f32 + dx * k as f32).round() as i32;
                let sy = (y as f32 + dy * k as f32).round() as i32;
                let (a, r, g, b) = argb_parts(sample_clamped(src, w, h, sx, sy));
                sa += a as f32;
                sr += r as f32;
                sg += g as f32;
                sb += b as f32;
            }
            dst[y * w + x] = pack(sa * inv, sr * inv, sg * inv, sb * inv);
        }
    }
    dst
}

fn zoom_blur(src: &[i32], w: usize, h: usize, strength: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let taps = 12;
    let inv = 1.0 / taps as f32;
    for y in 0..h {
        for x in 0..w {
            let (mut sa, mut sr, mut sg, mut sb) = (0f32, 0f32, 0f32, 0f32);
            let vx = x as f32 - cx;
            let vy = y as f32 - cy;
            for t in 0..taps {
                let f = 1.0 - strength * (t as f32 / taps as f32);
                let sx = (cx + vx * f).round() as i32;
                let sy = (cy + vy * f).round() as i32;
                let (a, r, g, b) = argb_parts(sample_clamped(src, w, h, sx, sy));
                sa += a as f32;
                sr += r as f32;
                sg += g as f32;
                sb += b as f32;
            }
            dst[y * w + x] = pack(sa * inv, sr * inv, sg * inv, sb * inv);
        }
    }
    dst
}

fn unsharp_mask(src: &[i32], w: usize, h: usize, amount: f32, radius: usize) -> Vec<i32> {
    let blurred = gaussian_blur(src, w, h, radius);
    let mut dst = vec![0i32; w * h];
    for i in 0..w * h {
        let (a, r, g, b) = argb_parts(src[i]);
        let (_, br, bg, bb) = argb_parts(blurred[i]);
        let rr = r as f32 + (r as f32 - br as f32) * amount;
        let gg = g as f32 + (g as f32 - bg as f32) * amount;
        let bb_out = b as f32 + (b as f32 - bb as f32) * amount;
        dst[i] = pack(a as f32, rr, gg, bb_out);
    }
    dst
}

fn emboss(src: &[i32], w: usize, h: usize, depth: f32, angle_deg: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let rad = angle_deg.to_radians();
    let ox = rad.cos().round() as i32;
    let oy = rad.sin().round() as i32;
    for y in 0..h {
        for x in 0..w {
            let (a, r1, g1, b1) = argb_parts(sample_clamped(src, w, h, x as i32 - ox, y as i32 - oy));
            let (_, r2, g2, b2) = argb_parts(sample_clamped(src, w, h, x as i32 + ox, y as i32 + oy));
            let dr = (r2 as f32 - r1 as f32) * depth;
            let dg = (g2 as f32 - g1 as f32) * depth;
            let db = (b2 as f32 - b1 as f32) * depth;
            let v = 128.0 + (dr + dg + db) / 3.0;
            dst[y * w + x] = pack(a as f32, v, v, v);
        }
    }
    dst
}

fn mosaic(src: &[i32], w: usize, h: usize, block: usize) -> Vec<i32> {
    let b = block.max(2);
    let mut dst = vec![0i32; w * h];
    for by in (0..h).step_by(b) {
        let y_end = (by + b).min(h);
        for bx in (0..w).step_by(b) {
            let x_end = (bx + b).min(w);
            let (mut sa, mut sr, mut sg, mut sb, mut cnt) = (0u64, 0u64, 0u64, 0u64, 0u64);
            for y in by..y_end {
                for x in bx..x_end {
                    let (a, r, g, bv) = argb_parts(src[y * w + x]);
                    sa += a as u64;
                    sr += r as u64;
                    sg += g as u64;
                    sb += bv as u64;
                    cnt += 1;
                }
            }
            let c = cnt.max(1) as f32;
            let col = pack(sa as f32 / c, sr as f32 / c, sg as f32 / c, sb as f32 / c);
            for y in by..y_end {
                for x in bx..x_end {
                    dst[y * w + x] = col;
                }
            }
        }
    }
    dst
}

fn chromatic_aberration(src: &[i32], w: usize, h: usize, shift_px: i32, angle_deg: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let rad = angle_deg.to_radians();
    let dx = (rad.cos() * shift_px as f32).round() as i32;
    let dy = (rad.sin() * shift_px as f32).round() as i32;
    for y in 0..h {
        for x in 0..w {
            let (a, _, g, _) = argb_parts(src[y * w + x]);
            let (_, r, _, _) = argb_parts(sample_clamped(src, w, h, x as i32 + dx, y as i32 + dy));
            let (_, _, _, b) = argb_parts(sample_clamped(src, w, h, x as i32 - dx, y as i32 - dy));
            dst[y * w + x] = pack(a as f32, r as f32, g as f32, b as f32);
        }
    }
    dst
}

fn glow_bloom(src: &[i32], w: usize, h: usize, intensity: f32, radius: usize, threshold: f32) -> Vec<i32> {
    let thr = threshold * 255.0;
    let mut bright = vec![0i32; w * h];
    for i in 0..w * h {
        let (a, r, g, b) = argb_parts(src[i]);
        let l = luma(r, g, b);
        if l >= thr {
            bright[i] = src[i];
        } else {
            bright[i] = pack(a as f32, 0.0, 0.0, 0.0);
        }
    }
    let bloom = gaussian_blur(&bright, w, h, radius);
    let mut dst = vec![0i32; w * h];
    for i in 0..w * h {
        let (a, r, g, b) = argb_parts(src[i]);
        let (_, br, bg, bb) = argb_parts(bloom[i]);
        dst[i] = pack(
            a as f32,
            r as f32 + br as f32 * intensity,
            g as f32 + bg as f32 * intensity,
            b as f32 + bb as f32 * intensity,
        );
    }
    dst
}

fn extract_lineart(src: &[i32], w: usize, h: usize, threshold: f32, _thickness: f32, contrast: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let thr = 12.0 + threshold * 110.0;
    let gain = 1.0 + contrast * 2.5;
    for y in 0..h {
        for x in 0..w {
            let (a, r, g, b) = argb_parts(src[y * w + x]);
            let l_c = luma(r, g, b);
            let (_, rx, gx, bx) = argb_parts(sample_clamped(src, w, h, x as i32 + 1, y as i32));
            let (_, ry, gy, by) = argb_parts(sample_clamped(src, w, h, x as i32, y as i32 + 1));
            let edge = ((l_c - luma(rx, gx, bx)).abs() + (l_c - luma(ry, gy, by)).abs()) * gain;
            let ink = if edge >= thr { 0.0 } else { 255.0 - (edge / thr) * 180.0 };
            dst[y * w + x] = pack(a as f32, ink, ink, ink);
        }
    }
    dst
}

fn halftone(src: &[i32], w: usize, h: usize, cell_size: f32, angle_deg: f32) -> Vec<i32> {
    let mut dst = vec![0i32; w * h];
    let rad = angle_deg.to_radians();
    let cos_a = rad.cos();
    let sin_a = rad.sin();
    for y in 0..h {
        for x in 0..w {
            let (a, r, g, b) = argb_parts(src[y * w + x]);
            let lum_norm = 1.0 - luma(r, g, b) / 255.0;
            let rx = x as f32 * cos_a - y as f32 * sin_a;
            let ry = x as f32 * sin_a + y as f32 * cos_a;
            let fx = (rx / cell_size).rem_euclid(1.0) - 0.5;
            let fy = (ry / cell_size).rem_euclid(1.0) - 0.5;
            let d = (fx * fx + fy * fy).sqrt();
            let rad_dot = lum_norm.sqrt() * 0.52;
            let v = if d <= rad_dot { 18.0 } else { 248.0 };
            dst[y * w + x] = pack(a as f32, v, v, v);
        }
    }
    dst
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mosaic_and_blur_preserve_dimensions() {
        let src = vec![0xFF804020u32 as i32; 16 * 16];
        let b = gaussian_blur(&src, 16, 16, 2);
        let m = mosaic(&src, 16, 16, 4);
        assert_eq!(b.len(), 256);
        assert_eq!(m.len(), 256);
        assert_eq!(m[0], 0xFF804020u32 as i32);
    }
}
