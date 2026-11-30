# FaceShift Kinect v1 → Kinect v2 geometry bridge

Date: 2026-11-29
Branch: `work/2026-11-29-remap-sync`
Status: implementation checkpoint; analysis report only (no adapter behavior changed)

## Confirmed original-plugin path

The original `MSKinectSensorPlugin.dll` is a Kinect v1 implementation, not a Kinect v2 implementation.

- `FUN_18050b770` constructs `fs::MSKinectSensor` and allocates/initializes its 0x68-byte helper object.
- `FUN_18050b880` initializes both resolution selectors to value 2. The selector mapping recorded in the Ghidra analysis is 2 => 640x480.
- `FUN_18050f000` calls `NuiInitialize`, opens two streams using observed stream-kind constants 4 and 1, and passes selector 2 for both. Keep the numeric stream-kind values as raw observations; do not reuse them as libfreenect2 enums.
- `FUN_18050fb20` iterates depth samples and prepares depth-pixel X/Y, a depth argument multiplied by 8, and output color-pixel coordinates. It then calls the device/interface virtual method at byte offset +0x60 to obtain depth-to-color correspondence.
- The virtual target at +0x60 has not yet been assigned a confirmed symbol/prototype in this record.

### Interpretation of the depth * 8 argument

The original frame builder `FUN_180510d40` reads 16-bit depth samples and shifts them right by 3 before storing float depth values. The later multiplication by 8 in `FUN_18050fb20` is consistent with reconstructing the packed Kinect v1 NUI depth sample expected by the legacy coordinate-mapping API (depth bits with the low player-index bits cleared).

This is a strong cross-function interpretation, not a confirmed identification of the +0x60 method. Do not implement the Kinect v1 packed-depth representation in the Kinect v2 path.

## Kinect v2 runtime baseline already passed

The user's Windows/MSVC tests against physical Kinect v2 serial `007406443747` are recorded in the project technical log:

- libfreenect2 capture probe: 600 complete Color+Depth pairs, status 0, no incomplete maps/timeouts.
- Raw depth: 512x424 Float millimeters.
- Raw color: 1920x1080 BGRX/RGBX.
- Timestamp telemetry: host mean pair-arrival interval 66.78 ms; device timestamp gaps mean 534.22 ticks. Correlation supports 0.125 ms/tick. Keep thresholds in raw ticks.
- Registration probe: 120/120 pairs processed with factory IR/depth and color camera parameters.
- Registration outputs: undistorted depth 512x424 Float and registered color 512x424 BGRX.
- These tests establish that capture and libfreenect2 Registration execute on the actual SDK/device. They do not establish FaceShift geometric equivalence.

## Adapter source state

The active work branch contains:
- `adapter/Libfreenect2Capture.hpp`: RAII acquisition, frame validation/copy, shared timestamp unwrapping and pairing.
- `adapter/FaceShiftPlaneConverter.hpp` and `FaceShiftRgbdPlanes.hpp`: float-depth and RGB24 conversion, legacy horizontal mirroring; currently preserve independent source dimensions.
- `adapter/FaceShiftBilinearMapEntry.hpp`: recovered 8-byte remap-entry layout model.
- CMake/CTest tests, SDK compile probe, live capture probe and registration probe.

The acquisition and registration probes are diagnostics, not a FaceShift-loadable Qt plugin. No FaceShift plugin ABI implementation/load or tracking test is confirmed.

## Geometry decision

Do not substitute a generic resize for `FUN_18050fb20`.

The old plugin's mapping direction is depth pixel → color pixel, using a Kinect v1 device mapper and a packed depth argument. libfreenect2 Registration instead provides a calibrated transform that maps color onto the depth-camera grid (registered color at depth resolution), with factory camera parameters.

The two APIs are not interchangeable by name alone. The v2 adapter should use the v2 IR/depth and color calibration, and should keep raw planes available until the coordinate convention is validated.

## Next engineering steps

1. Recover/confirm the exact +0x60 target and its full argument contract from the original binary's interface vtable or call target. Do not guess its symbol.
2. Record the original output image dimensions and coordinate conventions around `FUN_18050fb20`: selected resolution, pixel-center offsets, mirror/rotation, clipping and invalid-depth behavior.
3. Build a geometry comparison harness that uses a fixed checkerboard/planar target at a measured distance. Compare the v2 Registration result with an explicitly defined depth-grid/color-grid transform; nonzero-pixel counts and checksums alone are not geometric validation.
4. Decide whether FaceShift's downstream `RGBDFrame` should receive registered color on the depth grid or a remapped 640x480 pair. Only then add the geometry stage to `Libfreenect2Capture`; keep the existing raw capture path unchanged.
5. After geometry is validated, continue the Qt 4.8.6 plugin ABI work (factory exports, plugin interface vtables, sensor registration/lifecycle, frame delivery).

