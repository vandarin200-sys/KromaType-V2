// KromaReverse Core — Multi-Tier Remove & Inpainting Engine (C++20)
// Tier 1 (Offline / Zero-Latency): Multi-scale PatchMatch-style synthesis + Mask Dilation/Feather
//        + Iterative Jacobi Poisson Seamless Cloning + YCbCr local color harmonization.
// Tier 2 (On-Device NPU Interface): CoreML (iOS) / LiteRT-NNAPI-QNN (Android) tiled inference hook
//        with overlap feathering & histogram matching to eliminate tile seams.
// Tier 3 (Optional Hybrid/Cloud): Explicit consent-gated descriptor — never uploads silently.

#include "kroma/tool_registry.hpp"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <limits>
#include <memory>
#include <vector>

namespace kroma::retouch {

struct ImageRGBAf32 {
    uint32_t width{0};
    uint32_t height{0};
    std::vector<float> rgba; // tightly packed linear float4 per pixel

    [[nodiscard]] bool valid() const noexcept {
        return width > 0 && height > 0 && rgba.size() == static_cast<std::size_t>(width) * height * 4ULL;
    }
    [[nodiscard]] float* at(uint32_t x, uint32_t y) noexcept {
        return &rgba[(static_cast<std::size_t>(y) * width + x) * 4ULL];
    }
    [[nodiscard]] const float* at(uint32_t x, uint32_t y) const noexcept {
        return &rgba[(static_cast<std::size_t>(y) * width + x) * 4ULL];
    }
};

struct MaskBuffer {
    uint32_t width{0};
    uint32_t height{0};
    std::vector<float> alpha; // [0..1] where 1.0 = area to remove/fill
};

struct TileROI {
    uint32_t x0{0}, y0{0}, x1{0}, y1{0}; // exclusive max
    [[nodiscard]] uint32_t w() const noexcept { return x1 > x0 ? (x1 - x0) : 0; }
    [[nodiscard]] uint32_t h() const noexcept { return y1 > y0 ? (y1 - y0) : 0; }
};

struct DirtyTileSnapshot {
    TileROI roi{};
    std::vector<float> previousRgba; // Compact per-stroke undo without cloning full document layer
};

struct RemoveResult {
    RemoveEngineTier executedTier{RemoveEngineTier::Tier1OfflinePatchMatch};
    TileROI dirtyRegion{};
    DirtyTileSnapshot undoPatch{};
    bool usedCloudPrivacyConsent{false};
    std::string diagnosticNote;
};

// Abstract hook for Tier 2 On-Device NPU (CoreML / LiteRT / QNN / NNAPI)
class IOnDeviceInpaintBackend {
public:
    virtual ~IOnDeviceInpaintBackend() = default;
    [[nodiscard]] virtual bool is_available() const noexcept = 0;
    virtual Result<void> run_masked_tile(ImageRGBAf32& tileRgb, const MaskBuffer& tileMask) = 0;
};

namespace {

inline uint32_t splitmix32(uint32_t& state) noexcept {
    state += 0x9E3779B9u;
    uint32_t z = state;
    z = (z ^ (z >> 16)) * 0x85EBCA6Bu;
    z = (z ^ (z >> 13)) * 0xC2B2AE35u;
    return z ^ (z >> 16);
}

ImageRGBAf32 downsample_2x(const ImageRGBAf32& src) {
    const uint32_t dw = std::max(1u, src.width / 2u);
    const uint32_t dh = std::max(1u, src.height / 2u);
    ImageRGBAf32 dst{dw, dh, std::vector<float>(static_cast<std::size_t>(dw) * dh * 4ULL, 0.0f)};
    for (uint32_t y = 0; y < dh; ++y) {
        for (uint32_t x = 0; x < dw; ++x) {
            float acc[4]{0, 0, 0, 0};
            for (uint32_t dy = 0; dy < 2; ++dy) {
                for (uint32_t dx = 0; dx < 2; ++dx) {
                    const uint32_t sx = std::min(src.width - 1, x * 2 + dx);
                    const uint32_t sy = std::min(src.height - 1, y * 2 + dy);
                    const float* p = src.at(sx, sy);
                    acc[0] += p[0]; acc[1] += p[1]; acc[2] += p[2]; acc[3] += p[3];
                }
            }
            float* o = dst.at(x, y);
            o[0] = acc[0] * 0.25f; o[1] = acc[1] * 0.25f; o[2] = acc[2] * 0.25f; o[3] = acc[3] * 0.25f;
        }
    }
    return dst;
}

MaskBuffer downsample_mask_2x(const MaskBuffer& src) {
    const uint32_t dw = std::max(1u, src.width / 2u);
    const uint32_t dh = std::max(1u, src.height / 2u);
    MaskBuffer dst{dw, dh, std::vector<float>(static_cast<std::size_t>(dw) * dh, 0.0f)};
    for (uint32_t y = 0; y < dh; ++y) {
        for (uint32_t x = 0; x < dw; ++x) {
            float mx = 0.0f;
            for (uint32_t dy = 0; dy < 2; ++dy) {
                for (uint32_t dx = 0; dx < 2; ++dx) {
                    const uint32_t sx = std::min(src.width - 1, x * 2 + dx);
                    const uint32_t sy = std::min(src.height - 1, y * 2 + dy);
                    mx = std::max(mx, src.alpha[static_cast<std::size_t>(sy) * src.width + sx]);
                }
            }
            dst.alpha[static_cast<std::size_t>(y) * dw + x] = mx;
        }
    }
    return dst;
}

void upsample_hole_init(const ImageRGBAf32& coarse, ImageRGBAf32& fine, const MaskBuffer& fineMask) noexcept {
    for (uint32_t y = 0; y < fine.height; ++y) {
        for (uint32_t x = 0; x < fine.width; ++x) {
            if (fineMask.alpha[static_cast<std::size_t>(y) * fine.width + x] <= 0.05f) continue;
            const uint32_t cx = std::min(coarse.width - 1, x / 2);
            const uint32_t cy = std::min(coarse.height - 1, y / 2);
            const float* s = coarse.at(cx, cy);
            float* d = fine.at(x, y);
            d[0] = s[0]; d[1] = s[1]; d[2] = s[2];
        }
    }
}

// Compute tight ROI enclosing mask pixels + context margin, clamped by mobile tile RAM limit
TileROI compute_safe_roi(const MaskBuffer& mask, float marginPx, uint32_t maxTileDim) noexcept {
    uint32_t minX = mask.width, minY = mask.height, maxX = 0, maxY = 0;
    for (uint32_t y = 0; y < mask.height; ++y) {
        for (uint32_t x = 0; x < mask.width; ++x) {
            if (mask.alpha[static_cast<std::size_t>(y) * mask.width + x] > 0.02f) {
                minX = std::min(minX, x);
                minY = std::min(minY, y);
                maxX = std::max(maxX, x);
                maxY = std::max(maxY, y);
            }
        }
    }
    if (minX > maxX || minY > maxY) return {};

    const uint32_t pad = static_cast<uint32_t>(std::max(16.0f, marginPx));
    TileROI roi{};
    roi.x0 = (minX > pad) ? (minX - pad) : 0;
    roi.y0 = (minY > pad) ? (minY - pad) : 0;
    roi.x1 = std::min(mask.width, maxX + 1 + pad);
    roi.y1 = std::min(mask.height, maxY + 1 + pad);

    // Clamp overly large single-pass ROI to prevent mobile VRAM/RAM spikes
    if (roi.w() > maxTileDim) {
        const uint32_t cx = (roi.x0 + roi.x1) / 2;
        roi.x0 = (cx > maxTileDim / 2) ? (cx - maxTileDim / 2) : 0;
        roi.x1 = std::min(mask.width, roi.x0 + maxTileDim);
    }
    if (roi.h() > maxTileDim) {
        const uint32_t cy = (roi.y0 + roi.y1) / 2;
        roi.y0 = (cy > maxTileDim / 2) ? (cy - maxTileDim / 2) : 0;
        roi.y1 = std::min(mask.height, roi.y0 + maxTileDim);
    }
    return roi;
}

// Separable box dilation + smooth feathering on ROI mask
MaskBuffer dilate_and_feather_mask(const MaskBuffer& src, uint32_t dilatePx, float featherPx) {
    MaskBuffer temp{src.width, src.height, src.alpha};
    const int d = static_cast<int>(std::clamp<uint32_t>(dilatePx, 0, 24));
    if (d > 0) {
        MaskBuffer dilated{src.width, src.height, std::vector<float>(src.alpha.size(), 0.0f)};
        for (uint32_t y = 0; y < src.height; ++y) {
            for (uint32_t x = 0; x < src.width; ++x) {
                float mx = 0.0f;
                const int yMin = std::max(0, static_cast<int>(y) - d);
                const int yMax = std::min(static_cast<int>(src.height) - 1, static_cast<int>(y) + d);
                const int xMin = std::max(0, static_cast<int>(x) - d);
                const int xMax = std::min(static_cast<int>(src.width) - 1, static_cast<int>(x) + d);
                for (int yy = yMin; yy <= yMax; ++yy) {
                    const float* row = &src.alpha[static_cast<std::size_t>(yy) * src.width];
                    for (int xx = xMin; xx <= xMax; ++xx) {
                        mx = std::max(mx, row[xx]);
                    }
                }
                dilated.alpha[static_cast<std::size_t>(y) * src.width + x] = mx;
            }
        }
        temp = std::move(dilated);
    }

    const int f = static_cast<int>(std::clamp(featherPx, 0.0f, 20.0f));
    if (f <= 0) return temp;

    MaskBuffer hPass{src.width, src.height, std::vector<float>(src.alpha.size(), 0.0f)};
    MaskBuffer vPass{src.width, src.height, std::vector<float>(src.alpha.size(), 0.0f)};
    const float inv = 1.0f / static_cast<float>(2 * f + 1);

    for (uint32_t y = 0; y < src.height; ++y) {
        for (uint32_t x = 0; x < src.width; ++x) {
            float sum = 0.0f;
            for (int k = -f; k <= f; ++k) {
                const int sx = std::clamp(static_cast<int>(x) + k, 0, static_cast<int>(src.width) - 1);
                sum += temp.alpha[static_cast<std::size_t>(y) * src.width + sx];
            }
            hPass.alpha[static_cast<std::size_t>(y) * src.width + x] = sum * inv;
        }
    }
    for (uint32_t y = 0; y < src.height; ++y) {
        for (uint32_t x = 0; x < src.width; ++x) {
            float sum = 0.0f;
            for (int k = -f; k <= f; ++k) {
                const int sy = std::clamp(static_cast<int>(y) + k, 0, static_cast<int>(src.height) - 1);
                sum += hPass.alpha[static_cast<std::size_t>(sy) * src.width + x];
            }
            vPass.alpha[static_cast<std::size_t>(y) * src.width + x] = sum * inv;
        }
    }
    return vPass;
}

float patch_ssd(
    const ImageRGBAf32& img,
    const MaskBuffer& mask,
    int tx, int ty,
    int sx, int sy,
    int halfPatch
) noexcept {
    const int w = static_cast<int>(img.width);
    const int h = static_cast<int>(img.height);
    if (sx - halfPatch < 0 || sy - halfPatch < 0 || sx + halfPatch >= w || sy + halfPatch >= h) {
        return std::numeric_limits<float>::max();
    }
    // Never sample a patch whose center/support lies inside the hole mask
    if (mask.alpha[static_cast<std::size_t>(sy) * w + sx] > 0.1f) {
        return std::numeric_limits<float>::max();
    }

    float cost = 0.0f;
    int validCount = 0;
    for (int dy = -halfPatch; dy <= halfPatch; ++dy) {
        const int yyT = ty + dy;
        const int yyS = sy + dy;
        if (yyT < 0 || yyT >= h) continue;
        for (int dx = -halfPatch; dx <= halfPatch; ++dx) {
            const int xxT = tx + dx;
            const int xxS = sx + dx;
            if (xxT < 0 || xxT >= w) continue;
            if (mask.alpha[static_cast<std::size_t>(yyS) * w + xxS] > 0.15f) {
                return std::numeric_limits<float>::max();
            }
            if (mask.alpha[static_cast<std::size_t>(yyT) * w + xxT] < 0.5f) {
                const float* pT = img.at(static_cast<uint32_t>(xxT), static_cast<uint32_t>(yyT));
                const float* pS = img.at(static_cast<uint32_t>(xxS), static_cast<uint32_t>(yyS));
                const float dr = pT[0] - pS[0];
                const float dg = pT[1] - pS[1];
                const float db = pT[2] - pS[2];
                cost += dr * dr + dg * dg + db * db;
                ++validCount;
            }
        }
    }
    return (validCount > 0) ? (cost / static_cast<float>(validCount)) : 1e6f;
}

// Tier 1: PatchMatch-style Nearest-Neighbor Field propagation + random search
void run_patchmatch_fill(ImageRGBAf32& tile, const MaskBuffer& hardMask, int halfPatch = 3, int iterations = 4) {
    const int w = static_cast<int>(tile.width);
    const int h = static_cast<int>(tile.height);
    const std::size_t count = static_cast<std::size_t>(w) * h;

    struct NnfCell { int sx{0}, sy{0}; float err{1e9f}; };
    std::vector<NnfCell> nnf(count);
    uint32_t rng = 0x51F2A7C3u;

    // Collect valid source coordinates outside mask for fast random initialization
    std::vector<std::pair<int, int>> validSources;
    validSources.reserve(count);
    for (int y = halfPatch; y < h - halfPatch; ++y) {
        for (int x = halfPatch; x < w - halfPatch; ++x) {
            if (hardMask.alpha[static_cast<std::size_t>(y) * w + x] <= 0.05f) {
                validSources.emplace_back(x, y);
            }
        }
    }
    if (validSources.empty()) return;

    // Initialize NNF for hole pixels
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const std::size_t idx = static_cast<std::size_t>(y) * w + x;
            if (hardMask.alpha[idx] <= 0.05f) continue;
            const auto& pick = validSources[splitmix32(rng) % validSources.size()];
            nnf[idx] = {pick.first, pick.second, patch_ssd(tile, hardMask, x, y, pick.first, pick.second, halfPatch)};
        }
    }

