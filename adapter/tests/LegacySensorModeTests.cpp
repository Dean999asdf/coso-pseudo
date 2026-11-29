#include "../LegacySensorMode.hpp"

#include <cassert>
#include <cstddef>
#include <cstdint>

int main() {
    using coso::faceshift::LegacySensorBufferSizes;
    using coso::faceshift::LegacySensorDimensions;
    using coso::faceshift::legacy_sensor_buffer_sizes;
    using coso::faceshift::legacy_sensor_dimensions;

    constexpr std::uint32_t expected_widths[] = {80, 320, 640, 1280};
    constexpr std::uint32_t expected_heights[] = {60, 240, 480, 960};
    constexpr std::size_t expected_depth[] = {
        80u * 60u * 2u, 320u * 240u * 2u,
        640u * 480u * 2u, 1280u * 960u * 2u
    };
    constexpr std::size_t expected_color[] = {
        80u * 60u * 4u, 320u * 240u * 4u,
        640u * 480u * 4u, 1280u * 960u * 4u
    };

    for (std::uint32_t selector = 0; selector < 4; ++selector) {
        LegacySensorDimensions dimensions{};
        assert(legacy_sensor_dimensions(selector, dimensions));
        assert(dimensions.width == expected_widths[selector]);
        assert(dimensions.height == expected_heights[selector]);

        LegacySensorBufferSizes sizes{};
        assert(legacy_sensor_buffer_sizes(selector, sizes));
        assert(sizes.depth_bytes == expected_depth[selector]);
        assert(sizes.color_bytes == expected_color[selector]);
    }

    LegacySensorDimensions invalid_dimensions{1, 1};
    assert(!legacy_sensor_dimensions(4, invalid_dimensions));
    assert(invalid_dimensions.width == 0 && invalid_dimensions.height == 0);

    LegacySensorBufferSizes invalid_sizes{1, 1};
    assert(!legacy_sensor_buffer_sizes(99, invalid_sizes));
    assert(invalid_sizes.depth_bytes == 0 && invalid_sizes.color_bytes == 0);
}
