# GitHub continuation checkpoint — 2026-12-01

Branch: `work/2026-11-29-remap-sync`
Repository: `Dean999asdf/coso-pseudo`
Scope: read-only reconciliation of the current project plan, stored Ghidra output, and adapter source. No source code, DLL, build output, or installed file was changed.

## 1. Authoritative project direction

The current `NEXT_STEPS.md` selects the native route:

`Kinect v2 → libfreenect2 → native FaceShift sensor plugin`

It explicitly marks OpenNI2 and Unity out of scope. The OpenNI2 logging investigation is useful historical evidence, but it does not change this architecture decision or establish a FaceShift Studio root cause.

The user's recent observation that the OpenNI2 depth image looks good is a valid reason to preserve that experiment as a fallback/reference. It is not evidence that the current native implementation is complete, nor does it automatically supersede the checked-in project direction. Any formal architecture change should be recorded explicitly before implementation work switches.

## 2. Existing adapter source inspected

Read directly from this branch:

- `adapter/Libfreenect2Capture.hpp`
- `adapter/FramePairSynchronizer.hpp`
- `adapter/FaceShiftPlaneConverter.hpp`
- `adapter/FaceShiftRgbdPlanes.hpp`
- `adapter/tests/FaceShiftPlaneConverterTests.cpp`
- `adapter/tests/FaceShiftRgbdPlanesTests.cpp`
- `adapter/CMakeLists.txt`

Confirmed source-level scope:

- Acquisition opens libfreenect2, listens for Color+Depth, copies frames into owned storage, unwraps timestamps and pairs them.
- The conversion stage creates FaceShift-style float depth and RGB24 color planes, applying the recovered horizontal mirror convention.
- The pair conversion deliberately preserves independent plane dimensions; it does not perform geometric registration or arbitrary resize.
- The code is an ABI-independent adapter/probe layer, not a FaceShift Qt plugin. No plugin load, sensor enumeration inside FaceShift, or tracking milestone is established by these files.

No code defect was established in this read-only pass. In particular, do not change the mirror or depth normalization based on appearance alone.

## 3. V20 Ghidra output reconciliation

Files present on the branch:

- `analysis/ExportKinectMapperTransformV20.java`
- `analysis/v20.txt`

The V20 script requests 34 functions plus a mapper callsite range and constants. The stored `analysis/v20.txt` ends with the script's “V20 COMPLETE; unique functions=34” footer, but the captured text contains only two explicit `FUNCTION REQUEST` headings (for `FUN_180522e80` and `FUN_180510d40`) plus the mapper callsite range and constants. The stored output is therefore not a complete transcript of the requested function dump, despite the completion footer.

The mapper callsite range does preserve useful evidence at `0x180510504`: the virtual call through interface offset `+0x60`, the selector arguments from helper offsets `+0x2c` and `+0x28`, depth X/Y, packed depth, and output coordinate pointers. This agrees with the existing V19 analysis. It does not by itself resolve where the calibration result is stored/consumed or the three lens-remap map consumers.

The existing `NEXT_STEPS.md` still says to run V20 and save `analysis/v20.txt`. That step is stale: a V20 output file exists, but its captured content is incomplete. The correct follow-up is a narrowly scoped export that writes directly to a file or splits the requested function groups into smaller batches, rather than asking the user to paste a large console transcript.

## 4. Runtime evidence retained

The existing registration probe report records 120/120 Color+Depth pairs processed using libfreenect2 Registration, with 512x424 undistorted depth and registered color. It also records packet warnings and explicitly does not claim geometric accuracy or FaceShift equivalence.

This remains a validated diagnostic baseline, not approval to replace the original FaceShift geometry path.

## 5. Recommended next action

Do not resume broad OpenNI2 source audits or change installed DLLs.

For the native route, the next useful engineering task is to repair the V20 evidence-export workflow so the calibration-result storage/consumption and lens-remap consumers can be inspected without repeated manual copy/paste. Keep geometry validation ahead of plugin ABI implementation, as already specified in `NEXT_STEPS.md`.

No source, adapter behavior, DLL, build, or runtime state was changed in this checkpoint.
