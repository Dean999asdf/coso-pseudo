# Session handoff — FaceShift Kinect v2 (2026-11-29)

Copy the section **Context to paste into a new chat** below if the current ChatGPT session closes.

## Context to paste into a new chat

We are continuing an existing engineering project in the GitHub repository https://github.com/Dean999asdf/coso-pseudo. Work on branch `work/2026-11-29-remap-sync`. Do not restart the project or repeat completed tests. Work in Spanish. The goal is a native FaceShift sensor plugin for Kinect v2 using libfreenect2 0.2.0, preserving FaceShift's downstream RGB-D processing where compatible. OpenNI2 and Unity are explicitly out of scope.

Preserve the original `coso.pseudo`, `fs-1_MSKinectSensorPlugin.dll.c`, original binaries, and Release V1.0. Never overwrite those artifacts. Do not claim a FaceShift-loadable plugin exists: the adapter and diagnostic probes are partially implemented, but the Qt plugin ABI bridge, FaceShift enumeration, live frame delivery into FaceShift, and sustained tracking are not verified.

### Existing work and verified evidence
- Adapter code already exists for frame-pair synchronization, timestamp unwrapping, libfreenect2 capture/frame ownership, FaceShift plane conversion, and paired RGB-D conversion.
- Four CMake/CTest unit-test targets previously passed (4/4).
- MSVC compile-only probe against libfreenect2 v0.2.0 headers passed.
- Physical Kinect v2 capture probe: 600 complete Color+Depth pairs, status 0, no incomplete maps/timeouts. Device serial recorded in prior session: `007406443747`.
- Raw depth is 512x424 Float millimetres; raw color is 1920x1080 BGRX/RGBX.
- Physical libfreenect2 Registration probe: 120/120 pairs processed with factory IR/depth and color camera parameters; undistorted depth and registered color outputs are 512x424.
- The capture and Registration probes do not establish FaceShift geometry equivalence or plugin integration.
- Adapter conversion currently mirrors each plane horizontally, converts depth to float mm and color to RGB24, and preserves the two planes' independent dimensions. Do not add another mirror without proof.
- The original MSKinectSensorPlugin is a Kinect v1 implementation. `FUN_18050fb20` maps depth pixel coordinates to color pixel coordinates through a device/interface virtual call at byte offset +0x60. Its exact target/prototype is still unresolved. The observed depth*8 argument is consistent with reconstructing packed Kinect v1 NUI depth, but that is an interpretation, not a Kinect v2 conversion rule.
- Original `FUN_180510d40` builds `fs::RGBDFrame` and calls generic FaceShift processing. `FUN_18051a3a0` requires a valid depth pointer when depth processing is enabled.
- `BilinearMapEntry` is an 8-byte layout model (source x/y plus four weights), not a complete projection algorithm.

### Immediate next task
Resume at geometry validation, not from scratch:
1. Recover the exact target address, vtable slot, calling convention, and full argument contract for the original +0x60 call in `FUN_18050fb20`.
2. Recover original mapping output dimensions and coordinate conventions (pixel centers, mirroring/rotation, clipping, invalid-depth handling).
3. Create a repeatable checkerboard or planar-target capture set at a measured distance and several image positions. Save raw color/depth, Registration output, camera parameters, timestamps and measured target corners.
4. Compare the original depth-to-color mapping direction with libfreenect2 Registration's color-on-depth-grid output using reprojection measurements. Do not assume they are interchangeable.
5. Do not resize planes arbitrarily to force 512x424, 1920x1080 or 640x480 to match.
6. After geometry is validated, continue the Qt 4.8.6 x64/MSVC FaceShift plugin ABI (factory exports, SensorPlugin / SensorPluginInterface methods and vtables), then device enumeration, stream delivery and tracking tests.

### Recordkeeping and progress
Always update `TECHNICAL_LOG.md` with evidence, confidence, unresolved questions and the next falsification test. Keep `NEXT_STEPS.md` as the authoritative task list and update `PROGRESS.md` only for real milestone changes. Commit each substantial checkpoint to this branch. Current rough engineering estimate is ~62%, provisional; do not present it as a measured metric. The plugin ABI/load/integration/tracking milestones remain unverified.

### Current documentation checkpoint
- `TECHNICAL_LOG.md`: latest geometry/source audit appended.
- `NEXT_STEPS.md`: reconciled ordered task list; older contradictory immediate tasks removed from the active list.
- `PROGRESS.md`: corrected to reflect existing adapter implementation and hardware probes.
- `analysis/FACESHIFT_KINECT_V1_V2_GEOMETRY_BRIDGE.md`: detailed geometry checkpoint.
- Latest documentation commits: TECHNICAL_LOG `f096d0cb71ed6d03c149a58bad64cb3b2699ee0b`; NEXT_STEPS `c054e72bcabc9f1776663374f985d1c838fd0026`; PROGRESS `aaf251e9b639118000decb058cddb998cecb6ab7`.
- This documentation batch did not modify adapter source, compile code, or run hardware tests.

At the beginning of the new session, inspect the current branch and read `SESSION_HANDOFF_2026-11-29.md`, `NEXT_STEPS.md`, `PROGRESS.md`, and `TECHNICAL_LOG.md`. Continue from the immediate next task above. Do not ask the user to repeat known project context.


## 2026-11-29 — New reverse-engineering result

