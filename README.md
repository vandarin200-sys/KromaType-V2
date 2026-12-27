# KromaType V2

Android creative studio for text, typography, image editing, and Photoshop-compatible asset workflows.

## Build

```powershell
java -classpath "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain assembleDebug
```

## Local retouch engine

Remove and Content-Aware Fill run fully offline. The Android UI keeps brush input and mask state in Kotlin; the native Rust engine picks a method per region: gradient-preserving harmonic interpolation for smooth or hairline areas, and multi-scale PatchMatch with patch voting for texture, screentone and line art. If the Rust library is unavailable, the app uses its Kotlin reconstruction fallback.

For generative fill, the GitHub Actions build bundles the [LaMa ONNX model](https://huggingface.co/Carve/LaMa-ONNX) (Apache-2.0, about 208 MB) and runs it on the device with ONNX Runtime. Masks of 256 pixels or more use LaMa; smaller ones, devices with too little free memory, and builds without the model use the Rust engine. For a local build, place `lama_fp32.onnx` in `app/src/main/assets/models/`. LaMa works at 512x512, so very large areas come out softer, and its results are a plausible guess, not the original art. A loader for the app's `KRM1` model-pack format also exists, but no weights for it are included.

Remove strokes and selection-based fills process a cropped region with surrounding context, then composite the result onto a copy of the original-size bitmap. The source bitmap remains unchanged until the edited result is committed through document history. The legacy C++ target remains disabled by default; Rust is the active native retouch implementation.

## Repository

Source: https://github.com/vandarin200-sys/KromaType-V2