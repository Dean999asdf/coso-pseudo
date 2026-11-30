# Next Steps — FaceShift Kinect v2 native plugin

Last reconciled: 2026-11-29  
Active branch: `work/2026-11-29-remap-sync`

## Current authoritative direction

Build a **native FaceShift sensor plugin** using Kinect v2 + libfreenect2 0.2.0, preserving FaceShift's downstream RGB-D processing where its contract is compatible.

- OpenNI2 and Unity are out of scope. Do not resume NiViewer/OpenNI2 tasks.
- Preserve `coso.pseudo`, `fs-1_MSKinectSensorPlugin.dll.c`, original binaries, and Release V1.0.
- The current adapter is real partial implementation, not a FaceShift-loadable plugin. Do not claim plugin ABI completion, FaceShift enumeration, or tracking.
- Read `TECHNICAL_LOG.md` for evidence history and `PROGRESS.md` for milestone status before continuing.

## Verified implementation/runtime baseline

1. Host-side C++ adapter components exist: frame-pair synchronization, timestamp unwrapping, plane ownership/capture, FaceShift plane conversion, and RGB-D pair conversion.
2. CMake has four unit-test targets. Prior recorded CTest run passed all four.
3. MSVC compile-only probe against libfreenect2 v0.2.0 headers passed.
4. Physical Kinect v2 capture probe recorded 600 complete Color+Depth pairs, status 0, with no incomplete maps/timeouts. Raw depth was 512x424 Float millimetres; raw color was 1920x1080 BGRX/RGBX.
5. Physical registration probe recorded 120/120 pairs using factory IR/depth and color camera parameters. Output was undistorted depth 512x424 Float and registered color 512x424 BGRX.
6. These are adapter/probe milestones only. They are not FaceShift plugin load, stream delivery, or tracking tests.

## Active priority A — distinguish calibration from runtime registration before integrating geometry

1. [Resolved from V19 Listing] The +0x60 call is `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution`. The full Windows x64 argument contract, selector roles, depth X/Y/packed-depth stack slots and pColorX/pColorY destinations are recorded in `analysis/v19.txt` and `TECHNICAL_LOG.md`.
2. [Completed] V20 confirms the normal frame path in `FUN_180510d40`: packed Kinect v1 depth uint16 is shifted right by 3 into float; 4-byte color is reordered BGRX/BGRA-like to RGB24; both planes are mirrored horizontally; independent depth/color dimensions are used; then `FUN_18051a3a0` is called.
3. [Open] Run a focused V21 export for `FUN_18051a3a0`, its direct callees, all xrefs to the three remap-map storage offsets (+0x1a0/+0x1c0/+0x1e0), and all xrefs to the calibration state/parameter storage. V20's saved output is incomplete for these large functions despite its completion footer.
4. Trace where the startup `SensorCalibration` parameters are stored and how `FUN_18051a3a0` or its callees consume them. Do not infer that calibration is unused just because it is not visible in the plane-construction loop.
5. Confirm the active runtime resolution selectors (supported modes: 80x60, 320x240, 640x480, 1280x960; constructor defaults select 640x480 for both).
6. Create a repeatable calibration capture set with a checkerboard or planar target at a measured distance and multiple image positions. Save raw color/depth, libfreenect2 Registration outputs, camera parameters, timestamps and measured target corners.
7. Compare the original contract (depth pixel → color pixel) with libfreenect2 Registration (color remapped onto depth-camera grid). Do not call them equivalent unless reprojection measurements support it.
8. Decide the FaceShift RGBDFrame dimensions and plane relationship only after this test. Do not use arbitrary resize to force 512x424, 1920x1080 or 640x480 into agreement.
9. Keep Registration optional/separate until validated. Preserve the existing raw acquisition path.

## Active priority B — strengthen capture telemetry

1. Extend or run the capture diagnostic to report separate consecutive Color and Depth timestamp-gap histograms (min/median/mean/max and counts by gap), plus host arrival intervals.
2. Keep within-pair timestamp delta separate from consecutive-frame cadence; do not infer dropped frames from pair delta alone.
3. Record the exact command, build configuration, device serial, frame count, exit code and raw output in the technical log.

## Active priority C — native FaceShift plugin ABI (after geometry contract)

1. Resolve Qt 4.8.6 x64/MSVC plugin factory exports and exact FaceShift `SensorPlugin` / `SensorPluginInterface` method/vtable contract from original binary evidence.
2. Implement a separate plugin source tree and a minimal load/enumeration milestone before adding live frame delivery.
3. Implement sensor lifecycle, device ownership, worker startup/shutdown, paired frame delivery and buffer lifetime with explicit synchronization.
4. Build x64 against the exact runtime/Qt ABI. Do not change the original plugin or Release V1.0.
5. Test in this order: plugin load → sensor enumeration → RGB stream → depth stream → paired frames → sustained tracking. Save logs and failure stacks for each.

