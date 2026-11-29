#pragma once

// ABI-independent model of the legacy MSKinectSensor helper's two output
// buffer modes, recovered from FUN_18050b880.
// This is NOT the FaceShift object layout or a claim about Kinect v2 native
// sensor dimensions. It only models the dimensions/byte counts FaceShift's
// legacy staging buffers allocate for selector values 0..3.

#include <cstddef>
#include <cstdint>
#include <limits>

namespace coso::faceshift {

struct LegacySensorDimensions {
    std::uint32_t width;
    std::uint32_t height;
};

struct LegacySensorBufferSizes {
    std::size_t depth_bytes;
    std::size_t color_bytes;
};

constexpr bool legacy_sensor_dimensions(std::uint32_t selector,
                                        LegacySensorDimensions& out) noexcept {
    switch (selector) {
    case 0: out = {80, 60}; return true;
    case 1: out = {320, 240}; return true;
    case 2: out = {640, 480}; return true;
    case 3: out = {1280, 960}; return true;
    default: out = {0, 0}; return false;
    }
}

// FaceShift's observed legacy staging allocations are 2 bytes/pixel for
// depth and 4 bytes/pixel for color. Callers must still perform calibrated
// Kinect depth-to-color registration before producing these output planes.
constexpr bool legacy_sensor_buffer_sizes(std::uint32_t selector,
                                          LegacySensorBufferSizes& out) noexcept {
    LegacySensorDimensions dimensions{};
    if (!legacy_sensor_dimensions(selector, dimensions)) {
        out = {0, 0};
        return false;
    }

    const auto width = static_cast<std::size_t>(dimensions.width);
    const auto height = static_cast<std::size_t>(dimensions.height);
    if (width > std::numeric_limits<std::size_t>::max() / height) {
        out = {0, 0};
        return false;
    }

    const auto pixels = width * height;
    if (pixels > std::numeric_limits<std::size_t>::max() / 4) {
        out = {0, 0};
        return false;
    }

    out.depth_bytes = pixels * 2;
    out.color_bytes = pixels * 4;
    return true;
}

} // namespace coso::faceshift
