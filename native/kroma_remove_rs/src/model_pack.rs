//! Custom local quantized model pack loader (`KRM1`) for KromaType V2 Remove Tool.
//!
//! Enables loading optional user-trained or bundled offline neural inpainting weights
//! from app-private storage (`.krm` format) with strict bounds, magic-header, and finite-value
//! validation. When no `.krm` model is loaded, the engine seamlessly uses the built-in
//! self-supervised local neural inpainter (`local_ai`) + PatchMatch + Poisson pipeline.
//!
//! Binary format `KRM1` (little-endian):
//! - `[0..4]`   magic `b"KRM1"`
//! - `[4..8]`   version `u32` (must be `1`)
//! - `[8..12]`  layer_count `u32` (`1..=8`)
//! - For each layer:
//!   - `in_dim: u32` (`1..=256`)
//!   - `out_dim: u32` (`1..=256`)
//!   - `weights: in_dim * out_dim` `f32` values (row-major `[out][in]`)
//!   - `biases: out_dim` `f32` values
//! First layer must accept `KRM_IN_DIM` (8) features; last layer must output `3` RGB deltas.

use crate::{clamp01, NeuralInpaintBackend, ImageRgba};
use std::fs;
use std::path::Path;
use std::sync::{Mutex, OnceLock};

pub const KRM_MAGIC: &[u8; 4] = b"KRM1";
pub const KRM_VERSION: u32 = 1;
pub const KRM_MAX_BYTES: usize = 16 * 1024 * 1024; // 16 MB safety cap
pub const KRM_IN_DIM: usize = 8; // [nx, ny, mean_r, mean_g, mean_b, local_r, local_g, local_b]
pub const KRM_OUT_DIM: usize = 3; // RGB residual over local context

#[derive(Clone, Debug)]
struct KrmLayer {
    in_dim: usize,
    out_dim: usize,
    weights: Vec<f32>,
    biases: Vec<f32>,
}

#[derive(Clone, Debug)]
pub struct KrmModel {
    layers: Vec<KrmLayer>,
}

static ACTIVE_MODEL: OnceLock<Mutex<Option<KrmModel>>> = OnceLock::new();

fn slot() -> &'static Mutex<Option<KrmModel>> {
    ACTIVE_MODEL.get_or_init(|| Mutex::new(None))
}

fn read_u32_le(bytes: &[u8], cursor: &mut usize) -> Result<u32, &'static str> {
    if *cursor + 4 > bytes.len() {
        return Err("truncated header");
    }
    let arr = [
        bytes[*cursor],
        bytes[*cursor + 1],
        bytes[*cursor + 2],
        bytes[*cursor + 3],
    ];
    *cursor += 4;
    Ok(u32::from_le_bytes(arr))
}

fn read_f32_le(bytes: &[u8], cursor: &mut usize) -> Result<f32, &'static str> {
    if *cursor + 4 > bytes.len() {
        return Err("truncated tensor");
    }
    let arr = [
        bytes[*cursor],
        bytes[*cursor + 1],
        bytes[*cursor + 2],
        bytes[*cursor + 3],
    ];
    *cursor += 4;
    let v = f32::from_le_bytes(arr);
    if !v.is_finite() {
        return Err("non-finite weight");
    }
    Ok(v)
}

impl KrmModel {
    /// Parses and validates a `KRM1` binary weight pack from bytes.
    pub fn from_bytes(bytes: &[u8]) -> Result<Self, &'static str> {
        if bytes.len() < 12 || bytes.len() > KRM_MAX_BYTES {
            return Err("invalid model pack size");
        }
        if &bytes[0..4] != KRM_MAGIC {
            return Err("bad magic header");
        }
        let mut cursor = 4usize;
        let version = read_u32_le(bytes, &mut cursor)?;
        if version != KRM_VERSION {
            return Err("unsupported version");
        }
        let layer_count = read_u32_le(bytes, &mut cursor)? as usize;
        if layer_count == 0 || layer_count > 8 {
            return Err("invalid layer count");
        }

