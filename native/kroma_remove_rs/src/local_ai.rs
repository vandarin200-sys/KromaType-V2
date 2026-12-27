//! Self-supervised on-device Local Neural Inpainting engine (pure Rust, zero external weights).
//!
//! Architecture:
//! - Blind-spot context feature extractor (18-dim): normalized `(x, y)`, 2-band Fourier positional
//!   encoding, narrow- & wide-ring valid-neighbor RGB means (excluding a blind-spot center during
//!   training so the network cannot cheat via identity), local luminance contrast, and valid density.
//! - Compact Residual MLP: `18 -> 24 (SiLU) -> 16 (SiLU) -> 3`, with skip connection
//!   `rgb_hat = local_rgb + delta_rgb`.
//! - Trained strictly offline in real time on the unmasked valid pixels of the current ROI using
//!   analytical backpropagation + Adam optimizer (with L2 decay and gradient clipping).
//! - Produces a conservative structural prior inside the hole, blended gently so local color
//!   is preserved and flat cel-shaded regions stay flat (no color drift).

use crate::{clamp01, luma, splitmix32, ImageRgba};
use std::f32::consts::PI;

const IN_DIM: usize = 18;
const H1_DIM: usize = 24;
const H2_DIM: usize = 16;
const OUT_DIM: usize = 3;
const MAX_WORK_DIM: usize = 96;
const MAX_TRAIN_SAMPLES: usize = 220;
const EPOCHS: usize = 36;

#[derive(Clone, Copy, Debug)]
pub struct NeuralPriorReport {
    pub applied: bool,
    pub confidence: f32,
    pub final_rmse: f32,
    pub epochs_run: usize,
}

impl Default for NeuralPriorReport {
    fn default() -> Self {
        Self {
            applied: false,
            confidence: 0.0,
            final_rmse: 1.0,
            epochs_run: 0,
        }
    }
}

#[inline]
fn silu(z: f32) -> f32 {
    let s = 1.0 / (1.0 + (-z.clamp(-20.0, 20.0)).exp());
    z * s
}

#[inline]
fn dsilu(z: f32) -> f32 {
    let zc = z.clamp(-20.0, 20.0);
    let s = 1.0 / (1.0 + (-zc).exp());
    s * (1.0 + zc * (1.0 - s))
}

#[inline]
fn clip_grad(g: f32) -> f32 {
    if !g.is_finite() {
        0.0
    } else {
        g.clamp(-2.0, 2.0)
    }
}

/// Dense layer with analytical gradients and Adam state.
struct DenseLayer {
    in_dim: usize,
    out_dim: usize,
    w: Vec<f32>,
    b: Vec<f32>,
    gw: Vec<f32>,
    gb: Vec<f32>,
    mw: Vec<f32>,
    vw: Vec<f32>,
    mb: Vec<f32>,
    vb: Vec<f32>,
}

impl DenseLayer {
    fn new_xavier(in_dim: usize, out_dim: usize, scale: f32, rng: &mut u32) -> Self {
        let len = in_dim * out_dim;
        let bound = scale * (6.0 / (in_dim + out_dim) as f32).sqrt();
        let mut w = Vec::with_capacity(len);
        for _ in 0..len {
            let u = (splitmix32(rng) as f32) / (u32::MAX as f32);
            w.push((u * 2.0 - 1.0) * bound);
        }
        Self {
            in_dim,
            out_dim,
            w,
            b: vec![0.0; out_dim],
            gw: vec![0.0; len],
            gb: vec![0.0; out_dim],
            mw: vec![0.0; len],
            vw: vec![0.0; len],
            mb: vec![0.0; out_dim],
            vb: vec![0.0; out_dim],
        }
    }

    fn zero_grads(&mut self) {
        self.gw.fill(0.0);
        self.gb.fill(0.0);
    }

    #[inline]
    fn forward(&self, x: &[f32], out_z: &mut [f32]) {
        for o in 0..self.out_dim {
            let row = o * self.in_dim;
            let mut sum = self.b[o];
            for i in 0..self.in_dim {
                sum += self.w[row + i] * x[i];
            }
            out_z[o] = sum;
        }
    }

