#pragma once
// KromaReverse Core — Virtual Tiled Canvas & Mipmap Pyramid Engine (C++20)
// Supports ultra-high-resolution documents (8,000px – 20,000px+) on mobile GPUs
// without exceeding hardware texture limits (glTexImage2D / MTLTexture 4096–16384px).
// Features:
//   - Fixed 512x512 (configurable 256x256) virtual tiles across a mip pyramid (1/1 .. 1/16)
//   - Spatial quadtree acceleration for viewport culling + 1-ring prefetch margin
//   - Dirty-rect Region-of-Interest (ROI) compositing (never re-renders untouched 20K pixels)
//   - Streaming strip/row export to avoid OOM during full-resolution PNG/JPG/PSD save
// Zero C++ exceptions thrown across mobile ABI boundaries.

#include "kroma/doc_memory_manager.hpp"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <functional>
#include <memory>
#include <vector>

namespace kroma::engine {

// ============================================================================
// 1. Hardware-Safe Configuration & Spatial Primitives
// ============================================================================

struct TiledCanvasConfig {
    uint32_t docWidth{8192};
    uint32_t docHeight{8192};
    uint32_t tileEdgePx{512};               // Fixed 512x512 (or 256x256 on low-RAM devices)
    uint32_t maxGpuTextureEdgePx{4096};     // Safe baseline across iOS/Android GPUs
    uint16_t maxMipLevels{5};               // 0=1/1, 1=1/2, 2=1/4, 3=1/8, 4=1/16
    uint32_t prefetchRingMargin{1};         // 1-tile ring around visible viewport for pan smoothness
};

struct DirtyRect {
    int32_t x{0};
    int32_t y{0};
    int32_t width{0};
    int32_t height{0};

    [[nodiscard]] bool empty() const noexcept { return width <= 0 || height <= 0; }
    [[nodiscard]] int32_t right() const noexcept { return x + width; }
    [[nodiscard]] int32_t bottom() const noexcept { return y + height; }

    [[nodiscard]] bool intersects(const DirtyRect& o) const noexcept {
        return !empty() && !o.empty() &&
               x < o.right() && right() > o.x &&
               y < o.bottom() && bottom() > o.y;
    }

    [[nodiscard]] DirtyRect clamped(int32_t maxW, int32_t maxH) const noexcept {
        const int32_t nx = std::max<int32_t>(0, x);
        const int32_t ny = std::max<int32_t>(0, y);
        const int32_t nr = std::min<int32_t>(maxW, right());
        const int32_t nb = std::min<int32_t>(maxH, bottom());
        return DirtyRect{nx, ny, std::max<int32_t>(0, nr - nx), std::max<int32_t>(0, nb - ny)};
    }
};

struct CameraViewport {
    double centerX{0.0};    // Document-space center X
    double centerY{0.0};    // Document-space center Y
    double zoom{1.0};       // Screen pixels per document pixel
    uint32_t screenW{1080};
    uint32_t screenH{2400};
};

struct MipLevelDescriptor {
    uint16_t level{0};
    uint32_t scaleDivisor{1};  // 1, 2, 4, 8, 16
    uint32_t width{0};
    uint32_t height{0};
    uint32_t tileCols{0};
    uint32_t tileRows{0};
};

// ============================================================================
// 2. Quadtree Spatial Tile Index (O(log N) viewport & dirty-rect queries)
// ============================================================================

struct TileCoord {
    uint16_t mipLevel{0};
    uint32_t tileX{0};
    uint32_t tileY{0};
    bool isPrefetchMargin{false};
};

class TileQuadTree {
public:
    TileQuadTree() = default;
    void build(const MipLevelDescriptor& mip, uint32_t tileEdgePx);
    void query_intersecting(const DirtyRect& mipRect, std::vector<TileCoord>& out) const;

private:
    struct Node {
        DirtyRect bounds{};
        uint32_t minTx{0}, minTy{0}, maxTx{0}, maxTy{0};
        std::array<std::unique_ptr<Node>, 4> children{};
        bool isLeaf() const noexcept { return children[0] == nullptr; }
    };

    void build_node(Node& node, uint32_t tileEdgePx, int depth);
    void query_node(const Node& node, const DirtyRect& target, uint16_t mipLevel, std::vector<TileCoord>& out) const;

    uint16_t mipLevel_{0};
    std::unique_ptr<Node> root_;
};

// ============================================================================
// 3. Tiled Compositor (ROI Dirty-Rects + Mip Selection + Streaming Strip Export)
// ============================================================================

struct LayerTileSource {
    uint32_t layerId{0};
    bool visible{true};
    float opacity{1.0f};
    float fill{1.0f};
    uint32_t blendModeId{0};
    bool clippedToBelow{false};
    bool alphaLock{false};
    // Optional per-layer transform applied when evaluating ROI tile pixels
    float translateX{0.0f};
    float translateY{0.0f};
    float scale{1.0f};
    float rotationDeg{0.0f};
    // Pixel callback providing tightly packed RGBA8888 for requested tile
    std::function<std::vector<uint8_t>(uint16_t mip, uint32_t tx, uint32_t ty, uint32_t tw, uint32_t th)> fetchTileRgba;
};

struct VisibleRenderBatch {
    uint16_t selectedMip{0};
    std::vector<TileCoord> visibleTiles;
    std::vector<TileCoord> dirtyRebuiltTiles;
    std::size_t culledTilesEstimate{0};
};

// Callback receiving one composited horizontal strip (width = docWidth, height <= stripRows)
using StripEncoderCallback = std::function<Result<void>(
    uint32_t stripY,
    uint32_t stripWidth,
    uint32_t stripHeight,
    const std::vector<uint8_t>& rgbaStrip
)>;

class TiledCompositor {
public:
    TiledCompositor(
        uint64_t docId,
        TiledCanvasConfig config,
        std::shared_ptr<memory::LruTileEvictor> evictor
    );