        let mut layers = Vec::with_capacity(layer_count);
        let mut prev_out = KRM_IN_DIM;
        for li in 0..layer_count {
            let in_dim = read_u32_le(bytes, &mut cursor)? as usize;
            let out_dim = read_u32_le(bytes, &mut cursor)? as usize;
            if in_dim == 0 || in_dim > 256 || out_dim == 0 || out_dim > 256 {
                return Err("layer dimension out of bounds");
            }
            if in_dim != prev_out {
                return Err("layer dimension mismatch");
            }
            let w_len = in_dim.checked_mul(out_dim).ok_or("overflow")?;
            let mut weights = Vec::with_capacity(w_len);
            for _ in 0..w_len {
                weights.push(read_f32_le(bytes, &mut cursor)?);
            }
            let mut biases = Vec::with_capacity(out_dim);
            for _ in 0..out_dim {
                biases.push(read_f32_le(bytes, &mut cursor)?);
            }
            prev_out = out_dim;
            layers.push(KrmLayer { in_dim, out_dim, weights, biases });
            if li + 1 == layer_count && out_dim != KRM_OUT_DIM {
                return Err("output dimension must be 3");
            }
        }

        Ok(Self { layers })
    }

    pub fn forward(&self, input: &[f32; KRM_IN_DIM]) -> [f32; KRM_OUT_DIM] {
        let mut cur = input.to_vec();
        let last_idx = self.layers.len() - 1;
        for (li, layer) in self.layers.iter().enumerate() {
            let mut next = vec![0.0f32; layer.out_dim];
            for o in 0..layer.out_dim {
                let row = o * layer.in_dim;
                let mut sum = layer.biases[o];
                for i in 0..layer.in_dim {
                    sum += layer.weights[row + i] * cur[i];
                }
                next[o] = if li < last_idx {
                    // SiLU activation on hidden layers
                    let s = 1.0 / (1.0 + (-sum.clamp(-20.0, 20.0)).exp());
                    sum * s
                } else {
                    sum
                };
            }
            cur = next;
        }
        [cur[0], cur[1], cur[2]]
    }
}

impl NeuralInpaintBackend for KrmModel {
    fn name(&self) -> &'static str {
        "AI Rust · Model KRM"
    }

    fn is_available(&self) -> bool {
        !self.layers.is_empty()
    }

    fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], excluded_donor: &[bool]) -> bool {
        if !image.is_valid() {
            return false;
        }
        let w = image.width;
        let h = image.height;
        let n = w * h;
        let invalid: Vec<bool> = (0..n)
            .map(|i| hole_mask[i] || excluded_donor[i] || image.data[i * 4 + 3] <= 0.05)
            .collect();

        let mut mr = 0.0f32;
        let mut mg = 0.0f32;
        let mut mb = 0.0f32;
        let mut cnt = 0usize;
        for i in 0..n {
            if !invalid[i] {
                let p = i * 4;
                mr += image.data[p];
                mg += image.data[p + 1];
                mb += image.data[p + 2];
                cnt += 1;
            }
        }
        if cnt == 0 {
            return false;
        }
        let inv = 1.0 / cnt as f32;
        let global = [mr * inv, mg * inv, mb * inv];

        let snapshot = image.data.clone();
        for y in 0..h {
            let ny = if h > 1 { (y as f32 / (h - 1) as f32) * 2.0 - 1.0 } else { 0.0 };
            for x in 0..w {
                let idx = y * w + x;
                if !hole_mask[idx] {
                    continue;
                }
                let nx = if w > 1 { (x as f32 / (w - 1) as f32) * 2.0 - 1.0 } else { 0.0 };
                let mut lr = 0.0f32;
                let mut lg = 0.0f32;
                let mut lb = 0.0f32;
                let mut lw = 0.0f32;
                let rad: isize = 8;
                for dy in (-rad..=rad).step_by(2) {
                    let sy = y as isize + dy;
                    if sy < 0 || sy >= h as isize {
                        continue;
                    }
                    for dx in (-rad..=rad).step_by(2) {
                        let sx = x as isize + dx;
                        if sx < 0 || sx >= w as isize {
                            continue;
                        }
                        let sidx = sy as usize * w + sx as usize;
                        if invalid[sidx] {
                            continue;
                        }
                        let d2 = (dx * dx + dy * dy) as f32;
                        let wt = 1.0 / (1.0 + d2 * 0.08);
                        let sp = sidx * 4;
                        lr += snapshot[sp] * wt;
                        lg += snapshot[sp + 1] * wt;
                        lb += snapshot[sp + 2] * wt;
                        lw += wt;
                    }
                }
                let local = if lw > 1e-5 { [lr / lw, lg / lw, lb / lw] } else { global };
                let feat = [nx, ny, global[0], global[1], global[2], local[0], local[1], local[2]];
                let delta = self.forward(&feat);
                let dp = idx * 4;
                image.data[dp] = clamp01(local[0] + delta[0]);
                image.data[dp + 1] = clamp01(local[1] + delta[1]);
                image.data[dp + 2] = clamp01(local[2] + delta[2]);
                if image.data[dp + 3] <= 0.05 {
                    image.data[dp + 3] = 1.0;
                }
            }
        }
        true
    }
}

