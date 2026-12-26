#pragma once
// KromaReverse Core — Multi-Document Memory & Streaming Manager (C++20)
// Tiered Residency (Hot / Warm / Cold), Dynamic RAM Budget, Dirty-Safe LRU Tile Eviction,
// Disk Spill/Reload Codec Hooks (LZ4/Zstd/BC7/ASTC-ready), CoW Ref-Counted Resources,
// and Priority Streaming Decode Queue for instant tab switches (<16ms proxy fast-path).
// Zero C++ exceptions thrown across mobile ABI boundaries (uses kroma::Result<T>).

#include "kroma/formats.hpp"

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <functional>
#include <list>
#include <memory>
#include <mutex>
#include <optional>
#include <queue>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

namespace kroma::memory {

// ============================================================================
// 1. Tiered Document Residency & Status
// ============================================================================

enum class ResidencyTier : uint8_t {
    Cold = 0, // Thumbnail (160-256px) + manifest only; pixel tiles spilled to disk cache
    Warm = 1, // Proxy/mip pyramid (1/2 or 1/4 res) + layer metadata; ready for <16ms promote
    Hot  = 2  // Strictly 1 active doc: full-res tile cache, active DAG graph, undo/redo ring
};

enum class DocCacheStatus : uint8_t {
    Loading = 0, // Background header/tile decode in progress
    Cached  = 1, // Proxy or cold disk snapshot available
    Ready   = 2  // Active full-res viewport tiles resident
};

enum class MemoryPressureLevel : uint8_t {
    None     = 0,
    Moderate = 1, // Android TRIM_MEMORY_RUNNING_MODERATE / background LRU trim
    Low      = 2, // Android TRIM_MEMORY_RUNNING_LOW
    Critical = 3  // iOS didReceiveMemoryWarning / Android TRIM_MEMORY_RUNNING_CRITICAL
};

// ============================================================================
// 2. Tile Addressing & Memory Budget
// ============================================================================

struct TileKey {
    uint64_t docId{0};
    uint32_t layerId{0};
    uint16_t mipLevel{0};   // 0 = full-res, 1 = 1/2, 2 = 1/4, 3 = 1/8
    uint16_t reserved{0};
    uint32_t tileX{0};
    uint32_t tileY{0};

    [[nodiscard]] bool operator==(const TileKey& other) const noexcept {
        return docId == other.docId &&
               layerId == other.layerId &&
               mipLevel == other.mipLevel &&
               tileX == other.tileX &&
               tileY == other.tileY;
    }
};

struct TileKeyHash {
    [[nodiscard]] std::size_t operator()(const TileKey& k) const noexcept {
        uint64_t h = k.docId * 0x9e3779b97f4a7c15ULL;
        h ^= (static_cast<uint64_t>(k.layerId) << 32) | (static_cast<uint64_t>(k.mipLevel) << 16);
        h ^= (static_cast<uint64_t>(k.tileX) << 20) ^ (static_cast<uint64_t>(k.tileY) * 0xbf58476d1ce4e5b9ULL);
        h ^= (h >> 30);
        h *= 0xbf58476d1ce4e5b9ULL;
        h ^= (h >> 27);
        return static_cast<std::size_t>(h);
    }
};

struct MemoryBudget {
    std::size_t deviceTotalRamBytes{0};
    double ramFraction{0.30};             // Dynamic target: 25-35% of device RAM
    std::size_t hardCapBytes{1536ULL * 1024ULL * 1024ULL}; // Hard mobile ceiling (1.5 GiB)
    std::size_t softCapBytes{0};          // Computed target (default 85% of effective limit)
    std::size_t effectiveLimitBytes{0};   // min(deviceTotalRamBytes * ramFraction, hardCapBytes)
    std::size_t currentResidentBytes{0};
    std::size_t currentSpilledBytes{0};
    uint32_t maxWarmDocuments{2};         // Keep at most 1-2 recent tabs in Warm tier
    uint32_t tileEdgePx{256};

