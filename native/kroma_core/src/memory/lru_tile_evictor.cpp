// KromaReverse Core — LRU Tile Evictor, Dirty-Safe Disk Spill/Reload,
// Copy-on-Write (CoW) Ref-Counted Blocks, and iOS/Android Memory Pressure Hooks.

#include "kroma/doc_memory_manager.hpp"

#include <algorithm>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <sstream>

namespace kroma::memory {

namespace {

constexpr uint32_t kSpillMagic = 0x4B525431u; // "KRT1"

struct SpillFileHeader {
    uint32_t magic{kSpillMagic};
    uint32_t codec{0};
    uint64_t uncompressedSize{0};
    uint64_t payloadSize{0};
    uint32_t fnvChecksum{0};
    uint32_t reserved{0};
};

uint32_t fnv1a_32(const uint8_t* data, std::size_t len) noexcept {
    uint32_t h = 2166136261u;
    for (std::size_t i = 0; i < len; ++i) {
        h ^= data[i];
        h *= 16777619u;
    }
    return h;
}

// Fast zero-dependency RLE8 (PackBits-style) codec for RGBA tile spill cache.
// Replace inside write_tile/read_tile with LZ4_compress_default / ZSTD_compress when linked.
std::vector<uint8_t> rle8_encode(const std::vector<uint8_t>& src) {
    std::vector<uint8_t> dst;
    dst.reserve(src.size() / 2 + 16);
    std::size_t i = 0;
    const std::size_t n = src.size();
    while (i < n) {
        std::size_t run = 1;
        while (i + run < n && run < 128 && src[i + run] == src[i]) {
            ++run;
        }
        if (run >= 3) {
            dst.push_back(static_cast<uint8_t>(0x80u | (run - 1)));
            dst.push_back(src[i]);
            i += run;
        } else {
            const std::size_t litStart = i;
            std::size_t litLen = 0;
            while (i + litLen < n && litLen < 128) {
                if (i + litLen + 2 < n &&
                    src[i + litLen] == src[i + litLen + 1] &&
                    src[i + litLen] == src[i + litLen + 2]) {
                    break;
                }
                ++litLen;
            }
            if (litLen == 0) litLen = 1;
            dst.push_back(static_cast<uint8_t>(litLen - 1));
            dst.insert(dst.end(), src.begin() + static_cast<std::ptrdiff_t>(litStart),
                       src.begin() + static_cast<std::ptrdiff_t>(litStart + litLen));
            i += litLen;
        }
    }
    return dst;
}

Result<std::vector<uint8_t>> rle8_decode(const uint8_t* src, std::size_t srcSize, std::size_t expectedSize) {
    std::vector<uint8_t> out;
    out.reserve(expectedSize);
    std::size_t i = 0;
    while (i < srcSize) {
        const uint8_t ctrl = src[i++];
        if ((ctrl & 0x80u) != 0) {
            if (i >= srcSize) {
                return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, i, "Truncated RLE8 run");
            }
            const std::size_t count = static_cast<std::size_t>((ctrl & 0x7Fu) + 1);
            const uint8_t val = src[i++];
            if (out.size() + count > expectedSize) {
                return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, i, "RLE8 output overflow");
            }
            out.insert(out.end(), count, val);
        } else {
            const std::size_t count = static_cast<std::size_t>(ctrl + 1);
            if (i + count > srcSize || out.size() + count > expectedSize) {
                return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, i, "Truncated RLE8 literal");
            }
            out.insert(out.end(), src + i, src + i + count);
            i += count;
        }
    }
    if (out.size() != expectedSize) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, i, "RLE8 size mismatch");
    }
    return out;
}

} // namespace

// ============================================================================
// LocalSpillDiskStore
// ============================================================================

LocalSpillDiskStore::LocalSpillDiskStore(std::string cacheRootDir)
    : cacheRoot_(std::move(cacheRootDir)) {
    std::error_code ec;
    std::filesystem::create_directories(cacheRoot_, ec);
}

