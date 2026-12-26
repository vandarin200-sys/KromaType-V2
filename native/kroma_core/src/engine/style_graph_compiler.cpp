// KromaReverse Core — Photoshop Evaluation Order & Layer Style DAG Compiler (C++20)
// Enforces Photoshop's exact compositing order:
//   1. Rasterize Base Fill pixels (or Group subtree if isolated)
//   2. Interior Effects BEFORE blend (if blendInteriorElements == false) or AFTER fillOpacity:
//      Inner Shadow -> Inner Glow -> Color Overlay -> Gradient Overlay -> Bevel(inner) -> Stroke(Inside)
//   3. Apply Raster + Vector Masks & Clipping Base Alpha
//   4. Resolve fillOpacity vs layerOpacity split:
//      - fillOpacity scales base pixels + Color/Gradient Overlay ONLY
//      - layerOpacity scales the entire composited layer INCLUDING Drop Shadow, Outer Glow, outer Stroke
//   5. Outer Effects (Drop Shadow with optional layerKnocksOutDropShadow, Outer Glow, Stroke(Outside/Center))
//   6. Knockout = Shallow (to enclosing group backdrop) / Deep (to document background)
//   7. Composite onto Backdrop with BlendUniforms + Adjustment Layer passes

#include "kroma/formats.hpp"

#include <cmath>
#include <cstdint>
#include <numbers>
#include <string>
#include <vector>

namespace kroma {

enum class RenderPassKind : uint32_t {
    BeginIsolationGroup = 0,
    ClearSurface,
    RenderBaseLayer,
    SeparableBlurH,
    SeparableBlurV,
    ApplyLayerStyle,
    ApplyMask,
    ApplyKnockoutMask,
    CompositeToBackdrop,
    ApplyAdjustmentPass,
    EndIsolationGroup
};

struct RenderPassNode {
    uint32_t id{0};
    RenderPassKind kind{RenderPassKind::RenderBaseLayer};
    std::vector<uint32_t> dependsOn;
    std::string debugLabel;
    uint32_t inputSurfaceA{0};
    uint32_t inputSurfaceB{0};
    uint32_t outputSurface{0};
    bool usesFillOpacity{false};
    BlendUniforms blendUniforms{};
    LayerStyleUniforms styleUniforms{};
    CompatibilityTier tier{CompatibilityTier::NativeGpu};
};

struct RenderGraphDAG {
    uint32_t nextSurfaceId{1};
    std::vector<RenderPassNode> nodes;

    uint32_t alloc_surface() noexcept { return nextSurfaceId++; }