    #[inline]
    fn backward_accumulate(&mut self, x: &[f32], dz: &[f32], dx: &mut [f32]) {
        dx.fill(0.0);
        for o in 0..self.out_dim {
            let dzo = dz[o];
            let row = o * self.in_dim;
            self.gb[o] += dzo;
            for i in 0..self.in_dim {
                self.gw[row + i] += dzo * x[i];
                dx[i] += self.w[row + i] * dzo;
            }
        }
    }

    fn adam_step(&mut self, lr: f32, inv_batch: f32, weight_decay: f32, bc1: f32, bc2: f32) {
        const BETA1: f32 = 0.9;
        const BETA2: f32 = 0.999;
        const EPS: f32 = 1e-8;

        for idx in 0..self.w.len() {
            let g = clip_grad(self.gw[idx] * inv_batch + weight_decay * self.w[idx]);
            let m = BETA1 * self.mw[idx] + (1.0 - BETA1) * g;
            let v = BETA2 * self.vw[idx] + (1.0 - BETA2) * g * g;
            self.mw[idx] = m;
            self.vw[idx] = v;
            let m_hat = m / bc1;
            let v_hat = v / bc2;
            self.w[idx] -= lr * m_hat / (v_hat.sqrt() + EPS);
        }
        for idx in 0..self.b.len() {
            let g = clip_grad(self.gb[idx] * inv_batch);
            let m = BETA1 * self.mb[idx] + (1.0 - BETA1) * g;
            let v = BETA2 * self.vb[idx] + (1.0 - BETA2) * g * g;
            self.mb[idx] = m;
            self.vb[idx] = v;
            let m_hat = m / bc1;
            let v_hat = v / bc2;
            self.b[idx] -= lr * m_hat / (v_hat.sqrt() + EPS);
        }
    }
}

/// Compact local Residual MLP trained strictly from the current ROI's unmasked context.
struct ResidualContextNet {
    l1: DenseLayer,
    l2: DenseLayer,
    l3: DenseLayer,
    step: u32,
}

impl ResidualContextNet {
    fn new(seed: u32) -> Self {
        let mut rng = seed;
        Self {
            l1: DenseLayer::new_xavier(IN_DIM, H1_DIM, 0.85, &mut rng),
            l2: DenseLayer::new_xavier(H1_DIM, H2_DIM, 0.85, &mut rng),
            // Small output init keeps epoch 0 anchored cleanly to the local context RGB skip.
            l3: DenseLayer::new_xavier(H2_DIM, OUT_DIM, 0.12, &mut rng),
            step: 0,
        }
    }

    fn zero_grads(&mut self) {
        self.l1.zero_grads();
        self.l2.zero_grads();
        self.l3.zero_grads();
    }

    fn predict(&self, feat: &[f32; IN_DIM], base_rgb: [f32; 3]) -> [f32; 3] {
        let mut z1 = [0.0f32; H1_DIM];
        let mut a1 = [0.0f32; H1_DIM];
        let mut z2 = [0.0f32; H2_DIM];
        let mut a2 = [0.0f32; H2_DIM];
        let mut out = [0.0f32; OUT_DIM];

        self.l1.forward(feat, &mut z1);
        for i in 0..H1_DIM {
            a1[i] = silu(z1[i]);
        }
        self.l2.forward(&a1, &mut z2);
        for i in 0..H2_DIM {
            a2[i] = silu(z2[i]);
        }
        self.l3.forward(&a2, &mut out);

        [
            clamp01(base_rgb[0] + out[0]),
            clamp01(base_rgb[1] + out[1]),
            clamp01(base_rgb[2] + out[2]),
        ]
    }

