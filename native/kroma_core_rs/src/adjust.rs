//! Exact 1:1 Rust port of tonality, Curve LUTs, 3D LUT trilinear sampling,
//! adjustments, grain, vignette, and luminance histogram from `kroma_native.cpp`.

use crate::blend::{clamp01, hash_noise, pack_argb};

#[inline]
fn clamp_i32(v: i32, lo: i32, hi: i32) -> i32 {
    v.max(lo).min(hi)
}

#[inline]
fn apply_tonality(v: f32, shadows: f32, highlights: f32, contrast: f32, contrast_factor: f32) -> f32 {
    let mut c = v;
    if highlights != 0.0 || shadows != 0.0 {
        let one_minus = 1.0 - c;
        let s = one_minus * one_minus;
        let hi = c * c;
        c = clamp01(c + shadows * s * 0.35 + highlights * hi * 0.35);
    }
    if contrast != 0.0 {
        c = clamp01((c - 0.5) * contrast_factor + 0.5);
    }
    c
}

#[inline]
fn fetch_lut3d(data: &[f32], size: usize, ri: usize, gi: usize, bi: usize, ch: usize) -> f32 {
    let idx = ((bi * size + gi) * size + ri) * 3 + ch;
    data.get(idx).copied().unwrap_or(0.0)
}

#[allow(clippy::too_many_arguments)]
pub fn sample_lut3d(
    data: &[f32],
    size: usize,
    min_r: f32,
    min_g: f32,
    min_b: f32,
    max_r: f32,
    max_g: f32,
    max_b: f32,
    r: f32,
    g: f32,
    b: f32,
) -> (f32, f32, f32) {
    let max_idx = size.saturating_sub(1).max(1);
    let span_r = (max_r - min_r).max(1e-5);
    let span_g = (max_g - min_g).max(1e-5);
    let span_b = (max_b - min_b).max(1e-5);

    let nr = clamp01((r - min_r) / span_r) * max_idx as f32;
    let ng = clamp01((g - min_g) / span_g) * max_idx as f32;
    let nb = clamp01((b - min_b) / span_b) * max_idx as f32;

    let r0 = (nr as usize).min(max_idx);
    let g0 = (ng as usize).min(max_idx);
    let b0 = (nb as usize).min(max_idx);
    let r1 = (r0 + 1).min(max_idx);
    let g1 = (g0 + 1).min(max_idx);
    let b1 = (b0 + 1).min(max_idx);

    let fr = nr - r0 as f32;
    let fg = ng - g0 as f32;
    let fb = nb - b0 as f32;

    let mut out = [0.0_f32; 3];
    for ch in 0..3 {
        let c000 = fetch_lut3d(data, size, r0, g0, b0, ch);
        let c100 = fetch_lut3d(data, size, r1, g0, b0, ch);
        let c010 = fetch_lut3d(data, size, r0, g1, b0, ch);
        let c110 = fetch_lut3d(data, size, r1, g1, b0, ch);
        let c001 = fetch_lut3d(data, size, r0, g0, b1, ch);
        let c101 = fetch_lut3d(data, size, r1, g0, b1, ch);
        let c011 = fetch_lut3d(data, size, r0, g1, b1, ch);
        let c111 = fetch_lut3d(data, size, r1, g1, b1, ch);

        let c00 = c000 + (c100 - c000) * fr;
        let c10 = c010 + (c110 - c010) * fr;
        let c01 = c001 + (c101 - c001) * fr;
        let c11 = c011 + (c111 - c011) * fr;
        let c0 = c00 + (c01 - c00) * fb;
        let c1 = c10 + (c11 - c10) * fb;
        out[ch] = clamp01(c0 + (c1 - c0) * fg);
    }
    (out[0], out[1], out[2])
}

