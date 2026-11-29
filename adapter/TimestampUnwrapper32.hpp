#pragma once

// Extends libfreenect2 v0.2.0's wrapping uint32_t frame timestamp into a
// shared signed timeline. Share ONE instance between color and depth listeners.
#include <cstdint>
#include <mutex>

namespace coso::rgbd {

class TimestampUnwrapper32 {
public:
    std::int64_t unwrap(std::uint32_t raw) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!initialized_) {
            initialized_ = true;
            last_raw_ = raw;
            last_unwrapped_ = static_cast<std::int64_t>(raw);
            return last_unwrapped_;
        }

        // Unsigned subtraction intentionally handles the uint32 wrap.
        const std::uint32_t forward = raw - last_raw_;
        if (forward < 0x80000000u) {
            last_unwrapped_ += static_cast<std::int64_t>(forward);
            last_raw_ = raw;
            return last_unwrapped_;
        }

        // This sample is older than the high-water mark. Map it backwards
        // without moving the shared high-water mark.
        const std::uint32_t backward = last_raw_ - raw;
        return last_unwrapped_ - static_cast<std::int64_t>(backward);
    }

    void reset() {
        std::lock_guard<std::mutex> lock(mutex_);
        initialized_ = false;
        last_raw_ = 0;
        last_unwrapped_ = 0;
    }

private:
    std::mutex mutex_;
    bool initialized_ = false;
    std::uint32_t last_raw_ = 0;
    std::int64_t last_unwrapped_ = 0;
};

} // namespace coso::rgbd
