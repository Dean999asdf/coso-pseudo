#include "../Libfreenect2FrameListener.hpp"

#include <cassert>
#include <cstdint>

int main() {
    using namespace coso::rgbd;

    FramePairSynchronizer synchronizer(10);
    TimestampUnwrapper32 shared_clock;
    Libfreenect2FrameListener depth_listener(
        synchronizer, shared_clock,
        Libfreenect2FrameListener::ExpectedStream::Depth);
    Libfreenect2FrameListener color_listener(
        synchronizer, shared_clock,
        Libfreenect2FrameListener::ExpectedStream::Color);

    std::uint8_t depth_bytes[2 * 2 * 4] = {};
    libfreenect2::Frame depth(2, 2, 4, depth_bytes);
    depth.format = libfreenect2::Frame::Float;
    depth.timestamp = 100;
    depth.status = 0;

    std::uint8_t color_bytes[2 * 1 * 4] = {};
    libfreenect2::Frame color(2, 1, 4, color_bytes);
    color.format = libfreenect2::Frame::BGRX;
    color.timestamp = 104;
    color.status = 0;

    // false means the listener did not take ownership of either Frame.
    assert(!depth_listener.onNewFrame(libfreenect2::Frame::Depth, &depth));
    assert(!color_listener.onNewFrame(libfreenect2::Frame::Color, &color));

    auto pair = synchronizer.try_take();
    assert(pair);
    assert(pair->depth.layout == PixelLayout::DepthF32);
    assert(pair->color.layout == PixelLayout::BGRX32);
    assert(pair->depth.width == 2 && pair->depth.height == 2);
    assert(pair->color.width == 2 && pair->color.height == 1);


    // Alternate supported color backend format.
    depth.timestamp = 108;
    color.timestamp = 109;
    color.format = libfreenect2::Frame::RGBX;
    assert(!depth_listener.onNewFrame(libfreenect2::Frame::Depth, &depth));
    assert(!color_listener.onNewFrame(libfreenect2::Frame::Color, &color));
    auto rgbx_pair = synchronizer.try_take();
    assert(rgbx_pair);
    assert(rgbx_pair->color.layout == PixelLayout::RGBX32);

    // Invalid frame status and wrong pixel format are ignored.
    depth.status = 1;
    assert(!depth_listener.onNewFrame(libfreenect2::Frame::Depth, &depth));
    color.status = 0;
    color.format = libfreenect2::Frame::Float;
    assert(!color_listener.onNewFrame(libfreenect2::Frame::Color, &color));
    assert(!synchronizer.try_take());
}
