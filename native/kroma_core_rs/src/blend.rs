//! Exact 1:1 Rust port of all 28 Photoshop blend modes + Blend-If compositing
//! from `app/src/main/cpp/kroma_native.cpp` and `CompositorEngine.kt`.

#[inline]
pub fn clamp01(v: f32) -> f32 {
    if v < 0.0 {
        0.0
    } else if v > 1.0 {
        1.0
    } else {
        v
    }
}

#[inline]
pub fn pack_argb(a: f32, r: f32, g: f32, b: f32) -> i32 {
    let ia = (clamp01(a) * 255.0) as u32;
    let ir = (clamp01(r) * 255.0) as u32;
    let ig = (clamp01(g) * 255.0) as u32;
    let ib = (clamp01(b) * 255.0) as u32;
    ((ia << 24) | (ir << 16) | (ig << 8) | ib) as i32
}

#[inline]
pub fn hash_noise(x: i32, y: i32) -> f32 {
    let mut h = (x as u32)
        .wrapping_mul(374_761_393)
        .wrapping_add((y as u32).wrapping_mul(668_265_263));
    h = (h ^ (h >> 13)).wrapping_mul(1_274_126_177);
    h ^= h >> 16;
    ((h & 0xFFFF) as f32 / 32_767.5) - 1.0
}

#[inline]
fn lum(r: f32, g: f32, b: f32) -> f32 {
    0.3 * r + 0.59 * g + 0.11 * b
}

#[inline]
fn sat(r: f32, g: f32, b: f32) -> f32 {
    r.max(g.max(b)) - r.min(g.min(b))
}

#[inline]
fn burn(b: f32, s: f32) -> f32 {
    if b >= 1.0 {
        1.0
    } else if s <= 0.001 {
        0.0
    } else {
        1.0 - 1.0_f32.min((1.0 - b) / s)
    }
}

#[inline]
fn dodge(b: f32, s: f32) -> f32 {
    if b <= 0.0 {
        0.0
    } else if s >= 0.999 {
        1.0
    } else {
        1.0_f32.min(b / (1.0 - s))
    }
}

#[inline]
fn hard_light(b: f32, s: f32) -> f32 {
    if s <= 0.5 {
        clamp01(2.0 * b * s)
    } else {
        clamp01(1.0 - 2.0 * (1.0 - b) * (1.0 - s))
    }
}

#[inline]
fn soft_light(b: f32, s: f32) -> f32 {
    if s <= 0.5 {
        clamp01(b - (1.0 - 2.0 * s) * b * (1.0 - b))
    } else {
        let d = if b <= 0.25 {
            ((16.0 * b - 12.0) * b + 4.0) * b
        } else {
            b.sqrt()
        };
        clamp01(b + (2.0 * s - 1.0) * (d - b))
    }
}

#[inline]
fn vivid_light(b: f32, s: f32) -> f32 {
    if s <= 0.5 {
        burn(b, 2.0 * s)
    } else {
        dodge(b, 2.0 * (s - 0.5))
    }
}

#[inline]
fn pin_light(b: f32, s: f32) -> f32 {
    if s <= 0.5 {
        b.min(2.0 * s)
    } else {
        b.max(2.0 * (s - 0.5))
    }
}

#[inline]
fn set_lum(r: f32, g: f32, b: f32, l: f32) -> (f32, f32, f32) {
    let d = l - lum(r, g, b);
    let mut rr = r + d;
    let mut gg = g + d;
    let mut bb = b + d;
    let new_l = lum(rr, gg, bb);
    let min_c = rr.min(gg.min(bb));
    let max_c = rr.max(gg.max(bb));
    if min_c < 0.0 && (new_l - min_c) > 1e-4 {
        let scale = new_l / (new_l - min_c);
        rr = new_l + (rr - new_l) * scale;
        gg = new_l + (gg - new_l) * scale;
        bb = new_l + (bb - new_l) * scale;
    }
    if max_c > 1.0 && (max_c - new_l) > 1e-4 {
        let scale = (1.0 - new_l) / (max_c - new_l);
        rr = new_l + (rr - new_l) * scale;
        gg = new_l + (gg - new_l) * scale;
        bb = new_l + (bb - new_l) * scale;
    }
    (clamp01(rr), clamp01(gg), clamp01(bb))
}

