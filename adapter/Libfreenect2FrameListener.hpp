#pragma once

// Thin listener bridge for libfreenect2 v0.2.0.
// Create one instance for Color and one for Depth. Both MUST share the same
// FramePairSynchronizer and TimestampUnwrapper32 objects.
#include <libfreenect2/frame_listener.hpp>

#include "FramePairSynchronizer.hpp"
#include "TimestampUnwrapper32.hpp"

#include <cstddef>
#include <cstdint>
#include <limits>

namespace coso::rgbd {

class Libfreenect2FrameListener final : public libfreenect2::FrameListener {
public:
    enum class ExpectedStream { Depth, Color };

    Libfreenect2FrameListener(FramePairSynchronizer& synchronizer,
                              TimestampUnwrapper32& clock,
                              ExpectedStream expected)
        : synchronizer_(synchronizer), clock_(clock), expected_(expected) {}

    // Return false: we copy synchronously and do not take ownership of Frame.
    bool onNewFrame(libfreenect2::Frame::Type type,
                    libfreenect2::Frame* frame) override {
        if (!frame || frame->status != 0) return false;

        PixelLayout layout = PixelLayout::Unknown;
        std::uint8_t bpp = 0;
        Stream stream = Stream::Depth;

        if (expected_ == ExpectedStream::Depth) {
            if (type != libfreenect2::Frame::Depth ||
                frame->format != libfreenect2::Frame::Float ||
                frame->bytes_per_pixel != sizeof(float)) return false;
            layout = PixelLayout::DepthF32;
            bpp = static_cast<std::uint8_t>(sizeof(float));
            stream = Stream::Depth;
        } else {
            if (type != libfreenect2::Frame::Color ||
                frame->bytes_per_pixel != 4) return false;
            if (frame->format == libfreenect2::Frame::BGRX)
                layout = PixelLayout::BGRX32;
            else if (frame->format == libfreenect2::Frame::RGBX)
                layout = PixelLayout::RGBX32;
            else
                return false;
            bpp = 4;
            stream = Stream::Color;
        }

        if (!frame->data || frame->width == 0 || frame->height == 0 ||
            frame->width > std::numeric_limits<std::uint32_t>::max() ||
            frame->height > std::numeric_limits<std::uint32_t>::max() ||
            frame->width > std::numeric_limits<std::size_t>::max() / bpp)
            return false;

        const std::size_t row_bytes = frame->width * bpp;
        if (frame->height > std::numeric_limits<std::size_t>::max() / row_bytes)
            return false;
        const std::size_t data_size = row_bytes * frame->height;

        PlaneView view;
        view.data = frame->data;
        view.data_size = data_size;
        view.width = static_cast<std::uint32_t>(frame->width);
        view.height = static_cast<std::uint32_t>(frame->height);
        view.stride_bytes = row_bytes; // Frame v0.2.0 exposes no row-stride field.
        view.bytes_per_pixel = bpp;
        view.layout = layout;
        view.timestamp = clock_.unwrap(frame->timestamp);

        // The bool return means ownership transfer to libfreenect2, not
        // successful publication. We always retain no Frame ownership.
        if (stream == Stream::Depth)
            synchronizer_.publish_depth(view);
        else
            synchronizer_.publish_color(view);
        return false;
    }

private:
    FramePairSynchronizer& synchronizer_;
    TimestampUnwrapper32& clock_;
    ExpectedStream expected_;
};

} // namespace coso::rgbd
