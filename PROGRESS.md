# FaceShift + Kinect v2 — Project Progress

Last updated: 2026-11-28

## Goal
Build a native FaceShift sensor plugin / compatible integration for Kinect v2, using the working libfreenect2 capture stack and the OpenNI2 route where possible.

## Current verified baseline
- Kinect v2 capture through libfreenect2 0.2.0 is reported working smoothly in Protonect, with RGB and depth available and OpenGL viewer active.
- Selected integration route: Kinect v2 → libfreenect2 → OpenNI2 driver → FaceShift OpenNI2 sensor plugin.
- Unity was explicitly excluded from the current scope.
- Avoid changing the working Kinect USB driver / Protonect setup unless a test specifically requires it.
- Repository contains split pseudocode chunks from the original FaceShift reverse-engineering work (coso.pseudo.part-*); commits on 2026-11-28 added and further split these chunks.

## Progress estimate
A prior session told the user approximately 60% complete. Preserve that as the last communicated estimate, NOT as a freshly measured engineering metric. It needs recalibration against explicit milestones below.

Suggested milestone accounting:
1. Kinect v2 hardware + libfreenect2 RGB/depth capture — reported complete.
2. OpenNI2 bridge/driver discovery and stream negotiation — partially investigated; exact current pass/fail needs confirmation from logs.
3. FaceShift sensor plugin compatibility and device enumeration — reverse-engineering underway.
4. Stable RGB + depth delivery into FaceShift — not yet demonstrated in the evidence recovered here.
5. End-to-end facial tracking stability — not yet demonstrated in the evidence recovered here.

## Current reverse-engineering focus
- Original plugin: MSKinectSensorPlugin.dll (Ghidra export previously named fs-1_MSKinectSensorPlugin.dll.c).
- Functions recently discussed: FUN_18050b770, FUN_18050b880; investigate their relationship to initialization/listening.
- Another recovered decompilation, FUN_18051a3a0, processes incoming frames and contains a depth-data validity check that can dump on invalid depth.
- WinDbg work previously involved fs_1_OpenNI2SensorPlugin; ASLR means breakpoints must be recalculated from the current module base, not reused as absolute addresses.

## Important constraints
- Do not overwrite or alter the original Release V1.0 or source evidence.
- Do not claim a function, patch, test, or runtime behavior is confirmed unless supported by source/log evidence.
- Keep the working Protonect/libfreenect2 setup intact.
- Record every new finding with source file, function/address, observation, and confidence.

## Handoff
Read TECHNICAL_LOG.md and NEXT_STEPS.md before continuing. Update this file whenever a milestone changes.

## Latest evidence update — 2026-11-28
- Directly inspected `FUN_18050b770` and `FUN_18050b880` in `coso.pseudo.part-047`.
- Confirmed the FaceShift class constructor sets the `fs::MSKinectSensor` vtable and initializes a helper object.
- Confirmed the helper's two mode fields default to index 2, which maps to 640x480; it allocates width*height*2 and width*height*4 byte buffers.
- This is useful progress toward understanding the 640x480 behavior, but it does not yet prove the exact stream pixel formats or solve the invalid-depth crash.
- No new percentage claimed: the previously communicated ~60% remains historical only until the integration milestones are retested.

## Latest reverse-engineering update — 2026-11-28
- Inspected the generic FaceShift `fs::Sensor` constructor `FUN_180516ee0` and its setting callbacks.
- Confirmed that FaceShift's base sensor model has separate stream toggles for RGB, Depth and IR, plus per-stream scaling and undistortion settings.
- Identified settings callbacks `FUN_180515b30` and `FUN_180515bc0`, both of which lock the sensor helper mutex and dispatch virtual slot `+0x10`.
- Identified `FUN_180516c20` as initializing a clock synchronizer, mutexes and Boost.Signals2 signals in an associated state object.
- This narrows the next investigation to the MS Kinect vtable and signal connection code. It does not yet establish listener startup or end-to-end stream delivery.


## Follow-up session — 2026-11-28
- Re-fetched and directly inspected `coso.pseudo.part-047`.
- Verified the factory function `FUN_18050f680`: allocates a `0x2a8` object, calls `FUN_18050b770`, then routes the result through `FUN_180506d10`, `FUN_180524bf0`, and `FUN_18051b230`.
- Audited the call to `FUN_18050b880`: call site appears to pass multiple arguments, while the exported body declares/uses only two. This discrepancy is logged; extra arguments are not assumed to affect configuration.
- Confirmed again that part-047 contains only references to `fs::MSKinectSensor::vftable`, not the pointer array. No vtable slots or listener methods have been identified yet.
- Appended the evidence and limitations to `TECHNICAL_LOG.md` (commit `e9a5ae91d0ded36e3527500dd7c26f0fb280404c`).
- Next required input remains the Ghidra Listing/Data export of the complete `fs::MSKinectSensor::vftable` pointer array and its target addresses.


## Frame pipeline finding — 2026-11-28
- Inspected the full FUN_18051a3a0 body in coso.pseudo.part-047.
- Confirmed the generic FaceShift processing path calls frame-interface virtual slot +0x40 for depth data; when depth processing is enabled and cutoff > 0, a null pointer triggers the exact Sensor.cpp assertion 'assert data failed. invalid depth' at line 0x28f.
- Confirmed frame width and height are queried through virtual slots +0x10 and +0x18, then width*height samples are passed to FUN_180527c90.
- This narrows the crash contract to the frame abstraction boundary: depth must be present, correctly sized, and alive during processing. Actual producer cause is not yet known.
- Inspected FUN_180515b30/FUN_180515bc0: both update settings under the helper mutex and call sensor virtual slot +0x10; its implementation remains to be mapped.
- Added the evidence and next actions to TECHNICAL_LOG.md and NEXT_STEPS.md.
- Latest commit for this batch: 13cd0648c9f089f766be0f50993a736de212dd82.
- No original binary, Release V1.0, or working libfreenect2 setup was modified.