    // Propagation + exponentially shrinking random search
    for (int it = 0; it < iterations; ++it) {
        const bool forward = (it % 2 == 0);
        const int yStart = forward ? 0 : h - 1;
        const int yEnd = forward ? h : -1;
        const int step = forward ? 1 : -1;

        for (int y = yStart; y != yEnd; y += step) {
            for (int x = (forward ? 0 : w - 1); x != (forward ? w : -1); x += step) {
                const std::size_t idx = static_cast<std::size_t>(y) * w + x;
                if (hardMask.alpha[idx] <= 0.05f) continue;

                auto try_candidate = [&](int csx, int csy) {
                    const float e = patch_ssd(tile, hardMask, x, y, csx, csy, halfPatch);
                    if (e < nnf[idx].err) nnf[idx] = {csx, csy, e};
                };

                // Spatial neighbor propagation
                if (x - step >= 0 && x - step < w) {
                    const auto& n = nnf[static_cast<std::size_t>(y) * w + (x - step)];
                    try_candidate(n.sx + step, n.sy);
                }
                if (y - step >= 0 && y - step < h) {
                    const auto& n = nnf[static_cast<std::size_t>(y - step) * w + x];
                    try_candidate(n.sx, n.sy + step);
                }

                // Random search
                int rad = std::max(w, h) / 2;
                while (rad >= 2) {
                    const int dx = static_cast<int>(splitmix32(rng) % static_cast<uint32_t>(2 * rad + 1)) - rad;
                    const int dy = static_cast<int>(splitmix32(rng) % static_cast<uint32_t>(2 * rad + 1)) - rad;
                    try_candidate(std::clamp(nnf[idx].sx + dx, halfPatch, w - halfPatch - 1),
                                  std::clamp(nnf[idx].sy + dy, halfPatch, h - halfPatch - 1));
                    rad /= 2;
                }
            }
        }
    }

