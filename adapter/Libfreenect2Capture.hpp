#pragma once

// RAII device/session layer for libfreenect2 v0.2.0.
// This is an acquisition component, not a FaceShift Qt plugin or ABI shim.
// The caller must supply max_timestamp_delta in libfreenect2 timestamp ticks
// (the v0.2.0 header's approximate 0.1 ms comment is not an exact scale;
// host-arrival correlation supports 0.125 ms/tick).

#include <libfreenect2/libfreenect2.hpp>
#include <libfreenect2/frame_listener_impl.h>

#include "FramePairSynchronizer.hpp"
#include "TimestampUnwrapper32.hpp"
#include "FaceShiftRgbdPlanes.hpp"

#include <chrono>
#include <cstddef>
#include <cstdint>
#include <limits>
#include <string>
#include <utility>

namespace coso::rgbd {

class Libfreenect2Capture final {
public:
    explicit Libfreenect2Capture(std::uint64_t max_timestamp_delta)
        : listener_(libfreenect2::Frame::Color | libfreenect2::Frame::Depth),
          synchronizer_(max_timestamp_delta) {}

    ~Libfreenect2Capture() { shutdown(); }

    Libfreenect2Capture(const Libfreenect2Capture&) = delete;
    Libfreenect2Capture& operator=(const Libfreenect2Capture&) = delete;

    // Empty serial selects the default device. Returns false on enumeration,
    // open, or start failure. No device handle escapes this object.
    bool start(const std::string& serial = std::string()) {
        if (started_) return true;
        if (device_) shutdown();

        synchronizer_.reset();
        clock_.reset();

        if (context_.enumerateDevices() <= 0) return false;

        device_ = serial.empty()
            ? context_.openDefaultDevice()
            : context_.openDevice(serial);

        if (!device_) return false;

        device_->setColorFrameListener(&listener_);
        device_->setIrAndDepthFrameListener(&listener_);

        if (!device_->start()) {
            device_->close();
            device_ = nullptr;
            return false;
        }

        started_ = true;
        return true;
    }

    // Waits for a synchronized depth/color pair. Returns false on timeout,
    // malformed input, or when the capture session is not running.
    // Call next() from one consumer thread; shutdown() must not race next().
    bool next(FramePair& output, int timeout_ms) {
        if (!started_ || timeout_ms <= 0) return false;

        const auto deadline = std::chrono::steady_clock::now() +
                              std::chrono::milliseconds(timeout_ms);

        while (started_) {
            const auto now = std::chrono::steady_clock::now();
            if (now >= deadline) return false;

            const auto remaining =
                std::chrono::ceil<std::chrono::milliseconds>(deadline - now);
            const auto wait_ms = static_cast<int>(
                remaining.count() > std::numeric_limits<int>::max()
                    ? std::numeric_limits<int>::max()
                    : remaining.count());

            libfreenect2::FrameMap frames;
            if (!listener_.waitForNewFrame(frames, wait_ms)) return false;

            FrameReleaseGuard release{listener_, frames};

            const auto depth_it = frames.find(libfreenect2::Frame::Depth);
            const auto color_it = frames.find(libfreenect2::Frame::Color);
            if (depth_it == frames.end() || color_it == frames.end())
                continue;

            if (!publish_frame(libfreenect2::Frame::Depth, depth_it->second) ||
                !publish_frame(libfreenect2::Frame::Color, color_it->second))
                continue;

            auto pair = synchronizer_.try_take();
            if (pair) {
                output = std::move(*pair);
                return true;
            }
        }

        return false;
    }

    bool next_faceshift(FaceShiftRgbdPlanes& output, int timeout_ms) {
        FramePair pair;
        if (!next(pair, timeout_ms)) return false;
        return convert_pair_to_faceshift_planes(pair, output);
    }

    void shutdown() {
        if (device_) {
            if (started_) device_->stop();
            device_->close();
            device_ = nullptr;
        }
        started_ = false;
        synchronizer_.reset();
        clock_.reset();
    }

    bool is_started() const { return started_; }

private:
    struct FrameReleaseGuard {
        libfreenect2::SyncMultiFrameListener& listener;
        libfreenect2::FrameMap& frames;
        ~FrameReleaseGuard() { listener.release(frames); }
    };

    bool publish_frame(libfreenect2::Frame::Type type,
                       const libfreenect2::Frame* frame) {
        if (!frame || frame->status != 0 || !frame->data ||
            frame->width == 0 || frame->height == 0 ||
            frame->width > std::numeric_limits<std::uint32_t>::max() ||
            frame->height > std::numeric_limits<std::uint32_t>::max())
            return false;

        PixelLayout layout = PixelLayout::Unknown;
        std::size_t bpp = 0;
        Stream stream = Stream::Depth;

        if (type == libfreenect2::Frame::Depth) {
            if (frame->format != libfreenect2::Frame::Float ||
                frame->bytes_per_pixel != sizeof(float))
                return false;
            layout = PixelLayout::DepthF32;
            bpp = sizeof(float);
            stream = Stream::Depth;
        } else if (type == libfreenect2::Frame::Color) {
            if (frame->bytes_per_pixel != 4) return false;
            if (frame->format == libfreenect2::Frame::BGRX)
                layout = PixelLayout::BGRX32;
            else if (frame->format == libfreenect2::Frame::RGBX)
                layout = PixelLayout::RGBX32;
            else
                return false;
            bpp = 4;
            stream = Stream::Color;
        } else {
            return false;
        }

        const std::size_t width = frame->width;
        const std::size_t height = frame->height;
        if (width > std::numeric_limits<std::size_t>::max() / bpp)
            return false;
        const std::size_t row_bytes = width * bpp;
        if (height > std::numeric_limits<std::size_t>::max() / row_bytes)
            return false;

        PlaneView view;
        view.data = frame->data;
        // libfreenect2 v0.2.0 Frame exposes no row-stride member. Its decoded
        // formats are tightly packed at width * bytes_per_pixel per row.
        view.data_size = row_bytes * height;
        view.width = static_cast<std::uint32_t>(width);
        view.height = static_cast<std::uint32_t>(height);
        view.stride_bytes = row_bytes;
        view.bytes_per_pixel = static_cast<std::uint8_t>(bpp);
        view.layout = layout;
        view.timestamp = clock_.unwrap(frame->timestamp);

        return stream == Stream::Depth
            ? synchronizer_.publish_depth(view)
            : synchronizer_.publish_color(view);
    }

    libfreenect2::Freenect2 context_;
    libfreenect2::SyncMultiFrameListener listener_;
    FramePairSynchronizer synchronizer_;
    TimestampUnwrapper32 clock_;
    libfreenect2::Freenect2Device* device_ = nullptr;
    bool started_ = false;
};

} // namespace coso::rgbd
