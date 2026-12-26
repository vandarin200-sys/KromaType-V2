// KromaReverse Core — Left-Rail Layer Actions (ala ibisPaint)
// Implements exact behavior for the 3 primary buttons in the "Lapisan" panel:
//   1. addEmptyLayer()          -> Creates blank layer directly ABOVE active layer
//   2. duplicateSelectedLayer() -> Duplicates active layer (CoW pixels, transform, opacity, blend, FX)
//   3. importImageLayer()       -> Inserts image layer above active & enters Touch Placement Mode

#include "kroma/tiled_canvas.hpp"

#include <algorithm>
#include <cmath>

namespace kroma::engine {

namespace {

std::size_t find_selected_index(const LayerStackController& ctrl) {
    for (std::size_t i = 0; i < ctrl.layersBottomUp.size(); ++i) {
        if (ctrl.layersBottomUp[i].id == ctrl.selectedLayerId) return i;
    }
    return ctrl.layersBottomUp.empty() ? 0 : ctrl.layersBottomUp.size() - 1;
}

float snap_angle_deg(float angleDeg, float thresholdDeg = 5.0f) noexcept {
    static constexpr float kSnapAngles[] = {-180.0f, -135.0f, -90.0f, -45.0f, 0.0f, 45.0f, 90.0f, 135.0f, 180.0f};
    for (float s : kSnapAngles) {
        if (std::fabs(angleDeg - s) <= thresholdDeg) return s;
    }
    return angleDeg;
}

} // namespace

Result<uint32_t> LayerStackController::addEmptyLayer() {
    EditableLayerRecord blank{};
    blank.id = nextLayerId++;
    blank.name = "Layer " + std::to_string(layersBottomUp.size() + 1);
    blank.visible = true;
    blank.alphaLock = false;
    blank.clippedToBelow = false;
    blank.opacity = 1.0f;
    blank.fill = 1.0f;
    blank.blendModeId = 0; // Normal

    if (layersBottomUp.empty()) {
        layersBottomUp.push_back(std::move(blank));
    } else {
        const std::size_t activeIdx = find_selected_index(*this);
        const std::size_t insertPos = std::min(activeIdx + 1, layersBottomUp.size());
        layersBottomUp.insert(layersBottomUp.begin() + static_cast<std::ptrdiff_t>(insertPos), std::move(blank));
    }
    selectedLayerId = nextLayerId - 1;
    return selectedLayerId;
}

Result<uint32_t> LayerStackController::duplicateSelectedLayer() {
    if (layersBottomUp.empty()) {
        return Result<uint32_t>::err(ParseErrorCode::InvalidLength, 0, "No layer available to duplicate");
    }

    const std::size_t srcIdx = find_selected_index(*this);
    const EditableLayerRecord& src = layersBottomUp[srcIdx];

    EditableLayerRecord copy{};
    copy.id = nextLayerId++;
    copy.name = src.name + " Copy";
    copy.visible = src.visible;
    copy.alphaLock = src.alphaLock;
    copy.clippedToBelow = src.clippedToBelow;
    copy.opacity = src.opacity;
    copy.fill = src.fill;
    copy.blendModeId = src.blendModeId;
    copy.transform = src.transform;
    copy.fx = src.fx; // Preserve full Drop Shadow / Outer Glow / Color Overlay / Stroke / Emboss

    // Zero-copy Copy-on-Write sharing until either layer is painted/mutated
    if (evictor_) {
        copy.cowPixels = evictor_->clone_cow_ref(src.cowPixels);
        copy.cowMask = evictor_->clone_cow_ref(src.cowMask);
    } else {
        copy.cowPixels = src.cowPixels;
        copy.cowMask = src.cowMask;
    }

    const std::size_t insertPos = std::min(srcIdx + 1, layersBottomUp.size());
    layersBottomUp.insert(layersBottomUp.begin() + static_cast<std::ptrdiff_t>(insertPos), std::move(copy));
    selectedLayerId = nextLayerId - 1;
    return selectedLayerId;
}

Result<PlacementSession> LayerStackController::importImageLayer(
    const std::string& displayName,
    std::shared_ptr<memory::SharedPixelBlock> imagePixels
) {
    if (!imagePixels) {
        return Result<PlacementSession>::err(ParseErrorCode::InvalidLength, 0, "Imported image buffer is null");
    }

    EditableLayerRecord imported{};
    imported.id = nextLayerId++;
    imported.name = displayName.empty() ? ("Image_" + std::to_string(imported.id) + ".png") : displayName;
    imported.visible = true;
    imported.opacity = 1.0f;
    imported.fill = 1.0f;
    imported.blendModeId = 0; // Normal
    imported.cowPixels = std::move(imagePixels);

    // Fit imported image nicely to 82% of canvas while preserving aspect ratio
    float initialScale = 1.0f;
    if (docWidth > 0 && docHeight > 0 && imported.cowPixels->width > 0 && imported.cowPixels->height > 0) {
        const float fitX = (static_cast<float>(docWidth) * 0.82f) / static_cast<float>(imported.cowPixels->width);
        const float fitY = (static_cast<float>(docHeight) * 0.82f) / static_cast<float>(imported.cowPixels->height);
        initialScale = std::min(fitX, fitY);
    }
    imported.transform = LayerTransform{0.0f, 0.0f, initialScale, 0.0f};

    const uint32_t newId = imported.id;
    const LayerTransform startTransform = imported.transform;

    if (layersBottomUp.empty()) {
        layersBottomUp.push_back(std::move(imported));
    } else {
        const std::size_t activeIdx = find_selected_index(*this);
        layersBottomUp.insert(layersBottomUp.begin() + static_cast<std::ptrdiff_t>(activeIdx + 1), std::move(imported));
    }

    // Automatically activate Touch Placement Mode immediately after import
    selectedLayerId = newId;
    placement = PlacementSession{
        /*active=*/true,
        /*targetLayerId=*/newId,
        /*initial=*/startTransform,
        /*current=*/startTransform
    };
    return placement;
}

void LayerStackController::updatePlacementTransform(const LayerTransform& next, bool snapToGuides) {
    if (!placement.active) return;
    LayerTransform t = next;
    t.scale = std::clamp(t.scale, 0.1f, 8.0f);
    if (snapToGuides) {
        // Snap X/Y gently to canvas center (within 10px threshold)
        if (std::fabs(t.translateX) <= 10.0f) t.translateX = 0.0f;
        if (std::fabs(t.translateY) <= 10.0f) t.translateY = 0.0f;
        t.rotationDeg = snap_angle_deg(t.rotationDeg, 5.0f);
    }
    placement.current = t;
    for (auto& layer : layersBottomUp) {
        if (layer.id == placement.targetLayerId) {
            layer.transform = t;
            break;
        }
    }
}

Result<void> LayerStackController::commitPlacement() {
    if (!placement.active) return {};
    for (auto& layer : layersBottomUp) {
        if (layer.id == placement.targetLayerId) {
            layer.transform = placement.current;
            break;
        }
    }
    placement = PlacementSession{};
    return {};
}

Result<void> LayerStackController::cancelPlacement() {
    if (!placement.active) return {};
    const uint32_t targetId = placement.targetLayerId;
    layersBottomUp.erase(
        std::remove_if(layersBottomUp.begin(), layersBottomUp.end(), [targetId](const EditableLayerRecord& l) {
            return l.id == targetId;
        }),
        layersBottomUp.end()
    );
    selectedLayerId = layersBottomUp.empty() ? 0 : layersBottomUp.back().id;
    placement = PlacementSession{};
    return {};
}

} // namespace kroma::engine
