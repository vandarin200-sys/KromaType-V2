//! On-device native Rust inpainting engine for KromaType V2 Remove Tool.
//!
//! Pipeline (offline, no uploads):
//! 1. An injected [`NeuralInpaintBackend`] or a loaded `KRM1` model pack ([`model_pack`]).
//!    No pretrained weights are bundled.
//! 2. Otherwise [`patchmatch`]: harmonic interpolation for smooth or hairline
//!    regions, multi-scale PatchMatch for texture, screentone and line art.

pub mod model_pack;
pub mod patchmatch;

/// Pixel buffer storing normalized linear-ish RGB + alpha in `[0.0, 1.0]`.
#[derive(Clone, Debug)]
pub struct ImageRgba {
    pub width: usize,
    pub height: usize,
    pub data: Vec<f32>, // length = width * height * 4
}

impl ImageRgba {
    pub fn new(width: usize, height: usize, fill: f32) -> Self {
        Self {
            width,
            height,
            data: vec![fill; width * height * 4],
        }
    }

    #[inline]
    pub fn idx(&self, x: usize, y: usize) -> usize {
        (y * self.width + x) * 4
    }

    #[inline]
    pub fn is_valid(&self) -> bool {
        self.width > 0 && self.height > 0 && self.data.len() == self.width * self.height * 4
    }
}

/// Optional plug-in trait for quantized on-device neural inpainting backends
/// (e.g. ONNX Runtime / LiteRT / NNAPI / QNN executing LaMa or MI-GAN weights).
pub trait NeuralInpaintBackend {
    fn name(&self) -> &'static str;
    fn is_available(&self) -> bool;
    /// Fills pixels where `hole_mask[i] == true` in-place. Returns `true` on success.
    fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], excluded_donor: &[bool]) -> bool;
}

#[inline]
fn clamp01(v: f32) -> f32 {
    if v < 0.0 {
        0.0
    } else if v > 1.0 {
        1.0
    } else {
        v
    }
}

#[inline]
fn splitmix32(state: &mut u32) -> u32 {
    *state = state.wrapping_add(0x9E37_79B9);
    let mut z = *state;
    z = (z ^ (z >> 16)).wrapping_mul(0x85EB_CA6B);
    z = (z ^ (z >> 13)).wrapping_mul(0xC2B2_AE35);
    z ^ (z >> 16)
}

/// Fills `hole_mask` pixels in place; other pixels are never modified.
/// Returns a tag naming the method used.
pub fn inpaint_roi(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded_donor: &[bool],
    optional_neural: Option<&dyn NeuralInpaintBackend>,
) -> &'static str {
    if !img.is_valid() {
        return "Invalid";
    }
    let n = img.width * img.height;
    if hole_mask.len() != n || excluded_donor.len() != n {
        return "Invalid";
    }
    if !hole_mask.iter().any(|&h| h) {
        return "Noop";
    }

    if let Some(backend) = optional_neural {
        if backend.is_available() && backend.run_inpaint(img, hole_mask, excluded_donor) {
            return backend.name();
        }
    }

    if let Some(krm_tag) = model_pack::run_active_model_if_loaded(img, hole_mask, excluded_donor) {
        return krm_tag;
    }

    match patchmatch::fill(img, hole_mask, excluded_donor) {
        Some(patchmatch::Method::PatchMatch) => "Rust · PatchMatch",
        Some(patchmatch::Method::Smooth) => "Rust · Interpolasi halus",
        None => "Invalid",
    }
}

