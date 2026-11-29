#pragma once

// Experimental, ABI-independent RGB-D staging primitive.
// This file deliberately does not include FaceShift or libfreenect2 headers.
// The caller copies a libfreenect2 frame into PlaneView metadata/data and
// supplies timestamps from one documented clock domain.

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>
#include <mutex>
#include <optional>
#include <utility>
#include <vector>

namespace coso::rgbd {

enum class Stream : std::uint8_t { Depth, Color };

enum class PixelLayout : std::uint8_t {
    Unknown,
    DepthU16,
    DepthF32,
    GrayU8,
    RGB24,
    BGR24,
    RGBX32,
    BGRX32
};

struct PlaneView {
    const std::uint8_t* data = nullptr;
    std::size_t data_size = 0;
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::size_t stride_bytes = 0;
    std::uint8_t bytes_per_pixel = 0;
    PixelLayout layout = PixelLayout::Unknown;
    std::int64_t timestamp = 0;
};

struct OwnedPlane {
    std::vector<std::uint8_t> bytes;
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::size_t stride_bytes = 0;
    std::uint8_t bytes_per_pixel = 0;
    PixelLayout layout = PixelLayout::Unknown;
    std::int64_t timestamp = 0;
};

struct FramePair {
    OwnedPlane depth;
    OwnedPlane color;
    std::uint64_t timestamp_delta_abs = 0;
    bool color_is_newer = false;
};

class FramePairSynchronizer {
public:
    explicit FramePairSynchronizer(std::uint64_t max_delta)
        : max_delta_(max_delta) {}

    // Copies every visible row into owned storage, preserving row stride.
    // The source may be released immediately after this call returns.
    bool publish_depth(const PlaneView& view) {
        return publish(Stream::Depth, view);
    }

    bool publish_color(const PlaneView& view) {
        return publish(Stream::Color, view);
    }

    // Returns a pair only when both streams exist and abs(timestamp delta)
    // is strictly less than max_delta_. On mismatch, discards the older plane.
    std::optional<FramePair> try_take() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!depth_ || !color_) return std::nullopt;

        const auto d = depth_->timestamp;
        const auto c = color_->timestamp;
        // Unsigned subtraction after signed ordering avoids signed overflow
        // even for timestamps spanning the full int64_t range.
        const auto delta = c >= d
            ? static_cast<std::uint64_t>(c) - static_cast<std::uint64_t>(d)
            : static_cast<std::uint64_t>(d) - static_cast<std::uint64_t>(c);

        // Match the original FaceShift contract: delta must be strictly less
        // than the configured tolerance; equality is rejected.
        if (delta >= max_delta_) {
            if (d < c) depth_.reset();
            else color_.reset();
            return std::nullopt;
        }

        FramePair pair{std::move(*depth_), std::move(*color_), delta, c >= d};
        depth_.reset();
        color_.reset();
        return pair;
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mutex_);
        depth_.reset();
        color_.reset();
    }

private:
    static bool make_owned(const PlaneView& view, OwnedPlane& out) {
        if (!view.data || view.width == 0 || view.height == 0 ||
            view.bytes_per_pixel == 0) return false;

        const auto w = static_cast<std::size_t>(view.width);
        const auto h = static_cast<std::size_t>(view.height);
        const auto bpp = static_cast<std::size_t>(view.bytes_per_pixel);
        if (w > std::numeric_limits<std::size_t>::max() / bpp) return false;

        const std::size_t row_bytes = w * bpp;
        if (view.stride_bytes < row_bytes) return false;
        if (h - 1 > (std::numeric_limits<std::size_t>::max() - row_bytes) /
                        view.stride_bytes) return false;

        // The source's final row need not contain trailing padding.
        const std::size_t required_span = view.stride_bytes * (h - 1) + row_bytes;
        if (view.data_size < required_span) return false;

        // Preserve a uniform owned stride, zero-filling unused final padding.
        if (h > std::numeric_limits<std::size_t>::max() / view.stride_bytes)
            return false;
        const std::size_t total = view.stride_bytes * h;
        out.bytes.assign(total, 0);
        for (std::size_t row = 0; row < h; ++row) {
            std::memcpy(out.bytes.data() + row * view.stride_bytes,
                        view.data + row * view.stride_bytes, row_bytes);
        }
        out.width = view.width;
        out.height = view.height;
        out.stride_bytes = view.stride_bytes;
        out.bytes_per_pixel = view.bytes_per_pixel;
        out.layout = view.layout;
        out.timestamp = view.timestamp;
        return true;
    }

    bool publish(Stream stream, const PlaneView& view) {
        OwnedPlane owned;
        if (!make_owned(view, owned)) return false;

        std::lock_guard<std::mutex> lock(mutex_);
        auto& slot = stream == Stream::Depth ? depth_ : color_;

        // Reject out-of-order arrivals rather than replacing a newer frame
        // with an older one. Equal timestamps are allowed.
        if (slot && owned.timestamp < slot->timestamp) return false;
        slot = std::move(owned);
        return true;
    }

    const std::uint64_t max_delta_;
    std::mutex mutex_;
    std::optional<OwnedPlane> depth_;
    std::optional<OwnedPlane> color_;
};

} // namespace coso::rgbd