#[derive(Clone, Copy)]
pub struct AdjustmentConfig {
    pub layer_opacity: f32,
    pub exp_gain: f32,
    pub contrast: f32,
    pub contrast_factor: f32,
    pub shadows: f32,
    pub highlights: f32,
    pub temperature: f32,
    pub tint: f32,
    pub vibrance: f32,
    pub saturation: f32,
    pub black_and_white: bool,
    pub invert: bool,
    pub grain: f32,
    pub vignette: f32,
    pub lut_intensity: f32,
    pub lut_size: usize,
    pub lut_min: [f32; 3],
    pub lut_max: [f32; 3],
}

pub fn apply_adjustment(
    accum: &mut [i32],
    w: usize,
    h: usize,
    rgb_lut: &[f32; 256],
    r_lut: &[f32; 256],
    g_lut: &[f32; 256],
    b_lut: &[f32; 256],
    cfg: AdjustmentConfig,
    mask: Option<&[f32]>,
    lut3d: Option<&[f32]>,
) {
    if w == 0 || h == 0 || accum.len() < w * h {
        return;
    }
    let inv255 = 1.0 / 255.0_f32;
    let half_w = w as f32 * 0.5;
    let half_h = h as f32 * 0.5;
    let inv_max_dist = 1.0 / (half_w * half_w + half_h * half_h).sqrt().max(1.0);
    let lut_k = clamp01(cfg.lut_intensity);
    let use_lut = lut3d.is_some() && cfg.lut_size >= 2 && lut_k > 0.001;
    let temp_r = cfg.temperature * 0.11 + cfg.tint * 0.04;
    let tint_g = -cfg.tint * 0.08;
    let temp_b = -cfg.temperature * 0.11 + cfg.tint * 0.04;

    for y in 0..h {
        let dy = y as f32 - half_h;
        let row_off = y * w;
        for x in 0..w {
            let i = row_off + x;
            let px = accum[i] as u32;
            let a = ((px >> 24) & 0xFF) as f32 * inv255;
            if a <= 0.001 {
                continue;
            }
            let m = mask.and_then(|arr| arr.get(i).copied()).unwrap_or(1.0);
            let eff = clamp01(cfg.layer_opacity * m);
            if eff <= 0.001 {
                continue;
            }

            let orig_r = ((px >> 16) & 0xFF) as f32 * inv255;
            let orig_g = ((px >> 8) & 0xFF) as f32 * inv255;
            let orig_b = (px & 0xFF) as f32 * inv255;

            let tr = apply_tonality(
                clamp01(orig_r * cfg.exp_gain),
                cfg.shadows,
                cfg.highlights,
                cfg.contrast,
                cfg.contrast_factor,
            );
            let tg = apply_tonality(
                clamp01(orig_g * cfg.exp_gain),
                cfg.shadows,
                cfg.highlights,
                cfg.contrast,
                cfg.contrast_factor,
            );
            let tb = apply_tonality(
                clamp01(orig_b * cfg.exp_gain),
                cfg.shadows,
                cfg.highlights,
                cfg.contrast,
                cfg.contrast_factor,
            );

            let r_ch = r_lut[clamp_i32((tr * 255.0) as i32, 0, 255) as usize];
            let g_ch = g_lut[clamp_i32((tg * 255.0) as i32, 0, 255) as usize];
            let b_ch = b_lut[clamp_i32((tb * 255.0) as i32, 0, 255) as usize];

            let mut r = rgb_lut[clamp_i32((clamp01(r_ch + temp_r) * 255.0) as i32, 0, 255) as usize];
            let mut g = rgb_lut[clamp_i32((clamp01(g_ch + tint_g) * 255.0) as i32, 0, 255) as usize];
            let mut b = rgb_lut[clamp_i32((clamp01(b_ch + temp_b) * 255.0) as i32, 0, 255) as usize];

            if use_lut {
                if let Some(table) = lut3d {
                    let (lr, lg, lb) = sample_lut3d(
                        table,
                        cfg.lut_size,
                        cfg.lut_min[0],
                        cfg.lut_min[1],
                        cfg.lut_min[2],
                        cfg.lut_max[0],
                        cfg.lut_max[1],
                        cfg.lut_max[2],
                        r,
                        g,
                        b,
                    );
                    r += (lr - r) * lut_k;
                    g += (lg - g) * lut_k;
                    b += (lb - b) * lut_k;
                }
            }

            let luma = 0.2126 * r + 0.7152 * g + 0.0722 * b;
            if cfg.black_and_white {
                r = luma;
                g = luma;
                b = luma;
            } else {
                if cfg.vibrance != 0.0 {
                    let max_c = r.max(g.max(b));
                    let min_c = r.min(g.min(b));
                    let vib = 1.0 + cfg.vibrance * (1.0 - (max_c - min_c)) * 0.85;
                    r = clamp01(luma + (r - luma) * vib);
                    g = clamp01(luma + (g - luma) * vib);
                    b = clamp01(luma + (b - luma) * vib);
                }
                if cfg.saturation != 0.0 {
                    let sf = (1.0 + cfg.saturation).max(0.0);
                    r = clamp01(luma + (r - luma) * sf);
                    g = clamp01(luma + (g - luma) * sf);
                    b = clamp01(luma + (b - luma) * sf);
                }
            }

            if cfg.invert {
                r = 1.0 - r;
                g = 1.0 - g;
                b = 1.0 - b;
            }

            if cfg.grain > 0.001 {
                let n = hash_noise(x as i32, y as i32) * cfg.grain * 0.14;
                r = clamp01(r + n);
                g = clamp01(g + n);
                b = clamp01(b + n);
            }

            if cfg.vignette > 0.001 {
                let dx = x as f32 - half_w;
                let dist_norm = (dx * dx + dy * dy).sqrt() * inv_max_dist;
                let vig = (1.0 - (dist_norm * dist_norm * cfg.vignette * 0.72)).clamp(0.18, 1.0);
                r *= vig;
                g *= vig;
                b *= vig;
            }

            let out_r = orig_r + (r - orig_r) * eff;
            let out_g = orig_g + (g - orig_g) * eff;
            let out_b = orig_b + (b - orig_b) * eff;
            accum[i] = pack_argb(a, out_r, out_g, out_b);
        }
    }
}