## Safety and scope

- No changes to original binaries, `coso.pseudo`, `fs-1_MSKinectSensorPlugin.dll.c`, or Release V1.0.
- No production adapter code changed in this checkpoint.
- Confirmed facts, strong interpretations and open questions are explicitly separated above.


## 2026-11-29 addendum — virtual mapper identified

The virtual method at `FUN_18050fb20` +0x60 is identified with high confidence as Kinect v1 SDK `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution`. Microsoft Learn lists the depth-to-color mapping method; an independent binding signature places it at vtable index 12 (12 × 8 = 0x60) and specifies arguments: color resolution, depth resolution, view area, depth X/Y, packed depth, output color X/Y.

The V19 x64 Listing now confirms the complete call ABI; see the addendum below. Helper +0x2c is color resolution, +0x28 is depth resolution; stack arguments include depth X, depth Y, packed depth, pColorX and pColorY.

This closes the method-identity question, not the full ABI callsite audit. The Kinect v1 packed-depth convention is not a Kinect v2 input rule. The v2 Registration path remains unvalidated for equivalence.


## 2026-11-29 addendum — bilinear map semantics clarified

The 8-byte entry created by `FUN_180526b40` belongs to a distinct camera lens-distortion/remap pipeline, not to the depth-to-color coordinate mapper at `FUN_18050fb20` +0x60.

The pipeline is:
`FUN_18051b5b0` → `FUN_180526a80` → `FUN_180526df0` → `FUN_180523c70` → `FUN_180526b40`.

`FUN_180523c70` composes normalization (`FUN_180525d90`), a radial/tangential distortion transform (`FUN_180523ce0`), and pixel reprojection (`FUN_180525d50`). `FUN_180526b40` clamps source x0/y0 to leave a 2x2 neighborhood and writes four bilinear weights into offsets +4..+7, with balancing so the 8-bit weights sum to 128 (`0x80`), as corrected below. The table stores one source neighborhood per destination map pixel.

`FUN_18051b5b0` creates three separate map outputs per frame slot at +0x1a0, +0x1c0 and +0x1e0. They likely correspond to RGB/depth/IR paths, but exact mapping still requires consumer/setting tracing. This is a lens-remap/undistortion mechanism; it must not be mistaken for Kinect v1 depth-to-color registration or libfreenect2 Registration.


## 2026-11-29 correction — coefficient normalization is 128, not 255

A direct re-read of the complete `FUN_180526b40` body in `coso.pseudo.part-048` corrects the earlier 255 claim. Its correction residual is `(wTL - 0x80) + wTR + wBL + wBR`; it increments/decrements eligible coefficients until this becomes zero. Thus the intended coefficient total is **128**. The scale and rounding-offset globals (`DAT_1805ce9c0`, `DAT_1805cbb40`, `DAT_1805cbb30`) are still unresolved and must not be guessed.


## 2026-11-29 addendum — original mapper resolution selectors

A full read of `FUN_18050fb20` in `coso.pseudo.part-047`, confirmed by V19 Listing, shows helper offset `+0x28` selects depth resolution and `+0x2c` selects color resolution. Each selector maps 0→80x60, 1→320x240, 2→640x480 and 3→1280x960. The selector value 2 observed during initialization therefore means 640x480 for both streams in that configuration.

The V19 Listing now confirms the Windows x64 call layout: RCX=this, RDX=color selector from +0x2c, R8D=depth selector from +0x28, R9D=null view area; stack +0x20=depth X, +0x28=depth Y, +0x30=packed depth, +0x38=pColorX (destination [RSP+0x78]), +0x40=pColorY (destination [RSP+0x50]). The success path mirrors depth X and returned color X as width-1-X, leaves Y unmirrored at that step, then applies an inverse 3x3 camera transform and additional vector transforms.


## 2026-11-29 addendum — V19 callsite Listing confirmation

Primary evidence: `analysis/v19.txt` on `main`, blob SHA `77aafe61ab0eb180c8c05454632c804a2786aec0`, callsite `0x180510504`. This confirms the complete Windows x64 argument layout: RCX interface pointer; RDX color selector from helper +0x2c; R8D depth selector from +0x28; R9D null view area; stack +0x20 depth X, +0x28 depth Y, +0x30 packed depth (`rounded depth sample << 3`), +0x38 pColorX pointing to `[RSP+0x78]`, and +0x40 pColorY pointing to `[RSP+0x50]`.