#[inline]
fn set_sat(r: f32, g: f32, b: f32, s: f32) -> (f32, f32, f32) {
    let mut c = [r, g, b];
    let (mut i0, mut i1, mut i2) = (0usize, 1usize, 2usize);
    if c[i0] > c[i1] {
        std::mem::swap(&mut i0, &mut i1);
    }
    if c[i1] > c[i2] {
        std::mem::swap(&mut i1, &mut i2);
    }
    if c[i0] > c[i1] {
        std::mem::swap(&mut i0, &mut i1);
    }
    if c[i2] > c[i0] {
        c[i1] = ((c[i1] - c[i0]) * s) / (c[i2] - c[i0]);
        c[i2] = s;
    } else {
        c[i1] = 0.0;
        c[i2] = 0.0;
    }
    c[i0] = 0.0;
    (c[0], c[1], c[2])
}

/// Applies one of the 28 BlendMode ordinals (matching `com.example.engine.model.BlendMode`).
#[inline]
pub fn apply_blend(
    br: f32,
    bg: f32,
    bb: f32,
    sr: f32,
    sg: f32,
    sb: f32,
    mode: i32,
    pixel_seed: i32,
) -> (f32, f32, f32) {
    match mode {
        0 | 1 => (sr, sg, sb), // PASS_THROUGH / NORMAL
        2 => {
            if hash_noise(pixel_seed, 17) > 0.0 {
                (sr, sg, sb)
            } else {
                (br, bg, bb)
            }
        } // DISSOLVE
        3 => (br.min(sr), bg.min(sg), bb.min(sb)), // DARKEN
        4 => (br * sr, bg * sg, bb * sb),          // MULTIPLY
        5 => (burn(br, sr), burn(bg, sg), burn(bb, sb)), // COLOR_BURN
        6 => (
            clamp01(br + sr - 1.0),
            clamp01(bg + sg - 1.0),
            clamp01(bb + sb - 1.0),
        ), // LINEAR_BURN
        7 => {
            if lum(sr, sg, sb) < lum(br, bg, bb) {
                (sr, sg, sb)
            } else {
                (br, bg, bb)
            }
        } // DARKER_COLOR
        8 => (br.max(sr), bg.max(sg), bb.max(sb)), // LIGHTEN
        9 => (br + sr - br * sr, bg + sg - bg * sg, bb + sb - bb * sb), // SCREEN
        10 => (dodge(br, sr), dodge(bg, sg), dodge(bb, sb)), // COLOR_DODGE
        11 => (clamp01(br + sr), clamp01(bg + sg), clamp01(bb + sb)), // LINEAR_DODGE
        12 => {
            if lum(sr, sg, sb) > lum(br, bg, bb) {
                (sr, sg, sb)
            } else {
                (br, bg, bb)
            }
        } // LIGHTER_COLOR
        13 => (hard_light(sr, br), hard_light(sg, bg), hard_light(sb, bb)), // OVERLAY
        14 => (soft_light(br, sr), soft_light(bg, sg), soft_light(bb, sb)), // SOFT_LIGHT
        15 => (hard_light(br, sr), hard_light(bg, sg), hard_light(bb, sb)), // HARD_LIGHT
        16 => (vivid_light(br, sr), vivid_light(bg, sg), vivid_light(bb, sb)), // VIVID_LIGHT
        17 => (
            clamp01(br + 2.0 * sr - 1.0),
            clamp01(bg + 2.0 * sg - 1.0),
            clamp01(bb + 2.0 * sb - 1.0),
        ), // LINEAR_LIGHT
        18 => (pin_light(br, sr), pin_light(bg, sg), pin_light(bb, sb)), // PIN_LIGHT
        19 => (
            if br + sr >= 1.0 { 1.0 } else { 0.0 },
            if bg + sg >= 1.0 { 1.0 } else { 0.0 },
            if bb + sb >= 1.0 { 1.0 } else { 0.0 },
        ), // HARD_MIX
        20 => ((br - sr).abs(), (bg - sg).abs(), (bb - sb).abs()), // DIFFERENCE
        21 => (
            br + sr - 2.0 * br * sr,
            bg + sg - 2.0 * bg * sg,
            bb + sb - 2.0 * bb * sb,
        ), // EXCLUSION
        22 => (clamp01(br - sr), clamp01(bg - sg), clamp01(bb - sb)), // SUBTRACT
        23 => (
            if sr <= 0.001 { 1.0 } else { clamp01(br / sr) },
            if sg <= 0.001 { 1.0 } else { clamp01(bg / sg) },
            if sb <= 0.001 { 1.0 } else { clamp01(bb / sb) },
        ), // DIVIDE
        24 => {
            let (tr, tg, tb) = set_sat(sr, sg, sb, sat(br, bg, bb));
            set_lum(tr, tg, tb, lum(br, bg, bb))
        } // HUE
        25 => {
            let (tr, tg, tb) = set_sat(br, bg, bb, sat(sr, sg, sb));
            set_lum(tr, tg, tb, lum(br, bg, bb))
        } // SATURATION
        26 => set_lum(sr, sg, sb, lum(br, bg, bb)), // COLOR
        27 => set_lum(br, bg, bb, lum(sr, sg, sb)), // LUMINOSITY
        _ => (sr, sg, sb),
    }
}

