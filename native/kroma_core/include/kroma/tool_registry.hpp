#pragma once
// KromaReverse Core — Unified Tool Registry, Stylus Telemetry & ATN Command Mapping (C++20)
// Maps 1-to-1 between mobile touch/stylus tools and Photoshop ATN ActionCommand descriptors
// so every selection, brush, retouch, transform, or remove stroke can be recorded & replayed.

#include "kroma/formats.hpp"

#include <array>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace kroma {

// ============================================================================
// 1. Complete Photoshop Toolset Catalog
// ============================================================================

enum class ToolCategory : uint8_t {
    SelectionAndMasking = 0,
    PaintingAndBrushes = 1,
    RetouchAndRemove = 2,
    VectorTypeTransform = 3,
    SamplingAndNav = 4
};

enum class ToolId : uint16_t {
    // Selection & Masking
    RectMarquee = 0,
    EllipticalMarquee,
    Lasso,
    PolygonalLasso,
    MagneticLasso,
    QuickSelection,
    ObjectSelectHook,
    SubjectMaskHook,
    RefineEdgeFeather,
    QuickMaskToggle,

    // Painting & ABR Brushes
    Brush,
    Pencil,
    Eraser,
    MixerBrush,
    ColorReplacement,

    // Retouch & Remove
    SpotHealingBrush,
    HealingBrush,
    PatchTool,
    CloneStamp,
    RedEyeRemoval,
    ContentAwareFill,
    RemoveTool,

    // Vector, Type & Transform
    Pen,
    CurvaturePen,
    ShapeTool,
    TypeTool,
    FreeTransform,
    PerspectiveWarp,
    WarpMesh,
    PuppetWarpReady,

    // Sampling & Navigation
    Eyedropper,
    ColorSampler,
    Ruler,
    Zoom,
    Hand
};

enum class SelectionCombineOp : uint8_t {
    Replace = 0,
    Add = 1,
    Subtract = 2,
    Intersect = 3
};

enum class PathBooleanOp : uint8_t {
    Combine = 0,
    SubtractFront = 1,
    Intersect = 2,
    ExcludeOverlap = 3
};

enum class RemoveEngineTier : uint8_t {
    Tier1OfflinePatchMatch = 0, // Zero-latency local PatchMatch + Poisson blend
    Tier2OnDeviceNpu = 1,       // CoreML / LiteRT-NNAPI-QNN masked inpainting
    Tier3HybridOptIn = 2        // Explicit opt-in cloud tile with privacy indicator
};

// ============================================================================
// 2. High-Frequency Stylus / Touch Telemetry Sample
// ============================================================================

struct StrokeSample {
    float x{0.0f};               // Document-space X (px)
    float y{0.0f};               // Document-space Y (px)
    float pressure{1.0f};        // [0..1]
    float tiltX{0.0f};           // [-1..1] normalized (-90..+90 deg)
    float tiltY{0.0f};           // [-1..1]
    float azimuthRad{0.0f};      // [0..2*pi)
    float velocityPxPerSec{0.0f};
    uint64_t timestampNs{0};
};

struct TransferCurve3 {
    // Lightweight 3-point curve control (shadow/mid/highlight) for pressure/tilt/velocity
    float y0{0.0f};
    float y1{0.5f};
    float y2{1.0f};

    [[nodiscard]] float eval(float x) const noexcept {
        const float t = std::clamp(x, 0.0f, 1.0f);
        if (t <= 0.5f) {
            const float u = t * 2.0f;
            return std::clamp(y0 + (y1 - y0) * u, 0.0f, 1.0f);
        }
        const float u = (t - 0.5f) * 2.0f;
        return std::clamp(y1 + (y2 - y1) * u, 0.0f, 1.0f);
    }
};

// ============================================================================
// 3. Brush Dynamics & Retouch / Remove Parameter Blocks
// ============================================================================

struct AbrBrushDynamics {
    float diameterPx{32.0f};
    float hardness{0.5f};             // [0..1]
    float roundness{1.0f};            // [0.05..1]
    float angleRad{0.0f};
    float spacing{0.15f};             // fraction of diameter [0.01..4.0]
    float opacity{1.0f};              // stroke ceiling opacity [0..1]
    float flow{0.85f};                // per-dab accumulation [0..1]
    float smoothing{0.25f};           // One-Euro / EMA stroke stabilization

