// KromaReverse Core — Virtual Tiled Canvas Compositor (8K – 20K+ safe)
// Fixed 512x512 tiles, QuadTree viewport culling + 1-ring margin, mipmap pyramid
// (1/1 -> 1/16), ROI dirty-rect compositing, and OOM-safe streaming strip export.

#include "kroma/tiled_canvas.hpp"

#include <algorithm>
#include <cmath>

namespace kroma::engine {

// ============================================================================
// TileQuadTree
// ============================================================================

void TileQuadTree::build(const MipLevelDescriptor& mip, uint32_t tileEdgePx) {
    mipLevel_ = mip.level;
    root_ = std::make_unique<Node>();
    root_->minTx = 0;
    root_->minTy = 0;
    root_->maxTx = (mip.tileCols > 0) ? mip.tileCols - 1 : 0;
    root_->maxTy = (mip.tileRows > 0) ? mip.tileRows - 1 : 0;
    root_->bounds = DirtyRect{0, 0, static_cast<int32_t>(mip.width), static_cast<int32_t>(mip.height)};
    build_node(*root_, tileEdgePx, 0);
}

void TileQuadTree::build_node(Node& node, uint32_t tileEdgePx, int depth) {
    const uint32_t spanX = node.maxTx - node.minTx + 1;
    const uint32_t spanY = node.maxTy - node.minTy + 1;
    if (depth >= 8 || (spanX <= 2 && spanY <= 2)) {
        return; // Leaf covers at most 2x2 tiles for minimal traversal overhead
    }

    const uint32_t midTx = node.minTx + spanX / 2;
    const uint32_t midTy = node.minTy + spanY / 2;

    auto makeChild = [&](uint32_t x0, uint32_t y0, uint32_t x1, uint32_t y1) -> std::unique_ptr<Node> {
        if (x0 > x1 || y0 > y1) return nullptr;
        auto c = std::make_unique<Node>();
        c->minTx = x0;
        c->minTy = y0;
        c->maxTx = x1;
        c->maxTy = y1;
        const int32_t px0 = static_cast<int32_t>(x0 * tileEdgePx);
        const int32_t py0 = static_cast<int32_t>(y0 * tileEdgePx);
        const int32_t px1 = std::min(node.bounds.right(), static_cast<int32_t>((x1 + 1) * tileEdgePx));
        const int32_t py1 = std::min(node.bounds.bottom(), static_cast<int32_t>((y1 + 1) * tileEdgePx));
        c->bounds = DirtyRect{px0, py0, std::max<int32_t>(0, px1 - px0), std::max<int32_t>(0, py1 - py0)};
        build_node(*c, tileEdgePx, depth + 1);
        return c;
    };

    node.children[0] = makeChild(node.minTx, node.minTy, (midTx > node.minTx) ? midTx - 1 : node.minTx, (midTy > node.minTy) ? midTy - 1 : node.minTy);
    if (midTx <= node.maxTx && midTx > node.minTx) {
        node.children[1] = makeChild(midTx, node.minTy, node.maxTx, (midTy > node.minTy) ? midTy - 1 : node.minTy);
    }
    if (midTy <= node.maxTy && midTy > node.minTy) {
        node.children[2] = makeChild(node.minTx, midTy, (midTx > node.minTx) ? midTx - 1 : node.minTx, node.maxTy);
    }
    if (midTx <= node.maxTx && midTx > node.minTx && midTy <= node.maxTy && midTy > node.minTy) {
        node.children[3] = makeChild(midTx, midTy, node.maxTx, node.maxTy);
    }
}

void TileQuadTree::query_intersecting(const DirtyRect& mipRect, std::vector<TileCoord>& out) const {
    if (!root_ || mipRect.empty()) return;
    query_node(*root_, mipRect, mipLevel_, out);
}

void TileQuadTree::query_node(
    const Node& node,
    const DirtyRect& target,
    uint16_t mipLevel,
    std::vector<TileCoord>& out
) const {
    if (!node.bounds.intersects(target)) return;
    if (node.isLeaf()) {
        for (uint32_t ty = node.minTy; ty <= node.maxTy; ++ty) {
            for (uint32_t tx = node.minTx; tx <= node.maxTx; ++tx) {
                out.push_back(TileCoord{mipLevel, tx, ty, false});
            }
        }
        return;
    }
    for (const auto& ch : node.children) {
        if (ch) query_node(*ch, target, mipLevel, out);
    }
}

// ============================================================================
// TiledCompositor
// ============================================================================

TiledCompositor::TiledCompositor(
    uint64_t docId,
    TiledCanvasConfig config,
    std::shared_ptr<memory::LruTileEvictor> evictor
)
    : docId_(docId),
      config_(config),
      evictor_(std::move(evictor)) {
    // Clamp tile edge strictly within safe mobile GPU bounds (256 or 512)
    config_.tileEdgePx = (config_.tileEdgePx <= 256) ? 256u : 512u;
    config_.maxMipLevels = std::clamp<uint16_t>(config_.maxMipLevels, 1, 6);

    mips_.reserve(config_.maxMipLevels);
    quadTrees_.resize(config_.maxMipLevels);

    for (uint16_t level = 0; level < config_.maxMipLevels; ++level) {
        const uint32_t div = 1u << level;
        MipLevelDescriptor desc{};
        desc.level = level;
        desc.scaleDivisor = div;
        desc.width = std::max<uint32_t>(1u, (config_.docWidth + div - 1u) / div);
        desc.height = std::max<uint32_t>(1u, (config_.docHeight + div - 1u) / div);
        desc.tileCols = std::max<uint32_t>(1u, (desc.width + config_.tileEdgePx - 1u) / config_.tileEdgePx);
        desc.tileRows = std::max<uint32_t>(1u, (desc.height + config_.tileEdgePx - 1u) / config_.tileEdgePx);
        mips_.push_back(desc);
        quadTrees_[level].build(desc, config_.tileEdgePx);
    }
}

uint16_t TiledCompositor::select_mip_for_zoom(double zoom) const noexcept {
    // When zoom <= 0.125 pick 1/8 or 1/16 mip; zoom >= 0.75 pick full-res mip 0
    if (zoom <= 0.08) return std::min<uint16_t>(4, static_cast<uint16_t>(mips_.size() - 1));
    if (zoom <= 0.16) return std::min<uint16_t>(3, static_cast<uint16_t>(mips_.size() - 1));
    if (zoom <= 0.34) return std::min<uint16_t>(2, static_cast<uint16_t>(mips_.size() - 1));
    if (zoom <= 0.68) return std::min<uint16_t>(1, static_cast<uint16_t>(mips_.size() - 1));
    return 0;
}

const MipLevelDescriptor& TiledCompositor::mip_descriptor(uint16_t level) const noexcept {
    const std::size_t idx = std::min<std::size_t>(level, mips_.size() - 1);
    return mips_[idx];
}

void TiledCompositor::mark_dirty(const DirtyRect& docRect) {
    const DirtyRect clamped = docRect.clamped(static_cast<int32_t>(config_.docWidth), static_cast<int32_t>(config_.docHeight));
    if (!clamped.empty()) {
        pendingDirty_.push_back(clamped);
    }
}

void TiledCompositor::clear_dirty() noexcept {
    pendingDirty_.clear();
}

DirtyRect TiledCompositor::viewport_to_doc_rect(const CameraViewport& cam) const noexcept {
    const double safeZoom = std::max(0.01, cam.zoom);
    const double halfW = (static_cast<double>(cam.screenW) * 0.5) / safeZoom;
    const double halfH = (static_cast<double>(cam.screenH) * 0.5) / safeZoom;
    return DirtyRect{
        static_cast<int32_t>(std::floor(cam.centerX - halfW)),
        static_cast<int32_t>(std::floor(cam.centerY - halfH)),
        static_cast<int32_t>(std::ceil(halfW * 2.0)),
        static_cast<int32_t>(std::ceil(halfH * 2.0))
    }.clamped(static_cast<int32_t>(config_.docWidth), static_cast<int32_t>(config_.docHeight));
}

std::pair<uint32_t, uint32_t> TiledCompositor::tile_dimensions(uint16_t mip, uint32_t tx, uint32_t ty) const noexcept {
    const auto& desc = mip_descriptor(mip);
    const uint32_t x0 = tx * config_.tileEdgePx;
    const uint32_t y0 = ty * config_.tileEdgePx;
    const uint32_t w = (x0 < desc.width) ? std::min(config_.tileEdgePx, desc.width - x0) : 0u;
    const uint32_t h = (y0 < desc.height) ? std::min(config_.tileEdgePx, desc.height - y0) : 0u;
    return {w, h};
}

Result<VisibleRenderBatch> TiledCompositor::render_visible_tiles(
    const CameraViewport& cam,
    const std::vector<LayerTileSource>& layersBottomUp
) {
    VisibleRenderBatch batch{};
    batch.selectedMip = select_mip_for_zoom(cam.zoom);
    const auto& mip = mip_descriptor(batch.selectedMip);
    const int32_t div = static_cast<int32_t>(mip.scaleDivisor);

    const DirtyRect visDoc = viewport_to_doc_rect(cam);
    const int32_t padPx = static_cast<int32_t>(config_.prefetchRingMargin * config_.tileEdgePx);
    const DirtyRect queryMip = DirtyRect{
        visDoc.x / div - padPx,
        visDoc.y / div - padPx,
        (visDoc.width + div - 1) / div + padPx * 2,
        (visDoc.height + div - 1) / div + padPx * 2
    }.clamped(static_cast<int32_t>(mip.width), static_cast<int32_t>(mip.height));

    quadTrees_[batch.selectedMip].query_intersecting(queryMip, batch.visibleTiles);

    const std::size_t totalTiles = static_cast<std::size_t>(mip.tileCols) * mip.tileRows;
    batch.culledTilesEstimate = (totalTiles > batch.visibleTiles.size())
        ? (totalTiles - batch.visibleTiles.size())
        : 0;

    // Pre-project visible doc rect & dirty rects into mip-space tile checks
    const DirtyRect strictVisMip = DirtyRect{
        visDoc.x / div,
        visDoc.y / div,
        std::max<int32_t>(1, (visDoc.width + div - 1) / div),
        std::max<int32_t>(1, (visDoc.height + div - 1) / div)
    };

    for (auto& tc : batch.visibleTiles) {
        const auto [tw, th] = tile_dimensions(tc.mipLevel, tc.tileX, tc.tileY);
        if (tw == 0 || th == 0) continue;
        const DirtyRect tileMipRect{
            static_cast<int32_t>(tc.tileX * config_.tileEdgePx),
            static_cast<int32_t>(tc.tileY * config_.tileEdgePx),
            static_cast<int32_t>(tw),
            static_cast<int32_t>(th)
        };
        tc.isPrefetchMargin = !tileMipRect.intersects(strictVisMip);

        // ROI check: rebuild ONLY if tile overlaps a dirty rect or is absent from cache
        bool needsRebuild = false;
        for (const auto& dr : pendingDirty_) {
            const DirtyRect drMip{
                dr.x / div,
                dr.y / div,
                std::max<int32_t>(1, (dr.width + div - 1) / div),
                std::max<int32_t>(1, (dr.height + div - 1) / div)
            };
            if (tileMipRect.intersects(drMip)) {
                needsRebuild = true;
                break;
            }
        }

        const memory::TileKey cacheKey{docId_, /*compositeLayer=*/0u, tc.mipLevel, 0, tc.tileX, tc.tileY};
        if (!needsRebuild && evictor_) {
            auto hit = evictor_->acquire_tile(cacheKey);
            if (hit) continue;
        }

        auto composited = composite_single_tile(tc.mipLevel, tc.tileX, tc.tileY, layersBottomUp);
        if (!composited) return composited.error();
        if (evictor_) {
            (void)evictor_->put_tile(cacheKey, composited.value(), /*dirty=*/false);
        }
        batch.dirtyRebuiltTiles.push_back(tc);
    }

    pendingDirty_.clear();
    return batch;
}

Result<std::shared_ptr<memory::SharedPixelBlock>> TiledCompositor::composite_single_tile(
    uint16_t mipLevel,
    uint32_t tileX,
    uint32_t tileY,
    const std::vector<LayerTileSource>& layersBottomUp
) {
    const auto [tw, th] = tile_dimensions(mipLevel, tileX, tileY);
    auto block = std::make_shared<memory::SharedPixelBlock>();
    block->width = tw;
    block->height = th;
    block->channels = 4;
    block->bytes.assign(static_cast<std::size_t>(tw) * th * 4ULL, 0u);

    for (const auto& layer : layersBottomUp) {
        if (!layer.visible || layer.opacity <= 0.001f || !layer.fetchTileRgba) continue;
        const float effAlpha = std::clamp(layer.opacity * layer.fill, 0.0f, 1.0f);
        auto src = layer.fetchTileRgba(mipLevel, tileX, tileY, tw, th);
        if (src.size() != block->bytes.size()) continue;
        blend_tile_rgba(block->bytes, src, effAlpha, layer.blendModeId);
    }
    return block;
}

Result<uint64_t> TiledCompositor::export_streaming_strips(
    uint32_t stripHeightPx,
    const std::vector<LayerTileSource>& layersBottomUp,
    const StripEncoderCallback& encoder
) {
    if (!encoder) {
        return Result<uint64_t>::err(ParseErrorCode::InvalidLength, 0, "Missing strip encoder callback");
    }
    const uint32_t stripH = std::clamp<uint32_t>(stripHeightPx, 64u, config_.tileEdgePx);
    const auto& mip0 = mip_descriptor(0);
    uint64_t totalEncodedRows = 0;

    for (uint32_t y = 0; y < mip0.height; y += stripH) {
        const uint32_t curH = std::min(stripH, mip0.height - y);
        std::vector<uint8_t> stripRgba(static_cast<std::size_t>(mip0.width) * curH * 4ULL, 0u);

        const uint32_t tyStart = y / config_.tileEdgePx;
        const uint32_t tyEnd = (y + curH - 1u) / config_.tileEdgePx;

        for (uint32_t ty = tyStart; ty <= tyEnd; ++ty) {
            const uint32_t tileTop = ty * config_.tileEdgePx;
            for (uint32_t tx = 0; tx < mip0.tileCols; ++tx) {
                auto tileRes = composite_single_tile(0, tx, ty, layersBottomUp);
                if (!tileRes) return tileRes.error();
                const auto& tile = *tileRes.value();
                const uint32_t tileLeft = tx * config_.tileEdgePx;

                for (uint32_t row = 0; row < tile.height; ++row) {
                    const uint32_t docY = tileTop + row;
                    if (docY < y || docY >= y + curH) continue;
                    const uint32_t dstRow = docY - y;
                    const std::size_t srcOff = static_cast<std::size_t>(row) * tile.width * 4ULL;
                    const std::size_t dstOff = (static_cast<std::size_t>(dstRow) * mip0.width + tileLeft) * 4ULL;
                    const std::size_t copyBytes = static_cast<std::size_t>(tile.width) * 4ULL;
                    std::copy_n(tile.bytes.data() + srcOff, copyBytes, stripRgba.data() + dstOff);
                }
            }
        }

        auto encRes = encoder(y, mip0.width, curH, stripRgba);
        if (!encRes) return encRes.error();
        totalEncodedRows += curH;
        // Strip buffer drops out of scope immediately — peak RAM stays bounded by 1 horizontal strip!
    }
    return totalEncodedRows;
}

void TiledCompositor::blend_tile_rgba(
    std::vector<uint8_t>& dst,
    const std::vector<uint8_t>& src,
    float effectiveOpacity,
    uint32_t /*blendModeId*/
) const noexcept {
    const std::size_t pixels = dst.size() / 4ULL;
    for (std::size_t i = 0; i < pixels; ++i) {
        const std::size_t o = i * 4ULL;
        const float sA = (static_cast<float>(src[o + 3]) / 255.0f) * effectiveOpacity;
        if (sA <= 0.001f) continue;
        const float dA = static_cast<float>(dst[o + 3]) / 255.0f;
        const float outA = sA + dA * (1.0f - sA);
        if (outA <= 1e-5f) continue;

        for (int c = 0; c < 3; ++c) {
            const float sC = static_cast<float>(src[o + c]) / 255.0f;
            const float dC = static_cast<float>(dst[o + c]) / 255.0f;
            const float outC = (sC * sA + dC * dA * (1.0f - sA)) / outA;
            dst[o + c] = static_cast<uint8_t>(std::clamp(outC * 255.0f + 0.5f, 0.0f, 255.0f));
        }
        dst[o + 3] = static_cast<uint8_t>(std::clamp(outA * 255.0f + 0.5f, 0.0f, 255.0f));
    }
}

} // namespace kroma::engine
