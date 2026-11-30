#include <libfreenect2/libfreenect2.hpp>
#include <libfreenect2/frame_listener_impl.h>
#include <libfreenect2/registration.h>

#include <algorithm>
#include <cmath>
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

void print_frame(const char* label, const libfreenect2::Frame& frame) {
    std::cout << "  " << label << ": " << frame.width << "x" << frame.height
              << ", format=" << format_name(frame.format)
              << ", bpp=" << frame.bytes_per_pixel << '\n';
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

    // The v0.2.0 API documents factory calibration parameters for this
    // Registration implementation. Query them only after start().
    libfreenect2::Registration registration(
        device->getIrCameraParams(), device->getColorCameraParams());

    libfreenect2::Frame undistorted(512, 424, 4);
    libfreenect2::Frame registered(512, 424, 4);
    undistorted.format = libfreenect2::Frame::Float;
    registered.format = libfreenect2::Frame::BGRX;

    std::cout << "Registration started. Target frame pairs: "
              << requested_frames << '\n';

    std::uint64_t processed_pairs = 0;
    std::uint64_t invalid_depth_pixels = 0;
    std::uint64_t valid_depth_pixels = 0;
    std::uint64_t nonzero_registered_pixels = 0;
    double min_depth_mm = std::numeric_limits<double>::infinity();
    double max_depth_mm = 0.0;
    std::uint64_t registered_checksum = 1469598103934665603ULL;
    std::uint64_t timeouts = 0;

    while (processed_pairs < requested_frames && timeouts < 30) {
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

        if (!depth || !color ||
            depth->width != 512 || depth->height != 424 ||
            depth->bytes_per_pixel != 4 ||
            depth->format != libfreenect2::Frame::Float ||
            color->width != 1920 || color->height != 1080 ||
            color->bytes_per_pixel != 4 ||
            (color->format != libfreenect2::Frame::BGRX &&
             color->format != libfreenect2::Frame::RGBX) ||
            depth->status != 0 || color->status != 0) {
            std::cerr << "Missing, unexpected, or invalid input frame.\n";
            listener.release(frames);
            device->stop();
            device->close();
            return 5;
        }

        registration.apply(color, depth, &undistorted, &registered);

        const float* depth_data =
            reinterpret_cast<const float*>(undistorted.data);
        const std::uint8_t* color_data = registered.data;
        const std::size_t pixel_count = 512U * 424U;
        std::uint64_t pair_valid_depth = 0;
        std::uint64_t pair_invalid_depth = 0;
        std::uint64_t pair_nonzero_color = 0;

        for (std::size_t i = 0; i < pixel_count; ++i) {
            const float z = depth_data[i];
            if (std::isfinite(z) && z > 0.0f) {
                ++pair_valid_depth;
                min_depth_mm = std::min(min_depth_mm,
                                        static_cast<double>(z));
                max_depth_mm = std::max(max_depth_mm,
                                        static_cast<double>(z));
            } else {
                ++pair_invalid_depth;
            }

            const std::size_t offset = i * 4U;
            if (color_data[offset] != 0 || color_data[offset + 1U] != 0 ||
                color_data[offset + 2U] != 0) {
                ++pair_nonzero_color;
            }
            for (std::size_t channel = 0; channel < 4U; ++channel) {
                registered_checksum ^= color_data[offset + channel];
                registered_checksum *= 1099511628211ULL;
            }
        }

        ++processed_pairs;
        valid_depth_pixels += pair_valid_depth;
        invalid_depth_pixels += pair_invalid_depth;
        nonzero_registered_pixels += pair_nonzero_color;

        if (processed_pairs <= 3 || processed_pairs % 30 == 0 ||
            processed_pairs == requested_frames) {
            std::cout << "\nRegistered pair " << processed_pairs
                      << ": valid depth pixels=" << pair_valid_depth
                      << ", invalid depth pixels=" << pair_invalid_depth
                      << ", nonzero registered-color pixels="
                      << pair_nonzero_color << '\n';
        }

        listener.release(frames);
    }

    device->stop();
    device->close();

    std::cout << "\n=== Registration summary ===\n"
              << "Processed pairs: " << processed_pairs << '\n'
              << "Wait timeouts: " << timeouts << '\n'
              << "Raw input depth: 512x424 Float millimeters\n"
              << "Raw input color: 1920x1080 BGRX/RGBX\n";
    print_frame("Undistorted depth output", undistorted);
    print_frame("Registered color output", registered);
    std::cout << "Valid output depth pixels (aggregate): "
              << valid_depth_pixels << '\n'
              << "Invalid output depth pixels (aggregate): "
              << invalid_depth_pixels << '\n'
              << "Output depth min/max (mm): ";
    if (valid_depth_pixels > 0) {
        std::cout << min_depth_mm << " / " << max_depth_mm << '\n';
    } else {
        std::cout << "n/a\n";
    }
    std::cout << "Nonzero registered-color pixels (aggregate): "
              << nonzero_registered_pixels << '\n'
              << "Registered-color checksum: " << registered_checksum
              << '\n';

    if (processed_pairs != requested_frames || valid_depth_pixels == 0) {
        std::cerr << "Registration probe did not complete successfully.\n";
        return 6;
    }

    std::cout << "Registration probe finished. This validates execution of "
                 "libfreenect2 Registration with factory parameters only; "
                 "it does not establish FaceShift calibration compatibility.\n";
    return 0;
}