    static MemoryBudget from_device_ram(
        std::size_t totalRamBytes,
        double fraction = 0.30,
        std::size_t platformHardCapBytes = 1536ULL * 1024ULL * 1024ULL
    ) noexcept {
        MemoryBudget b{};
        b.deviceTotalRamBytes = totalRamBytes;
        b.ramFraction = std::clamp(fraction, 0.25, 0.35);
        b.hardCapBytes = platformHardCapBytes;
        const std::size_t fractional = static_cast<std::size_t>(static_cast<double>(totalRamBytes) * b.ramFraction);
        b.effectiveLimitBytes = std::max<std::size_t>(
            64ULL * 1024ULL * 1024ULL,
            std::min(fractional, b.hardCapBytes)
        );
        b.softCapBytes = static_cast<std::size_t>(static_cast<double>(b.effectiveLimitBytes) * 0.85);
        return b;
    }

    [[nodiscard]] bool over_soft_cap() const noexcept { return currentResidentBytes > softCapBytes; }
    [[nodiscard]] bool over_hard_cap() const noexcept { return currentResidentBytes > effectiveLimitBytes; }
};

// ============================================================================
// 3. Copy-on-Write (CoW) Shared Resource Handle (Patterns / Brushes / LUTs / Layers)
// ============================================================================

enum class SharedResourceKind : uint8_t {
    RasterTile = 0,
    BrushTip,
    PatternTile,
    Lut3D,
    MaskBuffer
};

struct SharedPixelBlock {
    uint64_t resourceId{0};
    SharedResourceKind kind{SharedResourceKind::RasterTile};
    uint32_t width{0};
    uint32_t height{0};
    uint32_t channels{4};
    std::vector<uint8_t> bytes;
    std::atomic<uint32_t> refCount{1};
    bool dirty{false};

    [[nodiscard]] std::size_t byte_size() const noexcept { return bytes.size(); }
};

// ============================================================================
// 4. Tile Entry & Document Slot
// ============================================================================

enum class SpillCodec : uint8_t {
    Raw    = 0,
    Rle8   = 1, // Built-in zero-dependency fast spill codec
    Lz4    = 2, // Hook for optional liblz4
    Zstd   = 3, // Hook for optional libzstd
    Astc   = 4, // GPU compressed mobile proxy
    Bc7    = 5  // Desktop/high-tier compressed proxy
};

struct TileEntry {
    TileKey key{};
    std::shared_ptr<SharedPixelBlock> block{}; // CoW shared buffer; null when spilled to disk
    std::size_t residentBytes{0};
    std::size_t spilledBytes{0};
    bool dirty{false};
    bool spilledOnDisk{false};
    SpillCodec codec{SpillCodec::Rle8};
    uint64_t lastAccessTick{0};
    std::string diskPath;
};

struct ThumbnailProxy {
    uint32_t width{0};   // Target 160-256px max dimension
    uint32_t height{0};
    std::vector<uint8_t> rgba8;
};

struct DocumentSlot {
    uint64_t docId{0};
    std::string displayName; // Original filename e.g. "01.jpg", "portrait.psd"
    std::string sourcePath;
    uint32_t width{0};
    uint32_t height{0};
    uint32_t layerCount{0};
    ResidencyTier tier{ResidencyTier::Cold};
    DocCacheStatus cacheStatus{DocCacheStatus::Loading};
    bool dirty{false};
    bool headerParsed{false};
    uint64_t lastFocusedTick{0};
    std::size_t residentBytes{0};
    std::size_t spilledBytes{0};
    ThumbnailProxy thumbnail{};
    std::string manifestDiskPath;
    std::vector<TileKey> residentTileKeys;
};

// ============================================================================
// 5. Disk Spill Codec Interface (LZ4 / Zstd / RLE8 pluggable)
// ============================================================================

class TileDiskStore {
public:
    virtual ~TileDiskStore() = default;
    virtual Result<std::size_t> write_tile(const TileKey& key, const std::vector<uint8_t>& rgba, SpillCodec codec, std::string& outPath) = 0;
    virtual Result<std::vector<uint8_t>> read_tile(const std::string& path, SpillCodec codec, std::size_t expectedBytes) = 0;
    virtual Result<void> remove_tile(const std::string& path) = 0;
};

// Built-in PackBits-style RLE8 disk cache store (swappable with LZ4/Zstd)
class LocalSpillDiskStore final : public TileDiskStore {
public:
    explicit LocalSpillDiskStore(std::string cacheRootDir);