    // Dynamic jitters
    float sizeJitter{0.0f};
    float angleJitter{0.0f};
    float roundnessJitter{0.0f};
    float scatter{0.0f};              // perpendicular offset factor [0..4]
    uint32_t countPerStamp{1};        // [1..8]
    bool scatterBothAxes{false};

    // Advanced physical feel
    bool wetEdge{false};              // darkens stamp rim for watercolor/ink edge pooling
    bool dualBrushEnabled{false};
    float dualBrushScale{0.65f};
    float dualBrushStrength{0.45f};
    bool textureEnabled{false};
    float textureDepth{0.35f};

    // Input response curves
    bool pressureControlsSize{true};
    bool pressureControlsFlow{true};
    bool tiltControlsAngle{false};
    TransferCurve3 pressureCurve{0.0f, 0.45f, 1.0f};
    TransferCurve3 velocityCurve{1.0f, 0.85f, 0.5f};
};

struct RetouchParams {
    bool aligned{true};               // Clone Stamp / Healing Brush source lock behavior
    bool sampleAllLayers{true};
    bool sourceLocked{false};
    float sourceX{0.0f};
    float sourceY{0.0f};
    float maskDilationPx{4.0f};
    float featherPx{6.0f};
    bool showMaskOverlay{true};
    bool showSourceReticle{true};
    bool harmonizeColor{true};
    RemoveEngineTier removeTier{RemoveEngineTier::Tier1OfflinePatchMatch};
    bool cloudConsentGranted{false};  // Must be true for Tier3HybridOptIn
    uint32_t maxTileDimPx{512};       // Strict mobile memory guard
};

struct SelectionParams {
    SelectionCombineOp combineOp{SelectionCombineOp::Replace};
    float featherPx{0.0f};
    float tolerance{32.0f};           // [0..255] Quick Selection / Magic Wand
    float magneticContrast{0.4f};
    bool antiAlias{true};
    bool sampleAllLayers{false};
};

struct TransformParams {
    std::array<float, 9> homography{1, 0, 0,  0, 1, 0,  0, 0, 1};
    uint32_t warpGridCols{4};
    uint32_t warpGridRows{4};
    std::vector<float> warpControlXY; // 2 * cols * rows normalized displacements
};

struct ToolParams {
    ToolId activeTool{ToolId::Brush};
    ColorRGBA foregroundColor{0.91f, 0.91f, 0.90f, 1.0f};
    BlendMode paintBlendMode{BlendMode::Normal};
    uint32_t eyedropperSampleSize{3}; // 1=Point, 3=3x3, 5=5x5, 11=11x11
    bool offsetLoupeEnabled{true};
    PathBooleanOp shapeBoolOp{PathBooleanOp::Combine};
    SelectionParams selection{};
    AbrBrushDynamics brush{};
    RetouchParams retouch{};
    TransformParams transform{};
};

// ============================================================================
// 4. Shared GPU Uniform Layout: Remove / Retouch Seam Blend & Marching Ants
//    Identical byte layout across C++20, Metal MSL, and Vulkan GLSL std140 (64 bytes)
// ============================================================================

struct alignas(16) RemoveBlendUniforms {
    float texelSize[2];          // offset 0  — (1/w, 1/h)
    float srcReticleUV[2];       // offset 8  — locked source reticle UV
    float timeSec;               // offset 16 — marching ants phase clock
    float featherPx;             // offset 20 — edge blend softness
    float lumMatchStrength;      // offset 24 — local YCbCr luminance match [0..1]
    float chromaMatchStrength;   // offset 28 — local YCbCr chrominance match [0..1]
    float maskOverlayAlpha;      // offset 32 — thin translucent safelight-red overlay [0..0.5]
    float antDashPx;             // offset 36 — crisp dash period in screen px
    uint32_t flags;              // offset 40 — bit0: showMask, bit1: showAnts, bit2: showSourceReticle, bit3: linearSpace
    uint32_t pad0;               // offset 44
    float overlayTint[4];        // offset 48 — RGBA safelight red (0.82, 0.24, 0.22, 0.35)
};
static_assert(sizeof(RemoveBlendUniforms) == 64, "RemoveBlendUniforms must be 64 bytes for std140 & MSL");
static_assert(alignof(RemoveBlendUniforms) == 16, "RemoveBlendUniforms must be 16-byte aligned");

