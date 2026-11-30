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
- Original FaceShift mapping path is Kinect v1 depth-pixel → color-pixel. Its virtual target at interface offset +0x60 and exact geometry contract remain unresolved.

These results validate adapter components and hardware probes only. **They do not validate a FaceShift-loadable plugin.**

## Progress estimate

**Approximately 62% overall — provisional engineering estimate, not a measured metric.**

| Area | Status |
|---|---:|
| Original FaceShift architecture / RGB-D consumer reverse engineering | ~85% |
| Capture, synchronization and pixel-plane adapter components | ~80% |
| Kinect v2 physical acquisition and Registration probes | Passed at probe level |
| Geometry equivalence / calibrated mapping | In progress; not validated |
| FaceShift Qt 4.8.6 plugin ABI bridge | Not yet confirmed complete |
| FaceShift-loadable build and sensor enumeration | Not verified |
| FaceShift RGB/depth delivery and sustained tracking | Not verified |

Do not describe the plugin as built, loaded, integrated, or tracking. No production FaceShift ABI bridge or end-to-end integration pass is confirmed.

## Next milestone

Resolve the geometry contract before connecting registration output to FaceShift:
1. Identify the exact original virtual +0x60 mapper target/prototype.
2. Recover original coordinate conventions and output dimensions.
3. Capture a checkerboard/planar calibration dataset with known distance and image positions.
4. Compare depth-to-color mapping against libfreenect2 Registration using measured reprojection error.
5. Only then choose registered depth-grid color or another explicitly calibrated output contract.

After geometry: implement and validate the Qt 4.8.6 plugin ABI, then test plugin load, enumeration, RGB, depth, paired frames and sustained tracking.

## Recordkeeping

- `TECHNICAL_LOG.md`: chronological evidence, tool/source, observation, confidence and falsification test.
- `NEXT_STEPS.md`: authoritative ordered task list.
- `analysis/FACESHIFT_KINECT_V1_V2_GEOMETRY_BRIDGE.md`: detailed geometry checkpoint.
- Update progress only when a concrete milestone changes. Preserve all historical evidence and clearly mark hypotheses.