    Result<std::size_t> write_tile(const TileKey& key, const std::vector<uint8_t>& rgba, SpillCodec codec, std::string& outPath) override;
    Result<std::vector<uint8_t>> read_tile(const std::string& path, SpillCodec codec, std::size_t expectedBytes) override;
    Result<void> remove_tile(const std::string& path) override;

private:
    std::string cacheRoot_;
};

// ============================================================================
// 6. LRU Tile Evictor & CoW Residency Manager
// ============================================================================

struct EvictionReport {
    uint32_t evictedTiles{0};
    uint32_t flushedDirtyTiles{0};
    std::size_t freedBytes{0};
    std::size_t remainingResidentBytes{0};
};

class LruTileEvictor {
public:
    LruTileEvictor(MemoryBudget budget, std::shared_ptr<TileDiskStore> diskStore);

    // Document slot lifecycle
    void register_document(DocumentSlot slot);
    void unregister_document(uint64_t docId);
    [[nodiscard]] std::optional<DocumentSlot> get_document(uint64_t docId) const;
    [[nodiscard]] std::vector<DocumentSlot> all_documents() const;

    // Fast-path promotion: sets target doc to HOT, demotes prior HOT to WARM, oldest WARM to COLD
    Result<void> promote_document_to_hot(uint64_t docId);
    void set_document_status(uint64_t docId, DocCacheStatus status);
    void mark_document_dirty(uint64_t docId, bool dirty);

    // Tile insertion, touch, and lazy reload from disk spill
    Result<void> put_tile(const TileKey& key, std::shared_ptr<SharedPixelBlock> block, bool dirty);
    Result<std::shared_ptr<SharedPixelBlock>> acquire_tile(const TileKey& key);
    void mark_tile_dirty(const TileKey& key);

    // Copy-on-Write (CoW): duplicates reference without copying pixels until mutated
    [[nodiscard]] std::shared_ptr<SharedPixelBlock> clone_cow_ref(const std::shared_ptr<SharedPixelBlock>& src);
    Result<std::shared_ptr<SharedPixelBlock>> ensure_unique_writable(const TileKey& key);

    // Eviction with dirty-flag flush-before-drop guarantee
    Result<EvictionReport> enforce_budget();
    Result<EvictionReport> evict_to_target(std::size_t targetResidentBytes, uint64_t protectedHotDocId);
    Result<EvictionReport> flush_and_spill_document_tiles(uint64_t docId, uint16_t minMipToKeep);

    // Mobile OS memory pressure hooks
    Result<EvictionReport> on_ios_memory_warning();
    Result<EvictionReport> on_android_trim_memory(int trimLevel);

    [[nodiscard]] MemoryBudget budget_snapshot() const;

private:
    Result<void> spill_single_entry_locked(TileEntry& entry);
    void touch_lru_locked(const TileKey& key);
    void recompute_tier_accounting_locked();

    mutable std::mutex mutex_;
    MemoryBudget budget_;
    std::shared_ptr<TileDiskStore> diskStore_;
    uint64_t tickCounter_{1};
    uint64_t activeHotDocId_{0};
    std::atomic<uint64_t> nextBlockId_{1};

