#pragma once
// KromaReverse Core — C++20 Binary AST, Endian-Safe Reader, Color Space & GPU-Shared Uniform Layouts.
// Shared strictly across C++20, Metal (MSL), and Vulkan (GLSL std140).
// No C++ exceptions thrown across mobile ABI boundaries.

#include <algorithm>
#include <array>
#include <bit>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>
#include <memory>
#include <span>
#include <string>
#include <string_view>
#include <unordered_map>
#include <utility>
#include <variant>
#include <vector>

namespace kroma {

// ============================================================================
// 1. Exception-Free Error Handling (ABI-safe for iOS/Android NDK)
// ============================================================================

enum class ParseErrorCode : uint32_t {
    Ok = 0,
    UnexpectedEof,
    InvalidSignature,
    UnsupportedVersion,
    UnsupportedColorMode,
    UnsupportedBitDepth,
    InvalidLength,
    IntegerOverflow,
    DecompressionFailed,
    DepthLimitExceeded,
    MalformedDescriptor,
    InvalidFourCC,
    OutOfMemory
};

struct ParseError {
    ParseErrorCode code{ParseErrorCode::Ok};
    std::size_t offset{0};
    std::string message;
};

template <typename T>
class Result {
public:
    Result(T value) : storage_(std::move(value)) {}
    Result(ParseError err) : storage_(std::move(err)) {}

    [[nodiscard]] bool has_value() const noexcept { return std::holds_alternative<T>(storage_); }
    [[nodiscard]] explicit operator bool() const noexcept { return has_value(); }

    [[nodiscard]] T& value() & noexcept { return std::get<T>(storage_); }
    [[nodiscard]] const T& value() const& noexcept { return std::get<T>(storage_); }
    [[nodiscard]] T&& value() && noexcept { return std::get<T>(std::move(storage_)); }

    [[nodiscard]] ParseError& error() & noexcept { return std::get<ParseError>(storage_); }
    [[nodiscard]] const ParseError& error() const& noexcept { return std::get<ParseError>(storage_); }

    [[nodiscard]] static Result<T> err(ParseErrorCode c, std::size_t off, std::string msg) {
        return ParseError{c, off, std::move(msg)};
    }

private:
    std::variant<T, ParseError> storage_;
};

template <>
class Result<void> {
public:
    Result() : ok_(true) {}
    Result(ParseError err) : ok_(false), error_(std::move(err)) {}

    [[nodiscard]] bool has_value() const noexcept { return ok_; }
    [[nodiscard]] explicit operator bool() const noexcept { return ok_; }
    [[nodiscard]] const ParseError& error() const noexcept { return error_; }

    [[nodiscard]] static Result<void> ok() noexcept { return Result<void>{}; }
    [[nodiscard]] static Result<void> err(ParseErrorCode c, std::size_t off, std::string msg) {
        return ParseError{c, off, std::move(msg)};
    }

private:
    bool ok_{true};
    ParseError error_{};
};

// ============================================================================
// 2. Endian-Safe Big-Endian FourCC & ByteReader
// ============================================================================

struct FourCC {
    uint32_t raw{0}; // Big-endian packed ASCII e.g. '8BPS' = 0x38425053

    constexpr FourCC() noexcept = default;
    constexpr explicit FourCC(uint32_t v) noexcept : raw(v) {}
    static constexpr FourCC from(const char s[5]) noexcept {
        return FourCC{
            (static_cast<uint32_t>(static_cast<uint8_t>(s[0])) << 24) |
            (static_cast<uint32_t>(static_cast<uint8_t>(s[1])) << 16) |
            (static_cast<uint32_t>(static_cast<uint8_t>(s[2])) << 8)  |
            (static_cast<uint32_t>(static_cast<uint8_t>(s[3])))
        };
    }

    [[nodiscard]] std::string to_string() const {
        return std::string{
            static_cast<char>((raw >> 24) & 0xFF),
            static_cast<char>((raw >> 16) & 0xFF),
            static_cast<char>((raw >> 8) & 0xFF),
            static_cast<char>(raw & 0xFF)
        };
    }