## Confirmed reverse-engineering anchors

- `FUN_18050b770`: constructs `fs::MSKinectSensor` and helper state.
- `FUN_18050b880`: initializes two resolution selectors to 2; selector 2 maps to 640x480 and allocates 2-byte/pixel and 4-byte/pixel buffers.
- `FUN_18050f000`: original Kinect v1 initialization and stream setup; observed stream selectors 4 and 1 must not be reused as libfreenect2 enums.
- `FUN_18050f3e0`: depth acquisition routine; `FUN_18050f2e0`: color acquisition routine (high-confidence identification from buffer consumers).
- `FUN_180510990`: pairs the two streams using timestamp/counter state and a tolerance; exact original timestamp units/tolerance semantics still need careful documentation.
- `FUN_180510d40`: consumes paired legacy buffers, independently converts depth uint16>>3 to float and color 4-byte BGRX/BGRA-like to RGB24, mirrors both planes horizontally, installs them at their independent dimensions, then calls `FUN_18051a3a0`.
- `FUN_18050fb20`: flag-gated startup calibration path; +0x60 Kinect v1 depth-to-color method and full Windows x64 call ABI are resolved from V19 Listing. It builds calibration correspondences and invokes `fs::SensorCalibration`; it is not proven to be per-frame registration.
- `FUN_18051a3a0`: generic FaceShift frame consumer; depth-enabled processing requires a valid depth pointer and consistent dimensions.

## Guardrails

- Never treat the original Kinect v1 packed-depth representation (`depth * 8` interpretation) as a Kinect v2 input format.
- Existing converter mirrors both planes horizontally and converts color to RGB24; V20 confirms the legacy FaceShift frame-construction path also mirrors both planes. Verify the consumer's coordinate convention before deciding whether the adapter's mirror is correct; never mirror twice.
- Existing pair conversion intentionally preserves independent plane dimensions. No geometric registration is currently performed in that stage.
- The 8-byte `BilinearMapEntry` layout is a recovered data-layout model, not proof of a complete calibration algorithm.
- Do not bypass FaceShift's invalid-depth assertion with dummy data or disabled checks.
- Do not report a milestone as complete without source, successful build, or reproducible runtime evidence.

## Progress estimate guardrail

Current planning estimate: **approximately 62% overall**, provisional and not a measured metric. Adapter acquisition, synchronization, format conversion, physical capture and Registration probes are partially implemented/tested. FaceShift plugin ABI bridge, FaceShift-loadable build, integration and tracking remain unverified. Change the estimate only when a concrete milestone changes.

## Session handoff

At the start of the next session:
1. Confirm branch `work/2026-11-29-remap-sync`.
2. Read this file, `PROGRESS.md`, `TECHNICAL_LOG.md`, `analysis/FACESHIFT_KINECT_V1_V2_GEOMETRY_BRIDGE.md`, `analysis/v19.txt`, and the current `analysis/ExportKinectMapperTransformV20.java`.
3. Resume at **Active priority A, step 2**: run V20, save `analysis/v20.txt`, and trace startup calibration-result storage/consumption plus the lens-remap map consumers.
4. Append findings to `TECHNICAL_LOG.md` and update this file after each substantial work batch.


## 2026-11-29 update — legacy mapper identified

The original virtual call at `FUN_18050fb20` +0x60 is identified as `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution` (Kinect SDK 1.8). V19 Listing fully resolves the Windows x64 ABI, including helper +0x2c color selector, +0x28 depth selector, depth X/Y/packed-depth stack arguments and pColorX/pColorY destinations. The success path mirrors both depth X and color X using width-1-X before further camera transforms.

**Interpretation update:** `FUN_18050f000` sets the calibration flag after sensor/stream initialization; `FUN_180510d40` calls `FUN_18050fb20` when set; `FUN_18050fb20` clears it. The function constructs a 5×5 grid at four depths, gathers depth-to-color correspondences and invokes `fs::SensorCalibration`. This is a one-shot startup calibration path, not proven normal per-frame registration. V20 should trace where the calibration result is consumed. Do not port Kinect v1 packed depth to Kinect v2.

Updated active geometry sequence:
1. [Resolved] V19 Listing confirms the +0x60 method, Windows x64 registers/stack arguments, selector roles and pColorX/pColorY destinations.
2. [Resolved] `FUN_18050f000` sets the startup calibration flag; `FUN_180510d40` calls `FUN_18050fb20` once when set; `FUN_18050fb20` clears it after fitting a `fs::SensorCalibration` object.
3. [Open] Run V20 and trace calibration-result storage/consumption plus the three camera lens-remap map consumers.
4. [Open] Confirm active runtime dimensions and final coordinate conventions after all camera transforms.
5. [Open] Run measured checkerboard/planar validation for libfreenect2 Registration.
6. [Open] Choose a FaceShift plane relationship only after geometric validation.


