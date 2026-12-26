# KromaType V2 Tool Parity Matrix & Mobile Compute Architecture

Every tool maps 1-to-1 to a recordable `ActionCommand` (`include/kroma/tool_registry.hpp`) so touch/stylus operations can be undone per-stroke and replayed via `.atn` IR.

## Parity & Compute Table

| Kategori | Tool | Target | Metode Komputasi | ATN Event | Kontrol Sub-Bar Mobile | Batasan Akurasi / Catatan |
|---|---|---|---|---|---|---|
| Selection | Rect / Elliptical Marquee | **v1** | GPU SDF Mask Shader | `setd` | Combine, Feather, Aspect | 100% eksak terhadap Photoshop |
| Selection | Lasso / Polygonal Lasso | **v1** | CPU Scanline Raster + GPU Feather | `setd` | Combine, Feather, Close | Offset loupe mencegah titik tertutup jari |
| Selection | Magnetic Lasso | **v2** | Edge-Gradient Cost Graph (Sobel + Dijkstra) | `setd` | Contrast, Width | Sensitif terhadap noise ISO tinggi |
| Selection | Quick Selection | **v2** | Superpixel / Graph-Cut Brush | `smartBrushWorkspace` | Size, Tolerance, Sample All | Heuristik tepi rambut halus |
| Selection | Object / Subject Mask Hook | **v2** | Tier 2 On-Device NPU (CoreML / LiteRT) | `autoCutout` | Refine, Expand | Membutuhkan post-refine manual di kontras rendah |
| Selection | Refine Edge / Feather | **v1** | Separable Gaussian + Smoothstep Shader | `Fthr` | Feather, Shift Edge | Alpha rambut kompleks butuh matting pass terpisah |
| Selection | Quick Mask Toggle | **v1** | GPU Red Translucent Overlay Pass | `QckM` | Reveal/Hide, Opacity | 100% eksak |
| Painting | Brush / Pencil / Eraser | **v1** | ABR Evaluator + Premul Stroke Buffer | `Brs `/`Pncl`/`Ersr` | Size, Hardness, Flow, Opacity | `flow` akumulatif dibatasi ceiling `opacity` |
| Painting | Mixer Brush | **v2** | Ping-pong Wet Pickup Shader | `MxrB` | Wetness, Load, Mix | Tidak meniru 100% bristle 3D desktop |
| Painting | Color Replacement | **v1** | HSL Hue/Color Blend Shader | `ClrR` | Tolerance, Mode | 100% eksak di linear/sRGB match |
| Retouch | Clone Stamp (Aligned/Non) | **v1** | GPU Source Offset + Feather Composite | `ClnS` | Source Lock, Sample All, Hardness | Offset loupe + reticle terkunci |
| Retouch | Red Eye Removal | **v1** | Red-Chroma Desaturate Local Mask | `RdEy` | Pupil Size, Darken | Eksak untuk pupil reflektif standar |
| Retouch | Spot Healing / Healing Brush | **v1/v2** | PatchMatch + Poisson Seamless Blend | `SptH`/`HlBr` | Mode, Source Lock, Hardness | Poisson menyelesaikan seam pencahayaan |
| Retouch | Patch Tool | **v2** | Polygon Translate + Jacobi Poisson | `Ptch` | Source/Dest, Diffusion | Bekerja pada ROI tile ≤ 512px |
| Retouch | Content-Aware / Remove Tool | **v1/v2** | T1 PatchMatch → T2 NPU → T3 Hybrid Opt-In | `Fl  `/`removeObject` | Tier, Feather, Show Mask | Tekstur repetitif T1 cepat; objek semantik kompleks butuh T2 NPU |
| Vector | Pen / Curvature Pen / Shape | **v1/v2** | Cubic Bézier + GPU MSDF / Boolean Ops | `Mk  ` | Bool Op, Stroke/Fill | Boolean kompleks disederhanakan ke path flattening |
| Vector | Type Tool | **v2 (FBK)** | HarfBuzz/System Fallback + Cache | `TySh` | Font, Size, Baseline | Glyph Adobe Type Engine tidak identik 1:1 (ditandai `FBK`) |
| Transform | Free Transform | **v1** | GPU Homography Matrix Pass | `Trnf` | Lock Ratio, Reset | 100% eksak bilinear/bicubic |
| Transform | Perspective / Warp Mesh | **v2** | Grid Mesh Bicubic Vertex/Frag Shader | `perspectiveWarpTransform` | Grid 4×4, Snap | Interpolasi di dalam sel non-trivial |
| Transform | Puppet Warp Ready | **v3 (FBK)** | Delaunay ARAP Mesh Solver (IR siap) | `puppetWarp` | Pin Lock, Rigid | Read-only fallback pada v1/v2 |
| Nav/Sample | Eyedropper / Color Sampler | **v1** | GPU Pixel Readback + Floating Loupe | `Smpl`/`CSmp` | 1×1 / 3×3 / 5×5 / 11×11 | 100% eksak + readout tabular HEX/RGB |
| Nav/Sample | Ruler / Zoom / Hand | **v1** | Viewport Matrix + Snap-to-Pixel Grid | `Rlr `/`Zoom`/`Hand` | Snap, Fit, 100% | Grid hairline otomatis aktif saat zoom ≥ 6× |

## Arsitektur 3-Tier Remove & Inpainting Engine

1. **Tier 1 — Offline / Zero-Latency (`patch_remove_engine.cpp`)**:
   - Multi-scale PatchMatch NNF propagation + random search di dalam ROI tile (default cap `512×512` untuk melindungi RAM mobile).
   - Mask dilation & separable feathering → local YCbCr luminance/chrominance transfer → iterative Jacobi Poisson seamless cloning.
2. **Tier 2 — On-Device NPU (`IOnDeviceInpaintBackend`)**:
   - Interface abstrak untuk CoreML (iOS) / LiteRT-NNAPI-QNN (Android).
   - Input dipotong ke tile tumpang tindih dengan overlap feather mask + histogram harmonization untuk meniadakan batas kotak (tile seam).
3. **Tier 3 — Hybrid / Cloud Opt-In**:
   - Dilarang melakukan upload diam-diam (`cloudConsentGranted == false` otomatis jatuh kembali ke Tier 1 lokal).
   - Saat aktif, UI wajib menampilkan indikator privasi, ukuran tile (px), dan status koneksi.
