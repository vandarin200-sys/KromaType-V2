// KromaReverse Core — PSD/PSB Binary Parser (C++20, exception-free)
// Handles: PSD v1 (32-bit offsets) & PSB v2 (64-bit offsets), Lr16/Lr32/Layr tags,
// PackBits RLE + zlib ZIP + ZIP with horizontal prediction unfilter (8/16/32-bit),
// Fill ('iOpa') vs Layer Opacity, Knockout ('knko'), 'clbl', 'infx', 'lfx2', 'SoLd', 'TySh'.

#include "kroma/formats.hpp"

#include <cstring>
#include <limits>
#include <zlib.h> // Link with -lz on Android NDK / iOS

namespace kroma {

namespace {

bool is_psb_64bit_ali_key(FourCC k) noexcept {
    switch (k.raw) {
        case FourCC::from("LMsk").raw:
        case FourCC::from("Lr16").raw:
        case FourCC::from("Lr32").raw:
        case FourCC::from("Layr").raw:
        case FourCC::from("Mt16").raw:
        case FourCC::from("Mt32").raw:
        case FourCC::from("Mtrn").raw:
        case FourCC::from("Alph").raw:
        case FourCC::from("FMsk").raw:
        case FourCC::from("lnk2").raw:
        case FourCC::from("FEid").raw:
        case FourCC::from("FXid").raw:
        case FourCC::from("PxSD").raw:
            return true;
        default:
            return false;
    }
}

Result<uint64_t> read_length_psb(ByteReader& r, bool isPsb) noexcept {
    if (isPsb) return r.read_u64_be();
    auto u = r.read_u32_be();
    if (!u) return u.error();
    return static_cast<uint64_t>(u.value());
}

// Adobe PackBits RLE decoder per scanline (compression = 1)
Result<void> decode_packbits_scanline(std::span<const uint8_t> src, std::span<uint8_t> dst) noexcept {
    std::size_t si = 0;
    std::size_t di = 0;
    while (si < src.size() && di < dst.size()) {
        const int8_t n = static_cast<int8_t>(src[si++]);
        if (n >= 0) {
            const std::size_t count = static_cast<std::size_t>(n) + 1;
            if (si + count > src.size() || di + count > dst.size()) {
                return Result<void>::err(ParseErrorCode::DecompressionFailed, si, "PackBits literal overrun");
            }
            std::memcpy(dst.data() + di, src.data() + si, count);
            si += count;
            di += count;
        } else if (n >= -127) {
            if (si >= src.size()) {
                return Result<void>::err(ParseErrorCode::DecompressionFailed, si, "PackBits repeat EOF");
            }
            const std::size_t count = static_cast<std::size_t>(1 - static_cast<int>(n));
            if (di + count > dst.size()) {
                return Result<void>::err(ParseErrorCode::DecompressionFailed, si, "PackBits repeat overrun");
            }
            const uint8_t val = src[si++];
            std::memset(dst.data() + di, val, count);
            di += count;
        }
        // n == -128 is a strict no-op per TIFF/PSD PackBits spec
    }
    return Result<void>::ok();
}

// zlib inflate hook for PSD compression = 2 (ZIP) and 3 (ZIP + horizontal predictor)
Result<std::vector<uint8_t>> decode_zlib_payload(std::span<const uint8_t> src, std::size_t expectedBytes) {
    std::vector<uint8_t> out(expectedBytes);
    z_stream strm{};
    if (inflateInit(&strm) != Z_OK) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, 0, "inflateInit failed");
    }
    strm.avail_in = static_cast<uInt>(src.size());
    strm.next_in = const_cast<Bytef*>(reinterpret_cast<const Bytef*>(src.data()));
    strm.avail_out = static_cast<uInt>(out.size());
    strm.next_out = reinterpret_cast<Bytef*>(out.data());

    const int rc = inflate(&strm, Z_FINISH);
    inflateEnd(&strm);
    if (rc != Z_STREAM_END && rc != Z_OK) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, strm.total_in, "zlib inflate failed");
    }
    return out;
}