Result<std::size_t> LocalSpillDiskStore::write_tile(
    const TileKey& key,
    const std::vector<uint8_t>& rgba,
    SpillCodec codec,
    std::string& outPath
) {
    std::error_code ec;
    const std::filesystem::path dir = std::filesystem::path(cacheRoot_) / std::to_string(key.docId);
    std::filesystem::create_directories(dir, ec);
    if (ec) {
        return Result<std::size_t>::err(ParseErrorCode::InvalidLength, 0, "Failed to create spill dir: " + ec.message());
    }

    std::ostringstream name;
    name << "L" << key.layerId << "_M" << key.mipLevel << "_" << key.tileX << "x" << key.tileY << ".krt";
    const std::filesystem::path fullPath = dir / name.str();
    outPath = fullPath.string();

    std::vector<uint8_t> payload;
    SpillCodec actualCodec = codec;
    if (codec == SpillCodec::Rle8 || codec == SpillCodec::Lz4 || codec == SpillCodec::Zstd) {
        // NOTE: Plug LZ4_compress_default / ZSTD_compress here when optional libs are enabled.
        payload = rle8_encode(rgba);
        actualCodec = SpillCodec::Rle8;
        if (payload.size() >= rgba.size()) {
            payload = rgba;
            actualCodec = SpillCodec::Raw;
        }
    } else {
        payload = rgba;
        actualCodec = SpillCodec::Raw;
    }

    SpillFileHeader hdr{};
    hdr.magic = kSpillMagic;
    hdr.codec = static_cast<uint32_t>(actualCodec);
    hdr.uncompressedSize = rgba.size();
    hdr.payloadSize = payload.size();
    hdr.fnvChecksum = fnv1a_32(payload.data(), payload.size());

    // Write atomically via temp file to guarantee dirty-flush integrity on crash
    const std::string tmpPath = outPath + ".tmp";
    std::ofstream out(tmpPath, std::ios::binary | std::ios::trunc);
    if (!out) {
        return Result<std::size_t>::err(ParseErrorCode::UnexpectedEof, 0, "Cannot open spill temp file");
    }
    out.write(reinterpret_cast<const char*>(&hdr), sizeof(hdr));
    if (!payload.empty()) {
        out.write(reinterpret_cast<const char*>(payload.data()), static_cast<std::streamsize>(payload.size()));
    }
    out.flush();
    if (!out.good()) {
        return Result<std::size_t>::err(ParseErrorCode::UnexpectedEof, 0, "Spill write failed");
    }
    out.close();

    std::filesystem::rename(tmpPath, outPath, ec);
    if (ec) {
        std::filesystem::remove(tmpPath, ec);
        return Result<std::size_t>::err(ParseErrorCode::UnexpectedEof, 0, "Atomic spill rename failed");
    }
    return sizeof(hdr) + payload.size();
}

Result<std::vector<uint8_t>> LocalSpillDiskStore::read_tile(
    const std::string& path,
    SpillCodec /*hintCodec*/,
    std::size_t expectedBytes
) {
    std::ifstream in(path, std::ios::binary);
    if (!in) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::UnexpectedEof, 0, "Missing spill tile on disk");
    }
    SpillFileHeader hdr{};
    in.read(reinterpret_cast<char*>(&hdr), sizeof(hdr));
    if (!in || hdr.magic != kSpillMagic) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::InvalidSignature, 0, "Invalid spill tile header");
    }
    if (expectedBytes > 0 && hdr.uncompressedSize != expectedBytes) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::InvalidLength, 0, "Spill tile size mismatch");
    }

    std::vector<uint8_t> payload(static_cast<std::size_t>(hdr.payloadSize));
    if (!payload.empty()) {
        in.read(reinterpret_cast<char*>(payload.data()), static_cast<std::streamsize>(payload.size()));
        if (!in) {
            return Result<std::vector<uint8_t>>::err(ParseErrorCode::UnexpectedEof, 0, "Truncated spill payload");
        }
    }
    if (fnv1a_32(payload.data(), payload.size()) != hdr.fnvChecksum) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, 0, "Spill tile checksum failed");
    }

    const auto storedCodec = static_cast<SpillCodec>(hdr.codec);
    if (storedCodec == SpillCodec::Rle8) {
        return rle8_decode(payload.data(), payload.size(), static_cast<std::size_t>(hdr.uncompressedSize));
    }
    return payload;
}

