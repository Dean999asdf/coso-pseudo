#pragma once

// ABI-independent conversion from libfreenect2 v0.2.0 planes to the
// pixel representations identified in FaceShift's original RGBDFrame path.
#include "FramePairSynchronizer.hpp"

#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>
#include <utility>
#include <vector>

namespace coso::rgbd {

struct FaceShiftDepthPlane {
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::int64_t timestamp = 0;
    std::vector<float> millimeters;
};

struct FaceShiftColorPlane {
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::int64_t timestamp = 0;
    // Interleaved three-channel RGB bytes, tightly packed.
    std::vector<std::uint8_t> rgb;
};

namespace detail {
inline bool valid_plane_span(const OwnedPlane& p, std::size_t row_bytes) {
    if (p.width == 0 || p.height == 0 || p.stride_bytes < row_bytes)
        return false;
    const std::size_t h = static_cast<std::size_t>(p.height);
    if (h - 1 > (std::numeric_limits<std::size_t>::max() - row_bytes) / p.stride_bytes)
        return false;
    const std::size_t required = p.stride_bytes * (h - 1) + row_bytes;
    return p.bytes.size() >= required;
}
}

// FaceShift's original producer stores a float, single-channel depth image.
// Its source loop writes each input row from output x=width-1 down to x=0.
// Mirror horizontally here to preserve that legacy RGB-D coordinate convention.
// libfreenect2 v0.2.0 supplies float millimetres; invalid/non-positive samples
// are normalized to 0.0f so NaN/Inf cannot leak into downstream comparisons.
inline bool convert_depth_to_faceshift(const OwnedPlane& src,
                                       FaceShiftDepthPlane& dst) {
    if (src.layout != PixelLayout::DepthF32 ||
        src.bytes_per_pixel != sizeof(float)) return false;

    const std::size_t w = static_cast<std::size_t>(src.width);
    const std::size_t h = static_cast<std::size_t>(src.height);
    if (w == 0 || h == 0 || w > std::numeric_limits<std::size_t>::max() / sizeof(float))
        return false;
    const std::size_t row_bytes = w * sizeof(float);
    if (!detail::valid_plane_span(src, row_bytes) ||
        h > std::numeric_limits<std::size_t>::max() / w) return false;

    FaceShiftDepthPlane out;
    out.width = src.width;
    out.height = src.height;
    out.timestamp = src.timestamp;
    out.millimeters.resize(w * h);

    for (std::size_t y = 0; y < h; ++y) {
        const std::uint8_t* row = src.bytes.data() + y * src.stride_bytes;
        for (std::size_t x = 0; x < w; ++x) {
            float value;
            std::memcpy(&value, row + x * sizeof(float), sizeof(float));
            out.millimeters[y * w + (w - 1 - x)] =
                (std::isfinite(value) && value > 0.0f) ? value : 0.0f;
        }
    }
    dst = std::move(out);
    return true;
}

// The original FaceShift producer writes source channels [2,1,0] into its
// three-channel image AND mirrors each row horizontally. For libfreenect2
// BGRX this yields RGB; RGBX is copied in RGB order. The unused fourth byte is
// discarded, never treated as alpha.
inline bool convert_color_to_faceshift_rgb(const OwnedPlane& src,
                                           FaceShiftColorPlane& dst) {
    if ((src.layout != PixelLayout::BGRX32 && src.layout != PixelLayout::RGBX32) ||
        src.bytes_per_pixel != 4) return false;

    const std::size_t w = static_cast<std::size_t>(src.width);
    const std::size_t h = static_cast<std::size_t>(src.height);
    if (w == 0 || h == 0 || w > std::numeric_limits<std::size_t>::max() / 4 ||
        w > std::numeric_limits<std::size_t>::max() / 3) return false;
    const std::size_t row_bytes = w * 4;
    if (!detail::valid_plane_span(src, row_bytes) ||
        h > std::numeric_limits<std::size_t>::max() / (w * 3)) return false;

    FaceShiftColorPlane out;
    out.width = src.width;
    out.height = src.height;
    out.timestamp = src.timestamp;
    out.rgb.resize(w * h * 3);

    for (std::size_t y = 0; y < h; ++y) {
        const std::uint8_t* in = src.bytes.data() + y * src.stride_bytes;
        std::uint8_t* out_row = out.rgb.data() + y * w * 3;
        for (std::size_t x = 0; x < w; ++x) {
            const std::uint8_t* pixel = in + x * 4;
            std::uint8_t* rgb = out_row + (w - 1 - x) * 3;
            if (src.layout == PixelLayout::BGRX32) {
                rgb[0] = pixel[2]; rgb[1] = pixel[1]; rgb[2] = pixel[0];
            } else {
                rgb[0] = pixel[0]; rgb[1] = pixel[1]; rgb[2] = pixel[2];
            }
        }
    }
    dst = std::move(out);
    return true;
}

} // namespace coso::rgbd