    std::unordered_map<uint64_t, DocumentSlot> docs_;
    std::unordered_map<TileKey, TileEntry, TileKeyHash> tiles_;
    // Front = most recently used, Back = least recently used eviction candidate
    std::list<TileKey> lruOrder_;
    std::unordered_map<TileKey, std::list<TileKey>::iterator, TileKeyHash> lruIndex_;
};

// ============================================================================
// 7. Priority Streaming Decode Queue (Header-First -> Viewport-First -> Progressive Mip)
// ============================================================================

enum class DecodePriority : uint8_t {
    HeaderMetadata   = 0, // Highest: populate tab strip & dimensions immediately
    ActiveViewport   = 1, // Visible tiles of the HOT active document
    ActiveOffscreen  = 2, // Non-visible margin tiles of HOT doc
    WarmProxyMip     = 3, // 1/4 & 1/2 mip pyramid of WARM docs
    ColdThumbnail    = 4  // 160-256px thumbnail for COLD background tabs
};

struct DecodeRequest {
    DecodePriority priority{DecodePriority::ColdThumbnail};
    uint64_t sequence{0};
    uint64_t docId{0};
    uint32_t layerId{0};
    uint16_t targetMipLevel{0};
    uint32_t tileX{0};
    uint32_t tileY{0};
    bool isHeaderOnly{false};
    std::string sourcePath;

    // Strict weak ordering for std::priority_queue (lower enum value = higher priority)
    [[nodiscard]] bool operator<(const DecodeRequest& other) const noexcept {
        if (priority != other.priority) {
            return static_cast<uint8_t>(priority) > static_cast<uint8_t>(other.priority);
        }
        return sequence > other.sequence;
    }
};

struct ViewportRectTiles {
    uint32_t minTileX{0};
    uint32_t minTileY{0};
    uint32_t maxTileX{0};
    uint32_t maxTileY{0};
};

using HeaderDecodeCallback = std::function<Result<DocumentSlot>(const DecodeRequest&)>;
using TileDecodeCallback   = std::function<Result<std::shared_ptr<SharedPixelBlock>>(const DecodeRequest&)>;
using StatusCallback       = std::function<void(uint64_t docId, DocCacheStatus status)>;

class StreamLoader {
public:
    StreamLoader(
        std::shared_ptr<LruTileEvictor> evictor,
        HeaderDecodeCallback headerDecoder,
        TileDecodeCallback tileDecoder,
        StatusCallback onStatusChanged = {},
        uint32_t workerCount = 2
    );
    ~StreamLoader();

    StreamLoader(const StreamLoader&) = delete;
    StreamLoader& operator=(const StreamLoader&) = delete;

    void start();
    void stop();

    // Open multiple documents simultaneously without freezing UI:
    // enqueues HeaderMetadata first, then cold thumbnails, letting active tab stream full-res.
    void enqueue_open_batch(const std::vector<std::pair<uint64_t, std::string>>& docs, uint64_t initialActiveDocId);

    // Triggered on tab switch (<16ms fast-path: boosts active viewport & schedules progressive mip 2 -> 1 -> 0)
    void prioritize_document_viewport(
        uint64_t docId,
        uint32_t docWidth,
        uint32_t docHeight,
        uint32_t tileEdgePx,
        const ViewportRectTiles& visibleTiles,
        const std::string& sourcePath
    );

    void cancel_document(uint64_t docId);
    [[nodiscard]] std::size_t pending_count() const;

private:
    void worker_loop();
    void enqueue_locked(DecodeRequest req);
    void schedule_progressive_mips_locked(
        uint64_t docId,
        const ViewportRectTiles& visibleTiles,
        const std::string& sourcePath
    );

    std::shared_ptr<LruTileEvictor> evictor_;
    HeaderDecodeCallback headerDecoder_;
    TileDecodeCallback tileDecoder_;
    StatusCallback onStatusChanged_;
    uint32_t workerCount_;

    mutable std::mutex mutex_;
    std::condition_variable cv_;
    std::priority_queue<DecodeRequest> queue_;
    std::unordered_map<uint64_t, uint64_t> cancelledEpochs_;
    std::vector<std::thread> workers_;
    std::atomic<bool> running_{false};
    std::atomic<uint64_t> seqCounter_{1};
};

} // namespace kroma::memory
