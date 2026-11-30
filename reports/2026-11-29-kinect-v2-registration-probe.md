# Kinect v2 libfreenect2 Registration Probe — 2026-11-29

## Environment

- Hardware: Microsoft Kinect v2
- Device serial: `007406443747`
- Backend: libfreenect2 0.2.0 (user-installed Windows build)
- Toolchain: Visual Studio 18 / MSVC 19.51; CMake
- Executable: `adapter/build-libfreenect2-sdk/Release/libfreenect2_registration_probe.exe`
- Requested frame-pair count: 120

## Build

The user reconfigured the existing CMake build directory with the SDK include directory, generated include directory, import library, and runtime DLL directory. CMake configure/generate completed. The target `libfreenect2_registration_probe` compiled and linked successfully.

## Runtime result

- Device enumeration: 1 valid Kinect v2 found.
- Open/start: successful.
- Registration processing: 120 paired Color+Depth inputs processed.
- Listener wait timeouts: 0.
- Stop/close: successful.

### Input and output modes

| Plane | Dimensions | Format | Bytes per pixel |
|---|---:|---|---:|
| Raw depth input | 512x424 | Float millimeters | 4 |
| Raw color input | 1920x1080 | BGRX/RGBX | 4 |
| Undistorted depth output | 512x424 | Float | 4 |
| Registered color output | 512x424 | BGRX | 4 |

### Aggregate output statistics

| Metric | Result |
|---|---:|
| Processed pairs | 120 |
| Valid depth pixels (aggregate) | 23,787,150 |
| Invalid depth pixels (aggregate) | 2,263,410 |
| Mean valid depth pixels/frame | 198,226.25 |
| Mean invalid depth pixels/frame | 18,861.75 |
| Output depth minimum | 508.849 mm |
| Output depth maximum | 4,486.64 mm |
| Nonzero registered-color pixels (aggregate) | 20,218,591 |
| Mean nonzero registered-color pixels/frame | 168,488.26 |
| Registered-color checksum | 6460199373183031660 |
| Listener wait timeouts | 0 |

Each output depth frame contains 512*424 = 217,088 pixels. The aggregate valid and invalid counts sum to 26,050,560 = 120*217,088.

## Warnings observed

The startup/runtime log included:
- One RGB packet-size or sequence mismatch warning.
- Depth parser packet-loss messages reporting 1 packet and later 3 packets lost.

The warnings did not prevent all 120 registration outputs from being produced. They do mean the run must not be described as packet-perfect or lossless. The probe output did not include wall-clock elapsed time or consecutive-frame timestamp-gap statistics, so it does not establish registration throughput or sensor cadence.

## Interpretation

**Confirmed:** the installed SDK and physical Kinect execute libfreenect2's `Registration::apply` path with factory IR/color camera parameters. The call produces 512x424 undistorted depth and registered-color outputs containing valid depth and nonzero color samples for all 120 processed pairs.

**Not confirmed:** exact geometric accuracy, pixel-perfect color/depth correspondence, compatibility with FaceShift's original camera intrinsics/extrinsics, projection convention, orientation, depth scale, or the original Kinect SDK's `uint16 >> 3` conversion. A checksum and nonzero-pixel count prove that output data was generated; they do not prove calibration correctness.

libfreenect2 Registration is therefore a validated diagnostic baseline, not yet an approved replacement for the original FaceShift Kinect geometry path.

## Next validation

1. Compare the original FaceShift camera geometry/mode setup (notably the existing `FUN_18050fb20` analysis) with libfreenect2's factory registration parameters and coordinate conventions.
2. Use a checkerboard or planar target at a measured distance to validate color/depth alignment and depth scale.
3. Add consecutive Color and Depth timestamp-gap telemetry to the capture probe, separately from within-pair timestamp delta and wall-clock rate.
4. Keep registration optional and isolated until calibration compatibility is demonstrated.
5. Continue toward the FaceShift Qt 4.8.6 plugin ABI only after the geometry and data contracts are understood.

## Implementation status

The registration diagnostic source was compiled and runtime-tested successfully on the user's Windows/Kinect system. This test did not build or load a FaceShift sensor plugin, enumerate the sensor inside FaceShift, or demonstrate facial tracking.