    fn accumulate_sample(
        &mut self,
        feat: &[f32; IN_DIM],
        base_rgb: [f32; 3],
        target_rgb: [f32; 3],
        weight: f32,
    ) -> f32 {
        let mut z1 = [0.0f32; H1_DIM];
        let mut a1 = [0.0f32; H1_DIM];
        let mut z2 = [0.0f32; H2_DIM];
        let mut a2 = [0.0f32; H2_DIM];
        let mut out = [0.0f32; OUT_DIM];

        self.l1.forward(feat, &mut z1);
        for i in 0..H1_DIM {
            a1[i] = silu(z1[i]);
        }
        self.l2.forward(&a1, &mut z2);
        for i in 0..H2_DIM {
            a2[i] = silu(z2[i]);
        }
        self.l3.forward(&a2, &mut out);

        let mut dz3 = [0.0f32; OUT_DIM];
        let mut sq_err = 0.0f32;
        for c in 0..OUT_DIM {
            let pred = base_rgb[c] + out[c];
            let err = pred - target_rgb[c];
            sq_err += err * err;
            // Huber-like smooth gradient for outlier robustness on sharp comic ink lines
            let d = if err.abs() <= 0.18 {
                err
            } else {
                0.18 * err.signum()
            };
            dz3[c] = d * weight;
        }

        let mut da2 = [0.0f32; H2_DIM];
        self.l3.backward_accumulate(&a2, &dz3, &mut da2);

        let mut dz2 = [0.0f32; H2_DIM];
        for i in 0..H2_DIM {
            dz2[i] = da2[i] * dsilu(z2[i]);
        }
        let mut da1 = [0.0f32; H1_DIM];
        self.l2.backward_accumulate(&a1, &dz2, &mut da1);

        let mut dz1 = [0.0f32; H1_DIM];
        for i in 0..H1_DIM {
            dz1[i] = da1[i] * dsilu(z1[i]);
        }
        let mut dummy_dx = [0.0f32; IN_DIM];
        self.l1.backward_accumulate(feat, &dz1, &mut dummy_dx);

        sq_err / 3.0
    }

    fn step_adam(&mut self, lr: f32, batch_size: usize) {
        if batch_size == 0 {
            return;
        }
        self.step = self.step.saturating_add(1);
        let t = self.step as i32;
        let bc1 = (1.0 - 0.9f32.powi(t)).max(1e-6);
        let bc2 = (1.0 - 0.999f32.powi(t)).max(1e-6);
        let inv_batch = 1.0 / batch_size as f32;

        self.l1.adam_step(lr, inv_batch, 1e-4, bc1, bc2);
        self.l2.adam_step(lr, inv_batch, 1e-4, bc1, bc2);
        self.l3.adam_step(lr, inv_batch, 2e-4, bc1, bc2);
    }
}

struct Sample {
    feat: [f32; IN_DIM],
    base_rgb: [f32; 3],
    target_rgb: [f32; 3],
    weight: f32,
}

fn downsample_roi(
    img: &ImageRgba,
    hole: &[bool],
    excluded: &[bool],
) -> (ImageRgba, Vec<bool>, Vec<bool>) {
    let max_side = img.width.max(img.height);
    if max_side <= MAX_WORK_DIM {
        return (img.clone(), hole.to_vec(), excluded.to_vec());
    }
    let scale = max_side as f32 / MAX_WORK_DIM as f32;
    let dw = ((img.width as f32 / scale).round() as usize).clamp(16, MAX_WORK_DIM);
    let dh = ((img.height as f32 / scale).round() as usize).clamp(16, MAX_WORK_DIM);

    let mut out_img = ImageRgba::new(dw, dh, 0.0);
    let mut out_hole = vec![false; dw * dh];
    let mut out_ex = vec![false; dw * dh];

    for y in 0..dh {
        let y0 = (y * img.height) / dh;
        let y1 = (((y + 1) * img.height) / dh).max(y0 + 1).min(img.height);
        for x in 0..dw {
            let x0 = (x * img.width) / dw;
            let x1 = (((x + 1) * img.width) / dw).max(x0 + 1).min(img.width);

            let mut sr = 0.0f32;
            let mut sg = 0.0f32;
            let mut sb = 0.0f32;
            let mut sa = 0.0f32;
            let mut cnt = 0.0f32;
            let mut hole_cnt = 0usize;
            let mut ex_cnt = 0usize;
            let mut total = 0usize;

            for sy in y0..y1 {
                for sx in x0..x1 {
                    let sidx = sy * img.width + sx;
                    total += 1;
                    if hole[sidx] {
                        hole_cnt += 1;
                    }
                    if excluded[sidx] {
                        ex_cnt += 1;
                    }
                    let p = sidx * 4;
                    sr += img.data[p];
                    sg += img.data[p + 1];
                    sb += img.data[p + 2];
                    sa += img.data[p + 3];
                    cnt += 1.0;
                }
            }
            let didx = y * dw + x;
            let dp = didx * 4;
            let inv = if cnt > 0.0 { 1.0 / cnt } else { 1.0 };
            out_img.data[dp] = sr * inv;
            out_img.data[dp + 1] = sg * inv;
            out_img.data[dp + 2] = sb * inv;
            out_img.data[dp + 3] = sa * inv;
            out_hole[didx] = hole_cnt * 2 >= total;
            out_ex[didx] = ex_cnt * 2 >= total;
        }
    }

    (out_img, out_hole, out_ex)
}