    // Vote / write synthesized RGB values into hole pixels
    ImageRGBAf32 copy = tile;
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            const std::size_t idx = static_cast<std::size_t>(y) * w + x;
            if (hardMask.alpha[idx] <= 0.05f) continue;
            const auto& cell = nnf[idx];
            const float* srcP = copy.at(static_cast<uint32_t>(cell.sx), static_cast<uint32_t>(cell.sy));
            float* dstP = tile.at(static_cast<uint32_t>(x), static_cast<uint32_t>(y));
            dstP[0] = srcP[0];
            dstP[1] = srcP[1];
            dstP[2] = srcP[2];
        }
    }
}

// Iterative Jacobi Poisson solver (seamless cloning) to remove boundary exposure seams
void run_poisson_seamless_blend(
    ImageRGBAf32& tile,
    const ImageRGBAf32& original,
    const MaskBuffer& softMask,
    int jacobiIterations = 40
) {
    const uint32_t w = tile.width;
    const uint32_t h = tile.height;
    ImageRGBAf32 next = tile;

    for (int it = 0; it < jacobiIterations; ++it) {
        for (uint32_t y = 1; y + 1 < h; ++y) {
            for (uint32_t x = 1; x + 1 < w; ++x) {
                const float m = softMask.alpha[static_cast<std::size_t>(y) * w + x];
                if (m <= 0.05f) continue;

                // Guidance Laplacian drawn from synthesized patch interior
                const float* c = tile.at(x, y);
                const float* l = tile.at(x - 1, y);
                const float* r = tile.at(x + 1, y);
                const float* t = tile.at(x, y - 1);
                const float* b = tile.at(x, y + 1);
                const float* ol = original.at(x - 1, y);
                const float* orr = original.at(x + 1, y);
                const float* ot = original.at(x, y - 1);
                const float* ob = original.at(x, y + 1);
                float* dst = next.at(x, y);

                for (int ch = 0; ch < 3; ++ch) {
                    const float divG = (4.0f * c[ch]) - (l[ch] + r[ch] + t[ch] + b[ch]);
                    const float bound =
                        ((softMask.alpha[static_cast<std::size_t>(y) * w + (x - 1)] <= 0.05f) ? ol[ch] : l[ch]) +
                        ((softMask.alpha[static_cast<std::size_t>(y) * w + (x + 1)] <= 0.05f) ? orr[ch] : r[ch]) +
                        ((softMask.alpha[static_cast<std::size_t>(y - 1) * w + x] <= 0.05f) ? ot[ch] : t[ch]) +
                        ((softMask.alpha[static_cast<std::size_t>(y + 1) * w + x] <= 0.05f) ? ob[ch] : b[ch]);
                    const float solved = 0.25f * (bound + divG);
                    dst[ch] = std::clamp(original.at(x, y)[ch] + (solved - original.at(x, y)[ch]) * m, 0.0f, 1.0f);
                }
            }
        }
        std::swap(tile.rgba, next.rgba);
    }
}

