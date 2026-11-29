#include "../FaceShiftRgbdPlanes.hpp"

#include <cassert>
#include <cstdint>
#include <cstring>
#include <limits>
#include <vector>

using namespace coso::rgbd;

int main() {
    FramePair pair;
    pair.timestamp_delta_abs = 4;
    pair.color_is_newer = true;

    // Depth and color intentionally have different dimensions. This stage
    // only converts pixel formats; it must not resize or register either plane.
    pair.depth.width = 2;
    pair.depth.height = 1;
    pair.depth.stride_bytes = 12;
    pair.depth.bytes_per_pixel = 4;
    pair.depth.layout = PixelLayout::DepthF32;
    pair.depth.timestamp = 100;
    const float z[2] = {750.0f, std::numeric_limits<float>::infinity()};
    pair.depth.bytes.resize(12, 0xCC);
    std::memcpy(pair.depth.bytes.data(), z, sizeof(z));

    pair.color.width = 1;
    pair.color.height = 2;
    pair.color.stride_bytes = 8;
    pair.color.bytes_per_pixel = 4;
    pair.color.layout = PixelLayout::BGRX32;
    pair.color.timestamp = 104;
    pair.color.bytes = {3, 2, 1, 99, 0xAA, 0xAA, 0xAA, 0xAA,\n                        30, 20, 10, 88, 0xBB, 0xBB, 0xBB, 0xBB};

    FaceShiftRgbdPlanes out;
    assert(convert_pair_to_faceshift_planes(pair, out));
    assert(out.depth.width == 2 && out.depth.height == 1);
    assert(out.color.width == 1 && out.color.height == 2);
    assert(out.depth.timestamp == 100 && out.color.timestamp == 104);
    assert(out.timestamp_delta_abs == 4 && out.color_is_newer);
    assert(out.depth.millimeters.size() == 2);
    assert(out.depth.millimeters[0] == 0.0f);
    assert(out.depth.millimeters[1] == 750.0f);
    assert((out.color.rgb == std::vector<std::uint8_t>{1, 2, 3, 10, 20, 30}));

    // A failed conversion must leave the destination unchanged.
    const auto old_depth = out.depth.millimeters;
    pair.color.layout = PixelLayout::Unknown;
    assert(!convert_pair_to_faceshift_planes(pair, out));
    assert(out.depth.millimeters == old_depth);
    assert(out.color.width == 1 && out.color.height == 2);
}