/// Computes the 18-dim blind-spot spatial + contextual feature vector at `(x, y)`.
/// When `blind_radius > 0` (used during training on valid pixels), pixels strictly within
/// `blind_radius` are excluded from the context rings so the network must truly predict
/// the center pixel from its surrounding environment.
fn extract_features(
    img: &ImageRgba,
    invalid_donor: &[bool],
    global_mean: [f32; 3],
    x: usize,
    y: usize,
    blind_radius: isize,
) -> ([f32; IN_DIM], [f32; 3]) {
    let w = img.width;
    let h = img.height;
    let w_norm = if w > 1 { (x as f32 / (w - 1) as f32) * 2.0 - 1.0 } else { 0.0 };
    let h_norm = if h > 1 { (y as f32 / (h - 1) as f32) * 2.0 - 1.0 } else { 0.0 };

    let xi = x as isize;
    let yi = y as isize;
    let wi = w as isize;
    let hi = h as isize;
    let blind_sq = blind_radius * blind_radius;

    let mut nr = 0.0f32;
    let mut ng = 0.0f32;
    let mut nb = 0.0f32;
    let mut nw = 0.0f32;
    let mut n_valid = 0usize;
    let mut n_total = 0usize;

    let mut wr = 0.0f32;
    let mut wg = 0.0f32;
    let mut wb = 0.0f32;
    let mut ww = 0.0f32;

    let mut luma_sum = 0.0f32;
    let mut luma_sq_sum = 0.0f32;

    // Sample two concentric rings using stride 2 for wide ring to stay fast on CPU
    let wide_r: isize = 12;
    let near_r_sq: isize = 36; // 6px radius

    for dy in (-wide_r..=wide_r).step_by(2) {
        let sy = yi + dy;
        if sy < 0 || sy >= hi {
            continue;
        }
        for dx in (-wide_r..=wide_r).step_by(2) {
            let sx = xi + dx;
            if sx < 0 || sx >= wi {
                continue;
            }
            let d2 = dx * dx + dy * dy;
            if d2 <= blind_sq || d2 > wide_r * wide_r {
                continue;
            }
            let sidx = (sy as usize) * w + (sx as usize);
            let in_near = d2 <= near_r_sq;
            if in_near {
                n_total += 1;
            }
            if invalid_donor[sidx] {
                continue;
            }
            let sp = sidx * 4;
            let r = img.data[sp];
            let g = img.data[sp + 1];
            let b = img.data[sp + 2];
            let wt_wide = 1.0 / (1.0 + d2 as f32 * 0.03);
            wr += r * wt_wide;
            wg += g * wt_wide;
            wb += b * wt_wide;
            ww += wt_wide;

            if in_near {
                let wt_near = 1.0 / (1.0 + d2 as f32 * 0.14);
                nr += r * wt_near;
                ng += g * wt_near;
                nb += b * wt_near;
                nw += wt_near;
                let lv = luma(r, g, b);
                luma_sum += lv;
                luma_sq_sum += lv * lv;
                n_valid += 1;
            }
        }
    }

    let wide_rgb = if ww > 1e-5 {
        [wr / ww, wg / ww, wb / ww]
    } else {
        global_mean
    };
    let near_rgb = if nw > 1e-5 {
        [nr / nw, ng / nw, nb / nw]
    } else {
        wide_rgb
    };
    let density = if n_total > 0 { n_valid as f32 / n_total as f32 } else { 0.0 };
    let local_std = if n_valid > 1 {
        let inv = 1.0 / n_valid as f32;
        let mean = luma_sum * inv;
        (luma_sq_sum * inv - mean * mean).max(0.0).sqrt().clamp(0.0, 1.0)
    } else {
        0.0
    };

    let p1x = PI * w_norm;
    let p1y = PI * h_norm;
    let p2x = 2.0 * PI * w_norm;
    let p2y = 2.0 * PI * h_norm;

    let feat = [
        w_norm,
        h_norm,
        p1x.sin(),
        p1x.cos(),
        p1y.sin(),
        p1y.cos(),
        p2x.sin(),
        p2x.cos(),
        p2y.sin(),
        p2y.cos(),
        near_rgb[0] - global_mean[0],
        near_rgb[1] - global_mean[1],
        near_rgb[2] - global_mean[2],
        wide_rgb[0] - global_mean[0],
        wide_rgb[1] - global_mean[1],
        wide_rgb[2] - global_mean[2],
        local_std,
        density,
    ];
    (feat, near_rgb)
}

