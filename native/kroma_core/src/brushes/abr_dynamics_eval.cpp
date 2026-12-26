// KromaReverse Core — ABR Brush Dynamics Evaluator & Stroke Accumulation Buffer (C++20)
// Evaluates arc-length spacing, pressure/tilt/velocity curves, deterministic jitter,
// dual-brush secondary modulation, wet-edge pigment pooling, and flow vs stroke opacity ceiling.

#include "kroma/tool_registry.hpp"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <numbers>
#include <vector>

namespace kroma::brushes {

struct StampInstance {
    float x{0.0f};
    float y{0.0f};
    float diameterPx{32.0f};
    float roundness{1.0f};
    float angleRad{0.0f};
    float hardness{0.5f};
    float flow{1.0f};
    float dualBrushScale{0.65f};
    float dualBrushStrength{0.0f};
    bool wetEdge{false};
};

// Deterministic PRNG so ATN brush replay produces identical pixel output across runs
class SplitMix64 {
public:
    explicit SplitMix64(uint64_t seed) noexcept : state_(seed) {}
    float next_unit() noexcept {
        state_ += 0x9E3779B97F4A7C15ULL;
        uint64_t z = state_;
        z = (z ^ (z >> 30)) * 0xBF58476D1CE4E5B9ULL;
        z = (z ^ (z >> 27)) * 0x94D049BB133111EBULL;
        z = z ^ (z >> 31);
        return static_cast<float>(static_cast<double>(z >> 40) / static_cast<double>(1ULL << 24));
    }
    float next_signed() noexcept { return next_unit() * 2.0f - 1.0f; }

private:
    uint64_t state_{0};
};

class BrushStrokeEvaluator {
public:
    explicit BrushStrokeEvaluator(AbrBrushDynamics dynamics, uint64_t seed = 0x4B524F4D41ULL) noexcept
        : dyn_(dynamics), rng_(seed) {}

    void reset() noexcept {
        hasPrev_ = false;
        residualDist_ = 0.0f;
    }

    // Feeds a stylus/touch sample and emits exact spacing-interpolated dab stamps
    std::vector<StampInstance> push_sample(const StrokeSample& curr) {
        std::vector<StampInstance> out;
        if (!hasPrev_) {
            hasPrev_ = true;
            prev_ = curr;
            emit_stamp_cluster(curr, out);
            return out;
        }

        const float dx = curr.x - prev_.x;
        const float dy = curr.y - prev_.y;
        const float segLen = std::hypot(dx, dy);
        if (segLen < 1e-4f) return out;

        const float baseSpacing = std::max(1.0f, dyn_.diameterPx * std::clamp(dyn_.spacing, 0.02f, 4.0f));
        float distAlong = baseSpacing - residualDist_;

        while (distAlong <= segLen) {
            const float t = distAlong / segLen;
            StrokeSample interp{};
            interp.x = prev_.x + dx * t;
            interp.y = prev_.y + dy * t;
            interp.pressure = prev_.pressure + (curr.pressure - prev_.pressure) * t;
            interp.tiltX = prev_.tiltX + (curr.tiltX - prev_.tiltX) * t;
            interp.tiltY = prev_.tiltY + (curr.tiltY - prev_.tiltY) * t;
            interp.azimuthRad = prev_.azimuthRad + (curr.azimuthRad - prev_.azimuthRad) * t;
            interp.velocityPxPerSec = prev_.velocityPxPerSec + (curr.velocityPxPerSec - prev_.velocityPxPerSec) * t;
            emit_stamp_cluster(interp, out);
            distAlong += baseSpacing;
        }

        residualDist_ = segLen - (distAlong - baseSpacing);
        prev_ = curr;
        return out;
    }

private:
    void emit_stamp_cluster(const StrokeSample& s, std::vector<StampInstance>& out) {
        const float pFactor = dyn_.pressureCurve.eval(s.pressure);
        const float vNorm = std::clamp(s.velocityPxPerSec / 1800.0f, 0.0f, 1.0f);
        const float vFactor = dyn_.velocityCurve.eval(vNorm);

        const uint32_t count = std::clamp<uint32_t>(dyn_.countPerStamp, 1, 8);
        const float strokeAngle = hasPrev_ ? std::atan2(s.y - prev_.y, s.x - prev_.x) : dyn_.angleRad;
        const float perpX = -std::sin(strokeAngle);
        const float perpY =  std::cos(strokeAngle);

        for (uint32_t c = 0; c < count; ++c) {
            StampInstance st{};
            const float sizeMod = dyn_.pressureControlsSize ? std::max(0.08f, pFactor) : 1.0f;
            const float sizeJit = 1.0f + rng_.next_signed() * dyn_.sizeJitter * 0.5f;
            st.diameterPx = std::max(1.0f, dyn_.diameterPx * sizeMod * std::max(0.1f, sizeJit));

            const float scatterAmt = rng_.next_signed() * dyn_.scatter * st.diameterPx;
            const float alongAmt = dyn_.scatterBothAxes ? (rng_.next_signed() * dyn_.scatter * st.diameterPx * 0.5f) : 0.0f;
            st.x = s.x + perpX * scatterAmt + std::cos(strokeAngle) * alongAmt;
            st.y = s.y + perpY * scatterAmt + std::sin(strokeAngle) * alongAmt;

            const float roundJit = rng_.next_signed() * dyn_.roundnessJitter * 0.4f;
            st.roundness = std::clamp(dyn_.roundness + roundJit, 0.05f, 1.0f);

            float angle = dyn_.tiltControlsAngle ? s.azimuthRad : dyn_.angleRad;
            angle += rng_.next_signed() * dyn_.angleJitter * std::numbers::pi_v<float>;
            st.angleRad = angle;

            st.hardness = std::clamp(dyn_.hardness, 0.0f, 1.0f);
            const float flowMod = dyn_.pressureControlsFlow ? pFactor : 1.0f;
            st.flow = std::clamp(dyn_.flow * flowMod * vFactor, 0.0f, 1.0f);
            st.dualBrushScale = dyn_.dualBrushScale;
            st.dualBrushStrength = dyn_.dualBrushEnabled ? dyn_.dualBrushStrength : 0.0f;
            st.wetEdge = dyn_.wetEdge;
            out.push_back(st);
        }
    }