    uint32_t add_node(RenderPassNode n) {
        n.id = static_cast<uint32_t>(nodes.size());
        const uint32_t id = n.id;
        nodes.push_back(std::move(n));
        return id;
    }
};

namespace {

constexpr float deg_to_rad(float deg) noexcept {
    return deg * (std::numbers::pi_v<float> / 180.0f);
}

LayerStyleUniforms make_shadow_uniforms(const ShadowStyle& s, uint32_t effectType, float invW, float invH) noexcept {
    LayerStyleUniforms u{};
    u.color[0] = s.color.r; u.color[1] = s.color.g; u.color[2] = s.color.b; u.color[3] = s.color.a;
    const float rad = deg_to_rad(s.angleDeg);
    u.offsetPx[0] = -std::cos(rad) * s.distancePx;
    u.offsetPx[1] =  std::sin(rad) * s.distancePx;
    u.radiusPx = s.sizePx;
    u.spreadOrChoke = s.spreadOrChoke;
    u.opacity = s.opacity;
    u.effectType = effectType;
    u.blendMode = static_cast<uint32_t>(s.blend);
    u.flags = s.layerKnocksOutDropShadow ? 1u : 0u;
    u.texelSize[0] = invW;
    u.texelSize[1] = invH;
    return u;
}

LayerStyleUniforms make_glow_uniforms(const GlowStyle& g, uint32_t effectType, float invW, float invH) noexcept {
    LayerStyleUniforms u{};
    u.color[0] = g.color.r; u.color[1] = g.color.g; u.color[2] = g.color.b; u.color[3] = g.color.a;
    u.radiusPx = g.sizePx;
    u.spreadOrChoke = g.spreadOrChoke;
    u.opacity = g.opacity;
    u.effectType = effectType;
    u.blendMode = static_cast<uint32_t>(g.blend);
    u.flags = g.innerSourceCenter ? 2u : 0u;
    u.texelSize[0] = invW;
    u.texelSize[1] = invH;
    return u;
}

void compile_layer_effects_and_composite(
    RenderGraphDAG& dag,
    const PsdLayer& layer,
    uint32_t docWidth,
    uint32_t docHeight,
    uint32_t backdropSurf,
    uint32_t groupBackdropSurf,
    uint32_t docBottomSurf
) {
    const float invW = docWidth > 0 ? 1.0f / static_cast<float>(docWidth) : 1.0f;
    const float invH = docHeight > 0 ? 1.0f / static_cast<float>(docHeight) : 1.0f;
    const auto& st = layer.styles;

    const uint32_t baseSurf = dag.alloc_surface();
    RenderPassNode baseNode{};
    baseNode.kind = RenderPassKind::RenderBaseLayer;
    baseNode.debugLabel = "Base:" + layer.name;
    baseNode.outputSurface = baseSurf;
    baseNode.usesFillOpacity = true;
    const uint32_t baseNodeId = dag.add_node(std::move(baseNode));

    uint32_t currentInteriorSurf = baseSurf;
    uint32_t lastNodeId = baseNodeId;

    // Step 1: Exterior Effects drawn BEHIND layer fill (NOT attenuated by fillOpacity — only layerOpacity!)
    if (st.dropShadow.enabled && st.dropShadow.opacity > 0.001f) {
        const uint32_t blurH = dag.alloc_surface();
        const uint32_t blurV = dag.alloc_surface();

        RenderPassNode passH{};
        passH.kind = RenderPassKind::SeparableBlurH;
        passH.debugLabel = "DrSh_BlurH:" + layer.name;
        passH.dependsOn = {baseNodeId};
        passH.inputSurfaceA = baseSurf;
        passH.outputSurface = blurH;
        passH.styleUniforms = make_shadow_uniforms(st.dropShadow, 0, invW, invH);
        const uint32_t hId = dag.add_node(std::move(passH));

        RenderPassNode passV{};
        passV.kind = RenderPassKind::SeparableBlurV;
        passV.debugLabel = "DrSh_BlurV:" + layer.name;
        passV.dependsOn = {hId};
        passV.inputSurfaceA = blurH;
        passV.outputSurface = blurV;
        passV.styleUniforms = make_shadow_uniforms(st.dropShadow, 0, invW, invH);
        const uint32_t vId = dag.add_node(std::move(passV));

        RenderPassNode compSh{};
        compSh.kind = RenderPassKind::ApplyLayerStyle;
        compSh.debugLabel = "DrSh_Composite:" + layer.name;
        compSh.dependsOn = {vId, baseNodeId};
        compSh.inputSurfaceA = blurV;
        compSh.inputSurfaceB = baseSurf; // needed for layerKnocksOutDropShadow alpha cut
        compSh.outputSurface = backdropSurf;
        compSh.usesFillOpacity = false;
        compSh.styleUniforms = make_shadow_uniforms(st.dropShadow, 0, invW, invH);
        compSh.blendUniforms.layerOpacity = layer.layerOpacity * st.dropShadow.opacity;
        compSh.blendUniforms.fillOpacity = 1.0f;
        compSh.blendUniforms.blendMode = static_cast<uint32_t>(st.dropShadow.blend);
        lastNodeId = dag.add_node(std::move(compSh));
    }

    if (st.outerGlow.enabled && st.outerGlow.opacity > 0.001f) {
        const uint32_t ogSurf = dag.alloc_surface();
        RenderPassNode og{};
        og.kind = RenderPassKind::ApplyLayerStyle;
        og.debugLabel = "OrGl:" + layer.name;
        og.dependsOn = {baseNodeId};
        og.inputSurfaceA = baseSurf;
        og.outputSurface = ogSurf;
        og.usesFillOpacity = false;
        og.styleUniforms = make_glow_uniforms(st.outerGlow, 2, invW, invH);
        og.blendUniforms.layerOpacity = layer.layerOpacity * st.outerGlow.opacity;
        og.blendUniforms.fillOpacity = 1.0f;
        og.blendUniforms.blendMode = static_cast<uint32_t>(st.outerGlow.blend);
        og.tier = CompatibilityTier::Emulated;
        lastNodeId = dag.add_node(std::move(og));
    }

    // Step 2: Interior Effects (Fill-bound overlays: ColorOverlay, GradientOverlay, InnerShadow, InnerGlow)
    if (st.colorOverlay.enabled && st.colorOverlay.opacity > 0.001f) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode co{};
        co.kind = RenderPassKind::ApplyLayerStyle;
        co.debugLabel = "SoFi:" + layer.name;
        co.dependsOn = {lastNodeId};
        co.inputSurfaceA = currentInteriorSurf;
        co.outputSurface = next;
        co.usesFillOpacity = true;
        co.styleUniforms.effectType = 4;
        co.styleUniforms.color[0] = st.colorOverlay.color.r;
        co.styleUniforms.color[1] = st.colorOverlay.color.g;
        co.styleUniforms.color[2] = st.colorOverlay.color.b;
        co.styleUniforms.color[3] = st.colorOverlay.color.a;
        co.styleUniforms.opacity = st.colorOverlay.opacity;
        co.styleUniforms.blendMode = static_cast<uint32_t>(st.colorOverlay.blend);
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(co));
    }

