// KromaReverse Core — Photoshop Action (.atn v16) Binary Parser (C++20)

#include "kroma/formats.hpp"

namespace kroma {

namespace {

CompatibilityTier classify_event_tier(std::string_view id) noexcept {
    if (id == "Crvs" || id == "Lvls" || id == "HStr" || id == "ExpA" ||
        id == "BrtC" || id == "Dsat" || id == "GsnB" || id == "setd" || id == "Mltp") {
        return CompatibilityTier::NativeGpu;
    }
    if (id == "AdNs" || id == "LnsC" || id == "MtnB" || id == "RdsB") {
        return CompatibilityTier::Emulated;
    }
    return CompatibilityTier::Fallback;
}

} // namespace

Result<ActionSet> parse_atn_action_set(std::span<const uint8_t> bytes) {
    ByteReader r{bytes};
    if (!r.has(12)) return Result<ActionSet>::err(ParseErrorCode::UnexpectedEof, 0, "ATN too short");

    auto ver = r.read_u32_be(); if (!ver) return ver.error();
    if (ver.value() != 16) {
        return Result<ActionSet>::err(ParseErrorCode::UnsupportedVersion, 0, "ATN version must be 16");
    }

    ActionSet set{};
    set.version = ver.value();
    auto setName = r.read_unicode_string(); if (!setName) return setName.error();
    set.name = std::move(setName.value());

    auto exp = r.read_u8(); if (!exp) return exp.error();
    set.expanded = (exp.value() != 0);

    auto actionCount = r.read_u32_be(); if (!actionCount) return actionCount.error();
    if (actionCount.value() > 512) {
        return Result<ActionSet>::err(ParseErrorCode::InvalidLength, r.position(), "action count > 512");
    }

    set.actions.reserve(actionCount.value());
    for (uint32_t a = 0; a < actionCount.value(); ++a) {
        ActionNode node{};
        auto fk = r.read_u16_be(); if (!fk) return fk.error();
        auto sh = r.read_u8(); if (!sh) return sh.error();
        auto cm = r.read_u8(); if (!cm) return cm.error();
        auto ci = r.read_u16_be(); if (!ci) return ci.error();
        auto aname = r.read_unicode_string(); if (!aname) return aname.error();
        auto aexp = r.read_u8(); if (!aexp) return aexp.error();
        auto itemCount = r.read_u32_be(); if (!itemCount) return itemCount.error();

        node.functionKey = fk.value();
        node.shiftKey = (sh.value() != 0);
        node.commandKey = (cm.value() != 0);
        node.colorIndex = ci.value();
        node.name = std::move(aname.value());
        node.expanded = (aexp.value() != 0);

        if (itemCount.value() > 1024) {
            return Result<ActionSet>::err(ParseErrorCode::InvalidLength, r.position(), "command count > 1024");
        }
        node.commands.reserve(itemCount.value());

        for (uint32_t i = 0; i < itemCount.value(); ++i) {
            ActionCommand cmd{};
            auto cexp = r.read_u8(); if (!cexp) return cexp.error();
            auto cen = r.read_u8(); if (!cen) return cen.error();
            auto cdlg = r.read_u8(); if (!cdlg) return cdlg.error();
            auto cdopt = r.read_u8(); if (!cdopt) return cdopt.error();
            cmd.expanded = (cexp.value() != 0);
            cmd.enabled = (cen.value() != 0);
            cmd.withDialog = (cdlg.value() != 0);
            cmd.dialogOptions = cdopt.value();

            auto idType = r.read_fourcc(); if (!idType) return idType.error();
            if (idType.value() == FourCC::from("TEXT")) {
                cmd.usesStringEventId = true;
                auto idLen = r.read_u32_be(); if (!idLen) return idLen.error();
                auto idBytes = r.read_bytes(idLen.value()); if (!idBytes) return idBytes.error();
                cmd.eventId.assign(reinterpret_cast<const char*>(idBytes.value().data()), idBytes.value().size());
            } else {
                auto fc = r.read_fourcc(); if (!fc) return fc.error();
                cmd.eventId = fc.value().to_string();
            }

            auto disp = r.read_pascal_string(1); if (!disp) return disp.error();
            cmd.displayName = std::move(disp.value());
            cmd.tier = classify_event_tier(cmd.eventId);

            // Note: Photoshop ATN stores a 4-byte flag (-1 = has descriptor, 0 = none).
            // When non-zero, Descriptor v16 header omits the extra version word in some CS5+ exports;
            // detect cleanly by checking next u32 == 16 before consuming.
            auto hasDesc = r.read_i32_be(); if (!hasDesc) return hasDesc.error();
            if (hasDesc.value() != 0 && r.has(8)) {
                const std::size_t saved = r.position();
                auto maybeVer = r.read_u32_be();
                if (maybeVer && maybeVer.value() != 16) {
                    (void)r.seek(saved);
                }
                auto desc = parse_adobe_descriptor(r);
                if (desc) {
                    cmd.parameters = std::move(desc.value());
                } else {
                    return desc.error();
                }
            }
            node.commands.push_back(std::move(cmd));
        }

        set.actions.push_back(std::move(node));
    }

    return set;
}

} // namespace kroma