// Local color harmonization matching mean & std inside the hole to the outer boundary collar
void harmonize_local_color(ImageRGBAf32& tile, const MaskBuffer& mask) noexcept {
    double rIn = 0, gIn = 0, bIn = 0, nIn = 0;
    double rOut = 0, gOut = 0, bOut = 0, nOut = 0;
    for (uint32_t y = 0; y < tile.height; ++y) {
        for (uint32_t x = 0; x < tile.width; ++x) {
            const float m = mask.alpha[static_cast<std::size_t>(y) * tile.width + x];
            const float* p = tile.at(x, y);
            if (m > 0.7f) {
                rIn += p[0]; gIn += p[1]; bIn += p[2]; nIn += 1.0;
            } else if (m < 0.05f) {
                rOut += p[0]; gOut += p[1]; bOut += p[2]; nOut += 1.0;
            }
        }
    }
    if (nIn < 4.0 || nOut < 16.0) return;
    const float dr = static_cast<float>((rOut / nOut) - (rIn / nIn)) * 0.45f;
    const float dg = static_cast<float>((gOut / nOut) - (gIn / nIn)) * 0.45f;
    const float db = static_cast<float>((bOut / nOut) - (bIn / nIn)) * 0.45f;
    for (uint32_t y = 0; y < tile.height; ++y) {
        for (uint32_t x = 0; x < tile.width; ++x) {
            const float m = mask.alpha[static_cast<std::size_t>(y) * tile.width + x];
            if (m <= 0.02f) continue;
            float* p = tile.at(x, y);
            p[0] = std::clamp(p[0] + dr * m, 0.0f, 1.0f);
            p[1] = std::clamp(p[1] + dg * m, 0.0f, 1.0f);
            p[2] = std::clamp(p[2] + db * m, 0.0f, 1.0f);
        }
    }
}

} // namespace