/// Computes Manhattan-capped distance from every pixel to the nearest hole pixel
/// so training prioritizes the collar immediately surrounding the removed object.
fn dist_to_hole(hole: &[bool], w: usize, h: usize, max_dist: u16) -> Vec<u16> {
    let n = w * h;
    let mut dist = vec![max_dist; n];
    for i in 0..n {
        if hole[i] {
            dist[i] = 0;
        }
    }
    for y in 0..h {
        for x in 0..w {
            let idx = y * w + x;
            let mut d = dist[idx];
            if x > 0 {
                d = d.min(dist[idx - 1].saturating_add(1));
            }
            if y > 0 {
                d = d.min(dist[idx - w].saturating_add(1));
            }
            dist[idx] = d;
        }
    }
    for y in (0..h).rev() {
        for x in (0..w).rev() {
            let idx = y * w + x;
            let mut d = dist[idx];
            if x + 1 < w {
                d = d.min(dist[idx + 1].saturating_add(1));
            }
            if y + 1 < h {
                d = d.min(dist[idx + w].saturating_add(1));
            }
            dist[idx] = d;
        }
    }
    dist
}

/// Trains the local blind-spot Residual MLP directly on the unmasked valid pixels of `img`
/// and writes a confidence-gated structural prior into the hole pixels of `img`.
pub fn fit_and_predict_neural_prior(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded_donor: &[bool],
) -> NeuralPriorReport {
    if !img.is_valid() || img.width < 12 || img.height < 12 {
        return NeuralPriorReport::default();
    }
    let (work_img, work_hole, work_ex) = downsample_roi(img, hole_mask, excluded_donor);
    let ww = work_img.width;
    let wh = work_img.height;
    let wn = ww * wh;

    let invalid_donor: Vec<bool> = (0..wn)
        .map(|i| work_hole[i] || work_ex[i] || work_img.data[i * 4 + 3] <= 0.05)
        .collect();

    let mut mr = 0.0f32;
    let mut mg = 0.0f32;
    let mut mb = 0.0f32;
    let mut valid_count = 0usize;
    let mut hole_count = 0usize;
    for i in 0..wn {
        if work_hole[i] {
            hole_count += 1;
        }
        if !invalid_donor[i] {
            let p = i * 4;
            mr += work_img.data[p];
            mg += work_img.data[p + 1];
            mb += work_img.data[p + 2];
            valid_count += 1;
        }
    }
    if valid_count < 32 || hole_count == 0 {
        return NeuralPriorReport::default();
    }
    let inv_vc = 1.0 / valid_count as f32;
    let global_mean = [mr * inv_vc, mg * inv_vc, mb * inv_vc];

    let d_hole = dist_to_hole(&work_hole, ww, wh, 40);

    // Gather candidate valid pixels: collar pixels (dist <= 10) weighted higher
    let mut collar_candidates: Vec<(usize, usize)> = Vec::new();
    let mut outer_candidates: Vec<(usize, usize)> = Vec::new();
    for y in 1..(wh - 1) {
        for x in 1..(ww - 1) {
            let i = y * ww + x;
            if invalid_donor[i] {
                continue;
            }
            if d_hole[i] <= 10 {
                collar_candidates.push((x, y));
            } else {
                outer_candidates.push((x, y));
            }
        }
    }

    let mut samples: Vec<Sample> = Vec::with_capacity(MAX_TRAIN_SAMPLES);
    let mut rng = 0xA17B_39D1u32;

    // Select up to 65% collar samples, remainder from outer valid area
    let target_collar = (MAX_TRAIN_SAMPLES * 13 / 20).min(collar_candidates.len());
    let collar_stride = (collar_candidates.len() / target_collar.max(1)).max(1);
    for (idx, &(x, y)) in collar_candidates.iter().enumerate() {
        if samples.len() >= target_collar {
            break;
        }
        if idx % collar_stride != 0 {
            continue;
        }
        let (feat, base_rgb) = extract_features(&work_img, &invalid_donor, global_mean, x, y, 2);
        let p = work_img.idx(x, y);
        let target_rgb = [work_img.data[p], work_img.data[p + 1], work_img.data[p + 2]];
        samples.push(Sample { feat, base_rgb, target_rgb, weight: 1.35 });
    }

    let rem = MAX_TRAIN_SAMPLES.saturating_sub(samples.len()).min(outer_candidates.len());
    if rem > 0 {
        let outer_stride = (outer_candidates.len() / rem).max(1);
        for (idx, &(x, y)) in outer_candidates.iter().enumerate() {
            if samples.len() >= MAX_TRAIN_SAMPLES {
                break;
            }
            if idx % outer_stride != 0 {
                continue;
            }
            let (feat, base_rgb) = extract_features(&work_img, &invalid_donor, global_mean, x, y, 2);
            let p = work_img.idx(x, y);
            let target_rgb = [work_img.data[p], work_img.data[p + 1], work_img.data[p + 2]];
            samples.push(Sample { feat, base_rgb, target_rgb, weight: 0.85 });
        }
    }

    if samples.len() < 24 {
        return NeuralPriorReport::default();
    }

    // Train compact Residual MLP online via Adam + full-batch/shuffled mini-epochs
    let mut net = ResidualContextNet::new(splitmix32(&mut rng));
    let mut prev_mse = f32::MAX;
    let mut last_mse = f32::MAX;
    let mut epochs_run = 0usize;

    for epoch in 0..EPOCHS {
        net.zero_grads();
        let mut mse_sum = 0.0f32;
        for s in &samples {
            mse_sum += net.accumulate_sample(&s.feat, s.base_rgb, s.target_rgb, s.weight);
        }
        let lr = if epoch < 14 {
            0.016
        } else if epoch < 26 {
            0.009
        } else {
            0.005
        };
        net.step_adam(lr, samples.len());
        last_mse = mse_sum / samples.len() as f32;
        epochs_run = epoch + 1;

        if epoch >= 12 && (prev_mse - last_mse).abs() < 1e-5 && last_mse < 0.015 {
            break;
        }
        prev_mse = last_mse;
    }

    let final_rmse = last_mse.max(0.0).sqrt();
    // Confidence is high when the network accurately explains the surrounding image context,
    // and smoothly drops on unpredictable pure-noise regions so PatchMatch textures dominate.
    let confidence = ((0.28 - final_rmse) / 0.22).clamp(0.0, 1.0);
    if confidence <= 0.08 {
        return NeuralPriorReport {
            applied: false,
            confidence,
            final_rmse,
            epochs_run,
        };
    }

    // Predict hole pixels on working grid (using blind_radius = 0 so nearest real border informs edge)
    let mut pred_buf = vec![0.0f32; wn * 3];
    for y in 0..wh {
        for x in 0..ww {
            let idx = y * ww + x;
            let p3 = idx * 3;
            if work_hole[idx] {
                let (feat, base_rgb) = extract_features(&work_img, &invalid_donor, global_mean, x, y, 0);
                let rgb = net.predict(&feat, base_rgb);
                pred_buf[p3] = rgb[0];
                pred_buf[p3 + 1] = rgb[1];
                pred_buf[p3 + 2] = rgb[2];
            } else {
                let p4 = idx * 4;
                pred_buf[p3] = work_img.data[p4];
                pred_buf[p3 + 1] = work_img.data[p4 + 1];
                pred_buf[p3 + 2] = work_img.data[p4 + 2];
            }
        }
    }

    // Bilinearly blend predicted neural structural prior into the full-res hole pixels
    // Conservative blend: keep mostly original pixels, nudge only toward neural prior.
    let blend = (0.35 * confidence + 0.10).clamp(0.10, 0.45);
    let w = img.width;
    let h = img.height;
    let sx_scale = if w > 1 { (ww - 1) as f32 / (w - 1) as f32 } else { 0.0 };
    let sy_scale = if h > 1 { (wh - 1) as f32 / (h - 1) as f32 } else { 0.0 };

    for y in 0..h {
        let fy = (y as f32 * sy_scale).clamp(0.0, (wh - 1) as f32);
        let y0 = fy.floor() as usize;
        let y1 = (y0 + 1).min(wh - 1);
        let ty = fy - y0 as f32;
        for x in 0..w {
            let idx = y * w + x;
            if !hole_mask[idx] {
                continue;
            }
            let fx = (x as f32 * sx_scale).clamp(0.0, (ww - 1) as f32);
            let x0 = fx.floor() as usize;
            let x1 = (x0 + 1).min(ww - 1);
            let tx = fx - x0 as f32;

            let i00 = (y0 * ww + x0) * 3;
            let i10 = (y0 * ww + x1) * 3;
            let i01 = (y1 * ww + x0) * 3;
            let i11 = (y1 * ww + x1) * 3;

            let p4 = idx * 4;
            for c in 0..3 {
                let top = pred_buf[i00 + c] * (1.0 - tx) + pred_buf[i10 + c] * tx;
                let bot = pred_buf[i01 + c] * (1.0 - tx) + pred_buf[i11 + c] * tx;
                let val = top * (1.0 - ty) + bot * ty;
                img.data[p4 + c] = clamp01(img.data[p4 + c] * (1.0 - blend) + val * blend);
            }
            // Ensure alpha is valid on hole pixels predicted by the neural prior
            if img.data[p4 + 3] <= 0.05 {
                img.data[p4 + 3] = 1.0;
            }
        }
    }

    NeuralPriorReport {
        applied: true,
        confidence,
        final_rmse,
        epochs_run,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn local_neural_prior_reconstructs_smooth_gradient_accurately() {
        let w = 48usize;
        let h = 48usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_hole = (18..30).contains(&x) && (18..30).contains(&y);
                if in_hole {
                    // Seed with wrong flat white color before neural prior runs
                    img.data[p] = 1.0;
                    img.data[p + 1] = 1.0;
                    img.data[p + 2] = 1.0;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = x as f32 / (w - 1) as f32;
                    img.data[p + 1] = y as f32 / (h - 1) as f32;
                    img.data[p + 2] = 0.35;
                }
            }
        }

        let report = fit_and_predict_neural_prior(&mut img, &hole, &excluded);
        assert!(report.applied, "expected neural prior to apply on smooth gradient");
        assert!(report.confidence > 0.1, "confidence was {}", report.confidence);

        let cp = img.idx(24, 24);
        let exp_r = 24.0 / 47.0;
        let exp_g = 24.0 / 47.0;
        assert!((img.data[cp] - exp_r).abs() < 0.22, "R was {}, expected ~{}", img.data[cp], exp_r);
        assert!((img.data[cp + 1] - exp_g).abs() < 0.22, "G was {}, expected ~{}", img.data[cp + 1], exp_g);
        assert!((img.data[cp + 2] - 0.35).abs() < 0.16, "B was {}", img.data[cp + 2]);
    }
}