pub fn load_active_model_from_path(path: &str) -> Result<(), &'static str> {
    let meta = fs::metadata(Path::new(path)).map_err(|_| "file not found")?;
    if meta.len() > KRM_MAX_BYTES as u64 {
        return Err("model pack exceeds max size");
    }
    let bytes = fs::read(path).map_err(|_| "failed to read model pack")?;
    let model = KrmModel::from_bytes(&bytes)?;
    let mut guard = slot().lock().map_err(|_| "mutex poisoned")?;
    *guard = Some(model);
    Ok(())
}

pub fn clear_active_model() {
    if let Ok(mut guard) = slot().lock() {
        *guard = None;
    }
}

pub fn has_active_model() -> bool {
    slot().lock().map(|g| g.is_some()).unwrap_or(false)
}

pub fn run_active_model_if_loaded(
    image: &mut ImageRgba,
    hole_mask: &[bool],
    excluded_donor: &[bool],
) -> Option<&'static str> {
    let guard = slot().lock().ok()?;
    let model = guard.as_ref()?;
    if model.is_available() && model.run_inpaint(image, hole_mask, excluded_donor) {
        Some(model.name())
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn build_identity_krm() -> Vec<u8> {
        let mut out = Vec::new();
        out.extend_from_slice(KRM_MAGIC);
        out.extend_from_slice(&KRM_VERSION.to_le_bytes());
        out.extend_from_slice(&1u32.to_le_bytes()); // 1 layer
        out.extend_from_slice(&(KRM_IN_DIM as u32).to_le_bytes());
        out.extend_from_slice(&(KRM_OUT_DIM as u32).to_le_bytes());
        // Zero weights + slight positive red bias (+0.1)
        for _ in 0..(KRM_IN_DIM * KRM_OUT_DIM) {
            out.extend_from_slice(&0.0f32.to_le_bytes());
        }
        out.extend_from_slice(&0.1f32.to_le_bytes());
        out.extend_from_slice(&0.0f32.to_le_bytes());
        out.extend_from_slice(&0.0f32.to_le_bytes());
        out
    }

    #[test]
    fn krm_model_validates_and_runs_inference() {
        let bytes = build_identity_krm();
        let model = KrmModel::from_bytes(&bytes).expect("valid KRM1");
        let mut img = ImageRgba::new(16, 16, 1.0);
        let mut hole = vec![false; 16 * 16];
        let excluded = vec![false; 16 * 16];
        for i in 0..(16 * 16) {
            let p = i * 4;
            img.data[p] = 0.2;
            img.data[p + 1] = 0.4;
            img.data[p + 2] = 0.6;
        }
        hole[8 * 16 + 8] = true;
        assert!(model.run_inpaint(&mut img, &hole, &excluded));
        let p = img.idx(8, 8);
        assert!((img.data[p] - 0.3).abs() < 0.02, "R was {}", img.data[p]);
    }

    #[test]
    fn krm_model_rejects_corrupt_header() {
        assert!(KrmModel::from_bytes(b"BAD!1234567890").is_err());
    }
}
