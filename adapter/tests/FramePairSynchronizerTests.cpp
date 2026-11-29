#include "../FramePairSynchronizer.hpp"
#include "../TimestampUnwrapper32.hpp"

#include <cassert>
#include <cstdint>
#include <limits>

using coso::rgbd::FramePairSynchronizer;
using coso::rgbd::PixelLayout;
using coso::rgbd::PlaneView;

int main() {
    FramePairSynchronizer sync(5);

    // Two-row depth plane: source has no trailing padding after its last row.
    const std::uint8_t depth_bytes[] = {
        1, 2, 3, 4, 99, 99,
        5, 6, 7, 8
    };
    PlaneView depth{depth_bytes, sizeof(depth_bytes), 2, 2, 6, 2,
                    PixelLayout::DepthU16, 100};

    const std::uint8_t color_bytes[] = {10, 11, 12, 13, 14, 15, 16, 17};
    PlaneView color{color_bytes, sizeof(color_bytes), 2, 1, 8, 4,
                    PixelLayout::BGRX32, 104};

    assert(sync.publish_depth(depth));
    assert(sync.publish_color(color));
    auto pair = sync.try_take();
    assert(pair);
    assert(pair->timestamp_delta_abs == 4);
    assert(pair->color_is_newer);
    assert(pair->depth.bytes.size() == 12);
    assert(pair->depth.bytes[0] == 1);
    assert(pair->depth.bytes[6] == 5);
    assert(pair->depth.bytes[10] == 0); // unused final-row padding
    assert(!sync.try_take());

    // Reject truncated payloads and invalid strides.
    depth.data_size = 9;
    assert(!sync.publish_depth(depth));
    depth.data_size = sizeof(depth_bytes);
    depth.stride_bytes = 3;
    assert(!sync.publish_depth(depth));

    // Reject out-of-order frames on an individual stream.
    depth.stride_bytes = 6;
    depth.timestamp = 200;
    assert(sync.publish_depth(depth));
    depth.timestamp = 199;
    assert(!sync.publish_depth(depth));

    // If color is newer beyond tolerance, discard only the older depth.
    color.timestamp = 206;
    assert(sync.publish_color(color));
    assert(!sync.try_take());
    depth.timestamp = 202;
    assert(sync.publish_depth(depth));
    assert(sync.try_take());

    // FaceShift requires delta < tolerance, not delta <= tolerance.
    FramePairSynchronizer strict_boundary(5);
    depth.timestamp = 300;
    color.timestamp = 305;
    assert(strict_boundary.publish_depth(depth));
    assert(strict_boundary.publish_color(color));
    assert(!strict_boundary.try_take()); // equality is rejected; older depth discarded
    depth.timestamp = 301;
    assert(strict_boundary.publish_depth(depth));
    auto strict_pair = strict_boundary.try_take();
    assert(strict_pair);
    assert(strict_pair->timestamp_delta_abs == 4);

    // Full signed timestamp span is UINT64_MAX; strict '< tolerance' rejects equality.
    FramePairSynchronizer extremes(std::numeric_limits<std::uint64_t>::max());
    depth.timestamp = std::numeric_limits<std::int64_t>::min();
    color.timestamp = std::numeric_limits<std::int64_t>::max();
    assert(extremes.publish_depth(depth));
    assert(extremes.publish_color(color));
    assert(!extremes.try_take()); // UINT64_MAX is equal to tolerance, so it must be rejected.

    // The next representable smaller delta is accepted without signed overflow.
    depth.timestamp = std::numeric_limits<std::int64_t>::min() + 1;
    assert(extremes.publish_depth(depth));
    auto extreme_pair = extremes.try_take();
    assert(extreme_pair);
    assert(extreme_pair->timestamp_delta_abs ==
           std::numeric_limits<std::uint64_t>::max() - 1);


    // Shared uint32 clock extension across rollover and a late pre-wrap frame.
    coso::rgbd::TimestampUnwrapper32 clock;
    assert(clock.unwrap(0xfffffff0u) == 0xfffffff0LL);
    assert(clock.unwrap(0xfffffff8u) == 0xfffffff8LL);
    assert(clock.unwrap(0x00000004u) == 0x100000004LL);
    assert(clock.unwrap(0xfffffffcu) == 0xfffffffcLL);
    assert(clock.unwrap(0x00000008u) == 0x100000008LL);
    clock.reset();
    assert(clock.unwrap(42u) == 42);

    // reset() clears both pending streams.
    sync.publish_depth(depth);
    sync.reset();
    assert(!sync.try_take());
}