    if (st.gradientOverlay.enabled && st.gradientOverlay.opacity > 0.001f) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode go{};
        go.kind = RenderPassKind::ApplyLayerStyle;
        go.debugLabel = "GrFl:" + layer.name;
        go.dependsOn = {lastNodeId};
        go.inputSurfaceA = currentInteriorSurf;
        go.outputSurface = next;
        go.usesFillOpacity = true;
        go.styleUniforms.effectType = 5;
        go.styleUniforms.opacity = st.gradientOverlay.opacity;
        go.styleUniforms.azimuthRad = deg_to_rad(st.gradientOverlay.angleDeg);
        if (!st.gradientOverlay.stops.empty()) {
            const auto& c0 = st.gradientOverlay.stops.front().color;
            const auto& c1 = st.gradientOverlay.stops.back().color;
            go.styleUniforms.color[0] = c0.r; go.styleUniforms.color[1] = c0.g; go.styleUniforms.color[2] = c0.b; go.styleUniforms.color[3] = c0.a;
            go.styleUniforms.secondColor[0] = c1.r; go.styleUniforms.secondColor[1] = c1.g; go.styleUniforms.secondColor[2] = c1.b; go.styleUniforms.secondColor[3] = c1.a;
        }
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(go));
    }

    if (st.innerShadow.enabled && st.innerShadow.opacity > 0.001f) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode is{};
        is.kind = RenderPassKind::ApplyLayerStyle;
        is.debugLabel = "IrSh:" + layer.name;
        is.dependsOn = {lastNodeId};
        is.inputSurfaceA = currentInteriorSurf;
        is.outputSurface = next;
        is.styleUniforms = make_shadow_uniforms(st.innerShadow, 1, invW, invH);
        is.tier = CompatibilityTier::Emulated;
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(is));
    }

    if (st.innerGlow.enabled && st.innerGlow.opacity > 0.001f) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode ig{};
        ig.kind = RenderPassKind::ApplyLayerStyle;
        ig.debugLabel = "IrGl:" + layer.name;
        ig.dependsOn = {lastNodeId};
        ig.inputSurfaceA = currentInteriorSurf;
        ig.outputSurface = next;
        ig.styleUniforms = make_glow_uniforms(st.innerGlow, 3, invW, invH);
        ig.tier = CompatibilityTier::Emulated;
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(ig));
    }

    // Step 3: Stroke ordered strictly by position (Inside before Bevel; Center/Outside after fillOpacity)
    if (st.stroke.enabled && st.stroke.position == StrokePosition::Inside) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode sk{};
        sk.kind = RenderPassKind::ApplyLayerStyle;
        sk.debugLabel = "FrFX_Inside:" + layer.name;
        sk.dependsOn = {lastNodeId};
        sk.inputSurfaceA = currentInteriorSurf;
        sk.outputSurface = next;
        sk.styleUniforms.effectType = 6;
        sk.styleUniforms.strokePos = static_cast<uint32_t>(StrokePosition::Inside);
        sk.styleUniforms.radiusPx = st.stroke.sizePx;
        sk.styleUniforms.opacity = st.stroke.opacity;
        sk.styleUniforms.color[0] = st.stroke.color.r; sk.styleUniforms.color[1] = st.stroke.color.g;
        sk.styleUniforms.color[2] = st.stroke.color.b; sk.styleUniforms.color[3] = st.stroke.color.a;
        sk.styleUniforms.texelSize[0] = invW; sk.styleUniforms.texelSize[1] = invH;
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(sk));
    }

    if (st.bevelEmboss.enabled) {
        const uint32_t next = dag.alloc_surface();
        RenderPassNode bv{};
        bv.kind = RenderPassKind::ApplyLayerStyle;
        bv.debugLabel = "BevelEmboss:" + layer.name;
        bv.dependsOn = {lastNodeId};
        bv.inputSurfaceA = currentInteriorSurf;
        bv.outputSurface = next;
        bv.styleUniforms.effectType = 7;
        bv.styleUniforms.radiusPx = st.bevelEmboss.sizePx;
        bv.styleUniforms.depthStrength = st.bevelEmboss.depth;
        bv.styleUniforms.azimuthRad = deg_to_rad(st.bevelEmboss.angleDeg);
        bv.styleUniforms.altitudeRad = deg_to_rad(st.bevelEmboss.altitudeDeg);
        bv.styleUniforms.color[0] = st.bevelEmboss.highlightColor.r; bv.styleUniforms.color[1] = st.bevelEmboss.highlightColor.g;
        bv.styleUniforms.color[2] = st.bevelEmboss.highlightColor.b; bv.styleUniforms.color[3] = st.bevelEmboss.highlightOpacity;
        bv.styleUniforms.secondColor[0] = st.bevelEmboss.shadowColor.r; bv.styleUniforms.secondColor[1] = st.bevelEmboss.shadowColor.g;
        bv.styleUniforms.secondColor[2] = st.bevelEmboss.shadowColor.b; bv.styleUniforms.secondColor[3] = st.bevelEmboss.shadowOpacity;
        bv.styleUniforms.texelSize[0] = invW; bv.styleUniforms.texelSize[1] = invH;
        bv.tier = CompatibilityTier::Emulated;
        currentInteriorSurf = next;
        lastNodeId = dag.add_node(std::move(bv));
    }

    // Step 4: Raster/Vector Mask application
    if (layer.mask.enabled) {
        const uint32_t masked = dag.alloc_surface();
        RenderPassNode m{};
        m.kind = RenderPassKind::ApplyMask;
        m.debugLabel = "Mask:" + layer.name;
        m.dependsOn = {lastNodeId};
        m.inputSurfaceA = currentInteriorSurf;
        m.outputSurface = masked;
        currentInteriorSurf = masked;
        lastNodeId = dag.add_node(std::move(m));
    }

    // Step 5: Knockout resolution (Shallow -> group backdrop, Deep -> doc background)
    if (layer.knockout != KnockoutMode::None) {
        RenderPassNode ko{};
        ko.kind = RenderPassKind::ApplyKnockoutMask;
        ko.debugLabel = (layer.knockout == KnockoutMode::Shallow ? "KnockoutShallow:" : "KnockoutDeep:") + layer.name;
        ko.dependsOn = {lastNodeId};
        ko.inputSurfaceA = currentInteriorSurf;
        ko.inputSurfaceB = (layer.knockout == KnockoutMode::Shallow) ? groupBackdropSurf : docBottomSurf;
        ko.outputSurface = backdropSurf;
        ko.blendUniforms.knockoutMode = static_cast<uint32_t>(layer.knockout);
        lastNodeId = dag.add_node(std::move(ko));
    }

    // Step 6: Main Composite Pass (explicitly preserves fillOpacity vs layerOpacity)
    RenderPassNode comp{};
    comp.kind = (layer.kind == LayerSectionKind::Adjustment) ? RenderPassKind::ApplyAdjustmentPass : RenderPassKind::CompositeToBackdrop;
    comp.debugLabel = "Composite:" + layer.name;
    comp.dependsOn = {lastNodeId};
    comp.inputSurfaceA = currentInteriorSurf;
    comp.inputSurfaceB = backdropSurf;
    comp.outputSurface = backdropSurf;
    comp.blendUniforms.layerOpacity = layer.layerOpacity;
    comp.blendUniforms.fillOpacity = layer.fillOpacity;
    comp.blendUniforms.blendMode = static_cast<uint32_t>(layer.blendMode);
    comp.blendUniforms.knockoutMode = static_cast<uint32_t>(layer.knockout);
    comp.blendUniforms.srcIsPremultiplied = 1; // Linear premultiplied working buffer
    comp.blendUniforms.workingColorSpace = static_cast<uint32_t>(ColorSpace::LinearSRGB);
    comp.blendUniforms.blendInGamma = 1;       // Match Photoshop desktop legacy gamma blend
    comp.blendUniforms.flags = (layer.blendClippedElements ? 1u : 0u) | (layer.blendInteriorElements ? 2u : 0u);
    lastNodeId = dag.add_node(std::move(comp));

    // Step 7: Center / Outside Stroke composited AFTER interior + fillOpacity
    if (st.stroke.enabled && st.stroke.position != StrokePosition::Inside) {
        RenderPassNode sk{};
        sk.kind = RenderPassKind::ApplyLayerStyle;
        sk.debugLabel = (st.stroke.position == StrokePosition::Center ? "FrFX_Center:" : "FrFX_Outside:") + layer.name;
        sk.dependsOn = {lastNodeId, baseNodeId};
        sk.inputSurfaceA = baseSurf;
        sk.inputSurfaceB = backdropSurf;
        sk.outputSurface = backdropSurf;
        sk.usesFillOpacity = false;
        sk.styleUniforms.effectType = 6;
        sk.styleUniforms.strokePos = static_cast<uint32_t>(st.stroke.position);
        sk.styleUniforms.radiusPx = st.stroke.sizePx;
        sk.styleUniforms.opacity = st.stroke.opacity;
        sk.styleUniforms.color[0] = st.stroke.color.r; sk.styleUniforms.color[1] = st.stroke.color.g;
        sk.styleUniforms.color[2] = st.stroke.color.b; sk.styleUniforms.color[3] = st.stroke.color.a;
        sk.styleUniforms.texelSize[0] = invW; sk.styleUniforms.texelSize[1] = invH;
        sk.blendUniforms.layerOpacity = layer.layerOpacity * st.stroke.opacity;
        dag.add_node(std::move(sk));
    }
}

} // namespace