pub fn compute_histogram(pixels: &[i32], step: usize, out_bins: &mut [f32]) {
    if pixels.is_empty() || out_bins.is_empty() {
        return;
    }
    let safe_step = step.max(1);
    for b in out_bins.iter_mut() {
        *b = 0.0;
    }
    let mut max_val = 1.0_f32;
    let inv255 = 1.0 / 255.0_f32;
    let bin_count = out_bins.len();
    let bin_scale = (bin_count - 1) as f32;

    let mut i = 0;
    while i < pixels.len() {
        let px = pixels[i] as u32;
        let r = ((px >> 16) & 0xFF) as f32;
        let g = ((px >> 8) & 0xFF) as f32;
        let b = (px & 0xFF) as f32;
        let luma = (0.299 * r + 0.587 * g + 0.114 * b) * inv255;
        let idx = clamp_i32((luma * bin_scale) as i32, 0, (bin_count - 1) as i32) as usize;
        out_bins[idx] += 1.0;
        if out_bins[idx] > max_val {
            max_val = out_bins[idx];
        }
        i += safe_step;
    }

    let inv_max = 1.0 / max_val;
    for b in out_bins.iter_mut() {
        *b = clamp01(*b * inv_max);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn histogram_normalizes_peak_to_one() {
        let px = vec![0xFF000000u32 as i32, 0xFF000000u32 as i32, 0xFFFFFFFFu32 as i32];
        let mut bins = vec![0.0; 16];
        compute_histogram(&px, 1, &mut bins);
        assert!((bins[0] - 1.0).abs() < 1e-5);
        assert!((bins[15] - 0.5).abs() < 1e-5);
    }
}