Result<void> LocalSpillDiskStore::remove_tile(const std::string& path) {
    if (path.empty()) return {};
    std::error_code ec;
    std::filesystem::remove(path, ec);
    return {};
}

// ============================================================================
// LruTileEvictor
// ============================================================================

LruTileEvictor::LruTileEvictor(MemoryBudget budget, std::shared_ptr<TileDiskStore> diskStore)
    : budget_(budget), diskStore_(std::move(diskStore)) {}

void LruTileEvictor::register_document(DocumentSlot slot) {
    std::lock_guard lock(mutex_);
    slot.lastFocusedTick = tickCounter_++;
    docs_[slot.docId] = std::move(slot);
}

void LruTileEvictor::unregister_document(uint64_t docId) {
    std::lock_guard lock(mutex_);
    for (auto it = tiles_.begin(); it != tiles_.end(); ) {
        if (it->first.docId == docId) {
            if (auto lruIt = lruIndex_.find(it->first); lruIt != lruIndex_.end()) {
                lruOrder_.erase(lruIt->second);
                lruIndex_.erase(lruIt);
            }
            if (it->second.spilledOnDisk && diskStore_) {
                (void)diskStore_->remove_tile(it->second.diskPath);
            }
            budget_.currentResidentBytes -= std::min(budget_.currentResidentBytes, it->second.residentBytes);
            budget_.currentSpilledBytes -= std::min(budget_.currentSpilledBytes, it->second.spilledBytes);
            it = tiles_.erase(it);
        } else {
            ++it;
        }
    }
    docs_.erase(docId);
    if (activeHotDocId_ == docId) activeHotDocId_ = 0;
}

std::optional<DocumentSlot> LruTileEvictor::get_document(uint64_t docId) const {
    std::lock_guard lock(mutex_);
    auto it = docs_.find(docId);
    if (it == docs_.end()) return std::nullopt;
    return it->second;
}

std::vector<DocumentSlot> LruTileEvictor::all_documents() const {
    std::lock_guard lock(mutex_);
    std::vector<DocumentSlot> out;
    out.reserve(docs_.size());
    for (const auto& [_, slot] : docs_) out.push_back(slot);
    return out;
}

Result<void> LruTileEvictor::promote_document_to_hot(uint64_t docId) {
    std::lock_guard lock(mutex_);
    auto targetIt = docs_.find(docId);
    if (targetIt == docs_.end()) {
        return Result<void>::err(ParseErrorCode::InvalidLength, 0, "Document slot not registered");
    }

    activeHotDocId_ = docId;
    targetIt->second.tier = ResidencyTier::Hot;
    targetIt->second.lastFocusedTick = tickCounter_++;

    // Collect non-active docs sorted by recency (most recent first)
    std::vector<DocumentSlot*> others;
    for (auto& [id, slot] : docs_) {
        if (id != docId) others.push_back(&slot);
    }
    std::sort(others.begin(), others.end(), [](const DocumentSlot* a, const DocumentSlot* b) {
        return a->lastFocusedTick > b->lastFocusedTick;
    });

    // Enforce residency policy: strictly 1 HOT, up to maxWarmDocuments WARM, remainder COLD
    for (std::size_t i = 0; i < others.size(); ++i) {
        DocumentSlot* d = others[i];
        const ResidencyTier nextTier = (i < budget_.maxWarmDocuments) ? ResidencyTier::Warm : ResidencyTier::Cold;
        d->tier = nextTier;
        if (nextTier == ResidencyTier::Warm) {
            // Keep mip >= 1 (1/2 or 1/4 proxy) resident for <16ms tab switch; spill full-res mip 0
            for (auto& [key, entry] : tiles_) {
                if (key.docId == d->docId && key.mipLevel == 0 && entry.block) {
                    (void)spill_single_entry_locked(entry);
                }
            }
        } else {
            // COLD: spill all pixel tiles to disk cache, keeping only 160-256px thumbnail & manifest
            for (auto& [key, entry] : tiles_) {
                if (key.docId == d->docId && entry.block) {
                    (void)spill_single_entry_locked(entry);
                }
            }
            d->cacheStatus = DocCacheStatus::Cached;
        }
    }
    recompute_tier_accounting_locked();
    return {};
}

