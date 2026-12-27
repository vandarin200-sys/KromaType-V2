# KromaType V2

Android creative studio for text, typography, image editing, and Photoshop-compatible asset workflows.

## Build

```powershell
java -classpath "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain assembleDebug
```

## Local retouch engine

Remove and Content-Aware Fill run fully offline. The Android UI keeps brush input and mask state in Kotlin; the native Rust engine picks a method per region: gradient-preserving harmonic interpolation for smooth or hairline areas, and multi-scale PatchMatch with patch voting for texture, screentone and line art. If the Rust library is unavailable, the app uses its Kotlin reconstruction fallback.

No pretrained neural model (LaMa, MAT, ZITS) or ONNX/NCNN runtime is bundled, so large regions that need invented content (faces, objects) may need manual cleanup. A native loader for the app's `KRM1` model-pack format exists, but this repository does not include weights or a model-pack installer.

Remove strokes and selection-based fills process a cropped region with surrounding context, then composite the result onto a copy of the original-size bitmap. The source bitmap remains unchanged until the edited result is committed through document history. The legacy C++ target remains disabled by default; Rust is the active native retouch implementation.

## Repository

Source: https://github.com/vandarin200-sys/KromaType-V2