// Unfilters PSD horizontal delta prediction (compression == 3)
// Edge cases:
// - 8-bit: byte-wise prefix sum modulo 256 per row
// - 16-bit: big-endian 16-bit sample prefix sum modulo 65536 per row
// - 32-bit float: Adobe stores planar delta-encoded bytes separated into 4 stripes per row!
void unfilter_zip_prediction(std::span<uint8_t> buf, uint32_t width, uint32_t height, uint16_t bitDepth) noexcept {
    if (width == 0 || height == 0) return;
    if (bitDepth == 8) {
        const std::size_t rowBytes = width;
        for (uint32_t y = 0; y < height; ++y) {
            uint8_t* row = buf.data() + static_cast<std::size_t>(y) * rowBytes;
            for (uint32_t x = 1; x < width; ++x) {
                row[x] = static_cast<uint8_t>(row[x] + row[x - 1]);
            }
        }
    } else if (bitDepth == 16) {
        const std::size_t rowBytes = static_cast<std::size_t>(width) * 2;
        for (uint32_t y = 0; y < height; ++y) {
            uint8_t* row = buf.data() + static_cast<std::size_t>(y) * rowBytes;
            for (uint32_t x = 1; x < width; ++x) {
                const uint16_t prev = (static_cast<uint16_t>(row[(x - 1) * 2]) << 8) | row[(x - 1) * 2 + 1];
                const uint16_t curr = (static_cast<uint16_t>(row[x * 2]) << 8) | row[x * 2 + 1];
                const uint16_t sum = static_cast<uint16_t>(prev + curr);
                row[x * 2] = static_cast<uint8_t>(sum >> 8);
                row[x * 2 + 1] = static_cast<uint8_t>(sum & 0xFF);
            }
        }
    } else if (bitDepth == 32) {
        const std::size_t rowBytes = static_cast<std::size_t>(width) * 4;
        std::vector<uint8_t> scratch(rowBytes);
        for (uint32_t y = 0; y < height; ++y) {
            uint8_t* row = buf.data() + static_cast<std::size_t>(y) * rowBytes;
            for (std::size_t i = 1; i < rowBytes; ++i) {
                row[i] = static_cast<uint8_t>(row[i] + row[i - 1]);
            }
            // De-interleave the 4 byte planes back into big-endian IEEE-754 float pixels
            for (uint32_t x = 0; x < width; ++x) {
                scratch[x * 4 + 0] = row[x];
                scratch[x * 4 + 1] = row[x + width];
                scratch[x * 4 + 2] = row[x + width * 2];
                scratch[x * 4 + 3] = row[x + width * 3];
            }
            std::memcpy(row, scratch.data(), rowBytes);
        }
    }
}

Result<std::vector<uint8_t>> decode_channel_plane(
    ByteReader& r,
    uint64_t encodedLen,
    uint32_t width,
    uint32_t height,
    uint16_t bitDepth,
    bool isPsb,
    uint16_t& outCompression
) {
    if (encodedLen < 2 || encodedLen > r.remaining()) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::InvalidLength, r.position(), "invalid channel byte length");
    }
    const std::size_t startPos = r.position();
    auto comp_r = r.read_u16_be();
    if (!comp_r) return comp_r.error();
    outCompression = comp_r.value();

    const uint64_t bytesPerRow = (static_cast<uint64_t>(width) * bitDepth + 7ULL) / 8ULL;
    if (bytesPerRow > 0 && height > std::numeric_limits<std::size_t>::max() / bytesPerRow) {
        return Result<std::vector<uint8_t>>::err(ParseErrorCode::IntegerOverflow, startPos, "plane allocation overflow");
    }
    const std::size_t expectedBytes = static_cast<std::size_t>(bytesPerRow * height);
    const std::size_t payloadLen = static_cast<std::size_t>(encodedLen - 2);

    auto payload_r = r.read_bytes(payloadLen);
    if (!payload_r) return payload_r.error();
    const auto payload = payload_r.value();

    if (outCompression == 0) {
        std::vector<uint8_t> raw(expectedBytes, 0);
        std::memcpy(raw.data(), payload.data(), std::min(expectedBytes, payload.size()));
        return raw;
    }

    if (outCompression == 1) {
        // PackBits: row byte-count table is 2 bytes/row (PSD) or 4 bytes/row (PSB)
        const std::size_t tableEntry = isPsb ? 4 : 2;
        const std::size_t tableSize = static_cast<std::size_t>(height) * tableEntry;
        if (tableSize > payload.size()) {
            return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, startPos, "PackBits row table truncated");
        }
        ByteReader tr{payload.subspan(0, tableSize)};
        std::size_t dataOffset = tableSize;
        std::vector<uint8_t> out(expectedBytes, 0);

        for (uint32_t y = 0; y < height; ++y) {
            const uint32_t rowLen = isPsb ? tr.read_u32_be().value() : tr.read_u16_be().value();
            if (dataOffset + rowLen > payload.size()) {
                return Result<std::vector<uint8_t>>::err(ParseErrorCode::DecompressionFailed, startPos + dataOffset, "PackBits row overrun");
            }
            auto dec = decode_packbits_scanline(
                payload.subspan(dataOffset, rowLen),
                std::span<uint8_t>(out.data() + static_cast<std::size_t>(y) * bytesPerRow, static_cast<std::size_t>(bytesPerRow))
            );
            if (!dec) return dec.error();
            dataOffset += rowLen;
        }
        return out;
    }

    if (outCompression == 2 || outCompression == 3) {
        auto inflated = decode_zlib_payload(payload, expectedBytes);
        if (!inflated) return inflated.error();
        if (outCompression == 3) {
            unfilter_zip_prediction(inflated.value(), width, height, bitDepth);
        }
        return inflated;
    }

    return Result<std::vector<uint8_t>>::err(ParseErrorCode::UnsupportedVersion, startPos, "unsupported PSD compression");
}

