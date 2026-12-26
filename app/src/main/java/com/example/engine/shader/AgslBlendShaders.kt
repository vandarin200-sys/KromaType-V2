package com.example.engine.shader

import com.example.engine.model.BlendMode

/**
 * Production AGSL (Android Graphics Shading Language, API 33+ Skia RuntimeShader)
 * definitions matching Adobe PDF 1.7 / W3C Compositing & Blending formulas.
 * Shown live in the Inspector Shader View and executed by AGSL when hardware
 * shaders are requested on API 33+.
 */
object AgslBlendShaders {

    val BLEND_COMPOSITE_AGSL: String = """
        uniform shader backdrop;
        uniform shader source;
        uniform float opacity;
        uniform int mode; // 0=norm, 1=mul, 2=scrn, 3=over, 4=sLit, 5=hLit, 6=diff, 7=div, 8=idiv

        half lum(half3 c) { return dot(c, half3(0.299, 0.587, 0.114)); }

        half3 blendChannel(half3 cb, half3 cs, int m) {
            if (m == 1) return cb * cs;                                  // Multiply
            if (m == 2) return cb + cs - (cb * cs);                      // Screen
            if (m == 3) return mix(2.0*cb*cs, 1.0 - 2.0*(1.0-cb)*(1.0-cs), step(0.5, cb)); // Overlay
            if (m == 4) {                                                // Soft Light (W3C)
                half3 d = mix(((16.0*cb - 12.0)*cb + 4.0)*cb, sqrt(max(cb, half3(0.0))), step(0.25, cb));
                return mix(cb - (1.0 - 2.0*cs)*cb*(1.0 - cb), cb + (2.0*cs - 1.0)*(d - cb), step(0.5, cs));
            }
            if (m == 5) return mix(2.0*cb*cs, 1.0 - 2.0*(1.0-cb)*(1.0-cs), step(0.5, cs)); // Hard Light
            if (m == 6) return abs(cb - cs);                             // Difference
            if (m == 7) return min(half3(1.0), cb / max(half3(0.001), 1.0 - cs)); // Color Dodge
            if (m == 8) return 1.0 - min(half3(1.0), (1.0 - cb) / max(half3(0.001), cs)); // Color Burn
            return cs;
        }

        half4 main(float2 fragCoord) {
            half4 bg = backdrop.eval(fragCoord);
            half4 fg = source.eval(fragCoord);
            half a = fg.a * half(opacity);
            half3 blended = blendChannel(bg.rgb, fg.rgb, mode);
            half3 outRgb = mix(bg.rgb, blended, a);
            return half4(clamp(outRgb, 0.0, 1.0), max(bg.a, a));
        }
    """.trimIndent()

    val COLOR_GRADE_AGSL: String = """
        uniform shader inputImage;
        uniform float exposure;
        uniform float contrast;
        uniform float saturation;
        uniform float temperature;
        uniform float vignette;

        half4 main(float2 fragCoord) {
            half4 c = inputImage.eval(fragCoord);
            half3 rgb = c.rgb * exp2(half(exposure));
            rgb = (rgb - 0.5) * (1.0 + half(contrast)) + 0.5;
            rgb.r += half(temperature) * 0.08;
            rgb.b -= half(temperature) * 0.08;
            half l = dot(rgb, half3(0.2126, 0.7152, 0.0722));
            rgb = mix(half3(l), rgb, 1.0 + half(saturation));
            return half4(clamp(rgb, 0.0, 1.0), c.a);
        }
    """.trimIndent()

    fun agslModeIndex(mode: BlendMode): Int = when (mode) {
        BlendMode.NORMAL, BlendMode.PASS_THROUGH, BlendMode.DISSOLVE -> 0
        BlendMode.MULTIPLY -> 1
        BlendMode.SCREEN -> 2
        BlendMode.OVERLAY -> 3
        BlendMode.SOFT_LIGHT -> 4
        BlendMode.HARD_LIGHT -> 5
        BlendMode.DIFFERENCE -> 6
        BlendMode.COLOR_DODGE -> 7
        BlendMode.COLOR_BURN -> 8
        else -> 0
    }
}