## 2026-11-29 update — separate camera lens-remap pipeline identified

Important distinction: `FUN_180526b40` and `BilinearMapEntry` describe a per-camera lens-distortion/undistortion remap table, not the Kinect v1 depth-to-color mapper at `FUN_18050fb20` +0x60. `FUN_18051b5b0` builds three per-frame-slot camera remap tables at offsets +0x1a0, +0x1c0 and +0x1e0 using separate CameraParameters objects. `FUN_180526df0` generates float source coordinates; `FUN_180523c70` normalizes pixel coordinates, applies a radial/tangential distortion formula and projects back to source pixels; `FUN_180526b40` converts those coordinates into clamped 2x2 bilinear entries whose four quantized weights are balanced to 128 (`0x80`), as corrected below.

Next: trace the three map consumers and prove RGB/depth/IR slot identity; resolve the exact weight scale/rounding constants. Keep this map-generation pipeline separate from depth-to-color registration and libfreenect2 Registration.


## 2026-11-29 correction — bilinear coefficient sum

The earlier note that `FUN_180526b40` balances four coefficients to 255 was incorrect. Re-reading the full function shows the residual is `(wTL - 0x80) + wTR + wBL + wBR`; the correction loop therefore targets a total of **128**. The scale and initial-rounding constants remain unresolved. This correction supersedes every 255 reference in earlier notes.


## 2026-11-29 update — mapper resolution table

`FUN_18050fb20` explicitly maps both resolution selectors to 80x60, 320x240, 640x480 or 1280x960. Helper offset `+0x28` is the depth selector and `+0x2c` is the color selector. V19 Listing confirms the complete stack ABI at 0x180510504: `[RSP+0x38]` points to colorX at `[RSP+0x78]`; `[RSP+0x40]` points to colorY at `[RSP+0x50]`. Depth X/Y and packed depth are at `[RSP+0x20]`, `[RSP+0x28]`, `[RSP+0x30]`.


## 2026-11-29 update — V19 Listing resolves mapper call ABI

`analysis/v19.txt` on `main` (blob `77aafe61ab0eb180c8c05454632c804a2786aec0`) contains the actual x64 Listing for `FUN_18050fb20`. At call `0x180510504`, RCX is the interface pointer, RDX receives color selector `config+0x2c`, R8D receives depth selector `config+0x28`, and R9D is null view area. Stack arguments are depth X at +0x20, depth Y at +0x28, packed depth at +0x30, pColorX at +0x38 (destination `[RSP+0x78]`) and pColorY at +0x40 (destination `[RSP+0x50]`). Negative HRESULT skips the success path.

The visible success path mirrors both depth X and returned color X using width-1-X, leaves Y unmirrored at that step, then applies an inverse 3x3 camera transform and additional vector transforms. Exact final output coordinates remain to be traced.


## 2026-11-29 update — V21 confirms active three-map lens remapping

V21 is committed as `analysis/V21.txt` (blob `9259dfc63f995dd4e355d7a952d118ddd3eefd2b`). `FUN_18051b5b0` builds three per-slot maps at `+0x1a0/+0x1c0/+0x1e0` from distinct CameraParameters objects (`+0x90/+0xd0/+0x110`). `FUN_18051a3a0` passes those maps to three distinct processing functions (`FUN_180514de0`, `FUN_180515280`, `FUN_180515030` respectively by map offset). The maps therefore participate in the normal frame path, not just initialization. Exact RGB/depth/IR identity and calibration-solver relationship remain unknown. Bilinear weights are balanced to 128.

### Next action: V22 consumer-focused export
1. Decompile `FUN_180514de0`, `FUN_180515030`, `FUN_180515280`, and `FUN_180524f90`; export their callers/xrefs and nearby relevant helpers.
2. Request full decompilation of `FUN_18051a3a0` and the calibration state getter/setter or fields used by its callees.
3. Trace the actual image-plane inputs, dimensions, formats, output destinations and whether each routine samples through the 8-byte bilinear map.
4. Establish which of the three map/camera branches corresponds to each stream; do not label them RGB/depth/IR until evidence identifies them.
5. Determine whether `fs::SensorCalibration` output feeds the three CameraParameters objects. Keep this separate from lens-distortion map generation until proven.
6. Only after those answers, define the Kinect v2 remap/Registration equivalence test and update adapter behavior if justified.

Do not change the adapter, progress estimate or test claims from this reverse-engineering result alone. No V21-driven build or runtime test was performed.


V22 script is now committed at `analysis/ExportFaceShiftFrameConsumerV22.java` (commit `364541163322937625a1bac46b3a310fea4c6e90`). Run this script in Ghidra against `fs-1_MSKinectSensorPlugin.dll`, save its complete output as `analysis/V22.txt`, then commit and push that output. Do not run an older V21 copy.