// ============================================================================
// 5. 1-to-1 ToolId -> ATN Event & Compatibility Metadata Mapping
// ============================================================================

struct ToolMetadata {
    ToolId id;
    ToolCategory category;
    std::string_view displayName;
    std::string_view atnEventId;     // 4-char OSType or stringID for ATN playback
    CompatibilityTier tier;
    bool supportsUndoPerStroke;
};

inline constexpr std::array<ToolMetadata, 35> kToolCatalog{{
    {ToolId::RectMarquee,       ToolCategory::SelectionAndMasking, "Rect Marquee",     "setd", CompatibilityTier::NativeGpu, true},
    {ToolId::EllipticalMarquee, ToolCategory::SelectionAndMasking, "Ellipse Marquee",  "setd", CompatibilityTier::NativeGpu, true},
    {ToolId::Lasso,             ToolCategory::SelectionAndMasking, "Lasso",            "setd", CompatibilityTier::NativeGpu, true},
    {ToolId::PolygonalLasso,    ToolCategory::SelectionAndMasking, "Poly Lasso",       "setd", CompatibilityTier::NativeGpu, true},
    {ToolId::MagneticLasso,     ToolCategory::SelectionAndMasking, "Magnetic Lasso",   "setd", CompatibilityTier::Emulated,  true},
    {ToolId::QuickSelection,    ToolCategory::SelectionAndMasking, "Quick Select",     "smartBrushWorkspace", CompatibilityTier::Emulated, true},
    {ToolId::ObjectSelectHook,  ToolCategory::SelectionAndMasking, "Object Select",    "autoCutout", CompatibilityTier::Emulated, true},
    {ToolId::SubjectMaskHook,   ToolCategory::SelectionAndMasking, "Subject Mask",     "autoCutout", CompatibilityTier::Emulated, true},
    {ToolId::RefineEdgeFeather, ToolCategory::SelectionAndMasking, "Refine Edge",      "Fthr", CompatibilityTier::NativeGpu, true},
    {ToolId::QuickMaskToggle,   ToolCategory::SelectionAndMasking, "Quick Mask",       "QckM", CompatibilityTier::NativeGpu, true},

    {ToolId::Brush,             ToolCategory::PaintingAndBrushes,  "Brush",            "Brs ", CompatibilityTier::NativeGpu, true},
    {ToolId::Pencil,            ToolCategory::PaintingAndBrushes,  "Pencil",           "Pncl", CompatibilityTier::NativeGpu, true},
    {ToolId::Eraser,            ToolCategory::PaintingAndBrushes,  "Eraser",           "Ersr", CompatibilityTier::NativeGpu, true},
    {ToolId::MixerBrush,        ToolCategory::PaintingAndBrushes,  "Mixer Brush",      "MxrB", CompatibilityTier::Emulated,  true},
    {ToolId::ColorReplacement,  ToolCategory::PaintingAndBrushes,  "Color Replace",    "ClrR", CompatibilityTier::NativeGpu, true},

    {ToolId::SpotHealingBrush,  ToolCategory::RetouchAndRemove,    "Spot Healing",     "SptH", CompatibilityTier::Emulated,  true},
    {ToolId::HealingBrush,      ToolCategory::RetouchAndRemove,    "Healing Brush",    "HlBr", CompatibilityTier::Emulated,  true},
    {ToolId::PatchTool,         ToolCategory::RetouchAndRemove,    "Patch",            "Ptch", CompatibilityTier::Emulated,  true},
    {ToolId::CloneStamp,        ToolCategory::RetouchAndRemove,    "Clone Stamp",      "ClnS", CompatibilityTier::NativeGpu, true},
    {ToolId::RedEyeRemoval,     ToolCategory::RetouchAndRemove,    "Red Eye",          "RdEy", CompatibilityTier::NativeGpu, true},
    {ToolId::ContentAwareFill,  ToolCategory::RetouchAndRemove,    "Content-Aware",    "Fl  ", CompatibilityTier::Emulated,  true},
    {ToolId::RemoveTool,        ToolCategory::RetouchAndRemove,    "Remove Tool",      "removeObject", CompatibilityTier::Emulated, true},

    {ToolId::Pen,               ToolCategory::VectorTypeTransform, "Pen",              "Mk  ", CompatibilityTier::NativeGpu, true},
    {ToolId::CurvaturePen,      ToolCategory::VectorTypeTransform, "Curvature Pen",    "Mk  ", CompatibilityTier::Emulated,  true},
    {ToolId::ShapeTool,         ToolCategory::VectorTypeTransform, "Shape",            "Mk  ", CompatibilityTier::NativeGpu, true},
    {ToolId::TypeTool,          ToolCategory::VectorTypeTransform, "Type",             "TySh", CompatibilityTier::Fallback,  true},
    {ToolId::FreeTransform,     ToolCategory::VectorTypeTransform, "Free Transform",   "Trnf", CompatibilityTier::NativeGpu, true},
    {ToolId::PerspectiveWarp,   ToolCategory::VectorTypeTransform, "Perspective Warp", "perspectiveWarpTransform", CompatibilityTier::Emulated, true},
    {ToolId::WarpMesh,          ToolCategory::VectorTypeTransform, "Warp Mesh",        "Trnf", CompatibilityTier::Emulated,  true},
    {ToolId::PuppetWarpReady,   ToolCategory::VectorTypeTransform, "Puppet Grid",      "puppetWarp", CompatibilityTier::Fallback, true},

    {ToolId::Eyedropper,        ToolCategory::SamplingAndNav,      "Eyedropper",       "Smpl", CompatibilityTier::NativeGpu, false},
    {ToolId::ColorSampler,      ToolCategory::SamplingAndNav,      "Color Sampler",    "CSmp", CompatibilityTier::NativeGpu, false},
    {ToolId::Ruler,             ToolCategory::SamplingAndNav,      "Ruler",            "Rlr ", CompatibilityTier::NativeGpu, false},
    {ToolId::Zoom,              ToolCategory::SamplingAndNav,      "Zoom",             "Zoom", CompatibilityTier::NativeGpu, false},
    {ToolId::Hand,              ToolCategory::SamplingAndNav,      "Hand",             "Hand", CompatibilityTier::NativeGpu, false}
}};