#[inline]
pub fn compute_blend_if_alpha(
    src_luma: f32,
    dst_luma: f32,
    this_black: f32,
    this_white: f32,
    under_black: f32,
    under_white: f32,
    feather: f32,
) -> f32 {
    let f = if feather < 0.01 { 0.01 } else { feather };
    let mut a = 1.0_f32;
    if this_black > 0.005 {
        a *= clamp01((src_luma - this_black) / f);
    }
    if this_white < 0.995 {
        a *= clamp01((this_white - src_luma) / f);
    }
    if under_black > 0.005 {
        a *= clamp01((dst_luma - under_black) / f);
    }
    if under_white < 0.995 {
        a *= clamp01((under_white - dst_luma) / f);
    }
    clamp01(a)
}

pub fn blend_constant(
    accum: &mut [i32],
    sr: f32,
    sg: f32,
    sb: f32,
    opacity: f32,
    mode: i32,
    mask: Option<&[f32]>,
) {
    if opacity <= 0.001 || accum.is_empty() {
        return;
    }
    let inv255 = 1.0 / 255.0_f32;
    let is_normal = mode == 0 || mode == 1;
    for (i, px) in accum.iter_mut().enumerate() {
        let m = mask.and_then(|arr| arr.get(i).copied()).unwrap_or(1.0);
        let a = opacity * m;
        if a <= 0.001 {
            continue;
        }
        let bg = *px as u32;
        let ba = ((bg >> 24) & 0xFF) as f32 * inv255;
        let br = ((bg >> 16) & 0xFF) as f32 * inv255;
        let bgr = ((bg >> 8) & 0xFF) as f32 * inv255;
        let bb = (bg & 0xFF) as f32 * inv255;
        let (or, og, ob) = if ba <= 0.001 || is_normal {
            (sr, sg, sb)
        } else {
            apply_blend(br, bgr, bb, sr, sg, sb, mode, i as i32)
        };
        let rr = br + (or - br) * a;
        let rg = bgr + (og - bgr) * a;
        let rb = bb + (ob - bb) * a;
        let ra = ba.max(a);
        *px = pack_argb(ra, rr, rg, rb);
    }
}