// ---------------------------------------------------------------------------
// Android JNI exports (compiled only for target_os = "android")
// ---------------------------------------------------------------------------
#[cfg(target_os = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JByteArray, JClass, JIntArray, JString};
    use jni::sys::{jboolean, jint, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;
    use std::sync::{Mutex, OnceLock};

    static LAST_TAG: OnceLock<Mutex<&'static str>> = OnceLock::new();

    fn set_last_tag(tag: &'static str) {
        if let Ok(mut g) = LAST_TAG.get_or_init(|| Mutex::new("Rust · PatchMatch")).lock() {
            *g = tag;
        }
    }

    fn get_last_tag() -> &'static str {
        LAST_TAG
            .get_or_init(|| Mutex::new("Rust · PatchMatch"))
            .lock()
            .map(|g| *g)
            .unwrap_or("Rust · PatchMatch")
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeEngineName<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string("KromaRemove Rust v0.3 (PatchMatch + Harmonic Fill)")
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLastEngineTag<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string(get_last_tag())
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLoadModelPack<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        path: JString<'local>,
    ) -> jboolean {
        if path.is_null() {
            return JNI_FALSE;
        }
        let Ok(java_path) = env.get_string(&path) else {
            return JNI_FALSE;
        };
        let path_str: String = java_path.into();
        if model_pack::load_active_model_from_path(&path_str).is_ok() {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeClearModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) {
        model_pack::clear_active_model();
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeHasModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jboolean {
        if model_pack::has_active_model() { JNI_TRUE } else { JNI_FALSE }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeInpaintRoi<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
        pixels_arr: JIntArray<'local>,
        width: jint,
        height: jint,
        hole_arr: JByteArray<'local>,
        excluded_arr: JByteArray<'local>,
        _feather_px: jint,
    ) -> jboolean {
        if width <= 0
            || height <= 0
            || pixels_arr.is_null()
            || hole_arr.is_null()
            || excluded_arr.is_null()
        {
            return JNI_FALSE;
        }
        let w = width as usize;
        let h = height as usize;
        let Some(n) = w.checked_mul(h) else {
            return JNI_FALSE;
        };

        let Ok(px_len) = env.get_array_length(&pixels_arr) else { return JNI_FALSE };
        let Ok(hole_len) = env.get_array_length(&hole_arr) else { return JNI_FALSE };
        let Ok(ex_len) = env.get_array_length(&excluded_arr) else { return JNI_FALSE };
        if (px_len as usize) < n || (hole_len as usize) < n || (ex_len as usize) < n {
            return JNI_FALSE;
        }

        let mut argb = vec![0i32; n];
        if env.get_int_array_region(&pixels_arr, 0, &mut argb).is_err() {
            return JNI_FALSE;
        }
        let mut hole_bytes = vec![0i8; n];
        if env.get_byte_array_region(&hole_arr, 0, &mut hole_bytes).is_err() {
            return JNI_FALSE;
        }
        let mut ex_bytes = vec![0i8; n];
        if env.get_byte_array_region(&excluded_arr, 0, &mut ex_bytes).is_err() {
            return JNI_FALSE;
        }

        let inv255 = 1.0f32 / 255.0f32;
        let mut img = ImageRgba::new(w, h, 0.0);
        let mut hole = vec![false; n];
        let mut excluded = vec![false; n];

        for i in 0..n {
            let c = argb[i] as u32;
            let p = i * 4;
            img.data[p] = ((c >> 16) & 0xFF) as f32 * inv255;
            img.data[p + 1] = ((c >> 8) & 0xFF) as f32 * inv255;
            img.data[p + 2] = (c & 0xFF) as f32 * inv255;
            img.data[p + 3] = ((c >> 24) & 0xFF) as f32 * inv255;
            hole[i] = hole_bytes[i] != 0;
            excluded[i] = ex_bytes[i] != 0;
        }

        let tag = inpaint_roi(&mut img, &hole, &excluded, None);
        if tag == "Invalid" {
            return JNI_FALSE; // Kotlin falls back to its own engine.
        }
        set_last_tag(tag);

        for i in 0..n {
            if !hole[i] {
                continue;
            }
            let p = i * 4;
            let a = (clamp01(img.data[p + 3]) * 255.0) as u32;
            let r = (clamp01(img.data[p]) * 255.0) as u32;
            let g = (clamp01(img.data[p + 1]) * 255.0) as u32;
            let b = (clamp01(img.data[p + 2]) * 255.0) as u32;
            argb[i] = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
        }

        if env.set_int_array_region(&pixels_arr, 0, &argb).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    }
}

// ---------------------------------------------------------------------------
// Host unit tests (`cargo test`)
// ---------------------------------------------------------------------------
#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn inpaint_reconstructs_solid_background_and_preserves_unmasked_pixels() {
        let w = 64usize;
        let h = 64usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        // Fill clean sky blue background + dark red object in the center
        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_obj = (24..40).contains(&x) && (24..40).contains(&y);
                if in_obj {
                    img.data[p] = 0.9;
                    img.data[p + 1] = 0.1;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.25;
                    img.data[p + 1] = 0.55;
                    img.data[p + 2] = 0.85;
                }
            }
        }

        let tag = inpaint_roi(&mut img, &hole, &excluded, None);
        assert!(
            tag == "Rust · Interpolasi halus",
            "unexpected tag: {}",
            tag
        );

        // Center pixel should closely match sky blue background instead of red
        let cp = img.idx(32, 32);
        assert!((img.data[cp] - 0.25).abs() < 0.08, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.08, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.85).abs() < 0.08, "B was {}", img.data[cp + 2]);

        // Unmasked corner must stay untouched
        let corner = img.idx(2, 2);
        assert!((img.data[corner] - 0.25).abs() < 1e-4);
        assert!((img.data[corner + 2] - 0.85).abs() < 1e-4);
    }

    #[test]
    fn empty_hole_is_noop() {
        let mut img = ImageRgba::new(16, 16, 0.5);
        let hole = vec![false; 256];
        let excluded = vec![false; 256];
        assert_eq!(inpaint_roi(&mut img, &hole, &excluded, None), "Noop");
    }

    #[test]
    fn optional_neural_backend_hook_is_invoked() {
        struct MockNeural;
        impl NeuralInpaintBackend for MockNeural {
            fn name(&self) -> &'static str { "Neural Mock" }
            fn is_available(&self) -> bool { true }
            fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], _ex: &[bool]) -> bool {
                for (i, &h) in hole_mask.iter().enumerate() {
                    if h {
                        image.data[i * 4] = 0.2;
                        image.data[i * 4 + 1] = 0.8;
                        image.data[i * 4 + 2] = 0.3;
                    }
                }
                true
            }
        }
        let mut img = ImageRgba::new(20, 20, 1.0);
        let mut hole = vec![false; 400];
        hole[210] = true;
        let excluded = vec![false; 400];
        let tag = inpaint_roi(&mut img, &hole, &excluded, Some(&MockNeural));
        assert_eq!(tag, "Neural Mock");
        assert!((img.data[210 * 4 + 1] - 0.8).abs() < 0.05);
    }

    #[test]
    fn large_hole_on_gradient_has_zero_speckles() {
        let w = 80usize;
        let h = 80usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_hole = (23..57).contains(&x) && (23..57).contains(&y);
                if in_hole {
                    // Bright high-contrast garbage object
                    img.data[p] = if (x + y) % 2 == 0 { 1.0 } else { 0.0 };
                    img.data[p + 1] = 0.0;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.2 + 0.6 * (x as f32 / (w - 1) as f32);
                    img.data[p + 1] = 0.3 + 0.5 * (y as f32 / (h - 1) as f32);
                    img.data[p + 2] = 0.7;
                }
            }
        }

        let _tag = inpaint_roi(&mut img, &hole, &excluded, None);

        // Verify zero salt-and-pepper speckles: adjacent pixels inside the hole vary smoothly
        let mut max_adj_diff = 0.0f32;
        for y in 25..55 {
            for x in 25..55 {
                let p = img.idx(x, y);
                let pr = img.idx(x + 1, y);
                let pd = img.idx(x, y + 1);
                for ch in 0..3 {
                    let dx = (img.data[p + ch] - img.data[pr + ch]).abs();
                    let dy = (img.data[p + ch] - img.data[pd + ch]).abs();
                    if dx > max_adj_diff { max_adj_diff = dx; }
                    if dy > max_adj_diff { max_adj_diff = dy; }
                }
            }
        }
        assert!(max_adj_diff < 0.09, "detected speckle jump: {}", max_adj_diff);

        // Center pixel must match underlying gradient (~0.5, ~0.55, 0.7)
        let cp = img.idx(40, 40);
        assert!((img.data[cp] - 0.5).abs() < 0.15, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.15, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.7).abs() < 0.12, "B was {}", img.data[cp + 2]);
    }
}