    constexpr bool operator==(const FourCC&) const noexcept = default;
};

constexpr FourCC kSig8BPS = FourCC::from("8BPS");
constexpr FourCC kSig8BIM = FourCC::from("8BIM");
constexpr FourCC kSig8B64 = FourCC::from("8B64");
constexpr FourCC kSig8BSL = FourCC::from("8BSL");

inline std::string utf16be_to_utf8(std::span<const uint8_t> bytes) {
    std::string out;
    out.reserve(bytes.size());
    std::size_t i = 0;
    while (i + 1 < bytes.size()) {
        uint32_t cp = (static_cast<uint32_t>(bytes[i]) << 8) | bytes[i + 1];
        i += 2;
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < bytes.size()) {
            const uint32_t low = (static_cast<uint32_t>(bytes[i]) << 8) | bytes[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                i += 2;
                cp = 0x10000 + (((cp - 0xD800) << 10) | (low - 0xDC00));
            }
        }
        if (cp == 0) break;
        if (cp <= 0x7F) {
            out.push_back(static_cast<char>(cp));
        } else if (cp <= 0x7FF) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp <= 0xFFFF) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    return out;
}

class ByteReader {
public:
    explicit ByteReader(std::span<const uint8_t> data) noexcept : data_(data), pos_(0) {}

    [[nodiscard]] std::size_t size() const noexcept { return data_.size(); }
    [[nodiscard]] std::size_t position() const noexcept { return pos_; }
    [[nodiscard]] std::size_t remaining() const noexcept { return data_.size() - pos_; }
    [[nodiscard]] bool has(std::size_t n) const noexcept { return n <= remaining(); }

    Result<void> seek(std::size_t offset) noexcept {
        if (offset > data_.size()) {
            return Result<void>::err(ParseErrorCode::UnexpectedEof, offset, "seek past EOF");
        }
        pos_ = offset;
        return Result<void>::ok();
    }

    Result<void> skip(uint64_t count) noexcept {
        if (count > remaining()) {
            return Result<void>::err(ParseErrorCode::UnexpectedEof, pos_, "skip past EOF");
        }
        pos_ += static_cast<std::size_t>(count);
        return Result<void>::ok();
    }

    Result<uint8_t> read_u8() noexcept {
        if (!has(1)) return Result<uint8_t>::err(ParseErrorCode::UnexpectedEof, pos_, "read_u8 EOF");
        return data_[pos_++];
    }

    Result<int8_t> read_i8() noexcept {
        auto v = read_u8();
        if (!v) return v.error();
        return static_cast<int8_t>(v.value());
    }

    Result<uint16_t> read_u16_be() noexcept {
        if (!has(2)) return Result<uint16_t>::err(ParseErrorCode::UnexpectedEof, pos_, "read_u16_be EOF");
        const uint16_t v = (static_cast<uint16_t>(data_[pos_]) << 8) | data_[pos_ + 1];
        pos_ += 2;
        return v;
    }

    Result<int16_t> read_i16_be() noexcept {
        auto v = read_u16_be();
        if (!v) return v.error();
        return static_cast<int16_t>(v.value());
    }

    Result<uint32_t> read_u32_be() noexcept {
        if (!has(4)) return Result<uint32_t>::err(ParseErrorCode::UnexpectedEof, pos_, "read_u32_be EOF");
        const uint32_t v =
            (static_cast<uint32_t>(data_[pos_]) << 24) |
            (static_cast<uint32_t>(data_[pos_ + 1]) << 16) |
            (static_cast<uint32_t>(data_[pos_ + 2]) << 8) |
            static_cast<uint32_t>(data_[pos_ + 3]);
        pos_ += 4;
        return v;
    }

    Result<int32_t> read_i32_be() noexcept {
        auto v = read_u32_be();
        if (!v) return v.error();
        return static_cast<int32_t>(v.value());
    }

    Result<uint64_t> read_u64_be() noexcept {
        if (!has(8)) return Result<uint64_t>::err(ParseErrorCode::UnexpectedEof, pos_, "read_u64_be EOF");
        uint64_t v = 0;
        for (int i = 0; i < 8; ++i) {
            v = (v << 8) | data_[pos_ + i];
        }
        pos_ += 8;
        return v;
    }

    Result<int64_t> read_i64_be() noexcept {
        auto v = read_u64_be();
        if (!v) return v.error();
        return static_cast<int64_t>(v.value());
    }

    Result<float> read_f32_be() noexcept {
        auto u = read_u32_be();
        if (!u) return u.error();
        return std::bit_cast<float>(u.value());
    }

    Result<double> read_f64_be() noexcept {
        auto u = read_u64_be();
        if (!u) return u.error();
        return std::bit_cast<double>(u.value());
    }

