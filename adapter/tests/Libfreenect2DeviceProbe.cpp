#include <libfreenect2/libfreenect2.hpp>
#include <libfreenect2/frame_listener_impl.h>

#include <algorithm>
#include <chrono>
#include <cstdint>
#include <cstdlib>
#include <iomanip>
#include <iostream>
#include <limits>
#include <string>

namespace {

const char* format_name(libfreenect2::Frame::Format format) {
    switch (format) {
    case libfreenect2::Frame::Invalid: return "Invalid";
    case libfreenect2::Frame::Raw: return "Raw";
    case libfreenect2::Frame::Float: return "Float";
    case libfreenect2::Frame::BGRX: return "BGRX";
    case libfreenect2::Frame::RGBX: return "RGBX";
    }
    return "Unknown";
}

std::uint32_t timestamp_delta(std::uint32_t color, std::uint32_t depth) {
    const auto signed_delta = static_cast<std::int32_t>(color - depth);
    const auto magnitude = signed_delta < 0
        ? -static_cast<std::int64_t>(signed_delta)
        : static_cast<std::int64_t>(signed_delta);
    return static_cast<std::uint32_t>(magnitude);
}

void print_frame(const char* label, const libfreenect2::Frame* frame) {
    if (!frame) {
        std::cout << "  " << label << ": missing\n";
        return;
    }
    std::cout << "  " << label << ": "
              << frame->width << "x" << frame->height
              << ", format=" << format_name(frame->format)
              << ", bpp=" << frame->bytes_per_pixel
              << ", status=" << frame->status
              << ", timestamp=" << frame->timestamp << '\n';
}

} // namespace

int main(int argc, char** argv) {
    const std::string serial = argc > 1 ? argv[1] : std::string();
    const unsigned long requested_frames = argc > 2
        ? std::strtoul(argv[2], nullptr, 10) : 120UL;
    if (requested_frames == 0 ||
        requested_frames > static_cast<unsigned long>(
            std::numeric_limits<unsigned int>::max())) {
        std::cerr << "Frame count must be between 1 and "
                  << std::numeric_limits<unsigned int>::max() << ".\n";
        return 1;
    }

    libfreenect2::Freenect2 context;
    const int device_count = context.enumerateDevices();
    std::cout << "libfreenect2 devices found: " << device_count << '\n';
    if (device_count <= 0) {
        std::cerr << "No Kinect device was enumerated.\n";
        return 2;
    }

    const std::string selected_serial = serial.empty()
        ? context.getDefaultDeviceSerialNumber() : serial;
    std::cout << "Opening device: "
              << (selected_serial.empty() ? "(default)" : selected_serial)
              << '\n';

    libfreenect2::Freenect2Device* device = serial.empty()
        ? context.openDefaultDevice()
        : context.openDevice(serial);
    if (!device) {
        std::cerr << "Could not open the selected Kinect device.\n";
        return 3;
    }

    libfreenect2::SyncMultiFrameListener listener(
        libfreenect2::Frame::Color | libfreenect2::Frame::Depth);
    device->setColorFrameListener(&listener);
    device->setIrAndDepthFrameListener(&listener);

    if (!device->start()) {
        std::cerr << "Kinect device start() failed.\n";
        device->close();
        return 4;
    }

    std::cout << "Capture started. Target paired frames: "
              << requested_frames << '\n';

    std::uint64_t valid_pairs = 0;
    std::uint64_t bad_status_pairs = 0;
    std::uint64_t missing_pairs = 0;
    std::uint64_t timeouts = 0;
    std::uint32_t min_delta = std::numeric_limits<std::uint32_t>::max();
    std::uint32_t max_delta = 0;
    std::uint64_t delta_sum = 0;
    const auto started_at = std::chrono::steady_clock::now();

    while (valid_pairs + bad_status_pairs < requested_frames && timeouts < 30) {
        libfreenect2::FrameMap frames;
        if (!listener.waitForNewFrame(frames, 1000)) {
            ++timeouts;
            continue;
        }

        const auto depth_it = frames.find(libfreenect2::Frame::Depth);
        const auto color_it = frames.find(libfreenect2::Frame::Color);
        const libfreenect2::Frame* depth =
            depth_it == frames.end() ? nullptr : depth_it->second;
        const libfreenect2::Frame* color =
            color_it == frames.end() ? nullptr : color_it->second;

        if (!depth || !color) {
            ++missing_pairs;
            if (valid_pairs + bad_status_pairs + missing_pairs <= 5) {
                print_frame("Depth", depth);
                print_frame("Color", color);
            }
            listener.release(frames);
            continue;
        }

        const auto delta = timestamp_delta(color->timestamp, depth->timestamp);
        if (depth->status != 0 || color->status != 0) {
            ++bad_status_pairs;
        } else {
            ++valid_pairs;
            min_delta = std::min(min_delta, delta);
            max_delta = std::max(max_delta, delta);
            delta_sum += delta;
        }

        const auto observed = valid_pairs + bad_status_pairs;
        if (observed <= 5 || observed % 30 == 0) {
            std::cout << "\nFrame pair " << observed
                      << " (absolute timestamp delta=" << delta
                      << " ticks):\n";
            print_frame("Depth", depth);
            print_frame("Color", color);
        }

        listener.release(frames);
    }

    const auto elapsed = std::chrono::duration<double>(
        std::chrono::steady_clock::now() - started_at).count();

    device->stop();
    device->close();

    std::cout << "\n=== Capture summary ===\n"
              << "Valid pairs: " << valid_pairs << '\n'
              << "Pairs with nonzero status: " << bad_status_pairs << '\n'
              << "Incomplete frame maps: " << missing_pairs << '\n'
              << "Wait timeouts: " << timeouts << '\n'
              << "Elapsed seconds: " << std::fixed << std::setprecision(3)
              << elapsed << '\n';

    if (valid_pairs > 0) {
        std::cout << "Observed pair rate: " << std::setprecision(2)
                  << (static_cast<double>(valid_pairs) / elapsed)
                  << " pairs/s\n"
                  << "Timestamp delta min/mean/max: " << min_delta << " / "
                  << (static_cast<double>(delta_sum) /
                      static_cast<double>(valid_pairs))
                  << " / " << max_delta << " ticks\n"
                  << "Timestamp tick duration in libfreenect2 v0.2.0: "
                     "approximately 0.1 ms (header documentation).\n";
    }

    if (valid_pairs == 0) {
        std::cerr << "No valid Color+Depth pair was received.\n";
        return 5;
    }

    std::cout << "Probe finished; this confirms device capture only, "
                 "not FaceShift compatibility or registration.\n";
    return 0;
}