    // Choose optimal mip level (0=1/1, 1=1/2, 2=1/4, 3=1/8, 4=1/16) from camera zoom
    [[nodiscard]] uint16_t select_mip_for_zoom(double zoom) const noexcept;
    [[nodiscard]] const MipLevelDescriptor& mip_descriptor(uint16_t level) const noexcept;

    // Queue Region-of-Interest dirty rectangle (e.g., single brush stroke or moved layer bounds)
    void mark_dirty(const DirtyRect& docRect);
    void clear_dirty() noexcept;
    [[nodiscard]] bool has_dirty_regions() const noexcept { return !pendingDirty_.empty(); }

    // Viewport-culled frame render with 1-ring prefetch margin & ROI dirty-rect compositing
    Result<VisibleRenderBatch> render_visible_tiles(
        const CameraViewport& cam,
        const std::vector<LayerTileSource>& layersBottomUp
    );

    // Re-composite a single tile at a requested mip level (used by background stream worker)
    Result<std::shared_ptr<memory::SharedPixelBlock>> composite_single_tile(
        uint16_t mipLevel,
        uint32_t tileX,
        uint32_t tileY,
        const std::vector<LayerTileSource>& layersBottomUp
    );

    // OOM-safe streaming export: renders full-resolution document strip-by-strip directly to disk encoder
    Result<uint64_t> export_streaming_strips(
        uint32_t stripHeightPx,
        const std::vector<LayerTileSource>& layersBottomUp,
        const StripEncoderCallback& encoder
    );

private:
    [[nodiscard]] DirtyRect viewport_to_doc_rect(const CameraViewport& cam) const noexcept;
    [[nodiscard]] std::pair<uint32_t, uint32_t> tile_dimensions(uint16_t mip, uint32_t tx, uint32_t ty) const noexcept;
    void blend_tile_rgba(
        std::vector<uint8_t>& dst,
        const std::vector<uint8_t>& src,
        float effectiveOpacity,
        uint32_t blendModeId
    ) const noexcept;

    uint64_t docId_{0};
    TiledCanvasConfig config_;
    std::shared_ptr<memory::LruTileEvictor> evictor_;
    std::vector<MipLevelDescriptor> mips_;
    std::vector<TileQuadTree> quadTrees_;
    std::vector<DirtyRect> pendingDirty_;
};

// ============================================================================
// 4. Touch Placement & Layer Actions State (shared with Android/iOS bridges)
// ============================================================================

struct LayerTransform {
    float translateX{0.0f};   // Offset from document center (px)
    float translateY{0.0f};
    float scale{1.0f};        // Uniform aspect-locked scale
    float rotationDeg{0.0f};  // Snaps cleanly to 0 / 45 / 90 degree increments
};

struct LayerStyleFx {
    bool dropShadowEnabled{false};
    float dropShadowOpacity{0.55f};
    float dropShadowBlurPx{18.0f};
    bool outerGlowEnabled{false};
    float outerGlowOpacity{0.45f};
    bool colorOverlayEnabled{false};
    float colorOverlayOpacity{0.22f};
    bool strokeEnabled{false};
    float strokeWidthPx{3.0f};
    bool bevelEmbossDeclared{false};
};

struct EditableLayerRecord {
    uint32_t id{0};
    std::string name;
    bool visible{true};
    bool alphaLock{false};
    bool clippedToBelow{false};
    float opacity{1.0f};
    float fill{1.0f};
    uint32_t blendModeId{0};
    LayerTransform transform{};
    LayerStyleFx fx{};
    std::shared_ptr<memory::SharedPixelBlock> cowPixels{};
    std::shared_ptr<memory::SharedPixelBlock> cowMask{};
};

struct PlacementSession {
    bool active{false};
    uint32_t targetLayerId{0};
    LayerTransform initial{};
    LayerTransform current{};
};

struct LayerStackController {
    uint32_t docWidth{0};
    uint32_t docHeight{0};
    uint32_t nextLayerId{1};
    uint32_t selectedLayerId{0};
    std::vector<EditableLayerRecord> layersBottomUp;
    PlacementSession placement{};
    std::shared_ptr<memory::LruTileEvictor> evictor{};

    // Exact 3-button left rail actions (ala ibisPaint):
    Result<uint32_t> addEmptyLayer();
    Result<uint32_t> duplicateSelectedLayer();
    Result<PlacementSession> importImageLayer(
        const std::string& displayName,
        std::shared_ptr<memory::SharedPixelBlock> imagePixels
    );

    void updatePlacementTransform(const LayerTransform& next, bool snapToGuides = true);
    Result<void> commitPlacement();
    Result<void> cancelPlacement();
};

} // namespace kroma::engine