    Result<FourCC> read_fourcc() noexcept {
        auto u = read_u32_be();
        if (!u) return u.error();
        return FourCC{u.value()};
    }

    Result<std::span<const uint8_t>> read_bytes(std::size_t count) noexcept {
        if (!has(count)) {
            return Result<std::span<const uint8_t>>::err(ParseErrorCode::UnexpectedEof, pos_, "read_bytes EOF");
        }
        auto s = data_.subspan(pos_, count);
        pos_ += count;
        return s;
    }

    Result<std::string> read_pascal_string(std::size_t pad_multiple) {
        auto len_r = read_u8();
        if (!len_r) return len_r.error();
        const std::size_t len = len_r.value();
        auto bytes_r = read_bytes(len);
        if (!bytes_r) return bytes_r.error();
        const std::size_t total = 1 + len;
        if (pad_multiple > 1) {
            const std::size_t rem = total % pad_multiple;
            if (rem != 0) {
                auto sk = skip(pad_multiple - rem);
                if (!sk) return sk.error();
            }
        }
        return std::string(reinterpret_cast<const char*>(bytes_r.value().data()), len);
    }

    // Adobe UnicodeString: u32 char count (UTF-16BE code units)
    Result<std::string> read_unicode_string() {
        auto cnt_r = read_u32_be();
        if (!cnt_r) return cnt_r.error();
        const uint64_t code_units = cnt_r.value();
        if (code_units > 65536ULL) {
            return Result<std::string>::err(ParseErrorCode::InvalidLength, pos_, "unicode string exceeds limit");
        }
        const std::size_t byte_len = static_cast<std::size_t>(code_units * 2ULL);
        auto bytes_r = read_bytes(byte_len);
        if (!bytes_r) return bytes_r.error();
        return utf16be_to_utf8(bytes_r.value());
    }

    // Adobe Descriptor key / classID: u32 length; if 0 => 4-byte OSType FourCC
    Result<std::string> read_id_string() {
        auto len_r = read_u32_be();
        if (!len_r) return len_r.error();
        const uint32_t len = len_r.value();
        if (len == 0) {
            auto fc = read_fourcc();
            if (!fc) return fc.error();
            return fc.value().to_string();
        }
        if (len > 4096) {
            return Result<std::string>::err(ParseErrorCode::InvalidLength, pos_, "id string length too large");
        }
        auto bytes_r = read_bytes(len);
        if (!bytes_r) return bytes_r.error();
        return std::string(reinterpret_cast<const char*>(bytes_r.value().data()), len);
    }

    [[nodiscard]] ByteReader sub_reader(std::size_t offset, std::size_t len) const noexcept {
        if (offset >= data_.size()) return ByteReader{{}};
        return ByteReader{data_.subspan(offset, std::min(len, data_.size() - offset))};
    }

private:
    std::span<const uint8_t> data_;
    std::size_t pos_{0};
};

// ============================================================================
// 3. Explicit Color Space & Transfer Functions
// ============================================================================

enum class ColorSpace : uint32_t {
    LinearSRGB = 0,
    SRGB = 1,
    LinearDisplayP3 = 2,
    DisplayP3 = 3,
    AdobeRGB1998 = 4,
    CMYK = 5,
    Lab = 6,
    Grayscale = 7
};

enum class PsdColorMode : uint16_t {
    Bitmap = 0,
    Grayscale = 1,
    Indexed = 2,
    RGB = 3,
    CMYK = 4,
    Multichannel = 7,
    Duotone = 8,
    Lab = 9
};

enum class CompatibilityTier : uint8_t {
    NativeGpu = 0,
    Emulated = 1,
    Fallback = 2
};

inline float srgb_to_linear(float c) noexcept {
    const float x = std::clamp(c, 0.0f, 1.0f);
    return (x <= 0.04045f) ? (x / 12.92f) : std::pow((x + 0.055f) / 1.055f, 2.4f);
}

inline float linear_to_srgb(float c) noexcept {
    const float x = std::clamp(c, 0.0f, 1.0f);
    return (x <= 0.0031308f) ? (x * 12.92f) : (1.055f * std::pow(x, 1.0f / 2.4f) - 0.055f);
}

// ============================================================================
// 4. Photoshop Blend Modes (28 modes) & Knockout
// ============================================================================

