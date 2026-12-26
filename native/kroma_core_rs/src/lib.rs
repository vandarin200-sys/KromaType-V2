//! Unified native Rust core engine for KromaType V2.
//! Replaces legacy C++20 `app/src/main/cpp/kroma_native.cpp` and centralizes pure
//! compute engines (blending, color grading, studio filters, retouch geometry,
//! brush stabilizer, PSD binary/PackBits/DiffValidator, and TypeR-inspired script parsing).

pub mod adjust;
pub mod blend;
pub mod brush;
pub mod filters;
pub mod psd_bin;
pub mod retouch;
pub mod text_script;

#[cfg(target_os = "android")]
mod jni_bridge;

/// Returns the human-readable engine identifier surfaced in Android UI diagnostics.
pub fn engine_version() -> &'static str {
    "KromaCore Rust v1.0"
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_identifies_rust_core() {
        assert!(engine_version().contains("Rust"));
    }
}
