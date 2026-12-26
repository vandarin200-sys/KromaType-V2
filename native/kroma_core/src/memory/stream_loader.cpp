// KromaReverse Core — Priority Streaming Decode Queue (C++20)
// Enforces header-first opening so tab strip (01.jpg | 02.psd | ...) appears immediately,
// followed by active viewport tiles and progressive mip upgrades (1/4 -> 1/2 -> full-res).

#include "kroma/doc_memory_manager.hpp"

#include <algorithm>

namespace kroma::memory {

StreamLoader::StreamLoader(
    std::shared_ptr<LruTileEvictor> evictor,
    HeaderDecodeCallback headerDecoder,
    TileDecodeCallback tileDecoder,
    StatusCallback onStatusChanged,
    uint32_t workerCount
)
    : evictor_(std::move(evictor)),
      headerDecoder_(std::move(headerDecoder)),
      tileDecoder_(std::move(tileDecoder)),
      onStatusChanged_(std::move(onStatusChanged)),
      workerCount_(std::max<uint32_t>(1, workerCount)) {}

StreamLoader::~StreamLoader() {
    stop();
}

void StreamLoader::start() {
    if (running_.exchange(true)) return;
    workers_.reserve(workerCount_);
    for (uint32_t i = 0; i < workerCount_; ++i) {
        workers_.emplace_back([this]() { worker_loop(); });
    }
}

void StreamLoader::stop() {
    if (!running_.exchange(false)) return;
    cv_.notify_all();
    for (auto& t : workers_) {
        if (t.joinable()) t.join();
    }
    workers_.clear();
}

void StreamLoader::enqueue_open_batch(
    const std::vector<std::pair<uint64_t, std::string>>& docs,
    uint64_t initialActiveDocId
) {
    {
        std::lock_guard lock(mutex_);
        // Pass 1: Enqueue lightweight header/metadata reads for ALL tabs first (anti-freeze)
        for (const auto& [docId, path] : docs) {
            DecodeRequest hdrReq{};
            hdrReq.priority = DecodePriority::HeaderMetadata;
            hdrReq.docId = docId;
            hdrReq.isHeaderOnly = true;
            hdrReq.sourcePath = path;
            enqueue_locked(std::move(hdrReq));
        }

        // Pass 2: Active document gets WarmProxyMip -> ActiveViewport; background tabs get ColdThumbnail
        for (const auto& [docId, path] : docs) {
            DecodeRequest thumbReq{};
            thumbReq.priority = (docId == initialActiveDocId)
                ? DecodePriority::WarmProxyMip
                : DecodePriority::ColdThumbnail;
            thumbReq.docId = docId;
            thumbReq.targetMipLevel = (docId == initialActiveDocId) ? 2 : 3;
            thumbReq.tileX = 0;
            thumbReq.tileY = 0;
            thumbReq.sourcePath = path;
            enqueue_locked(std::move(thumbReq));
        }
    }
    cv_.notify_all();
}

void StreamLoader::prioritize_document_viewport(
    uint64_t docId,
    uint32_t docWidth,
    uint32_t docHeight,
    uint32_t tileEdgePx,
    const ViewportRectTiles& visibleTiles,
    const std::string& sourcePath
) {
    const uint32_t safeTile = std::max<uint32_t>(64, tileEdgePx);
    const uint32_t cols = std::max<uint32_t>(1, (docWidth + safeTile - 1) / safeTile);
    const uint32_t rows = std::max<uint32_t>(1, (docHeight + safeTile - 1) / safeTile);

    {
        std::lock_guard lock(mutex_);
        schedule_progressive_mips_locked(docId, visibleTiles, sourcePath);

        // Prefetch 1-tile offscreen margin around visible viewport for smooth panning
        const uint32_t padMinX = (visibleTiles.minTileX > 0) ? visibleTiles.minTileX - 1 : 0;
        const uint32_t padMinY = (visibleTiles.minTileY > 0) ? visibleTiles.minTileY - 1 : 0;
        const uint32_t padMaxX = std::min(cols - 1, visibleTiles.maxTileX + 1);
        const uint32_t padMaxY = std::min(rows - 1, visibleTiles.maxTileY + 1);

        for (uint32_t ty = padMinY; ty <= padMaxY; ++ty) {
            for (uint32_t tx = padMinX; tx <= padMaxX; ++tx) {
                const bool insideViewport =
                    tx >= visibleTiles.minTileX && tx <= visibleTiles.maxTileX &&
                    ty >= visibleTiles.minTileY && ty <= visibleTiles.maxTileY;
                if (insideViewport) continue;

                DecodeRequest req{};
                req.priority = DecodePriority::ActiveOffscreen;
                req.docId = docId;
                req.targetMipLevel = 0;
                req.tileX = tx;
                req.tileY = ty;
                req.sourcePath = sourcePath;
                enqueue_locked(std::move(req));
            }
        }
    }
    if (evictor_) {
        evictor_->set_document_status(docId, DocCacheStatus::Loading);
    }
    if (onStatusChanged_) {
        onStatusChanged_(docId, DocCacheStatus::Loading);
    }
    cv_.notify_all();
}

void StreamLoader::cancel_document(uint64_t docId) {
    std::lock_guard lock(mutex_);
    cancelledEpochs_[docId] = seqCounter_.load(std::memory_order_relaxed);
}

std::size_t StreamLoader::pending_count() const {
    std::lock_guard lock(mutex_);
    return queue_.size();
}

void StreamLoader::enqueue_locked(DecodeRequest req) {
    req.sequence = seqCounter_.fetch_add(1, std::memory_order_relaxed);
    queue_.push(std::move(req));
}

void StreamLoader::schedule_progressive_mips_locked(
    uint64_t docId,
    const ViewportRectTiles& visibleTiles,
    const std::string& sourcePath
) {
    // Progressive mip ladder: 1/4 proxy first (<16ms visual feedback) -> 1/2 -> full-res (mip 0)
    static constexpr uint16_t kMipLadder[3] = {2, 1, 0};
    for (uint16_t mip : kMipLadder) {
        const uint32_t shift = mip;
        const uint32_t minX = visibleTiles.minTileX >> shift;
        const uint32_t minY = visibleTiles.minTileY >> shift;
        const uint32_t maxX = visibleTiles.maxTileX >> shift;
        const uint32_t maxY = visibleTiles.maxTileY >> shift;

        for (uint32_t ty = minY; ty <= maxY; ++ty) {
            for (uint32_t tx = minX; tx <= maxX; ++tx) {
                DecodeRequest req{};
                req.priority = (mip > 0) ? DecodePriority::WarmProxyMip : DecodePriority::ActiveViewport;
                req.docId = docId;
                req.targetMipLevel = mip;
                req.tileX = tx;
                req.tileY = ty;
                req.sourcePath = sourcePath;
                enqueue_locked(std::move(req));
            }
        }
    }
}

void StreamLoader::worker_loop() {
    while (running_.load(std::memory_order_acquire)) {
        DecodeRequest req{};
        {
            std::unique_lock lock(mutex_);
            cv_.wait(lock, [this]() { return !running_.load(std::memory_order_acquire) || !queue_.empty(); });
            if (!running_.load(std::memory_order_acquire)) break;
            req = std::move(const_cast<DecodeRequest&>(queue_.top()));
            queue_.pop();

            if (auto cIt = cancelledEpochs_.find(req.docId); cIt != cancelledEpochs_.end() && req.sequence <= cIt->second) {
                continue; // Drop cancelled stale request
            }
        }

        if (req.isHeaderOnly) {
            if (headerDecoder_) {
                auto slotRes = headerDecoder_(req);
                if (slotRes && evictor_) {
                    auto slot = std::move(slotRes.value());
                    slot.headerParsed = true;
                    slot.cacheStatus = DocCacheStatus::Cached;
                    evictor_->register_document(std::move(slot));
                    if (onStatusChanged_) onStatusChanged_(req.docId, DocCacheStatus::Cached);
                }
            }
            continue;
        }

        if (!tileDecoder_ || !evictor_) continue;
        const TileKey key{req.docId, req.layerId, req.targetMipLevel, 0, req.tileX, req.tileY};

        // Fast-path: check if already resident or spilled on disk before re-decoding source
        auto existing = evictor_->acquire_tile(key);
        if (existing) {
            if (req.targetMipLevel == 0 && onStatusChanged_) {
                evictor_->set_document_status(req.docId, DocCacheStatus::Ready);
                onStatusChanged_(req.docId, DocCacheStatus::Ready);
            }
            continue;
        }

        auto decoded = tileDecoder_(req);
        if (decoded) {
            (void)evictor_->put_tile(key, std::move(decoded.value()), /*dirty=*/false);
            const DocCacheStatus nextStatus = (req.targetMipLevel == 0)
                ? DocCacheStatus::Ready
                : DocCacheStatus::Cached;
            evictor_->set_document_status(req.docId, nextStatus);
            if (onStatusChanged_) onStatusChanged_(req.docId, nextStatus);
        }
    }
}

} // namespace kroma::memory
