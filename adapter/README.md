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

## Linked live-device probe (Windows)

After the header-only probe succeeds, the optional `libfreenect2_device_probe`
can verify that the installed import library links and that a Kinect delivers
Color+Depth frame maps. It intentionally uses the libfreenect2 listener
directly, so it does not depend on or guess a FaceShift timestamp-pairing
threshold.

Configure from the repository root using the actual paths found in the local
SDK build:

```powershell
cmake -S .\adapter -B .\adapter\build-libfreenect2-sdk -DBUILD_TESTING=ON `
  -DLIBFREENECT2_INCLUDE_DIR="C:/KinectDev/libfreenect2/include" `
  -DLIBFREENECT2_GENERATED_INCLUDE_DIR="C:/KinectDev/libfreenect2/build" `
  -DLIBFREENECT2_LIBRARY="C:/KinectDev/libfreenect2/build/lib/Release/freenect2.lib" `
  -DLIBFREENECT2_RUNTIME_DIR="C:/KinectDev/libfreenect2/build/bin/Release"

cmake --build .\adapter\build-libfreenect2-sdk --config Release --target libfreenect2_device_probe

& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_device_probe.exe" "" 120
```

The first argument is an optional device serial (empty selects the default
device); the second is the number of paired frame maps to observe. The target
copies DLLs from the explicitly supplied runtime directory beside the probe.
The output reports actual frame dimensions, formats, bytes per pixel, status,
raw timestamps, timestamp-delta distribution, and observed pair rate.

This is a hardware/link diagnostic only. It does not perform FaceShift
conversion, calibration/registration, or plugin loading. A successful link
does not guarantee that the Kinect is connected or that its USB backend can
claim the device. Keep the full console output for diagnosis.

### API contract checked against v0.2.0

The adapter's API usage was cross-checked against the upstream v0.2.0 source release (commit `83f88b4`): `Freenect2::enumerateDevices/openDevice/openDefaultDevice`, `Freenect2Device::setColorFrameListener/setIrAndDepthFrameListener/start/stop/close`, `SyncMultiFrameListener::waitForNewFrame/release`, and the `Frame` metadata fields are present there. The v0.2.0 header describes timestamps as roughly or exactly 0.1 millisecond ticks. This source review is not a substitute for compiling against the user's installed headers; run the PowerShell probe to check that installation.


## Live depth/color registration probe (Windows)

After confirming live capture, the optional `libfreenect2_registration_probe`
runs the v0.2.0 `Registration` API using the connected device's factory
IR/depth and color camera parameters. It leaves the incoming 512x424 Float
depth and 1920x1080 BGRX/RGBX color frames untouched, then produces an
undistorted 512x424 depth image and a registered 512x424 color image on the
depth-camera grid. It reports valid/invalid depth-pixel counts, depth range,
registered-color nonzero-pixel counts, and a checksum.

Re-run the same CMake configure command from the repository root (shown in
the previous section) after pulling the latest branch, then build and run:

```powershell
cmake --build .\adapter\build-libfreenect2-sdk --config Release --target libfreenect2_registration_probe

& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_registration_probe.exe" "007406443747" 120
```

The registration API documentation describes its factory-parameter transform
as reverse-engineered and says the extrinsic parameters are not fully
understood. Treat this probe as a registration execution/baseline test, not
proof that the result matches FaceShift's camera calibration, coordinate
system, mirroring, or expected image mode. The original raw planes remain the
reference inputs; do not replace them with resized images.


### Consecutive-frame timestamp telemetry

The live device probe also reports separate consecutive received-frame timestamp
statistics for Color and Depth: minimum/mean/maximum gap and the 12 most common
exact gap values. This is distinct from the Color-vs-Depth delta within each
pair and from the wall-clock pair rate. The counters use unsigned 32-bit
subtraction so ordinary timestamp wraparound is handled. Gaps are measured
between consecutive valid frames received by this listener; if the listener
misses sensor frames, a reported gap can span more than one sensor period.

After pulling a revision that includes this telemetry, rebuild and run (600
pairs is useful for comparing with the previous sustained-capture test):

```powershell
cmake --build .\\adapter\\build-libfreenect2-sdk --config Release --target libfreenect2_device_probe

& ".\\adapter\\build-libfreenect2-sdk\\Release\\libfreenect2_device_probe.exe" "007406443747" 600
```
\n\n**Timestamp unit note:** the v0.2.0 header comment describes timestamps as roughly/exactly 0.1 ms, which is not precise enough for exact conversion. Current upstream libfreenect2 documentation specifies 0.125 ms/tick (typically ~533 ticks at 15 Hz); this scale is independently consistent with the user's measured host-arrival intervals. Keep all synchronization thresholds in raw timestamp ticks.\n