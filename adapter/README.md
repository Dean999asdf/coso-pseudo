# RGB-D acquisition adapter

This directory contains the ABI-independent acquisition and pixel-conversion stage. It is **not** yet a loadable FaceShift Qt plugin.

## Current path

`Libfreenect2Capture` owns a libfreenect2 device session:

1. Enumerates and opens the default Kinect v2 or a requested serial.
2. Registers a `SyncMultiFrameListener` for Color and Depth.
3. Starts the device and waits for a frame map containing both streams.
4. Validates status and decoded pixel formats, copies frame data into owned buffers, then releases the libfreenect2 frame map.
5. Extends the 32-bit timestamps and applies the strict timestamp-delta pairing rule.
6. `next_faceshift()` converts the owned pair into a float depth plane and RGB24 color plane.

Example:

```cpp
#include "Libfreenect2Capture.hpp"

int main() {
    // Supply a measured/verified threshold in libfreenect2 timestamp ticks.
    // Do not guess this value; v0.2.0 documents ticks as approximately 0.1 ms.
    coso::rgbd::Libfreenect2Capture capture(max_timestamp_delta_ticks);

    if (!capture.start()) {
        return 1;
    }

    coso::rgbd::FaceShiftRgbdPlanes planes;
    while (capture.next_faceshift(planes, 1000)) {
        // planes.depth.millimeters: float depth, mirrored horizontally
        // planes.color.rgb: RGB24, mirrored horizontally
        // The two planes retain their source dimensions.
    }

    capture.shutdown();
    return 0;
}
```

## Important boundaries

- libfreenect2 v0.2.0 documents Depth as 512x424 float millimeters and Color as 1920x1080 BGRX/RGBX.
- The FaceShift producer evidence confirms horizontal mirroring and conversion into float depth / three-channel color. The original source's `uint16 >> 3` operation is not yet proven numerically equivalent to libfreenect2 float millimeters; validate against actual frames before plugging the planes into FaceShift.
- This stage does not register depth to color, undistort, or resize. Never treat a simple resize as a replacement for camera calibration/registration.
- The timestamp threshold is an explicit constructor argument because the original numeric threshold and clock-unit conversion are not yet verified.
- The FaceShift Qt plugin ABI, sensor vtables, and native plugin build remain separate work. Do not load this header as a plugin.

## Pure tests

```sh
cmake -S adapter -B build -DBUILD_TESTING=ON
cmake --build build --config Release
ctest --test-dir build -C Release --output-on-failure
```

The optional compile-only capture probe can be enabled by supplying the installed libfreenect2 include directory:

```sh
cmake -S adapter -B build-sdk -DBUILD_TESTING=ON -DLIBFREENECT2_INCLUDE_DIR=/path/to/libfreenect2/include
cmake --build build-sdk --config Release
```

On Windows PowerShell, run the helper script (the path must be the directory that contains the `libfreenect2` subfolder). It automatically detects the generated `build/libfreenect2/config.h` from the standard libfreenect2 build layout; if your build is elsewhere, pass `-GeneratedIncludeDir`:

```powershell
.\adapter\validate-libfreenect2.ps1 -IncludeDir "C:\libfreenect2\include"

# Optional override when the generated config.h is elsewhere:
.\adapter\validate-libfreenect2.ps1 -IncludeDir "C:\libfreenect2\include" -GeneratedIncludeDir "C:\libfreenect2\build"
```

The script configures CMake and compiles only the `libfreenect2_capture_compile` object target. It does not require a connected Kinect and does not link an executable. A real hardware test and linking the final application against libfreenect2 are still required.

### API contract checked against v0.2.0

The adapter's API usage was cross-checked against the upstream v0.2.0 source release (commit `83f88b4`): `Freenect2::enumerateDevices/openDevice/openDefaultDevice`, `Freenect2Device::setColorFrameListener/setIrAndDepthFrameListener/start/stop/close`, `SyncMultiFrameListener::waitForNewFrame/release`, and the `Frame` metadata fields are present there. The v0.2.0 header describes timestamps as roughly or exactly 0.1 millisecond ticks. This source review is not a substitute for compiling against the user's installed headers; run the PowerShell probe to check that installation.
