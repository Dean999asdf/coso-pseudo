# V22 analysis — findings and limitations

Branch: `work/2026-11-29-remap-sync`
Source: `analysis/v22.txt` (blob `b82c6e7fcd70ae5ca73195a14fea30c1f46fa006`)

## Confirmed from the available V22 text

1. `FUN_18051b5b0` iterates frame slots whose records have stride `0x210`. It conditionally rebuilds three lens-remap maps at record offsets `+0x1a0`, `+0x1c0`, and `+0x1e0`.
2. The three map-generation paths use distinct camera-parameter state rooted at object offsets `param_1+0x90`, `param_1+0xd0`, and `param_1+0x110`. The calls to `FUN_180521bb0` retrieve a synchronized 32-bit state/flag; `FUN_180521c80` retrieves a synchronized byte flag. Their meaning is not established by this export.
3. The parameter structures are copied/converted between double and float representations by helpers including `FUN_18050b0a0`, `FUN_180523ab0`, and `FUN_18050b320`. Those helpers copy fields; they do not establish calibration provenance.
4. `FUN_1805266c0` scales camera-parameter values and rounds integer-valued fields. It is called by the three map consumers and by map generation. This is consistent with adapting camera parameters for image resolution/scale, but the exact semantic fields still require structure definitions/call-site context.
5. `FUN_180509b40` applies selected groups of values from an input array to fields in a parameter object according to a bitmask. It also constructs matrix-like objects for one flagged group. This helper alone does not prove that Kinect startup calibration writes the three camera parameter objects.

## Important limitation

The uploaded `analysis/v22.txt` begins in the middle of a decompilation (the first visible text starts mid-block) and does not contain the requested decompilation sections for the three consumers, `FUN_18051a3a0`, or the startup calibration routines. Some addresses appear only in trailing xref lists. Therefore V22 is a partial/truncated export, not enough to identify the three stream identities or prove a calibration-to-CameraParameters data flow.

Do not infer that the maps correspond to RGB/depth/IR in any particular order. Do not port the Kinect v1 calibration or packed-depth path to Kinect v2 on this evidence.

## Next

Run `analysis/ExportFaceShiftFrameConsumerV23.java` in Ghidra. It exports each consumer and the calibration entry points separately with bounded listings and xrefs, avoiding one oversized combined output. Save the outputs as separate files under `analysis/V23/` or concatenate only after verifying the beginning and end markers are present.