#[allow(clippy::too_many_arguments)]
pub fn blend_bitmap(
    accum: &mut [i32],
    w: usize,
    h: usize,
    src: &[i32],
    src_w: usize,
    src_h: usize,
    ox: i32,
    oy: i32,
    opacity: f32,
    mode: i32,
    mask: Option<&[f32]>,
    clipped_to_below: bool,
    has_blend_if: bool,
    this_black: f32,
    this_white: f32,
    under_black: f32,
    under_white: f32,
    feather: f32,
) {
    if opacity <= 0.001 || w == 0 || h == 0 || src_w == 0 || src_h == 0 {
        return;
    }
    if accum.len() < w * h || src.len() < src_w * src_h {
        return;
    }
    let inv255 = 1.0 / 255.0_f32;
    let is_normal = mode == 0 || mode == 1;
    let y_start = oy.max(0) as usize;
    let y_end = (oy + src_h as i32).min(h as i32).max(0) as usize;
    let x_start = ox.max(0) as usize;
    let x_end = (ox + src_w as i32).min(w as i32).max(0) as usize;

    for y in y_start..y_end {
        let sy = (y as i32 - oy) as usize;
        let row_off = y * w;
        let src_row = sy * src_w;
        for x in x_start..x_end {
            let sx = (x as i32 - ox) as usize;
            let i = row_off + x;
            let fg = src[src_row + sx] as u32;
            let fg_a = ((fg >> 24) & 0xFF) as f32 * inv255;
            if fg_a <= 0.001 {
                continue;
            }
            let bg = accum[i] as u32;
            let ba = ((bg >> 24) & 0xFF) as f32 * inv255;
            if clipped_to_below && ba <= 0.001 {
                continue;
            }
            let m = mask.and_then(|arr| arr.get(i).copied()).unwrap_or(1.0);
            let sr = ((fg >> 16) & 0xFF) as f32 * inv255;
            let sg = ((fg >> 8) & 0xFF) as f32 * inv255;
            let sb = (fg & 0xFF) as f32 * inv255;
            let br = ((bg >> 16) & 0xFF) as f32 * inv255;
            let bgr = ((bg >> 8) & 0xFF) as f32 * inv255;
            let bb = (bg & 0xFF) as f32 * inv255;

            let blend_if_a = if has_blend_if {
                let src_lum = 0.2126 * sr + 0.7152 * sg + 0.0722 * sb;
                let dst_lum = 0.2126 * br + 0.7152 * bgr + 0.0722 * bb;
                compute_blend_if_alpha(
                    src_lum,
                    dst_lum,
                    this_black,
                    this_white,
                    under_black,
                    under_white,
                    feather,
                )
            } else {
                1.0
            };

            let a = clamp01(fg_a * opacity * m * blend_if_a);
            if a <= 0.001 {
                continue;
            }
            if ba <= 0.001 {
                accum[i] = pack_argb(a, sr, sg, sb);
                continue;
            }
            let (or, og, ob) = if is_normal {
                (sr, sg, sb)
            } else {
                apply_blend(br, bgr, bb, sr, sg, sb, mode, i as i32)
            };
            let out_r = br + (or - br) * a;
            let out_g = bgr + (og - bgr) * a;
            let out_b = bb + (ob - bb) * a;
            let out_a = ba + a * (1.0 - ba);
            accum[i] = pack_argb(out_a, out_r, out_g, out_b);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn multiply_and_screen_match_expected() {
        let (mr, mg, mb) = apply_blend(0.5, 0.4, 0.8, 0.5, 0.5, 0.5, 4, 0);
        assert!((mr - 0.25).abs() < 1e-4);
        assert!((mg - 0.20).abs() < 1e-4);
        assert!((mb - 0.40).abs() < 1e-4);

        let (sr, _, _) = apply_blend(0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 9, 0);
        assert!((sr - 0.75).abs() < 1e-4);
    }

    #[test]
    fn all_28_blend_modes_stay_bounded() {
        for mode in 0..28 {
            let (r, g, b) = apply_blend(0.3, 0.6, 0.8, 0.7, 0.2, 0.5, mode, 42);
            assert!((0.0..=1.0).contains(&r), "mode {mode} r={r}");
            assert!((0.0..=1.0).contains(&g), "mode {mode} g={g}");
            assert!((0.0..=1.0).contains(&b), "mode {mode} b={b}");
        }
    }
}