void LruTileEvictor::set_document_status(uint64_t docId, DocCacheStatus status) {
    std::lock_guard lock(mutex_);
    if (auto it = docs_.find(docId); it != docs_.end()) {
        it->second.cacheStatus = status;
    }
}

void LruTileEvictor::mark_document_dirty(uint64_t docId, bool dirty) {
    std::lock_guard lock(mutex_);
    if (auto it = docs_.find(docId); it != docs_.end()) {
        it->second.dirty = dirty;
    }
}

Result<void> LruTileEvictor::put_tile(
    const TileKey& key,
    std::shared_ptr<SharedPixelBlock> block,
    bool dirty
) {
    if (!block) return Result<void>::err(ParseErrorCode::InvalidLength, 0, "Null pixel block");
    {
        std::lock_guard lock(mutex_);
        auto& entry = tiles_[key];
        if (entry.block) {
            budget_.currentResidentBytes -= std::min(budget_.currentResidentBytes, entry.residentBytes);
        }
        entry.key = key;
        entry.block = std::move(block);
        entry.block->dirty = dirty || entry.block->dirty;
        entry.residentBytes = entry.block->byte_size();
        entry.dirty = dirty || entry.dirty;
        entry.lastAccessTick = tickCounter_++;
        budget_.currentResidentBytes += entry.residentBytes;

        if (entry.dirty) {
            if (auto dIt = docs_.find(key.docId); dIt != docs_.end()) {
                dIt->second.dirty = true;
            }
        }
        touch_lru_locked(key);
        recompute_tier_accounting_locked();
    }
    if (budget_snapshot().over_soft_cap()) {
        (void)enforce_budget();
    }
    return {};
}

Result<std::shared_ptr<SharedPixelBlock>> LruTileEvictor::acquire_tile(const TileKey& key) {
    std::string diskPath;
    SpillCodec codec = SpillCodec::Rle8;
    std::size_t expectedBytes = 0;

    {
        std::lock_guard lock(mutex_);
        auto it = tiles_.find(key);
        if (it == tiles_.end()) {
            return Result<std::shared_ptr<SharedPixelBlock>>::err(ParseErrorCode::UnexpectedEof, 0, "Tile not found");
        }
        if (it->second.block) {
            it->second.lastAccessTick = tickCounter_++;
            touch_lru_locked(key);
            return it->second.block;
        }
        if (!it->second.spilledOnDisk || !diskStore_) {
            return Result<std::shared_ptr<SharedPixelBlock>>::err(ParseErrorCode::UnexpectedEof, 0, "Tile not resident or spilled");
        }
        diskPath = it->second.diskPath;
        codec = it->second.codec;
        expectedBytes = it->second.residentBytes;
    }

    // Reload outside mutex to avoid stalling concurrent UI/tab switches
    auto decoded = diskStore_->read_tile(diskPath, codec, expectedBytes);
    if (!decoded) return decoded.error();

    auto reloaded = std::make_shared<SharedPixelBlock>();
    reloaded->resourceId = nextBlockId_.fetch_add(1, std::memory_order_relaxed);
    reloaded->kind = SharedResourceKind::RasterTile;
    reloaded->bytes = std::move(decoded.value());
    reloaded->dirty = false;

    std::lock_guard lock(mutex_);
    auto it = tiles_.find(key);
    if (it != tiles_.end()) {
        if (!it->second.block) {
            it->second.residentBytes = reloaded->byte_size();
            budget_.currentResidentBytes += it->second.residentBytes;
        }
        it->second.block = reloaded;
        it->second.lastAccessTick = tickCounter_++;
        touch_lru_locked(key);
        recompute_tier_accounting_locked();
    }
    return reloaded;
}