Result<std::vector<PsdLayer>> parse_layer_info_block(ByteReader& r, bool isPsb, uint16_t bitDepth, std::vector<FallbackDiagnostic>& docDiags) {
    auto layerCount_r = r.read_i16_be();
    if (!layerCount_r) return layerCount_r.error();
    // Negative layer count indicates the first alpha channel in merged composite holds transparency
    const int32_t layerCount = std::abs(static_cast<int32_t>(layerCount_r.value()));
    if (layerCount > 4096) {
        return Result<std::vector<PsdLayer>>::err(ParseErrorCode::InvalidLength, r.position(), "excessive layer count");
    }

    std::vector<PsdLayer> layers;
    layers.reserve(static_cast<std::size_t>(layerCount));

    for (int32_t i = 0; i < layerCount; ++i) {
        PsdLayer layer{};
        auto top = r.read_i32_be(); if (!top) return top.error();
        auto left = r.read_i32_be(); if (!left) return left.error();
        auto bottom = r.read_i32_be(); if (!bottom) return bottom.error();
        auto right = r.read_i32_be(); if (!right) return right.error();
        layer.bounds = {top.value(), left.value(), bottom.value(), right.value()};

        auto chCount_r = r.read_u16_be(); if (!chCount_r) return chCount_r.error();
        const uint16_t chCount = chCount_r.value();
        layer.channels.reserve(chCount);
        for (uint16_t c = 0; c < chCount; ++c) {
            auto cid = r.read_i16_be(); if (!cid) return cid.error();
            auto clen = read_length_psb(r, isPsb); if (!clen) return clen.error();
            layer.channels.push_back(PsdChannelData{cid.value(), clen.value(), 0, {}});
        }

        auto blendSig = r.read_fourcc(); if (!blendSig) return blendSig.error();
        if (blendSig.value() != kSig8BIM) {
            return Result<std::vector<PsdLayer>>::err(ParseErrorCode::InvalidSignature, r.position(), "layer blend sig != 8BIM");
        }
        auto blendKey = r.read_fourcc(); if (!blendKey) return blendKey.error();
        layer.blendMode = blend_mode_from_fourcc(blendKey.value());

        auto op = r.read_u8(); if (!op) return op.error();
        layer.layerOpacity = static_cast<float>(op.value()) / 255.0f;
        auto clip = r.read_u8(); if (!clip) return clip.error();
        layer.clippedToBelow = (clip.value() != 0);
        auto flags = r.read_u8(); if (!flags) return flags.error();
        layer.transparencyProtected = (flags.value() & 0x01) != 0;
        layer.visible = (flags.value() & 0x02) == 0;
        auto filler = r.skip(1); if (!filler) return filler.error();

        auto extraLen_r = r.read_u32_be(); if (!extraLen_r) return extraLen_r.error();
        const std::size_t extraEnd = r.position() + extraLen_r.value();
        if (extraEnd > r.size()) {
            return Result<std::vector<PsdLayer>>::err(ParseErrorCode::UnexpectedEof, r.position(), "layer extra overrun");
        }

        // Layer Mask Data
        auto maskLen_r = r.read_u32_be(); if (!maskLen_r) return maskLen_r.error();
        const std::size_t maskEnd = r.position() + maskLen_r.value();
        if (maskLen_r.value() >= 20 && maskEnd <= extraEnd) {
            layer.mask.enabled = true;
            layer.mask.bounds.top = r.read_i32_be().value();
            layer.mask.bounds.left = r.read_i32_be().value();
            layer.mask.bounds.bottom = r.read_i32_be().value();
            layer.mask.bounds.right = r.read_i32_be().value();
            layer.mask.defaultColor = r.read_u8().value();
            const uint8_t mFlags = r.read_u8().value();
            layer.mask.enabled = (mFlags & 0x02) == 0;
            layer.mask.inverted = (mFlags & 0x04) != 0;
        }
        (void)r.seek(maskEnd);

        // Layer Blending Ranges
        auto rangesLen_r = r.read_u32_be(); if (!rangesLen_r) return rangesLen_r.error();
        (void)r.skip(rangesLen_r.value());

        // Pascal Layer Name padded to 4 bytes
        auto name_r = r.read_pascal_string(4);
        if (!name_r) return name_r.error();
        layer.name = std::move(name_r.value());

        // Additional Layer Information (ALI) blocks
        while (r.position() + 12 <= extraEnd) {
            auto sig_r = r.read_fourcc(); if (!sig_r) break;
            if (sig_r.value() != kSig8BIM && sig_r.value() != kSig8B64) break;
            auto key_r = r.read_fourcc(); if (!key_r) break;
            const FourCC key = key_r.value();
            const bool use64 = isPsb && is_psb_64bit_ali_key(key);
            auto blen_r = read_length_psb(r, use64); if (!blen_r) break;
            const std::size_t blockStart = r.position();
            const std::size_t blockLen = static_cast<std::size_t>(std::min<uint64_t>(blen_r.value(), extraEnd - blockStart));

            ByteReader br = r.sub_reader(blockStart, blockLen);
            switch (key.raw) {
                case FourCC::from("luni").raw: {
                    auto u = br.read_unicode_string();
                    if (u && !u.value().empty()) layer.name = std::move(u.value());
                    break;
                }
                case FourCC::from("iOpa").raw: {
                    auto f = br.read_u8();
                    if (f) layer.fillOpacity = static_cast<float>(f.value()) / 255.0f;
                    break;
                }
                case FourCC::from("knko").raw: {
                    auto k = br.read_u8();
                    if (k) layer.knockout = (k.value() == 1) ? KnockoutMode::Shallow : (k.value() == 2 ? KnockoutMode::Deep : KnockoutMode::None);
                    break;
                }
                case FourCC::from("clbl").raw: {
                    auto v = br.read_u8();
                    if (v) layer.blendClippedElements = (v.value() != 0);
                    break;
                }
                case FourCC::from("infx").raw: {
                    auto v = br.read_u8();
                    if (v) layer.blendInteriorElements = (v.value() != 0);
                    break;
                }
                case FourCC::from("lsct").raw:
                case FourCC::from("lsdk").raw: {
                    auto sec = br.read_u32_be();
                    if (sec) {
                        if (sec.value() == 1 || sec.value() == 2) layer.kind = LayerSectionKind::GroupOpen;
                        else if (sec.value() == 3) layer.kind = LayerSectionKind::GroupClose;
                    }
                    break;
                }
                case FourCC::from("lfx2").raw: {
                    // u32 object effects version (0), u32 descriptor version (16)
                    if (br.skip(8)) {
                        auto desc = parse_adobe_descriptor(br);
                        if (desc) layer.styles = extract_layer_style_set(*desc.value(), layer.name);
                    }
                    break;
                }
                case FourCC::from("SoLd").raw:
                case FourCC::from("lnk2").raw: {
                    layer.kind = LayerSectionKind::SmartObject;
                    FallbackDiagnostic d{key, CompatibilityTier::Fallback, layer.name, "Smart Object filter stack preserved read-only."};
                    layer.diagnostics.push_back(d);
                    docDiags.push_back(d);
                    break;
                }
                case FourCC::from("TySh").raw: {
                    layer.kind = LayerSectionKind::Type;
                    FallbackDiagnostic d{key, CompatibilityTier::Fallback, layer.name, "Editable Adobe Type Engine layer requires pixel cache fallback."};
                    layer.diagnostics.push_back(d);
                    docDiags.push_back(d);
                    break;
                }
                case FourCC::from("Curv").raw:
                case FourCC::from("levl").raw:
                case FourCC::from("hue2").raw:
                case FourCC::from("expA").raw: {
                    layer.kind = LayerSectionKind::Adjustment;
                    break;
                }
                case FourCC::from("SoCo").raw: {
                    layer.kind = LayerSectionKind::SolidFill;
                    if (br.skip(4)) {
                        auto desc = parse_adobe_descriptor(br);
                        if (desc) layer.rawAdjustmentDesc = std::move(desc.value());
                    }
                    break;
                }
                case FourCC::from("GdFl").raw: {
                    layer.kind = LayerSectionKind::GradientFill;
                    break;
                }
                default:
                    break;
            }
            const std::size_t padded = (blockLen + 1) & ~static_cast<std::size_t>(1);
            (void)r.seek(std::min(blockStart + padded, extraEnd));
        }

        (void)r.seek(extraEnd);
        layers.push_back(std::move(layer));
    }

    // Decode channel pixel payloads sequentially in record order
    for (auto& layer : layers) {
        const uint32_t lw = static_cast<uint32_t>(layer.bounds.width());
        const uint32_t lh = static_cast<uint32_t>(layer.bounds.height());
        for (auto& ch : layer.channels) {
            const uint32_t cw = (ch.id == -2) ? static_cast<uint32_t>(layer.mask.bounds.width()) : lw;
            const uint32_t chH = (ch.id == -2) ? static_cast<uint32_t>(layer.mask.bounds.height()) : lh;
            if (cw == 0 || chH == 0) {
                (void)r.skip(ch.encodedLength);
                continue;
            }
            const std::size_t chStart = r.position();
            auto plane = decode_channel_plane(r, ch.encodedLength, cw, chH, bitDepth, isPsb, ch.compression);
            if (plane) {
                if (ch.id == -2) layer.mask.rasterAlpha = std::move(plane.value());
                else ch.decoded = std::move(plane.value());
            }
            (void)r.seek(std::min(chStart + static_cast<std::size_t>(ch.encodedLength), r.size()));
        }
    }

    return layers;
}

} // namespace

