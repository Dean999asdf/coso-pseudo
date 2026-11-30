# FaceShift + Kinect v2 — Project Progress

Last updated: 2026-11-29  
Branch: `work/2026-11-29-remap-sync`

## Goal and architecture

Build a native FaceShift sensor plugin for Kinect v2 using libfreenect2 0.2.0, preserving FaceShift's downstream RGB-D processing where compatible.

**Selected route:** Kinect v2 → libfreenect2 → native FaceShift plugin → FaceShift RGB-D processing.

OpenNI2 and Unity are excluded. Original binaries, `coso.pseudo`, `fs-1_MSKinectSensorPlugin.dll.c`, and Release V1.0 remain untouched.

## Verified baseline

- Adapter source exists for frame-pair synchronization, timestamp unwrapping, libfreenect2 capture/ownership, FaceShift depth/color plane conversion, and paired RGB-D conversion.
- Four CMake/CTest unit-test targets were previously run successfully (4/4).
- MSVC compile-only validation against libfreenect2 v0.2.0 headers passed.
- Physical Kinect v2 capture probe: 600 complete Color+Depth pairs, status 0, no incomplete maps/timeouts.
- Raw Kinect v2 planes: depth 512x424 Float millimetres; color 1920x1080 BGRX/RGBX.
- Physical libfreenect2 Registration probe: 120/120 pairs processed with factory camera parameters; output undistorted depth and registered color both 512x424.
- Adapter conversion stage currently mirrors rows horizontally, converts depth to float millimetres and color to RGB24, and deliberately preserves independent input dimensions.
- Original FaceShift +0x60 virtual call is identified as `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution`; V19 Listing resolves its Windows x64 register/stack ABI, selector roles and output pointers.
- Cross-function analysis shows this mapper is part of a one-shot startup `fs::SensorCalibration` path, not proven normal per-frame registration. The flag is set by `FUN_18050f000`, checked by `FUN_180510d40` and cleared by `FUN_18050fb20`.
- Bilinear camera lens-remap weights in `FUN_180526b40` are corrected to sum to 128 (`0x80`), not 255. Three per-slot camera remap maps remain to be traced to their consumers.

These results validate adapter components and hardware probes only. **They do not validate a FaceShift-loadable plugin.**

## Progress estimate

**Approximately 62% overall — provisional engineering estimate, not a measured metric.**

| Area | Status |
|---|---:|
| Original FaceShift architecture / RGB-D consumer reverse engineering | ~85%; +0x60 mapper ABI resolved, startup calibration identified |
| Capture, synchronization and pixel-plane adapter components | ~80% |
| Kinect v2 physical acquisition and Registration probes | Passed at probe level |
| Geometry equivalence / calibrated mapping | In progress; startup calibration outputs and lens-remap consumers still to trace; not validated |
| FaceShift Qt 4.8.6 plugin ABI bridge | Not yet confirmed complete |
| FaceShift-loadable build and sensor enumeration | Not verified |
| FaceShift RGB/depth delivery and sustained tracking | Not verified |

Do not describe the plugin as built, loaded, integrated, or tracking. No production FaceShift ABI bridge or end-to-end integration pass is confirmed.

## Next milestone

Resolve startup calibration and geometry before connecting registration output to FaceShift:
1. [V20 completed] Trace where the startup `fs::SensorCalibration` result is stored and consumed inside `FUN_18051a3a0` and downstream consumers.
2. Identify consumers and exact roles of the three per-slot camera lens-remap maps using a focused V21 xref export.
3. Confirm active runtime dimensions and final coordinate conventions after all transforms.
4. Capture a checkerboard/planar calibration dataset with known distance and image positions.
5. Compare libfreenect2 Registration against measured reprojection error; do not assume equivalence with the Kinect v1 startup calibration path.
6. Only then choose registered depth-grid color or another explicitly calibrated output contract.

After geometry: implement and validate the Qt 4.8.6 plugin ABI, then test plugin load, enumeration, RGB, depth, paired frames and sustained tracking.

## Recordkeeping

- `TECHNICAL_LOG.md`: chronological evidence, tool/source, observation, confidence and falsification test.
- `NEXT_STEPS.md`: authoritative ordered task list.
- `analysis/FACESHIFT_KINECT_V1_V2_GEOMETRY_BRIDGE.md`: detailed geometry checkpoint.
- `analysis/v19.txt`: x64 Listing that resolves the legacy mapper call ABI.
- `analysis/ExportKinectMapperTransformV20.java` and `analysis/v20.txt`: V20 exporter and completed output; normal plane-conversion path recovered.
- `analysis/ExportFaceShiftFrameConsumerV21.java`: focused next exporter for downstream frame consumer/calibration/remap usage; not yet run.
- Update progress only when a concrete milestone changes. Preserve all historical evidence and clearly mark hypotheses.


## 2026-11-29 V21 reverse-engineering checkpoint

V21 confirms that all three per-slot camera lens-remap maps are consumed by the normal FaceShift frame path. The generation algorithm and 128-sum bilinear weights are understood at a structural level; exact stream identities, consumer operations and startup calibration-state linkage remain open. This improves the original FaceShift frame-processing analysis but does not change the overall project estimate or adapter/runtime verification status. No adapter code, build, tests or device capture changed.

Next: V22 focused decompilation of `FUN_180514de0`, `FUN_180515030`, `FUN_180515280`, `FUN_180524f90`, complete `FUN_18051a3a0`, and calibration state accessors.


V22 is the next analysis-only step. Exporter committed at `analysis/ExportFaceShiftFrameConsumerV22.java`; execution/output is pending. Overall progress estimate remains unchanged and provisional.