void LruTileEvictor::mark_tile_dirty(const TileKey& key) {
    std::lock_guard lock(mutex_);
    if (auto it = tiles_.find(key); it != tiles_.end()) {
        it->second.dirty = true;
        if (it->second.block) it->second.block->dirty = true;
    }
    if (auto dIt = docs_.find(key.docId); dIt != docs_.end()) {
        dIt->second.dirty = true;
    }
}

std::shared_ptr<SharedPixelBlock> LruTileEvictor::clone_cow_ref(
    const std::shared_ptr<SharedPixelBlock>& src
) {
    if (!src) return nullptr;
    src->refCount.fetch_add(1, std::memory_order_relaxed);
    return src; // Zero-copy share until ensure_unique_writable() is called
}

Result<std::shared_ptr<SharedPixelBlock>> LruTileEvictor::ensure_unique_writable(const TileKey& key) {
    std::lock_guard lock(mutex_);
    auto it = tiles_.find(key);
    if (it == tiles_.end() || !it->second.block) {
        return Result<std::shared_ptr<SharedPixelBlock>>::err(ParseErrorCode::UnexpectedEof, 0, "Tile not resident for CoW split");
    }
    auto& current = it->second.block;
    if (current.use_count() == 1 && current->refCount.load(std::memory_order_acquire) <= 1) {
        current->dirty = true;
        it->second.dirty = true;
        return current;
    }

    // CoW detachment: copy buffer only on actual write mutation
    auto detached = std::make_shared<SharedPixelBlock>();
    detached->resourceId = nextBlockId_.fetch_add(1, std::memory_order_relaxed);
    detached->kind = current->kind;
    detached->width = current->width;
    detached->height = current->height;
    detached->channels = current->channels;
    detached->bytes = current->bytes;
    detached->dirty = true;

    current->refCount.fetch_sub(1, std::memory_order_relaxed);
    current = detached;
    it->second.dirty = true;
    it->second.residentBytes = detached->byte_size();
    budget_.currentResidentBytes += detached->byte_size();
    recompute_tier_accounting_locked();
    return detached;
}

Result<void> LruTileEvictor::spill_single_entry_locked(TileEntry& entry) {
    if (!entry.block) return {};
    // Dirty-flag safety: never drop a dirty tile silently! Must flush to disk first.
    if (entry.dirty || !entry.spilledOnDisk) {
        if (!diskStore_) {
            return Result<void>::err(ParseErrorCode::OutOfMemory, 0, "No disk store available to flush dirty tile");
        }
        std::string path;
        auto written = diskStore_->write_tile(entry.key, entry.block->bytes, entry.codec, path);
        if (!written) return written.error();

        if (entry.spilledOnDisk) {
            budget_.currentSpilledBytes -= std::min(budget_.currentSpilledBytes, entry.spilledBytes);
        }
        entry.diskPath = std::move(path);
        entry.spilledBytes = written.value();
        entry.spilledOnDisk = true;
        entry.dirty = false;
        budget_.currentSpilledBytes += entry.spilledBytes;
    }

    const std::size_t freed = entry.block->byte_size();
    entry.residentBytes = freed; // Keep expected uncompressed byte count for safe reload
    entry.block->refCount.fetch_sub(1, std::memory_order_relaxed);
    entry.block.reset();
    budget_.currentResidentBytes -= std::min(budget_.currentResidentBytes, freed);
    return {};
}

Result<EvictionReport> LruTileEvictor::enforce_budget() {
    return evict_to_target(budget_.softCapBytes, activeHotDocId_);
}

