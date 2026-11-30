# V23 findings — frame remap construction

Date: 2026-11-29  
Source: `analysis/v23.txt` (blob `9f73a9ab1db6ab36d7906271049730baed91a7a6`)

## Export integrity

The file ends with `===== V23 COMPLETE =====`, but the captured text is not a complete export:
- It starts in the middle of a decompilation (first visible text is `ined8 uStack_100;`); the V23 START marker and the beginning of the first function are absent.
- The requested sections for `FUN_180514de0`, `FUN_180515030`, `FUN_180515280`, `FUN_18051a3a0`, and startup-calibration functions `FUN_18050fb20`, `FUN_18050f1f0`, `FUN_180507fd0`, `FUN_1805071b0`, `FUN_18050b0a0`, `FUN_180509b40` are not present in the captured file.
- Therefore the terminal COMPLETE marker alone does not establish that all requested sections were successfully exported. V24 should export only the missing targets in a smaller batch.

## Confirmed from the available V23 content

### 1. Three independently updated remap maps

`FUN_18051b5b0` iterates frame slots with stride `0x210` and conditionally rebuilds three maps at slot offsets:
- `+0x1a0`, from CameraParameters state at `param_1+0x90`
- `+0x1c0`, from CameraParameters state at `param_1+0xd0`
- `+0x1e0`, from CameraParameters state at `param_1+0x110`

The three branches have independent update flags (byte states read at `+0x150`, `+0x170`, and `+0x190`) and each passes a corresponding synchronized scalar from `FUN_180521bb0` into `FUN_180526a80`. The byte/scalar meanings are not established; do not label them as stream identities or calibration states yet.

When a state byte is false, the function takes a CameraParameters object from the frame slot; when true, it copies a CameraParameters object from the corresponding state structure. This is evidence of two parameter-source paths for each map, not proof of their upstream origin.

### 2. Exact remap generation pipeline

`FUN_180526a80` calls:
1. `FUN_180525310` to initialize a temporary map/container,
2. `FUN_180526df0` to generate floating-point source coordinates,
3. `FUN_180526b40` to quantize those coordinates into 8-byte entries.

`FUN_180526df0`:
- Copies CameraParameters and applies `FUN_1805266c0` with a scale argument.
- Initializes an output grid using dimensions from the CameraParameters.
- Iterates every destination pixel.
- Builds pixel-center coordinates (the helper receives an offset of 0.5 and a -0.5 term), calls `FUN_180523c70`, and stores the resulting source x/y floats.

`FUN_180523c70` composes:
- `FUN_180525d90`: parameter-space normalization,
- `FUN_180523ce0`: distortion,
- `FUN_180525d50`: reprojection.

This reinforces that the maps are camera lens-remap tables generated from CameraParameters, not direct depth-to-color correspondence tables.

### 3. Quantized map entry

`FUN_180526b40` confirms:
- output map dimensions copied from the temporary coordinate grid;
- each output entry is 8 bytes;
- source x0/y0 are clamped to valid 2x2 neighborhoods and stored as int16 at offsets +0/+2;
- four bilinear weights are stored at +4..+7;
- weights are rounded/adjusted so their byte sum is exactly 0x80 (128).

The previous field interpretation remains valid:
- +0: source x0 int16
- +2: source y0 int16
- +4: top-left
- +5: top-right
- +6: bottom-left
- +7: bottom-right

### 4. Parameter scaling

`FUN_1805266c0` adjusts selected CameraParameters fields:
- scales fields at +0x10 and +0x20;
- adjusts principal-point-like float fields at +0x18 and +0x24 around a half-pixel offset before/after scaling;
- scales integer dimensions at +0x08 and +0x0c with rounding.

This is consistent with resolution/scale adaptation, but the precise semantic names of every field should be checked against the full CameraParameters layout before assigning them.

### 5. Synchronized state accessors

`FUN_180521bb0` takes a mutex, reads one float through a pointer at object offset +0x18, then unlocks.  
`FUN_180521c80` similarly reads one byte.  
These are synchronized accessors; their values' meanings remain unknown.

## What remains unresolved

- The three maps still cannot be assigned to RGB, depth, or IR.
- The three consumers `FUN_180514de0`, `FUN_180515030`, `FUN_180515280` were not captured, so map application behavior is not yet confirmed from V23 itself.
- The consumer dispatcher `FUN_18051a3a0` was not captured, so map-to-consumer pairing is not re-established in this export.
- No evidence yet connects startup `fs::SensorCalibration` output to the three CameraParameters states.
- No new claim is made about Kinect v2 compatibility or plugin readiness.

## Next action

Run `analysis/ExportFaceShiftFrameConsumerV24.java`. It exports only the four missing consumer/dispatcher functions and the six calibration functions, with larger per-function timeouts and smaller independent sections. If any target reports `<NO FUNCTION DEFINED>` or decompilation unavailable, preserve that exact diagnostic and export that target alone.