The input point record is rounded sign-aware: depth X comes from its third float, depth Y from its second float, and packed depth from its first float shifted left by three. On success, both depth X and returned color X are mirrored using their respective width minus one; Y is not inverted in this immediate step. The coordinates then enter an inverse 3x3 camera transform and further vector transforms. Final clipping/output convention still needs tracing.


## 2026-11-29 addendum — legacy mapper is a conditional calibration operation

Cross-function analysis of `FUN_180510d40` and `FUN_18050fb20` changes the interpretation of the old mapper path. `FUN_180510d40` calls `FUN_18050fb20` only if byte `[param_1+0x2a0+0x64]` is set; `FUN_18050fb20` clears that byte before returning. `FUN_180510d40` then continues with `FUN_180510990` stream synchronization and the generic frame path. Thus the +0x60 Kinect v1 mapper is part of a flag-gated calibration/update routine, not proven to be the normal per-frame RGB/depth registration algorithm.

`FUN_18050fb20` builds a 5×5 image-plane grid (indices -2..+2) and adds points at four fixed depths (600, 800, 1000, 1200). It maps these calibration points to color pixels, transforms the points using an inverse 3×3 camera matrix and vector helpers, then calls `FUN_18050f1f0` with calibration mask `0x305`. `FUN_18050f1f0` constructs `fs::SensorCalibration` and invokes the solver path (`FUN_180507fd0`, argument `0xfa`). Exact flag producer and solver parameter meaning remain open.

**Porting consequence:** do not implement the Kinect v1 mapper as a full-frame Kinect v2 registration stage. Determine whether FaceShift actually requests this calibration operation and which calibration outputs the generic frame consumer uses. Treat libfreenect2 Registration as a separate Kinect v2 geometry path.


## 2026-11-29 addendum — startup trigger for calibration resolved

`FUN_18050f000` sets helper byte `[param_1+0x2a0+0x64]` to 1 after the Kinect v1 sensor and both image streams initialize successfully. `FUN_180510d40` checks this byte and calls `FUN_18050fb20`; the latter clears the same byte at exit. The +0x60 mapper and 5×5×4 point-calibration operation are therefore a one-shot startup calibration after sensor initialization, not a calibration request from an unknown external caller and not normal per-frame registration. The remaining question is where the resulting `fs::SensorCalibration` state is stored and consumed by subsequent RGB-D processing.


## 2026-11-29 addendum — normal RGB-D plane construction recovered from V20 Listing

The Listing for `FUN_180510d40` shows the normal frame path after optional one-shot startup calibration and stream pairing:

- Depth: helper buffer `+0x30`, dimensions from depth descriptor `+0x98/+0x9c`; read uint16, shift right 3, convert to float, write at horizontal destination index `width-1-x`, then install with `FUN_180524190`.
- Color: helper buffer `+0x38`, dimensions from color descriptor `+0x10/+0x14`; read four bytes, write source [2],[1],[0] to RGB destination [0],[1],[2], discard byte [3], write at `width-1-x`, then install with `FUN_180525a80`.
- Both planes retain their own dimensions; no resize or per-pixel call to the Kinect v1 depth-to-color mapper is visible in this frame-construction function.
- Finally it calls `FUN_18051a3a0` with argument 3.

**Important:** the legacy `>>3` is Kinect v1 packed NUI depth handling, not applicable to libfreenect2 Float-mm depth. The existing adapter's output *types* (Float depth and RGB24) match the broad shape, but mirroring and downstream geometry still require verification. The generic consumer or its callees may still use calibration/lens maps; their behavior is not resolved by this function alone.


## 2026-11-29 addendum — V21 proves lens-remap maps are consumed per frame

V21 (`analysis/V21.txt`) establishes that the three lens-remap maps generated by `FUN_18051b5b0` are actively passed into the normal frame consumer `FUN_18051a3a0`:

| Map storage (per slot) | Consumer called from `FUN_18051a3a0` | CameraParameters root |
|---|---|---|
| `+0x1a0` | `FUN_180514de0` | `param_1+0x90` |
| `+0x1c0` | `FUN_180515280` | `param_1+0xd0` |
| `+0x1e0` | `FUN_180515030` | `param_1+0x110` |

The builder generates source coordinates for each destination map pixel using camera normalization, distortion and reprojection, then packs the result into 8-byte bilinear entries (int16 source x/y plus four coefficients balanced to 128). This is camera lens-distortion correction, not proof of depth-to-color registration.

The three stream identities (RGB/depth/IR), exact consumer sampling behavior and the relationship between startup `fs::SensorCalibration` output and these CameraParameters are still unproven. V22 must decompile the three consumers, `FUN_180524f90`, and the full frame consumer/calibration state path before selecting the Kinect v2 equivalent. No adapter changes or new tests were made from V21.