enum class BlendMode : uint32_t {
    PassThrough = 0,
    Normal = 1,
    Dissolve = 2,
    Darken = 3,
    Multiply = 4,
    ColorBurn = 5,
    LinearBurn = 6,
    DarkerColor = 7,
    Lighten = 8,
    Screen = 9,
    ColorDodge = 10,
    LinearDodge = 11,
    LighterColor = 12,
    Overlay = 13,
    SoftLight = 14,
    HardLight = 15,
    VividLight = 16,
    LinearLight = 17,
    PinLight = 18,
    HardMix = 19,
    Difference = 20,
    Exclusion = 21,
    Subtract = 22,
    Divide = 23,
    Hue = 24,
    Saturation = 25,
    Color = 26,
    Luminosity = 27
};

inline BlendMode blend_mode_from_fourcc(FourCC key) noexcept {
    switch (key.raw) {
        case FourCC::from("pass").raw: return BlendMode::PassThrough;
        case FourCC::from("norm").raw: return BlendMode::Normal;
        case FourCC::from("diss").raw: return BlendMode::Dissolve;
        case FourCC::from("dark").raw: return BlendMode::Darken;
        case FourCC::from("mul ").raw: return BlendMode::Multiply;
        case FourCC::from("idiv").raw: return BlendMode::ColorBurn;
        case FourCC::from("lbrn").raw: return BlendMode::LinearBurn;
        case FourCC::from("dkCl").raw: return BlendMode::DarkerColor;
        case FourCC::from("lite").raw: return BlendMode::Lighten;
        case FourCC::from("scrn").raw: return BlendMode::Screen;
        case FourCC::from("div ").raw: return BlendMode::ColorDodge;
        case FourCC::from("lddg").raw: return BlendMode::LinearDodge;
        case FourCC::from("lgCl").raw: return BlendMode::LighterColor;
        case FourCC::from("over").raw: return BlendMode::Overlay;
        case FourCC::from("sLit").raw: return BlendMode::SoftLight;
        case FourCC::from("hLit").raw: return BlendMode::HardLight;
        case FourCC::from("vLit").raw: return BlendMode::VividLight;
        case FourCC::from("lLit").raw: return BlendMode::LinearLight;
        case FourCC::from("pLit").raw: return BlendMode::PinLight;
        case FourCC::from("hMix").raw: return BlendMode::HardMix;
        case FourCC::from("diff").raw: return BlendMode::Difference;
        case FourCC::from("smud").raw: return BlendMode::Exclusion;
        case FourCC::from("fsub").raw: return BlendMode::Subtract;
        case FourCC::from("fdiv").raw: return BlendMode::Divide;
        case FourCC::from("hue ").raw: return BlendMode::Hue;
        case FourCC::from("sat ").raw: return BlendMode::Saturation;
        case FourCC::from("colr").raw: return BlendMode::Color;
        case FourCC::from("lum ").raw: return BlendMode::Luminosity;
        default: return BlendMode::Normal;
    }
}

enum class KnockoutMode : uint32_t {
    None = 0,
    Shallow = 1, // Knocks out to bottom of containing pass-through/isolated group
    Deep = 2     // Knocks out straight to document Background / transparency
};

// ============================================================================
// 5. Shared GPU Uniform / Push-Constant Layouts (std140 == Metal MSL layout)
// ============================================================================

struct alignas(16) BlendUniforms {
    float layerOpacity;          // offset 0  — modulates whole layer + outer FX (DropShadow/OuterGlow/Stroke)
    float fillOpacity;           // offset 4  — modulates base pixels + Color/Gradient/Pattern Overlay only
    uint32_t blendMode;          // offset 8  — BlendMode enum
    uint32_t knockoutMode;       // offset 12 — KnockoutMode enum

    uint32_t srcIsPremultiplied; // offset 16 — 0 straight, 1 premultiplied
    uint32_t workingColorSpace;  // offset 20 — ColorSpace enum (0=LinearSRGB, 2=LinearP3)
    uint32_t blendInGamma;       // offset 24 — 1 = Photoshop legacy gamma blend space (matches desktop PS)
    uint32_t flags;              // offset 28 — bit0: blendClippedAsGroup, bit1: blendInteriorAsGroup

    float dissolveSeed;          // offset 32
    float pad0;                  // offset 36
    float pad1;                  // offset 40
    float pad2;                  // offset 44
};
static_assert(sizeof(BlendUniforms) == 48, "BlendUniforms must match std140 & MSL (48 bytes)");
static_assert(alignof(BlendUniforms) == 16, "BlendUniforms must be 16-byte aligned");