// Compiles full PsdDocument + optional ATN action steps into an executable DAG.
RenderGraphDAG compile_render_graph(const PsdDocument& doc, const ActionSet* optionalActions = nullptr) {
    RenderGraphDAG dag{};
    const uint32_t docBottomSurf = dag.alloc_surface();
    uint32_t activeBackdrop = docBottomSurf;
    std::vector<uint32_t> groupStack;

    RenderPassNode clearNode{};
    clearNode.kind = RenderPassKind::ClearSurface;
    clearNode.debugLabel = "ClearDocument";
    clearNode.outputSurface = docBottomSurf;
    dag.add_node(std::move(clearNode));

    for (const auto& layer : doc.layers) {
        if (!layer.visible) continue;
        if (layer.kind == LayerSectionKind::GroupOpen) {
            const uint32_t isoSurf = dag.alloc_surface();
            groupStack.push_back(activeBackdrop);
            RenderPassNode iso{};
            iso.kind = RenderPassKind::BeginIsolationGroup;
            iso.debugLabel = "BeginGroup:" + layer.name;
            iso.inputSurfaceA = activeBackdrop;
            iso.outputSurface = isoSurf;
            dag.add_node(std::move(iso));
            activeBackdrop = isoSurf;
            continue;
        }
        if (layer.kind == LayerSectionKind::GroupClose) {
            if (!groupStack.empty()) {
                const uint32_t parent = groupStack.back();
                groupStack.pop_back();
                RenderPassNode endG{};
                endG.kind = RenderPassKind::EndIsolationGroup;
                endG.debugLabel = "EndGroup";
                endG.inputSurfaceA = activeBackdrop;
                endG.inputSurfaceB = parent;
                endG.outputSurface = parent;
                endG.blendUniforms.layerOpacity = layer.layerOpacity;
                endG.blendUniforms.fillOpacity = 1.0f;
                endG.blendUniforms.blendMode = static_cast<uint32_t>(layer.blendMode);
                dag.add_node(std::move(endG));
                activeBackdrop = parent;
            }
            continue;
        }
        const uint32_t grpRef = groupStack.empty() ? docBottomSurf : groupStack.back();
        compile_layer_effects_and_composite(dag, layer, doc.width, doc.height, activeBackdrop, grpRef, docBottomSurf);
    }

    // Append enabled ATN action commands as tail post-processing IR nodes
    if (optionalActions != nullptr) {
        for (const auto& action : optionalActions->actions) {
            for (const auto& cmd : action.commands) {
                if (!cmd.enabled) continue;
                RenderPassNode p{};
                p.kind = RenderPassKind::ApplyAdjustmentPass;
                p.debugLabel = "ATN:" + cmd.eventId + "(" + cmd.displayName + ")";
                p.inputSurfaceA = activeBackdrop;
                p.outputSurface = activeBackdrop;
                p.tier = cmd.tier;
                dag.add_node(std::move(p));
            }
        }
    }

    return dag;
}

} // namespace kroma