Result<PsdDocument> parse_psd_document(std::span<const uint8_t> bytes) {
    ByteReader r{bytes};
    if (!r.has(26)) {
        return Result<PsdDocument>::err(ParseErrorCode::UnexpectedEof, 0, "PSD header < 26 bytes");
    }

    auto sig = r.read_fourcc(); if (!sig) return sig.error();
    if (sig.value() != kSig8BPS) {
        return Result<PsdDocument>::err(ParseErrorCode::InvalidSignature, 0, "expected 8BPS signature");
    }

    auto ver = r.read_u16_be(); if (!ver) return ver.error();
    if (ver.value() != 1 && ver.value() != 2) {
        return Result<PsdDocument>::err(ParseErrorCode::UnsupportedVersion, 4, "PSD version must be 1 or 2 (PSB)");
    }

    PsdDocument doc{};
    doc.version = ver.value();
    doc.isPsb = (ver.value() == 2);
    (void)r.skip(6);
    doc.channels = r.read_u16_be().value();
    doc.height = r.read_u32_be().value();
    doc.width = r.read_u32_be().value();
    doc.bitDepth = r.read_u16_be().value();
    doc.colorMode = static_cast<PsdColorMode>(r.read_u16_be().value());

    if (doc.bitDepth != 1 && doc.bitDepth != 8 && doc.bitDepth != 16 && doc.bitDepth != 32) {
        return Result<PsdDocument>::err(ParseErrorCode::UnsupportedBitDepth, 22, "unsupported PSD bit depth");
    }
    doc.workingColorSpace = (doc.colorMode == PsdColorMode::CMYK) ? ColorSpace::CMYK
                          : (doc.colorMode == PsdColorMode::Lab) ? ColorSpace::Lab
                          : ColorSpace::LinearSRGB;

    // Color Mode Data
    auto cmLen = r.read_u32_be(); if (!cmLen) return cmLen.error();
    (void)r.skip(cmLen.value());

    // Image Resources Section (8BIM ICC profile 1039 / 0x040F)
    auto resLen = r.read_u32_be(); if (!resLen) return resLen.error();
    const std::size_t resEnd = r.position() + resLen.value();
    while (r.position() + 12 <= resEnd && resEnd <= r.size()) {
        auto rSig = r.read_fourcc(); if (!rSig || rSig.value() != kSig8BIM) break;
        const uint16_t resId = r.read_u16_be().value();
        (void)r.read_pascal_string(2);
        const uint32_t dataSize = r.read_u32_be().value();
        const std::size_t nextPos = r.position() + ((dataSize + 1) & ~1U);
        if (resId == 1039 && nextPos <= r.size()) { // Embedded ICC profile
            auto icc = r.read_bytes(dataSize);
            if (icc) doc.iccProfile.assign(icc.value().begin(), icc.value().end());
        }
        (void)r.seek(std::min(nextPos, resEnd));
    }
    (void)r.seek(std::min(resEnd, r.size()));

    // Layer and Mask Information Section
    auto lmLen = read_length_psb(r, doc.isPsb); if (!lmLen) return lmLen.error();
    const std::size_t lmEnd = std::min(r.position() + static_cast<std::size_t>(lmLen.value()), r.size());

    if (lmLen.value() > 0 && r.position() + (doc.isPsb ? 8 : 4) <= lmEnd) {
        auto liLen = read_length_psb(r, doc.isPsb); if (!liLen) return liLen.error();
        if (liLen.value() > 0) {
            auto parsed = parse_layer_info_block(r, doc.isPsb, doc.bitDepth, doc.diagnostics);
            if (parsed) doc.layers = std::move(parsed.value());
        }
        // Edge case: in 16-bit and 32-bit PSD/PSB files, Adobe places layers inside Global ALI
        // tagged 'Lr16' (16-bit) or 'Lr32' (32-bit), NOT in the primary Layer Info block!
        while (doc.layers.empty() && r.position() + 12 <= lmEnd) {
            auto sigAli = r.read_fourcc(); if (!sigAli) break;
            if (sigAli.value() != kSig8BIM && sigAli.value() != kSig8B64) break;
            auto key = r.read_fourcc(); if (!key) break;
            const bool use64 = doc.isPsb && is_psb_64bit_ali_key(key.value());
            auto blen = read_length_psb(r, use64); if (!blen) break;
            const std::size_t start = r.position();
            if (key.value() == FourCC::from("Lr16").raw ||
                key.value() == FourCC::from("Lr32").raw ||
                key.value() == FourCC::from("Layr").raw) {
                ByteReader sub = r.sub_reader(start, static_cast<std::size_t>(blen.value()));
                auto hi = parse_layer_info_block(sub, doc.isPsb, doc.bitDepth, doc.diagnostics);
                if (hi) doc.layers = std::move(hi.value());
            }
            const std::size_t padded = (static_cast<std::size_t>(blen.value()) + 3) & ~static_cast<std::size_t>(3);
            (void)r.seek(std::min(start + padded, lmEnd));
        }
    }

    (void)r.seek(lmEnd);

    // Merged composite image data header preserved for golden diff / quick preview
    if (r.has(2)) {
        doc.mergedCompression = r.read_u16_be().value();
        doc.mergedCompositeRaw.assign(bytes.begin() + static_cast<std::ptrdiff_t>(r.position()), bytes.end());
    }

    return doc;
}

} // namespace kroma
