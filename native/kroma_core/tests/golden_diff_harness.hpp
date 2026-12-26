#pragma once
// KromaReverse Core — Golden Pixel-Diff Verification Harness (C++20, header-only)
// Compares KromaReverse render output against desktop Photoshop PNG exports.
// Reports per-channel MAE, RMSE, PSNR (dB), max delta, delta-E approx, ROI mask stats,
// and generates a thermal PPM/RGBA diff heatmap for CI regression gating.

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <span>
#include <string>
#include <vector>

namespace kroma::testing {

struct ImageBufferRGBA8 {
    uint32_t width{0};
    uint32_t height{0};
    std::vector<uint8_t> pixels; // tightly packed RGBA8888

    [[nodiscard]] bool valid() const noexcept {
        return width > 0 && height > 0 && pixels.size() == static_cast<std::size_t>(width) * height * 4ULL;
    }
};

struct ChannelMask {
    bool compareR{true};
    bool compareG{true};
    bool compareB{true};
    bool compareA{true};
    uint8_t alphaThreshold{0}; // ignore pixels where both golden & actual alpha <= threshold
};

struct DiffThresholds {
    double maxMae{1.5};        // 8-bit units [0..255]
    double maxRmse{3.0};
    double minPsnrDb{38.0};
    uint8_t maxAllowedDelta{12};
};

struct GoldenDiffReport {
    bool passed{false};
    std::array<double, 4> channelMae{0, 0, 0, 0};
    double overallMae{0.0};
    double rmse{0.0};
    double psnrDb{0.0};
    double meanDeltaE{0.0};
    uint8_t maxDelta{0};
    uint64_t comparedPixels{0};
    uint64_t mismatchPixels{0};
    ImageBufferRGBA8 heatmap{};
    std::string summary;
};

inline GoldenDiffReport compare_against_photoshop_golden(
    const ImageBufferRGBA8& actual,
    const ImageBufferRGBA8& golden,
    const ChannelMask& mask = {},
    const DiffThresholds& thresholds = {},
    uint8_t perPixelTolerance = 2
) {
    GoldenDiffReport report{};
    if (!actual.valid() || !golden.valid() || actual.width != golden.width || actual.height != golden.height) {
        report.summary = "Dimension mismatch or invalid RGBA8 buffer";
        return report;
    }

    const std::size_t pixelCount = static_cast<std::size_t>(actual.width) * golden.height;
    report.heatmap.width = actual.width;
    report.heatmap.height = actual.height;
    report.heatmap.pixels.resize(pixelCount * 4ULL, 255);

    const std::array<bool, 4> active{mask.compareR, mask.compareG, mask.compareB, mask.compareA};
    std::array<double, 4> absSum{0, 0, 0, 0};
    double sqSum = 0.0;
    double deSum = 0.0;
    uint64_t channelSamples = 0;

    for (std::size_t i = 0; i < pixelCount; ++i) {
        const std::size_t o = i * 4ULL;
        const uint8_t aA = actual.pixels[o + 3];
        const uint8_t gA = golden.pixels[o + 3];
        if (aA <= mask.alphaThreshold && gA <= mask.alphaThreshold) {
            report.heatmap.pixels[o + 0] = 12;
            report.heatmap.pixels[o + 1] = 14;
            report.heatmap.pixels[o + 2] = 18;
            report.heatmap.pixels[o + 3] = 255;
            continue;
        }

        ++report.comparedPixels;
        uint8_t pxMax = 0;
        for (int c = 0; c < 4; ++c) {
            if (!active[c]) continue;
            const int d = std::abs(static_cast<int>(actual.pixels[o + c]) - static_cast<int>(golden.pixels[o + c]));
            absSum[c] += d;
            sqSum += static_cast<double>(d * d);
            ++channelSamples;
            if (d > pxMax) pxMax = static_cast<uint8_t>(d);
        }

        // Perceptually weighted ΔE76-scale distance
        const double dr = static_cast<double>(actual.pixels[o + 0]) - static_cast<double>(golden.pixels[o + 0]);
        const double dg = static_cast<double>(actual.pixels[o + 1]) - static_cast<double>(golden.pixels[o + 1]);
        const double db = static_cast<double>(actual.pixels[o + 2]) - static_cast<double>(golden.pixels[o + 2]);
        const double rm = 0.5 * (actual.pixels[o + 0] + golden.pixels[o + 0]);
        deSum += std::sqrt((2.0 + rm / 256.0) * dr * dr + 4.0 * dg * dg + (2.0 + (255.0 - rm) / 256.0) * db * db) / 7.65;

        if (pxMax > report.maxDelta) report.maxDelta = pxMax;
        if (pxMax > perPixelTolerance) ++report.mismatchPixels;

        // Darkroom thermal ramp: Obsidian -> Brass Amber -> Safelight Red
        const int mag = std::min(255, static_cast<int>(pxMax) * 6);
        if (pxMax <= perPixelTolerance) {
            report.heatmap.pixels[o + 0] = 16;
            report.heatmap.pixels[o + 1] = 20;
            report.heatmap.pixels[o + 2] = 24;
        } else if (mag < 128) {
            report.heatmap.pixels[o + 0] = static_cast<uint8_t>(std::min(255, static_cast<int>(mag * 1.6)));
            report.heatmap.pixels[o + 1] = static_cast<uint8_t>(std::min(255, static_cast<int>(mag * 1.1)));
            report.heatmap.pixels[o + 2] = 36;
        } else {
            report.heatmap.pixels[o + 0] = 215;
            report.heatmap.pixels[o + 1] = static_cast<uint8_t>(std::clamp(255 - mag, 48, 155));
            report.heatmap.pixels[o + 2] = 64;
        }
        report.heatmap.pixels[o + 3] = 255;
    }

    if (report.comparedPixels > 0) {
        double totalAbs = 0.0;
        for (int c = 0; c < 4; ++c) {
            report.channelMae[c] = absSum[c] / static_cast<double>(report.comparedPixels);
            if (active[c]) totalAbs += absSum[c];
        }
        report.overallMae = (channelSamples > 0) ? (totalAbs / static_cast<double>(channelSamples)) : 0.0;
        const double mse = (channelSamples > 0) ? (sqSum / static_cast<double>(channelSamples)) : 0.0;
        report.rmse = std::sqrt(mse);
        report.psnrDb = (mse < 1e-9) ? 99.9 : std::min(99.9, 20.0 * std::log10(255.0 / report.rmse));
        report.meanDeltaE = deSum / static_cast<double>(report.comparedPixels);
    }

    report.passed =
        report.overallMae <= thresholds.maxMae &&
        report.rmse <= thresholds.maxRmse &&
        report.psnrDb >= thresholds.minPsnrDb &&
        report.maxDelta <= thresholds.maxAllowedDelta;

    report.summary = std::string(report.passed ? "PASS" : "FAIL") +
        " | MAE=" + std::to_string(report.overallMae) +
        " RMSE=" + std::to_string(report.rmse) +
        " PSNR=" + std::to_string(report.psnrDb) + "dB" +
        " dE=" + std::to_string(report.meanDeltaE) +
        " max=" + std::to_string(report.maxDelta);
    return report;
}

inline bool write_ppm_heatmap(const std::string& path, const ImageBufferRGBA8& img) {
    if (!img.valid()) return false;
    std::ofstream out(path, std::ios::binary);
    if (!out) return false;
    out << "P6\n" << img.width << " " << img.height << "\n255\n";
    for (std::size_t i = 0; i < img.pixels.size(); i += 4) {
        out.write(reinterpret_cast<const char*>(&img.pixels[i]), 3);
    }
    return out.good();
}

} // namespace kroma::testing