    AbrBrushDynamics dyn_{};
    SplitMix64 rng_;
    StrokeSample prev_{};
    bool hasPrev_{false};
    float residualDist_{0.0f};
};

// Dedicated stroke accumulation buffer preserving flow build-up WITHOUT exceeding stroke opacity!
// Photoshop rule: overlapping dabs accumulate alpha via flow, while final composite is capped by brush.opacity.
struct StrokeAccumulationBuffer {
    uint32_t width{0};
    uint32_t height{0};
    std::vector<float> alphaAccum; // straight linear coverage [0..1]

    StrokeAccumulationBuffer(uint32_t w, uint32_t h)
        : width(w), height(h), alphaAccum(static_cast<std::size_t>(w) * h, 0.0f) {}

    void rasterize_stamp(const StampInstance& st) noexcept {
        const float r = std::max(0.5f, st.diameterPx * 0.5f);
        const int x0 = std::max(0, static_cast<int>(std::floor(st.x - r - 2.0f)));
        const int y0 = std::max(0, static_cast<int>(std::floor(st.y - r - 2.0f)));
        const int x1 = std::min(static_cast<int>(width) - 1, static_cast<int>(std::ceil(st.x + r + 2.0f)));
        const int y1 = std::min(static_cast<int>(height) - 1, static_cast<int>(std::ceil(st.y + r + 2.0f)));

        const float cosA = std::cos(-st.angleRad);
        const float sinA = std::sin(-st.angleRad);
        const float invRy = 1.0f / std::max(0.05f, st.roundness);

        for (int y = y0; y <= y1; ++y) {
            for (int x = x0; x <= x1; ++x) {
                const float lx = static_cast<float>(x) - st.x;
                const float ly = static_cast<float>(y) - st.y;
                const float rx = (lx * cosA - ly * sinA);
                const float ry = (lx * sinA + ly * cosA) * invRy;
                const float d = std::hypot(rx, ry) / r;
                if (d >= 1.0f) continue;

                // Smooth hardness falloff
                const float inner = st.hardness * 0.92f;
                float cov = (d <= inner) ? 1.0f : (1.0f - (d - inner) / std::max(1.0f - inner, 1e-4f));
                cov = cov * cov * (3.0f - 2.0f * cov); // smoothstep

                // Wet-edge pigment pooling near outer rim
                if (st.wetEdge) {
                    const float rim = std::exp(-std::pow((d - 0.82f) / 0.14f, 2.0f));
                    cov = std::clamp(cov * 0.55f + rim * 0.65f, 0.0f, 1.0f);
                }

                // Dual-brush procedural high-frequency grain modulation
                if (st.dualBrushStrength > 0.001f) {
                    const float freq = 0.65f / std::max(0.25f, st.dualBrushScale);
                    const float mod = 0.5f + 0.5f * std::sin(rx * freq) * std::cos(ry * freq * 1.13f);
                    cov *= (1.0f - st.dualBrushStrength) + st.dualBrushStrength * mod;
                }

                const std::size_t idx = static_cast<std::size_t>(y) * width + x;
                const float dabAlpha = cov * st.flow;
                // Porter-Duff Over accumulation inside single stroke buffer
                alphaAccum[idx] = alphaAccum[idx] + dabAlpha * (1.0f - alphaAccum[idx]);
            }
        }
    }

    // Composite stroke buffer onto target linear premultiplied layer buffer using brush.opacity ceiling
    void composite_onto_layer(std::vector<float>& dstLinearRgba, const ColorRGBA& color, float strokeOpacity, bool useSrgbBlend = false) const noexcept {
        const float sr = useSrgbBlend ? linear_to_srgb(color.r) : color.r;
        const float sg = useSrgbBlend ? linear_to_srgb(color.g) : color.g;
        const float sb = useSrgbBlend ? linear_to_srgb(color.b) : color.b;
        const std::size_t count = static_cast<std::size_t>(width) * height;
        for (std::size_t i = 0; i < count; ++i) {
            const float a = std::clamp(alphaAccum[i] * strokeOpacity, 0.0f, 1.0f);
            if (a <= 1e-4f) continue;
            float* p = &dstLinearRgba[i * 4ULL];
            p[0] = sr * a + p[0] * (1.0f - a);
            p[1] = sg * a + p[1] * (1.0f - a);
            p[2] = sb * a + p[2] * (1.0f - a);
            p[3] = a + p[3] * (1.0f - a);
        }
    }
};

} // namespace kroma::brushes