enum class StrokePosition : uint32_t {
    Inside = 0,
    Center = 1,
    Outside = 2
};

struct alignas(16) LayerStyleUniforms {
    float color[4];              // offset 0  — RGBA linear or sRGB per flags
    float secondColor[4];        // offset 16 — Shadow color for Bevel&Emboss or Gradient end stop
    float offsetPx[2];           // offset 32 — Shadow/Bevel displacement (dx, dy)
    float radiusPx;              // offset 40 — Blur sigma / Stroke width / Glow size
    float spreadOrChoke;         // offset 44 — [0..1]
    float opacity;               // offset 48 — Effect opacity [0..1]
    float altitudeRad;           // offset 52 — Bevel light altitude
    float azimuthRad;            // offset 56 — Bevel light azimuth
    uint32_t effectType;         // offset 60 — 0=DropShadow,1=InnerShadow,2=OuterGlow,3=InnerGlow,4=ColorOverlay,5=GradientOverlay,6=Stroke,7=BevelEmboss
    uint32_t blendMode;          // offset 64
    uint32_t strokePos;          // offset 68 — StrokePosition
    uint32_t flags;              // offset 72 — bit0: layerKnocksOutDropShadow, bit1: invert, bit2: chiselHard
    uint32_t padAlign;           // offset 76 — guarantees 8-byte alignment for float2/vec2 texelSize!
    float texelSize[2];          // offset 80 — (1/w, 1/h)
    float depthStrength;         // offset 88 — Bevel depth scalar
    float pad0;                  // offset 92
};
static_assert(sizeof(LayerStyleUniforms) == 96, "LayerStyleUniforms must match std140 & MSL (96 bytes)");
static_assert(offsetof(LayerStyleUniforms, texelSize) == 80, "texelSize must sit at 8-byte-aligned offset 80");

// ============================================================================
// 6. Adobe ActionDescriptor AST (shared by .asl, .atn, PSD lfx2/TySh/SoLd)
// ============================================================================

struct UnitFloat {
    FourCC unit{}; // '#Pxl', '#Prc', '#Ang', '#Rlt', '#Rsl', '#Nne'
    double value{0.0};
};

struct DescriptorEnum {
    std::string type_id;
    std::string value_id;
};

struct DescriptorObject;
struct DescriptorList;

struct DescriptorValue {
    using Storage = std::variant<
        double,
        UnitFloat,
        int64_t,
        bool,
        std::string,
        DescriptorEnum,
        std::shared_ptr<DescriptorObject>,
        std::shared_ptr<DescriptorList>,
        std::vector<uint8_t> // raw tdta/alis/Pth
    >;
    Storage data;

    [[nodiscard]] const DescriptorObject* as_object() const noexcept;
    [[nodiscard]] const DescriptorList* as_list() const noexcept;
    [[nodiscard]] double as_double(double fallback = 0.0) const noexcept;
    [[nodiscard]] int64_t as_long(int64_t fallback = 0) const noexcept;
    [[nodiscard]] bool as_bool(bool fallback = false) const noexcept;
    [[nodiscard]] std::string as_string(std::string fallback = {}) const;
};

struct DescriptorObject {
    std::string name;
    std::string class_id;
    std::unordered_map<std::string, DescriptorValue> entries;

    [[nodiscard]] const DescriptorValue* find(std::string_view key) const noexcept {
        auto it = entries.find(std::string(key));
        return (it != entries.end()) ? &it->second : nullptr;
    }
};

struct DescriptorList {
    std::vector<DescriptorValue> items;
};

inline const DescriptorObject* DescriptorValue::as_object() const noexcept {
    if (auto* p = std::get_if<std::shared_ptr<DescriptorObject>>(&data)) return p->get();
    return nullptr;
}
inline const DescriptorList* DescriptorValue::as_list() const noexcept {
    if (auto* p = std::get_if<std::shared_ptr<DescriptorList>>(&data)) return p->get();
    return nullptr;
}
inline double DescriptorValue::as_double(double fallback) const noexcept {
    if (auto* d = std::get_if<double>(&data)) return *d;
    if (auto* u = std::get_if<UnitFloat>(&data)) return u->value;
    if (auto* l = std::get_if<int64_t>(&data)) return static_cast<double>(*l);
    return fallback;
}
inline int64_t DescriptorValue::as_long(int64_t fallback) const noexcept {
    if (auto* l = std::get_if<int64_t>(&data)) return *l;
    if (auto* d = std::get_if<double>(&data)) return static_cast<int64_t>(*d);
    return fallback;
}
inline bool DescriptorValue::as_bool(bool fallback) const noexcept {
    if (auto* b = std::get_if<bool>(&data)) return *b;
    return fallback;
}
inline std::string DescriptorValue::as_string(std::string fallback) const {
    if (auto* s = std::get_if<std::string>(&data)) return *s;
    return fallback;
}

