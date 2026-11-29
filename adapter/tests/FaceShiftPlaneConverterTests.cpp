#include "../FaceShiftPlaneConverter.hpp"

#include <cassert>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <limits>
#include <vector>

using namespace coso::rgbd;

int main() {
    // Padded two-row float plane: invalid values must become 0.0f.
    OwnedPlane depth_src;
    depth_src.width = 2;
    depth_src.height = 2;
    depth_src.stride_bytes = 12;
    depth_src.bytes_per_pixel = 4;
    depth_src.layout = PixelLayout::DepthF32;
    depth_src.timestamp = 77;
    depth_src.bytes.resize(24, 0xEE);

    const float samples[4] = {
        123.5f, 0.0f, -1.0f, std::numeric_limits<float>::quiet_NaN()
    };
    std::memcpy(depth_src.bytes.data(), &samples[0], 8);
    std::memcpy(depth_src.bytes.data() + 12, &samples[2], 8);

    FaceShiftDepthPlane depth;
    assert(convert_depth_to_faceshift(depth_src, depth));
    assert(depth.width == 2 && depth.height == 2 && depth.timestamp == 77);
    assert(depth.millimeters[0] == 0.0f); // source x=1 is written first
    assert(depth.millimeters[1] == 123.5f);
    assert(depth.millimeters[2] == 0.0f);
    assert(depth.millimeters[3] == 0.0f);

    // BGRX -> RGB; the fourth byte is discarded.
    OwnedPlane color_src;
    color_src.width = 2;
    color_src.height = 1;
    color_src.stride_bytes = 12;
    color_src.bytes_per_pixel = 4;
    color_src.layout = PixelLayout::BGRX32;
    color_src.timestamp = 80;
    color_src.bytes = {3, 2, 1, 99, 30, 20, 10, 88, 0, 0, 0, 0};

    FaceShiftColorPlane rgb;
    assert(convert_color_to_faceshift_rgb(color_src, rgb));
    assert((rgb.rgb == std::vector<std::uint8_t>{10, 20, 30, 1, 2, 3}));
    assert(rgb.timestamp == 80);

    // RGBX -> RGB without swapping the first three channels.
    color_src.layout = PixelLayout::RGBX32;
    assert(convert_color_to_faceshift_rgb(color_src, rgb));
    assert((rgb.rgb == std::vector<std::uint8_t>{30, 20, 10, 3, 2, 1}));

    // Reject truncated payloads and unsupported layouts.
    color_src.bytes.resize(7);
    assert(!convert_color_to_faceshift_rgb(color_src, rgb));
    color_src.bytes.resize(12);
    color_src.layout = PixelLayout::Unknown;
    assert(!convert_color_to_faceshift_rgb(color_src, rgb));
    depth_src.bytes.resize(7);
    assert(!convert_depth_to_faceshift(depth_src, depth));
}