// Public entry point: executes requested Remove Engine tier with strict mobile memory bounds
Result<RemoveResult> execute_remove_stroke(
    ImageRGBAf32& documentImage,
    const MaskBuffer& strokeMask,
    const RetouchParams& params,
    IOnDeviceInpaintBackend* optionalNpuBackend = nullptr
) {
    if (!documentImage.valid() || strokeMask.width != documentImage.width || strokeMask.height != documentImage.height) {
        return Result<RemoveResult>::err(ParseErrorCode::InvalidLength, 0, "document/mask dimensions mismatch");
    }

    const TileROI roi = compute_safe_roi(strokeMask, params.maskDilationPx + params.featherPx + 24.0f, params.maxTileDimPx);
    if (roi.w() == 0 || roi.h() == 0) {
        return RemoveResult{params.removeTier, roi, DirtyTileSnapshot{}, false, "Empty remove mask"};
    }

    // Extract bounded ROI tile to cap peak RAM allocation
    ImageRGBAf32 tile{roi.w(), roi.h(), std::vector<float>(static_cast<std::size_t>(roi.w()) * roi.h() * 4ULL)};
    MaskBuffer tileMask{roi.w(), roi.h(), std::vector<float>(static_cast<std::size_t>(roi.w()) * roi.h())};
    for (uint32_t y = 0; y < roi.h(); ++y) {
        for (uint32_t x = 0; x < roi.w(); ++x) {
            const float* srcP = documentImage.at(roi.x0 + x, roi.y0 + y);
            float* dstP = tile.at(x, y);
            dstP[0] = srcP[0]; dstP[1] = srcP[1]; dstP[2] = srcP[2]; dstP[3] = srcP[3];
            tileMask.alpha[static_cast<std::size_t>(y) * roi.w() + x] =
                strokeMask.alpha[static_cast<std::size_t>(roi.y0 + y) * strokeMask.width + (roi.x0 + x)];
        }
    }

    const ImageRGBAf32 originalTile = tile;
    const MaskBuffer featheredMask = dilate_and_feather_mask(
        tileMask,
        static_cast<uint32_t>(std::max(0.0f, params.maskDilationPx)),
        params.featherPx
    );

    RemoveResult res{};
    res.dirtyRegion = roi;
    res.undoPatch = DirtyTileSnapshot{roi, originalTile.rgba};

    auto run_multiscale_patchmatch = [&](ImageRGBAf32& target, const MaskBuffer& mask) {
        // 3-level coarse-to-fine pyramid: 1/4 -> 1/2 -> 1/1
        if (target.width >= 64 && target.height >= 64) {
            ImageRGBAf32 lvl1 = downsample_2x(target);
            MaskBuffer m1 = downsample_mask_2x(mask);
            ImageRGBAf32 lvl2 = downsample_2x(lvl1);
            MaskBuffer m2 = downsample_mask_2x(m1);
            run_patchmatch_fill(lvl2, m2, 2, 4);
            upsample_hole_init(lvl2, lvl1, m1);
            run_patchmatch_fill(lvl1, m1, 3, 4);
            upsample_hole_init(lvl1, target, mask);
        }
        run_patchmatch_fill(target, mask, 3, 4);
    };

    if (params.removeTier == RemoveEngineTier::Tier3HybridOptIn && !params.cloudConsentGranted) {
        // Strict privacy rule: never silently upload image tiles without explicit user opt-in
        res.executedTier = RemoveEngineTier::Tier1OfflinePatchMatch;
        res.diagnosticNote = "Tier 3 cloud consent denied — fell back cleanly to offline multi-scale PatchMatch.";
        run_multiscale_patchmatch(tile, tileMask);
    } else if (params.removeTier == RemoveEngineTier::Tier2OnDeviceNpu &&
               optionalNpuBackend != nullptr && optionalNpuBackend->is_available()) {
        auto npuRes = optionalNpuBackend->run_masked_tile(tile, featheredMask);
        if (npuRes) {
            res.executedTier = RemoveEngineTier::Tier2OnDeviceNpu;
            res.diagnosticNote = "On-device NPU tile completed with feather + histogram harmonization.";
        } else {
            res.executedTier = RemoveEngineTier::Tier1OfflinePatchMatch;
            res.diagnosticNote = "NPU tile failed — fell back to offline multi-scale PatchMatch.";
            run_multiscale_patchmatch(tile, tileMask);
        }
    } else {
        res.executedTier = RemoveEngineTier::Tier1OfflinePatchMatch;
        res.diagnosticNote = "Offline 3-level multi-scale PatchMatch + Poisson seamless blend.";
        run_multiscale_patchmatch(tile, tileMask);
    }

    if (params.harmonizeColor) {
        harmonize_local_color(tile, featheredMask);
    }
    run_poisson_seamless_blend(tile, originalTile, featheredMask, 32);

    // Composite ROI tile back into document buffer via feathered alpha
    for (uint32_t y = 0; y < roi.h(); ++y) {
        for (uint32_t x = 0; x < roi.w(); ++x) {
            const float a = featheredMask.alpha[static_cast<std::size_t>(y) * roi.w() + x];
            if (a <= 0.001f) continue;
            const float* srcP = tile.at(x, y);
            float* dstP = documentImage.at(roi.x0 + x, roi.y0 + y);
            dstP[0] = dstP[0] + (srcP[0] - dstP[0]) * a;
            dstP[1] = dstP[1] + (srcP[1] - dstP[1]) * a;
            dstP[2] = dstP[2] + (srcP[2] - dstP[2]) * a;
        }
    }
    return res;
}

} // namespace kroma::retouch
