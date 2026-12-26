// KromaReverse Core — ASL Layer Styles & Recursive Adobe ActionDescriptor Parser (C++20)

#include "kroma/formats.hpp"

#include <algorithm>
#include <cstring>

namespace kroma {

namespace {

Result<DescriptorValue> read_descriptor_value(ByteReader& r, FourCC typeTag, int depthRemaining) {
    if (depthRemaining <= 0) {
        return Result<DescriptorValue>::err(ParseErrorCode::DepthLimitExceeded, r.position(), "descriptor recursion limit");
    }

    switch (typeTag.raw) {
        case FourCC::from("doub").raw: {
            auto d = r.read_f64_be(); if (!d) return d.error();
            return DescriptorValue{d.value()};
        }
        case FourCC::from("UntF").raw: {
            auto unit = r.read_fourcc(); if (!unit) return unit.error();
            auto val = r.read_f64_be(); if (!val) return val.error();
            return DescriptorValue{UnitFloat{unit.value(), val.value()}};
        }
        case FourCC::from("long").raw: {
            auto v = r.read_i32_be(); if (!v) return v.error();
            return DescriptorValue{static_cast<int64_t>(v.value())};
        }
        case FourCC::from("comp").raw: {
            auto v = r.read_i64_be(); if (!v) return v.error();
            return DescriptorValue{v.value()};
        }
        case FourCC::from("bool").raw: {
            auto b = r.read_u8(); if (!b) return b.error();
            return DescriptorValue{b.value() != 0};
        }
        case FourCC::from("TEXT").raw: {
            auto s = r.read_unicode_string(); if (!s) return s.error();
            return DescriptorValue{std::move(s.value())};
        }
        case FourCC::from("enum").raw: {
            auto tid = r.read_id_string(); if (!tid) return tid.error();
            auto vid = r.read_id_string(); if (!vid) return vid.error();
            return DescriptorValue{DescriptorEnum{std::move(tid.value()), std::move(vid.value())}};
        }
        case FourCC::from("Objc").raw:
        case FourCC::from("GlbO").raw: {
            auto obj = parse_adobe_descriptor(r, depthRemaining - 1);
            if (!obj) return obj.error();
            return DescriptorValue{std::move(obj.value())};
        }
        case FourCC::from("VlLs").raw: {
            auto count = r.read_u32_be(); if (!count) return count.error();
            if (count.value() > 4096) {
                return Result<DescriptorValue>::err(ParseErrorCode::InvalidLength, r.position(), "VlLs item count too large");
            }
            auto list = std::make_shared<DescriptorList>();
            list->items.reserve(count.value());
            for (uint32_t i = 0; i < count.value(); ++i) {
                auto elemTag = r.read_fourcc(); if (!elemTag) return elemTag.error();
                auto item = read_descriptor_value(r, elemTag.value(), depthRemaining - 1);
                if (!item) return item.error();
                list->items.push_back(std::move(item.value()));
            }
            return DescriptorValue{std::move(list)};
        }
        case FourCC::from("tdta").raw:
        case FourCC::from("alis").raw:
        case FourCC::from("Pth ").raw: {
            auto len = r.read_u32_be(); if (!len) return len.error();
            auto raw = r.read_bytes(len.value()); if (!raw) return raw.error();
            std::vector<uint8_t> copy(raw.value().begin(), raw.value().end());
            return DescriptorValue{std::move(copy)};
        }
        case FourCC::from("obj ").raw: {
            // ActionReference list (commonly inside ATN commands)
            auto count = r.read_u32_be(); if (!count) return count.error();
            for (uint32_t i = 0; i < count.value(); ++i) {
                auto form = r.read_fourcc(); if (!form) return form.error();
                switch (form.value().raw) {
                    case FourCC::from("prop").raw:
                        (void)r.read_unicode_string(); (void)r.read_id_string(); (void)r.read_id_string(); break;
                    case FourCC::from("Clss").raw:
                        (void)r.read_unicode_string(); (void)r.read_id_string(); break;
                    case FourCC::from("Enmr").raw:
                        (void)r.read_unicode_string(); (void)r.read_id_string(); (void)r.read_id_string(); (void)r.read_id_string(); break;
                    case FourCC::from("rele").raw:
                        (void)r.read_unicode_string(); (void)r.read_id_string(); (void)r.read_i32_be(); break;
                    case FourCC::from("Idnt").raw:
                    case FourCC::from("indx").raw:
                        (void)r.read_i32_be(); break;
                    case FourCC::from("name").raw:
                        (void)r.read_unicode_string(); (void)r.read_id_string(); (void)r.read_unicode_string(); break;
                    default:
                        return Result<DescriptorValue>::err(ParseErrorCode::MalformedDescriptor, r.position(), "unknown obj reference form");
                }
            }
            return DescriptorValue{static_cast<int64_t>(count.value())};
        }
        default:
            return Result<DescriptorValue>::err(ParseErrorCode::MalformedDescriptor, r.position(), "unsupported descriptor tag: " + typeTag.to_string());
    }
}

ColorRGBA parse_clr_object(const DescriptorObject* clr, ColorRGBA fallback) noexcept {
    if (!clr) return fallback;
    const auto* r = clr->find("Rd  ");
    const auto* g = clr->find("Grn ");
    const auto* b = clr->find("Bl  ");
    if (!r || !g || !b) return fallback;
    return ColorRGBA{
        static_cast<float>(std::clamp(r->as_double(0.0) / 255.0, 0.0, 1.0)),
        static_cast<float>(std::clamp(g->as_double(0.0) / 255.0, 0.0, 1.0)),
        static_cast<float>(std::clamp(b->as_double(0.0) / 255.0, 0.0, 1.0)),
        1.0f
    };
}

BlendMode parse_blend_enum(const DescriptorObject& obj, BlendMode fallback) noexcept {
    const auto* md = obj.find("Md  ");
    if (!md) return fallback;
    auto* en = std::get_if<DescriptorEnum>(&md->data);
    if (!en) return fallback;
    if (en->value_id == "Mltp") return BlendMode::Multiply;
    if (en->value_id == "Scrn") return BlendMode::Screen;
    if (en->value_id == "Ovrl") return BlendMode::Overlay;
    if (en->value_id == "SftL") return BlendMode::SoftLight;
    if (en->value_id == "HrdL") return BlendMode::HardLight;
    if (en->value_id == "Drkn") return BlendMode::Darken;
    if (en->value_id == "Lghn") return BlendMode::Lighten;
    if (en->value_id == "ClrD") return BlendMode::ColorDodge;
    if (en->value_id == "ClrB") return BlendMode::ColorBurn;
    if (en->value_id == "LnrD" || en->value_id == "linearDodge") return BlendMode::LinearDodge;
    if (en->value_id == "LnrB" || en->value_id == "linearBurn") return BlendMode::LinearBurn;
    if (en->value_id == "Dfrn") return BlendMode::Difference;
    if (en->value_id == "Xclu") return BlendMode::Exclusion;
    if (en->value_id == "Clr ") return BlendMode::Color;
    if (en->value_id == "Lmns") return BlendMode::Luminosity;
    return fallback;
}

std::vector<GradientStop> parse_gradient_stops(const DescriptorObject* gradObj) {
    std::vector<GradientStop> out;
    if (!gradObj) return out;
    const auto* clrsVal = gradObj->find("Clrs");
    const auto* list = clrsVal ? clrsVal->as_list() : nullptr;
    if (!list) return out;
    out.reserve(list->items.size());
    for (const auto& item : list->items) {
        const auto* stop = item.as_object();
        if (!stop) continue;
        const auto* clrVal = stop->find("Clr ");
        const float loc = static_cast<float>(std::clamp((stop->find("Lctn") ? stop->find("Lctn")->as_long(0) : 0) / 4096.0, 0.0, 1.0));
        const float mid = static_cast<float>(std::clamp((stop->find("Mdpn") ? stop->find("Mdpn")->as_long(50) : 50) / 100.0, 0.05, 0.95));
        out.push_back(GradientStop{loc, mid, parse_clr_object(clrVal ? clrVal->as_object() : nullptr, {0, 0, 0, 1})});
    }
    std::sort(out.begin(), out.end(), [](const GradientStop& a, const GradientStop& b) { return a.location < b.location; });
    return out;
}

} // namespace

Result<std::shared_ptr<DescriptorObject>> parse_adobe_descriptor(ByteReader& r, int maxDepth) {
    if (maxDepth <= 0) {
        return Result<std::shared_ptr<DescriptorObject>>::err(ParseErrorCode::DepthLimitExceeded, r.position(), "descriptor maxDepth");
    }
    auto obj = std::make_shared<DescriptorObject>();
    auto name = r.read_unicode_string(); if (!name) return name.error();
    auto classId = r.read_id_string(); if (!classId) return classId.error();
    auto count = r.read_u32_be(); if (!count) return count.error();
    if (count.value() > 2048) {
        return Result<std::shared_ptr<DescriptorObject>>::err(ParseErrorCode::InvalidLength, r.position(), "descriptor entry count > 2048");
    }
    obj->name = std::move(name.value());
    obj->class_id = std::move(classId.value());

    for (uint32_t i = 0; i < count.value(); ++i) {
        auto key = r.read_id_string(); if (!key) return key.error();
        auto tag = r.read_fourcc(); if (!tag) return tag.error();
        auto val = read_descriptor_value(r, tag.value(), maxDepth - 1);
        if (!val) return val.error();
        obj->entries.emplace(std::move(key.value()), std::move(val.value()));
    }
    return obj;
}

LayerStyleSet extract_layer_style_set(const DescriptorObject& lefx, std::string_view fallbackName) {
    LayerStyleSet set{};
    set.name = std::string(fallbackName);
    if (auto* scl = lefx.find("Scl ")) set.globalScale = static_cast<float>(std::clamp(scl->as_double(100.0) / 100.0, 0.01, 10.0));

    if (const auto* ds = lefx.find("DrSh") ? lefx.find("DrSh")->as_object() : nullptr) {
        set.dropShadow.enabled = ds->find("enab") ? ds->find("enab")->as_bool(true) : true;
        set.dropShadow.blend = parse_blend_enum(*ds, BlendMode::Multiply);
        set.dropShadow.color = parse_clr_object(ds->find("Clr ") ? ds->find("Clr ")->as_object() : nullptr, {0, 0, 0, 1});
        set.dropShadow.opacity = static_cast<float>((ds->find("Opct") ? ds->find("Opct")->as_double(55.0) : 55.0) / 100.0);
        set.dropShadow.angleDeg = static_cast<float>(ds->find("lagl") ? ds->find("lagl")->as_double(120.0) : 120.0);
        set.dropShadow.useGlobalLight = ds->find("uglg") ? ds->find("uglg")->as_bool(true) : true;
        set.dropShadow.distancePx = static_cast<float>(ds->find("Dstn") ? ds->find("Dstn")->as_double(5.0) : 5.0) * set.globalScale;
        set.dropShadow.spreadOrChoke = static_cast<float>((ds->find("Ckmt") ? ds->find("Ckmt")->as_double(0.0) : 0.0) / 100.0);
        set.dropShadow.sizePx = static_cast<float>(ds->find("blur") ? ds->find("blur")->as_double(10.0) : 10.0) * set.globalScale;
        set.dropShadow.layerKnocksOutDropShadow = ds->find("layerConceals") ? ds->find("layerConceals")->as_bool(true) : true;
    }

    if (const auto* is = lefx.find("IrSh") ? lefx.find("IrSh")->as_object() : nullptr) {
        set.innerShadow.enabled = is->find("enab") ? is->find("enab")->as_bool(true) : true;
        set.innerShadow.blend = parse_blend_enum(*is, BlendMode::Multiply);
        set.innerShadow.color = parse_clr_object(is->find("Clr ") ? is->find("Clr ")->as_object() : nullptr, {0, 0, 0, 1});
        set.innerShadow.opacity = static_cast<float>((is->find("Opct") ? is->find("Opct")->as_double(50.0) : 50.0) / 100.0);
        set.innerShadow.angleDeg = static_cast<float>(is->find("lagl") ? is->find("lagl")->as_double(120.0) : 120.0);
        set.innerShadow.distancePx = static_cast<float>(is->find("Dstn") ? is->find("Dstn")->as_double(4.0) : 4.0) * set.globalScale;
        set.innerShadow.spreadOrChoke = static_cast<float>((is->find("Ckmt") ? is->find("Ckmt")->as_double(0.0) : 0.0) / 100.0);
        set.innerShadow.sizePx = static_cast<float>(is->find("blur") ? is->find("blur")->as_double(8.0) : 8.0) * set.globalScale;
    }

    if (const auto* og = lefx.find("OrGl") ? lefx.find("OrGl")->as_object() : nullptr) {
        set.outerGlow.enabled = og->find("enab") ? og->find("enab")->as_bool(true) : true;
        set.outerGlow.blend = parse_blend_enum(*og, BlendMode::Screen);
        set.outerGlow.color = parse_clr_object(og->find("Clr ") ? og->find("Clr ")->as_object() : nullptr, {1.0f, 0.85f, 0.45f, 1.0f});
        set.outerGlow.opacity = static_cast<float>((og->find("Opct") ? og->find("Opct")->as_double(60.0) : 60.0) / 100.0);
        set.outerGlow.sizePx = static_cast<float>(og->find("blur") ? og->find("blur")->as_double(12.0) : 12.0) * set.globalScale;
        set.outerGlow.spreadOrChoke = static_cast<float>((og->find("Ckmt") ? og->find("Ckmt")->as_double(0.0) : 0.0) / 100.0);
    }

    if (const auto* ig = lefx.find("IrGl") ? lefx.find("IrGl")->as_object() : nullptr) {
        set.innerGlow.enabled = ig->find("enab") ? ig->find("enab")->as_bool(true) : true;
        set.innerGlow.blend = parse_blend_enum(*ig, BlendMode::Screen);
        set.innerGlow.color = parse_clr_object(ig->find("Clr ") ? ig->find("Clr ")->as_object() : nullptr, {1.0f, 1.0f, 1.0f, 1.0f});
        set.innerGlow.opacity = static_cast<float>((ig->find("Opct") ? ig->find("Opct")->as_double(50.0) : 50.0) / 100.0);
        set.innerGlow.sizePx = static_cast<float>(ig->find("blur") ? ig->find("blur")->as_double(10.0) : 10.0) * set.globalScale;
    }

    if (const auto* co = lefx.find("SoFi") ? lefx.find("SoFi")->as_object() : nullptr) {
        set.colorOverlay.enabled = co->find("enab") ? co->find("enab")->as_bool(true) : true;
        set.colorOverlay.blend = parse_blend_enum(*co, BlendMode::Normal);
        set.colorOverlay.color = parse_clr_object(co->find("Clr ") ? co->find("Clr ")->as_object() : nullptr, {0.85f, 0.61f, 0.15f, 1.0f});
        set.colorOverlay.opacity = static_cast<float>((co->find("Opct") ? co->find("Opct")->as_double(100.0) : 100.0) / 100.0);
    }

    if (const auto* go = lefx.find("GrFl") ? lefx.find("GrFl")->as_object() : nullptr) {
        set.gradientOverlay.enabled = go->find("enab") ? go->find("enab")->as_bool(true) : true;
        set.gradientOverlay.blend = parse_blend_enum(*go, BlendMode::Normal);
        set.gradientOverlay.opacity = static_cast<float>((go->find("Opct") ? go->find("Opct")->as_double(100.0) : 100.0) / 100.0);
        set.gradientOverlay.angleDeg = static_cast<float>(go->find("Angl") ? go->find("Angl")->as_double(90.0) : 90.0);
        set.gradientOverlay.scale = static_cast<float>((go->find("Scl ") ? go->find("Scl ")->as_double(100.0) : 100.0) / 100.0);
        set.gradientOverlay.reverse = go->find("Rvrs") ? go->find("Rvrs")->as_bool(false) : false;
        set.gradientOverlay.stops = parse_gradient_stops(go->find("Grad") ? go->find("Grad")->as_object() : nullptr);
    }

    if (const auto* st = lefx.find("FrFX") ? lefx.find("FrFX")->as_object() : nullptr) {
        set.stroke.enabled = st->find("enab") ? st->find("enab")->as_bool(true) : true;
        set.stroke.blend = parse_blend_enum(*st, BlendMode::Normal);
        set.stroke.color = parse_clr_object(st->find("Clr ") ? st->find("Clr ")->as_object() : nullptr, {0.9f, 0.9f, 0.9f, 1.0f});
        set.stroke.sizePx = static_cast<float>(st->find("Sz  ") ? st->find("Sz  ")->as_double(3.0) : 3.0) * set.globalScale;
        set.stroke.opacity = static_cast<float>((st->find("Opct") ? st->find("Opct")->as_double(100.0) : 100.0) / 100.0);
        if (const auto* pos = st->find("Styl")) {
            if (auto* en = std::get_if<DescriptorEnum>(&pos->data)) {
                set.stroke.position = (en->value_id == "InsF") ? StrokePosition::Inside
                                    : (en->value_id == "CtrF") ? StrokePosition::Center
                                    : StrokePosition::Outside;
            }
        }
    }

    if (const auto* eb = lefx.find("ebbl") ? lefx.find("ebbl")->as_object() : nullptr) {
        set.bevelEmboss.enabled = eb->find("enab") ? eb->find("enab")->as_bool(true) : true;
        set.bevelEmboss.depth = static_cast<float>((eb->find("srgR") ? eb->find("srgR")->as_double(100.0) : 100.0) / 100.0);
        set.bevelEmboss.sizePx = static_cast<float>(eb->find("blur") ? eb->find("blur")->as_double(5.0) : 5.0) * set.globalScale;
        set.bevelEmboss.softenPx = static_cast<float>(eb->find("Sftn") ? eb->find("Sftn")->as_double(0.0) : 0.0) * set.globalScale;
        set.bevelEmboss.angleDeg = static_cast<float>(eb->find("lagl") ? eb->find("lagl")->as_double(120.0) : 120.0);
        set.bevelEmboss.altitudeDeg = static_cast<float>(eb->find("Lald") ? eb->find("Lald")->as_double(30.0) : 30.0);
        set.bevelEmboss.highlightColor = parse_clr_object(eb->find("hglC") ? eb->find("hglC")->as_object() : nullptr, {1, 1, 1, 1});
        set.bevelEmboss.highlightOpacity = static_cast<float>((eb->find("hglO") ? eb->find("hglO")->as_double(75.0) : 75.0) / 100.0);
        set.bevelEmboss.shadowColor = parse_clr_object(eb->find("sdwC") ? eb->find("sdwC")->as_object() : nullptr, {0, 0, 0, 1});
        set.bevelEmboss.shadowOpacity = static_cast<float>((eb->find("sdwO") ? eb->find("sdwO")->as_double(75.0) : 75.0) / 100.0);
    }

    return set;
}

Result<std::vector<LayerStyleSet>> parse_asl_styles(std::span<const uint8_t> bytes) {
    ByteReader r{bytes};
    if (!r.has(16)) return Result<std::vector<LayerStyleSet>>::err(ParseErrorCode::UnexpectedEof, 0, "ASL too short");

    (void)r.read_u16_be(); // version (usually 2)
    auto sig = r.read_fourcc(); if (!sig) return sig.error();
    if (sig.value() != kSig8BSL) {
        return Result<std::vector<LayerStyleSet>>::err(ParseErrorCode::InvalidSignature, 2, "expected 8BSL magic");
    }
    (void)r.read_u16_be(); // sub-version (usually 3)

    // Embedded pattern block (skip safely)
    auto patLen = r.read_u32_be(); if (!patLen) return patLen.error();
    auto sk = r.skip(patLen.value()); if (!sk) return sk.error();

    auto styleCount = r.read_u32_be(); if (!styleCount) return styleCount.error();
    std::vector<LayerStyleSet> styles;
    styles.reserve(std::min<uint32_t>(styleCount.value(), 256));

    for (uint32_t i = 0; i < styleCount.value(); ++i) {
        if (!r.has(8)) break;
        const uint32_t blockSize = r.read_u32_be().value();
        const std::size_t blockEnd = std::min(r.position() + blockSize, r.size());
        const uint32_t descVer = r.read_u32_be().value();
        if (descVer == 16) {
            auto desc = parse_adobe_descriptor(r);
            if (desc) {
                const auto* lefx = desc.value()->find("Lefx") ? desc.value()->find("Lefx")->as_object() : desc.value().get();
                if (lefx) {
                    const std::string name = desc.value()->find("Nm  ") ? desc.value()->find("Nm  ")->as_string("Style " + std::to_string(i)) : "Style " + std::to_string(i);
                    styles.push_back(extract_layer_style_set(*lefx, name));
                }
            }
        }
        (void)r.seek((blockEnd + 3) & ~static_cast<std::size_t>(3));
    }
    return styles;
}

} // namespace kroma