inline const ToolMetadata& lookup_tool_metadata(ToolId id) noexcept {
    const auto idx = static_cast<std::size_t>(id);
    if (idx < kToolCatalog.size()) return kToolCatalog[idx];
    return kToolCatalog[0];
}

// Encodes any tool invocation into an ATN-compatible ActionCommand AST node
inline ActionCommand encode_tool_to_atn_command(
    const ToolParams& params,
    std::span<const StrokeSample> strokeSamples
) {
    const ToolMetadata& meta = lookup_tool_metadata(params.activeTool);
    ActionCommand cmd{};
    cmd.enabled = true;
    cmd.usesStringEventId = (meta.atnEventId.size() != 4);
    cmd.eventId = std::string(meta.atnEventId);
    cmd.displayName = std::string(meta.displayName);
    cmd.tier = meta.tier;

    auto desc = std::make_shared<DescriptorObject>();
    desc->name = cmd.displayName;
    desc->class_id = cmd.eventId;
    desc->entries.emplace("Opct", DescriptorValue{UnitFloat{FourCC::from("#Prc"), params.brush.opacity * 100.0}});
    desc->entries.emplace("Sz  ", DescriptorValue{UnitFloat{FourCC::from("#Pxl"), params.brush.diameterPx}});
    desc->entries.emplace("Hrdn", DescriptorValue{UnitFloat{FourCC::from("#Prc"), params.brush.hardness * 100.0}});
    desc->entries.emplace("Algn", DescriptorValue{params.retouch.aligned});
    desc->entries.emplace("Smpl", DescriptorValue{params.retouch.sampleAllLayers});
    desc->entries.emplace("PtCn", DescriptorValue{static_cast<int64_t>(strokeSamples.size())});
    cmd.parameters = std::move(desc);
    return cmd;
}

} // namespace kroma