// ============================================================================
// 7. Layer Styles Set (Parsed from .asl or PSD lfx2)
// ============================================================================

struct ColorRGBA {
    float r{0.0f}, g{0.0f}, b{0.0f}, a{1.0f};
};

struct GradientStop {
    float location{0.0f}; // [0..1]
    float midpoint{0.5f}; // [0..1]
    ColorRGBA color{};
};

struct ShadowStyle {
    bool enabled{false};
    BlendMode blend{BlendMode::Multiply};
    ColorRGBA color{0.0f, 0.0f, 0.0f, 1.0f};
    float opacity{0.55f};
    float angleDeg{120.0f};
    bool useGlobalLight{true};
    float distancePx{5.0f};
    float spreadOrChoke{0.0f};
    float sizePx{10.0f};
    bool layerKnocksOutDropShadow{true};
};

struct GlowStyle {
    bool enabled{false};
    BlendMode blend{BlendMode::Screen};
    ColorRGBA color{1.0f, 0.85f, 0.45f, 1.0f};
    float opacity{0.6f};
    float spreadOrChoke{0.0f};
    float sizePx{12.0f};
    bool innerSourceCenter{false};
};

struct ColorOverlayStyle {
    bool enabled{false};
    BlendMode blend{BlendMode::Normal};
    ColorRGBA color{0.85f, 0.61f, 0.15f, 1.0f};
    float opacity{1.0f};
};

struct GradientOverlayStyle {
    bool enabled{false};
    BlendMode blend{BlendMode::Normal};
    float opacity{1.0f};
    float angleDeg{90.0f};
    float scale{1.0f};
    bool reverse{false};
    std::vector<GradientStop> stops;
};

struct StrokeStyle {
    bool enabled{false};
    StrokePosition position{StrokePosition::Outside};
    BlendMode blend{BlendMode::Normal};
    ColorRGBA color{0.9f, 0.9f, 0.9f, 1.0f};
    float sizePx{3.0f};
    float opacity{1.0f};
};

struct BevelEmbossStyle {
    bool enabled{false};
    bool innerBevel{true};
    bool chiselHard{false};
    float depth{1.0f};
    float sizePx{5.0f};
    float softenPx{0.0f};
    float angleDeg{120.0f};
    float altitudeDeg{30.0f};
    BlendMode highlightBlend{BlendMode::Screen};
    ColorRGBA highlightColor{1.0f, 1.0f, 1.0f, 1.0f};
    float highlightOpacity{0.75f};
    BlendMode shadowBlend{BlendMode::Multiply};
    ColorRGBA shadowColor{0.0f, 0.0f, 0.0f, 1.0f};
    float shadowOpacity{0.75f};
};

struct LayerStyleSet {
    std::string name;
    float globalScale{1.0f};
    float globalLightAngleDeg{120.0f};
    float globalLightAltitudeDeg{30.0f};
    ShadowStyle dropShadow;
    ShadowStyle innerShadow;
    GlowStyle outerGlow;
    GlowStyle innerGlow;
    ColorOverlayStyle colorOverlay;
    GradientOverlayStyle gradientOverlay;
    StrokeStyle stroke;
    BevelEmbossStyle bevelEmboss;
};

// ============================================================================
// 8. PSD/PSB Layer & Document AST
// ============================================================================

enum class LayerSectionKind : uint8_t {
    Pixel = 0,
    Adjustment = 1,
    SolidFill = 2,
    GradientFill = 3,
    GroupOpen = 4,
    GroupClose = 5,
    SmartObject = 6,
    Type = 7
};

struct RectI {
    int32_t top{0}, left{0}, bottom{0}, right{0};
    [[nodiscard]] int32_t width() const noexcept { return std::max(0, right - left); }
    [[nodiscard]] int32_t height() const noexcept { return std::max(0, bottom - top); }
};