The legacy virtual call at `FUN_18050fb20` +0x60 is identified as `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution` from Kinect SDK 1.8. V19 Listing confirms the complete Windows x64 call ABI: +0x2c color resolution, +0x28 depth resolution, null view area, stack depth X/Y/packed depth, then pColorX and pColorY output pointers. See `analysis/v19.txt`.

Resume by auditing the Windows x64 callsite stack/registers and successful-result coordinate post-processing. Do not port packed Kinect v1 depth to Kinect v2 and do not assume libfreenect2 Registration is geometrically equivalent.


## 2026-11-29 — Bilinear map pipeline clarification

`FUN_180526b40` is part of a separate camera lens-distortion remap pipeline: `FUN_18051b5b0` creates three per-slot maps using `FUN_180526a80` and `FUN_180526df0`; `FUN_180523c70` normalizes camera coordinates, applies radial/tangential distortion, then reprojects to pixels; `FUN_180526b40` creates the clamped 2x2 source neighborhood and four 8-bit weights summing to 128 (`0x80`), as corrected below. Do not confuse this per-camera undistortion table with the Kinect v1 depth-to-color mapper at +0x60 or with libfreenect2 Registration. Exact RGB/depth/IR slot identities still need consumer tracing.


### 2026-11-29 corrections and additional reverse-engineering evidence

- Correction: `FUN_180526b40` balances its four quantized bilinear weights to **128** (`0x80`), not 255. Its residual is `wTL - 0x80 + wTR + wBL + wBR`. Exact scale and initial rounding constants remain unresolved.
- `FUN_18050fb20` maps color and depth selectors independently: selector 0=80x60, 1=320x240, 2=640x480, 3=1280x960. Helper +0x28 is depth resolution; +0x2c is color resolution.
- Before the mapper call, `local_238` points to `local_228` and `local_240` points to `local_200`. The SDK signature makes color X then color Y the likely output order, but Ghidra Listing must confirm the actual Windows x64 stack argument order.
- New commits for this correction batch: `e38b9ac` (technical log), `6d954b6` (next steps), `8d5eb55` (geometry bridge), `58475a1` (bilinear entry comment). Resolution-table documentation is committed in this same documentation batch.


### V19 Listing — call ABI fully recovered

Source: `analysis/v19.txt` on `main`, blob SHA `77aafe61ab0eb180c8c05454632c804a2786aec0`, instructions at `0x180510470–0x180510509`.

At `CALL qword ptr [RAX+0x60]`: RCX=this; RDX=color selector from helper +0x2c; R8D=depth selector from +0x28; R9D=null view-area. Stack +0x20=depth X, +0x28=depth Y, +0x30=packed depth (rounded sample <<3), +0x38=pColorX pointing to `[RSP+0x78]`, +0x40=pColorY pointing to `[RSP+0x50]`. Negative HRESULT skips success processing.

Input point floats are rounded sign-aware: third float→depth X, second→depth Y, first→packed depth. On success, depth X and returned color X are mirrored with width-1-X; Y is not inverted in that immediate step. An inverse 3x3 camera transform and further vector transforms follow. Final output clipping and the full post-call coordinate transform remain open.


### V20 next action

- The exact V19 Listing was copied into this branch as `analysis/v19.txt`; no branch merge was performed.
- New script: `analysis/ExportKinectMapperTransformV20.java`. Run it against `fs-1_MSKinectSensorPlugin.dll` in Ghidra Script Manager, save the complete console output to `analysis/v20.txt`, and commit/push that file on `work/2026-11-29-remap-sync`.
- V20 targets the mapper success path and transform helpers, `FUN_18050f1f0` and its helper chain, generic RGB-D consumer, three camera-remap builders/consumers, xrefs, and raw bytes for the unresolved global constants. It has not yet been executed or validated in Ghidra.
- Then use V20 to settle final coordinate transforms and map consumer identities before calibration comparisons. Do not merge `main` into the work branch: the branches are heavily diverged.


### Important interpretation update — calibration versus runtime registration

`FUN_180510d40` calls `FUN_18050fb20` only when byte `[param_1+0x2a0+0x64]` is nonzero. `FUN_18050fb20` clears the same byte before returning. It builds a 5×5 grid of synthetic 3D points at 600/800/1000/1200 depth units, obtains Kinect v1 depth-to-color correspondences, applies camera transforms and passes the correspondences to `fs::SensorCalibration` (`FUN_18050f1f0`, mask `0x305`). Then `FUN_180510d40` proceeds with frame-pair synchronization and generic frame processing. Therefore this mapper is a flag-gated calibration/update operation, not proven normal per-frame image registration. The flag producer and calibration-output consumers remain to be traced.


### Startup calibration trigger resolved

`FUN_18050f000` sets helper byte +0x64 to 1 after successful Kinect v1 initialization and stream opening. `FUN_180510d40` checks it and calls `FUN_18050fb20`; `FUN_18050fb20` clears it. Treat this as one-shot startup calibration per sensor initialization. Next, trace where `fs::SensorCalibration` output is stored and consumed by RGB-D frame processing.


V20 exporter scope now also includes `FUN_18050f000`, `SensorCalibration` setup/solver helpers, depth/color `Image<T,C>` construction and plane installation, and `FrameCombiner` queue functions. Run the updated script version from the work branch, not an older local copy.
