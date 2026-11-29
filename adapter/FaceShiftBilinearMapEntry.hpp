#pragma once

// Recovered FaceShift remap-entry storage layout from FUN_180526b40.
// This describes the serialized/in-memory entry only; it does not implement
// camera projection or claim that every Kinect path consumes this map.
#include <cstddef>
#include <cstdint>
#include <type_traits>

namespace coso::faceshift {

// One destination pixel maps to a 2x2 source neighborhood.
// Offsets are directly observed in FUN_180526b40:
//   +0: clamped source x index (16-bit)
//   +2: clamped source y index (16-bit)
//   +4..+7: bilinear weights in row-major neighborhood order.
struct BilinearMapEntry {
    std::int16_t source_x0;
    std::int16_t source_y0;
    std::uint8_t weight_top_left;
    std::uint8_t weight_top_right;
    std::uint8_t weight_bottom_left;
    std::uint8_t weight_bottom_right;
};

static_assert(std::is_standard_layout<BilinearMapEntry>::value,
              "map entry must have standard layout");
static_assert(sizeof(BilinearMapEntry) == 8,
              "FaceShift remap entry is eight bytes");
static_assert(offsetof(BilinearMapEntry, source_x0) == 0, "x offset");
static_assert(offsetof(BilinearMapEntry, source_y0) == 2, "y offset");
static_assert(offsetof(BilinearMapEntry, weight_top_left) == 4, "w00 offset");
static_assert(offsetof(BilinearMapEntry, weight_top_right) == 5, "w10 offset");
static_assert(offsetof(BilinearMapEntry, weight_bottom_left) == 6, "w01 offset");
static_assert(offsetof(BilinearMapEntry, weight_bottom_right) == 7, "w11 offset");

} // namespace coso::faceshift
