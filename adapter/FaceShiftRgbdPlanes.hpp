#pragma once

// Pure format-conversion stage for an already synchronized pair.
// Geometry/calibration is intentionally a later, separate operation.
#include "FaceShiftPlaneConverter.hpp"

#include <cstdint>
#include <utility>

namespace coso::rgbd {

struct FaceShiftRgbdPlanes {
    FaceShiftDepthPlane depth;
    FaceShiftColorPlane color;
    std::uint64_t timestamp_delta_abs = 0;
    bool color_is_newer = false;
};

// Converts both members transactionally. Different depth/color dimensions are
// valid here: registration/resampling belongs to the later geometry stage.
inline bool convert_pair_to_faceshift_planes(const FramePair& pair,
                                             FaceShiftRgbdPlanes& dst) {
    FaceShiftRgbdPlanes converted;
    if (!convert_depth_to_faceshift(pair.depth, converted.depth) ||
        !convert_color_to_faceshift_rgb(pair.color, converted.color))
        return false;

    converted.timestamp_delta_abs = pair.timestamp_delta_abs;
    converted.color_is_newer = pair.color_is_newer;
    dst = std::move(converted);
    return true;
}

} // namespace coso::rgbd