struct PsdChannelData {
    int16_t id{0}; // 0=R, 1=G, 2=B, -1=TransparencyMask, -2=UserMask, -3=RealUserMask
    uint64_t encodedLength{0};
    uint16_t compression{0}; // 0=Raw, 1=PackBits, 2=ZIP, 3=ZIP+Prediction
    std::vector<uint8_t> decoded; // planar samples in native bit depth
};

struct LayerMaskInfo {
    bool enabled{false};
    bool inverted{false};
    bool isVectorMask{false};
    RectI bounds{};
    uint8_t defaultColor{255};
    float featherPx{0.0f};
    float density{1.0f};
    std::vector<uint8_t> rasterAlpha;
};

struct FallbackDiagnostic {
    FourCC tag{};
    CompatibilityTier tier{CompatibilityTier::Fallback};
    std::string layerName;
    std::string reason;
};

struct PsdLayer {
    std::string name;
    LayerSectionKind kind{LayerSectionKind::Pixel};
    RectI bounds{};
    BlendMode blendMode{BlendMode::Normal};
    float layerOpacity{1.0f}; // PSD record opacity [0..1]
    float fillOpacity{1.0f};  // PSD ALI 'iOpa' [0..1] (separate from layerOpacity!)
    bool visible{true};
    bool clippedToBelow{false};
    bool transparencyProtected{false};
    bool blendClippedElements{true};   // 'clbl'
    bool blendInteriorElements{false}; // 'infx'
    KnockoutMode knockout{KnockoutMode::None}; // 'knko'
    LayerMaskInfo mask{};
    LayerStyleSet styles{};
    std::vector<PsdChannelData> channels;
    std::shared_ptr<DescriptorObject> rawAdjustmentDesc;
    std::vector<FallbackDiagnostic> diagnostics;
};

struct PsdDocument {
    bool isPsb{false};
    uint16_t version{1}; // 1=PSD, 2=PSB
    uint16_t channels{3};
    uint32_t width{0};
    uint32_t height{0};
    uint16_t bitDepth{8}; // 1, 8, 16, 32
    PsdColorMode colorMode{PsdColorMode::RGB};
    ColorSpace workingColorSpace{ColorSpace::LinearSRGB};
    std::vector<uint8_t> iccProfile;
    std::vector<PsdLayer> layers;
    std::vector<uint8_t> mergedCompositeRaw;
    uint16_t mergedCompression{0};
    std::vector<FallbackDiagnostic> diagnostics;
};

// ============================================================================
// 9. ATN Action AST & Playback State
// ============================================================================

enum class ActionStepStatus : uint8_t {
    Pending = 0,
    Executed = 1,
    Emulated = 2,
    SkippedFallback = 3,
    Failed = 4
};

struct ActionCommand {
    bool expanded{false};
    bool enabled{true};
    bool withDialog{false};
    uint8_t dialogOptions{0};
    bool usesStringEventId{false};
    std::string eventId;      // 4-char OSType or stringID
    std::string displayName;
    std::shared_ptr<DescriptorObject> parameters;
    CompatibilityTier tier{CompatibilityTier::NativeGpu};
};

struct ActionNode {
    uint16_t functionKey{0};
    bool shiftKey{false};
    bool commandKey{false};
    uint16_t colorIndex{0};
    std::string name;
    bool expanded{false};
    std::vector<ActionCommand> commands;
};

struct ActionSet {
    uint32_t version{16};
    std::string name;
    bool expanded{false};
    std::vector<ActionNode> actions;
};

struct ActionPlaybackState {
    std::size_t activeActionIndex{0};
    std::size_t nextCommandIndex{0};
    bool pausedAtDialog{false};
    std::vector<ActionStepStatus> stepStatuses;
    std::vector<std::string> executionLog;
};

// ============================================================================
// 10. Parser Entry Points
// ============================================================================

Result<std::shared_ptr<DescriptorObject>> parse_adobe_descriptor(ByteReader& r, int maxDepth = 16);
Result<PsdDocument> parse_psd_document(std::span<const uint8_t> bytes);
Result<std::vector<LayerStyleSet>> parse_asl_styles(std::span<const uint8_t> bytes);
LayerStyleSet extract_layer_style_set(const DescriptorObject& lefxDesc, std::string_view fallbackName);
Result<ActionSet> parse_atn_action_set(std::span<const uint8_t> bytes);

} // namespace kroma