Result<EvictionReport> LruTileEvictor::evict_to_target(
    std::size_t targetResidentBytes,
    uint64_t protectedHotDocId
) {
    std::lock_guard lock(mutex_);
    EvictionReport report{};

    // Pass 1: Evict from Cold/Warm docs strictly before touching Hot doc tiles
    for (int pass = 0; pass < 2 && budget_.currentResidentBytes > targetResidentBytes; ++pass) {
        auto it = lruOrder_.end();
        while (it != lruOrder_.begin() && budget_.currentResidentBytes > targetResidentBytes) {
            --it;
            const TileKey key = *it;
            if (pass == 0 && key.docId == protectedHotDocId) continue;

            auto tileIt = tiles_.find(key);
            if (tileIt == tiles_.end() || !tileIt->second.block) continue;

            const bool wasDirty = tileIt->second.dirty;
            const std::size_t before = budget_.currentResidentBytes;
            auto spilled = spill_single_entry_locked(tileIt->second);
            if (!spilled) continue; // Keep tile in RAM rather than losing dirty data!

            ++report.evictedTiles;
            if (wasDirty) ++report.flushedDirtyTiles;
            report.freedBytes += (before - budget_.currentResidentBytes);
        }
    }

    report.remainingResidentBytes = budget_.currentResidentBytes;
    recompute_tier_accounting_locked();
    return report;
}

Result<EvictionReport> LruTileEvictor::flush_and_spill_document_tiles(uint64_t docId, uint16_t minMipToKeep) {
    std::lock_guard lock(mutex_);
    EvictionReport report{};
    for (auto& [key, entry] : tiles_) {
        if (key.docId != docId || !entry.block) continue;
        if (key.mipLevel >= minMipToKeep) continue;
        const bool wasDirty = entry.dirty;
        const std::size_t before = budget_.currentResidentBytes;
        auto res = spill_single_entry_locked(entry);
        if (!res) return res.error();
        ++report.evictedTiles;
        if (wasDirty) ++report.flushedDirtyTiles;
        report.freedBytes += (before - budget_.currentResidentBytes);
    }
    report.remainingResidentBytes = budget_.currentResidentBytes;
    recompute_tier_accounting_locked();
    return report;
}

// iOS didReceiveMemoryWarning: aggressively flush & drop all Warm/Cold tiles, keep only active HOT viewport
Result<EvictionReport> LruTileEvictor::on_ios_memory_warning() {
    {
        std::lock_guard lock(mutex_);
        for (auto& [id, slot] : docs_) {
            if (id != activeHotDocId_) slot.tier = ResidencyTier::Cold;
        }
    }
    return evict_to_target(budget_.effectiveLimitBytes / 3, activeHotDocId_);
}

// Android onTrimMemory(level): progressive shedding matched to ComponentCallbacks2 levels
Result<EvictionReport> LruTileEvictor::on_android_trim_memory(int trimLevel) {
    // ComponentCallbacks2 constants:
    // TRIM_MEMORY_RUNNING_MODERATE = 5, RUNNING_LOW = 10, RUNNING_CRITICAL = 15, UI_HIDDEN = 20
    if (trimLevel >= 15) {
        return on_ios_memory_warning();
    }
    if (trimLevel >= 10) {
        return evict_to_target(budget_.softCapBytes / 2, activeHotDocId_);
    }
    if (trimLevel >= 5) {
        return evict_to_target(budget_.softCapBytes, activeHotDocId_);
    }
    return EvictionReport{};
}

MemoryBudget LruTileEvictor::budget_snapshot() const {
    std::lock_guard lock(mutex_);
    return budget_;
}

void LruTileEvictor::touch_lru_locked(const TileKey& key) {
    if (auto idxIt = lruIndex_.find(key); idxIt != lruIndex_.end()) {
        lruOrder_.splice(lruOrder_.begin(), lruOrder_, idxIt->second);
    } else {
        lruOrder_.push_front(key);
        lruIndex_[key] = lruOrder_.begin();
    }
}

void LruTileEvictor::recompute_tier_accounting_locked() {
    for (auto& [_, d] : docs_) {
        d.residentBytes = 0;
        d.spilledBytes = 0;
        d.residentTileKeys.clear();
    }
    for (const auto& [key, entry] : tiles_) {
        auto dIt = docs_.find(key.docId);
        if (dIt == docs_.end()) continue;
        if (entry.block) {
            dIt->second.residentBytes += entry.residentBytes;
            dIt->second.residentTileKeys.push_back(key);
        }
        if (entry.spilledOnDisk) {
            dIt->second.spilledBytes += entry.spilledBytes;
        }
    }
}

} // namespace kroma::memory
