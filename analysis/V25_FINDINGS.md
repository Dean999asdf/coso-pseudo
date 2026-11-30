# V25 findings — FaceShift frame consumers and calibration

Date: 2026-11-29
Repository branch: `work/2026-11-29-remap-sync`
Source export: `analysis/v25`
Source blob SHA: `dfb75fd8370d98b294e8b42f6856a03d48542541`
Export integrity: verified `V25 START`, all 10 requested function BEGIN/END pairs, and `V25 COMPLETE`. 6,188 lines / 209,193 characters. This is the first complete retained export of this target set; earlier V22–V24 exports were truncated or incomplete.

## 1. Dispatcher now confirms the three map-to-consumer paths

`FUN_18051a3a0` is the dispatcher that selects and invokes the three consumers. It retrieves three distinct stream-like objects and their corresponding CameraParameters/flags:

| Consumer | Stream accessor | CameraParameters scale state | synchronized enable/flag |
|---|---|---|---|
| `FUN_180514de0` | `FUN_180524ea0(*param_2)` | `param_1 + 0x90` | `param_1 + 0x150` |
| `FUN_180515030` | `FUN_180524120(*param_2)` | `param_1 + 0x110` | `param_1 + 0x190` (400 decimal) |
| `FUN_180515280` | `FUN_180524130(*param_2)` | `param_1 + 0xd0` | `param_1 + 0x170` |

Each path is guarded by a distinct virtual availability check on the input object: vtable byte offsets `+0x48`, `+0xf0`, and `+0x08`, respectively. The dispatcher then obtains the associated stream object, copies it through `FUN_18050b000`, reads the synchronized scale and enable values, and invokes its matching consumer.

This closes the prior gap about whether the three maps/consumers are distinct runtime paths. It does **not** yet justify assigning those paths to RGB, depth, or IR by name. The vtable slots and helper accessors still need semantic identification.

## 2. What the three consumers do

All three consumers share the same broad control flow, with type-specific helpers:

- Check that the relevant stream/helper is available.
- Apply a scale/resolution adjustment to its CameraParameters using `FUN_1805266c0`.
- Detect dimension changes or a forced rebuild.
- Handle a crop/ROI condition through `FUN_180525c60`.
- Create/update the target image or plane wrapper.
- Rebuild output storage when dimensions change; otherwise update existing storage.
- Call a distinct stream-specific processing routine and install/update the result.

Distinct helper families are visible:

- `180514de0`: `FUN_180515650`, `FUN_180527470`, `FUN_1805149f0`, `FUN_180525a80`.
- `180515030`: `FUN_180515560`, `FUN_1805271d0`, `FUN_180514800`, `FUN_180525a60`.
- `180515280`: `FUN_180515740`, `FUN_180527650`, `FUN_180514bf0`, `FUN_180524190`.

The consumers are not themselves the lens-map generator: they consume stream data through their own helper pipelines. Exact pixel math and stream identities remain unresolved pending semantic analysis of the helper families.

## 3. Dispatcher frame lifecycle

The dispatcher also:
- Samples source and host timing through virtual methods and feeds `fs::GlobalClockSynchronizer::add_time_sample`.
- Reads synchronized boolean states for the three stream paths.
- Maintains per-frame-slot state using a `0x210` stride.
- Copies three `fs::CameraParameters<float>` structures from the active frame slot and scales them with the three synchronized scalar states at `+0xd0`, `+0x90`, and `+0x110`.
- Calls the three consumers conditionally.
- Runs additional per-frame processing, records state/flags, and advances the slot counter; when it reaches its configured boundary it calls `FUN_18051b190`.

This supports the existing conclusion that the lens-remap maps are part of normal frame processing, not dead calibration metadata. The exact relationship between each consumer and the previously observed map offsets (+0x1a0/+0x1c0/+0x1e0) should still be kept tied to the existing slot analysis, not guessed from function ordering alone.

## 4. Startup calibration path: stronger evidence, but do not overstate it

`FUN_18050fb20` is a substantial calibration/setup routine. The export confirms:

- It is guarded by two state bytes at offsets `+0x6c` and `+0x6d` in the associated state object.
- It selects image dimensions from two independent resolution selectors. Supported selector values map to 80x60, 320x240, 640x480, and 1280x960.
- It initializes a `fs::CameraParameters`-like structure, including dimensions, scale terms, focal-length-like values and principal-point-like values.
- It constructs a set of 2D correspondence samples in a loop and passes the resulting data to `FUN_18050f1f0`.
- At the end it clears a state byte at offset `+100` in the associated sensor/state object.

`FUN_18050f1f0` wraps the calibration operation: it initializes a calibration object with `FUN_18050b9a0`, supplies the camera-parameter destination through `FUN_180510a60`, configures it through `FUN_180510820`, calls `FUN_180507fd0` with a fixed iteration/parameter set, then calls `FUN_180509910` to transfer/update the result and cleans up.

`FUN_180507fd0` is a substantial numerical optimization routine. It allocates multiple working arrays, repeatedly evaluates a residual/error function through a virtual interface, computes finite-difference-like derivatives, and updates candidate values. It is not merely copying calibration metadata.

Important limitation: this export does not yet prove that the resulting calibration output is copied into all three dispatcher CameraParameters states at `+0x90`, `+0xd0`, and `+0x110`. The dispatcher consumes three independently synchronized parameter states, while the startup routine visibly prepares and passes a particular camera-parameter object into the calibration wrapper. The exact propagation chain remains to be traced.

## 5. Structure-copy and masked parameter update

- `FUN_18050b0a0` constructs/copies a complete `fs::CameraParameters<double>` object: vtable plus fields from offsets +0x08 through +0xb0. This is a fieldwise copy, not a calibration computation.
- `FUN_180509b40` updates selected CameraParameters fields based on a bitmask. It writes groups of scalar values, 2x2/4-value groups, a 3x3 matrix assembled via `FUN_180530860`/`FUN_1805375e0`/`FUN_18050c590`, and a final three-value group. It is a selective parameter-transfer/update helper; the meaning of every mask bit and source array layout still needs a caller-level mapping.
- `FUN_1805071b0` constructs a helper from `param_1 + 0x68`, obtains an object via `FUN_1805070a0`, and passes it with another object to `FUN_180523b90`. Its role is ancillary in this export; do not label it as the calibration result path without further xrefs.

## 6. Implications for the Kinect v2 adapter

Confirmed reusable concepts:
- Keep three logically distinct image/stream processing paths rather than assuming one universal remap.
- Keep each stream's dimensions and CameraParameters independent.
- Treat scale/resolution changes as a reason to rebuild output storage and mapping state.
- Keep frame synchronization and camera-parameter synchronization separate.
- Do not port Kinect v1 packed-depth bit shifts or Kinect v1 depth-to-color mapping into the Kinect v2 path.

Not yet justified:
- Assigning the three consumers to RGB/depth/IR by name.
- Treating FaceShift's three lens maps as a depth-to-color registration map.
- Assuming libfreenect2 Registration output is a drop-in replacement for any one of these three streams.
- Claiming the startup calibration result is already wired into all three CameraParameters states.
- Claiming FaceShift load/enumeration, ABI compatibility, frame delivery, or tracking end-to-end.

## 7. Next work — minimize further Ghidra exports

Do not generate another broad export. Use the V25 source already in GitHub to inspect only the helper functions needed to settle semantic mapping:

1. Compare `FUN_180524ea0`, `FUN_180524120`, `FUN_180524130` and their xrefs to identify the three stream types.
2. Inspect `FUN_180527470`, `FUN_1805271d0`, `FUN_180527650` and the paired `FUN_1805149f0`, `FUN_180514800`, `FUN_180514bf0` to establish pixel operations and input/output formats.
3. Trace callers and destinations of `FUN_180509910` plus the state-object layout to determine where startup calibration results propagate.
4. Only after those mappings, decide which libfreenect2 buffers/Registration outputs feed each FaceShift path.

No additional user upload is required for the analysis already completed. Future extraction should be limited to these unresolved helpers and preferably appended to one consolidated record.


## 8. V25 follow-up: stronger stream identity mapping (2026-11-30)

A focused re-read of the complete V25 decompilations, especially FUN_18051a3a0 and its three consumers, allows two stream identities to be assigned with substantially stronger evidence:

| Consumer | Accessor | Output/install helper | Current identification | Evidence / confidence |
|---|---|---|---|---|
| FUN_180514de0 | FUN_180524ea0 | FUN_180525a80 | Color/RGB path | Strong. This matches the independently established V20 color path, where the color source is converted/copied into the image plane through FUN_180525a80. The V25 dispatcher gates it with vtable byte offset +0x48. |
| FUN_180515030 | FUN_180524120 | FUN_180525a60 | IR / remaining image path, provisional | Not yet proven. It is the only remaining image consumer; do not lock the semantic label until its source accessor and pixel operation are inspected. Dispatcher gate is vtable byte offset +0xf0. |
| FUN_180515280 | FUN_180524130 | FUN_180524190 | Depth path | Very strong. In the dispatcher this path is gated by vtable byte offset +0x08; after the consumer call, the same accessor is used to obtain a data pointer at +0x40. The code asserts “invalid depth” if that pointer is null, reads image width/height through virtual methods at +0x10/+0x18, and passes width * height plus a float threshold to FUN_180527c90. The consumer installs through FUN_180524190, matching the V20 depth-plane installation path. |

### Important distinction

The V25 dispatcher calls all three paths separately. It does not make the middle path IR by elimination alone. The first path is supported as color by V20's explicit color conversion/install evidence; the third is supported as depth by V25's invalid-depth assertion and depth buffer handling. The middle path remains unassigned pending inspection of FUN_180524120 / FUN_1805271d0 / FUN_180514800 and the relevant stream vtable implementation.

### Implementation consequence

For the Kinect v2 adapter, preserve the three independent FaceShift input paths. The color path should receive color image data, and the depth path should receive the depth plane in the representation expected by the FaceShift consumer after explicit conversion. Do not route libfreenect2::Registration output into the middle path until its identity and format are proven. Existing Kinect v1 packed-depth behavior remains non-portable to Kinect v2.

### Remaining focused investigation (no broad export)

1. Identify FUN_180524120 and its underlying object/vtable implementation; inspect what FUN_1805271d0 reads and what FUN_180525a60 installs.
2. Inspect FUN_180527c90 and the FUN_180524130 data layout to document depth sample units/range handling.
3. Trace FUN_180509910 callers/destination fields only if calibration propagation becomes necessary before implementation; current evidence does not justify claiming all three camera states are populated from startup calibration.

This is an evidence update based on already-retained V25 and V20 material. No new Ghidra export or user upload was required.


## 9. V26 follow-up: middle image path and depth resampling semantics (2026-11-30)

Source: `analysis/v26`, blob SHA `f29dfea4b67578413b437914533f89296d825394`. The export contains all nine requested targets with matching BEGIN/END markers and a final `V26 COMPLETE`.

### Middle consumer: now characterized, stream label still provisional

V26 resolves the previously unknown accessor and processing helpers:

- `FUN_180524120` returns the subobject at `*(param_1 + 0x20) + 0x170`. Its xrefs include the dispatcher `FUN_18051a3a0` and middle consumer `FUN_180515030`.
- `FUN_180525a60` installs/updates that same subobject at offset `+0x170`, via `FUN_18052a9c0`.
- `FUN_1805271d0` is the middle path's pixel resampler. It reads 16-bit unsigned source samples at the four neighboring coordinates encoded in 8-byte bilinear-map entries, combines them using the stored weights, shifts the accumulated result right by 7 (normalization 128), and writes an 8-bit output image. Its tail path also writes one byte per output pixel.
- `FUN_180514800` is a rectangle/ROI copy helper: it adjusts image bounds, allocates or resizes destination storage, and copies row spans with `memcpy`. It does not perform depth-to-color registration.

This establishes that the middle path is a distinct **16-bit-source to 8-bit-image** pipeline with its own crop/ROI handling. It is consistent with an IR/intensity stream, but V26 does not expose a stream name or vtable implementation proving that semantic identity. Keep the label **IR-like / likely IR, provisional**, not confirmed.

### Depth path: float resampling and invalid-sample behavior

V26 strengthens the depth identification of the third consumer:

- `FUN_180524130` returns the subobject at `*(param_1 + 0x20) + 0x60`.
- `FUN_180524190` performs depth-plane installation/update through helpers operating on that `+0x60` subobject.
- `FUN_180527650` is a float-plane bilinear resampler. It reads four neighboring float samples per destination pixel. Nonpositive samples are excluded from the weighted sum; it also accumulates the weights corresponding to valid samples, clamps the denominator to a small positive floor, and divides the weighted sum by that denominator. Thus invalid/nonpositive neighbors do not simply contaminate the interpolated result; the remaining valid weights are renormalized.
- `FUN_180527c90` is a separate in-place threshold pass over a float array: values strictly greater than the supplied threshold are replaced with 0; values at or below it are retained. The call site in the dispatcher supplies the depth pixel count and a float threshold.

The V26 code does **not** establish the physical unit of these floats. Do not infer millimeters/meters from this routine alone. The adapter's current Kinect v2 depth conversion remains based on the separately measured libfreenect2 depth-in-millimeters behavior, not on an assumed FaceShift threshold unit.

### Startup CameraParameters update helper

`FUN_180509910` is called by `FUN_18050f1f0` after the numerical calibration routine. It conditionally transfers selected values from a double array into a CameraParameters-like object:

- mask bit 0 writes one scalar to offsets `+0x10` and `+0x20`;
- mask bits 0 and 1 together cause a second scalar to overwrite `+0x20`;
- mask bit 2 writes two values to `+0x18` and `+0x24`;
- mask bit 3 copies a group of four values into the parameter block beginning at `+0x68`;
- mask bits 3 and 4 together copy another four-value group into the adjacent parameter region beginning at `+0x78`;
- mask bit 8 builds a 3x3 matrix-like object and transfers it to `+0x34`;
- mask bit 9 transfers a final pointer/value group to `+0x58`.

This is direct evidence that calibration output is selectively written into fields of the supplied CameraParameters object. It still does not identify all downstream copies/propagation into the three per-frame states at dispatcher offsets `+0x90`, `+0xd0`, and `+0x110`; that remains a separate caller/state-flow question.

### Updated stream map

| FaceShift path | Current interpretation | Confidence |
|---|---|---|
| `FUN_180514de0` / `FUN_180524ea0` | Color/RGB | Strong; V20 explicit channel conversion and install path |
| `FUN_180515030` / `FUN_180524120` | 16-bit source resampled to 8-bit image; likely IR/intensity | Processing format confirmed; semantic stream label provisional |
| `FUN_180515280` / `FUN_180524130` | Float depth plane | Strong; depth accessor/consumer plus float resampler and threshold pass |

### Kinect v2 adapter implications

1. Keep the three FaceShift paths independent.
2. The middle path cannot be fed arbitrary RGB or libfreenect2 registered color. If confirmed as IR, it will need an explicit 16-bit-to-8-bit conversion/resampling policy matching the expected image range.
3. The depth path expects float samples and has validity-aware interpolation plus a separate upper-threshold rejection pass. The threshold's unit and value must be established at the caller before reproducing it.
4. Do not conflate the per-stream lens remap with Kinect v1 depth-to-color registration.
5. No ABI/load/enumeration/frame-delivery/tracking milestone is established by this reverse-engineering export.

No further broad Ghidra export is justified yet. The highest-value remaining uncertainty is the exact identity and numeric range of the middle 16-bit stream, followed by the caller-supplied depth threshold and the propagation of calibrated CameraParameters into dispatcher state.


## 10. V26 caller-level clarification and V27 target (2026-11-30)

A caller-level re-read of `FUN_180515030` in V25, combined with the V26 listing, narrows the middle path:

- The dispatcher enters this path only when the input object's virtual method at vtable byte offset `+0xf0` returns true.
- `FUN_180524120` returns the middle-path image subobject at `*(object + 0x20) + 0x170`.
- `FUN_180515030` first calls `FUN_180528fd0` on that subobject as a readiness/validity gate. When dimensions or crop state require a rebuild, it obtains a source buffer through `FUN_180529030`, allocates a destination through `FUN_180515560`, invokes `FUN_1805271d0`, and installs the result through `FUN_180525a60`.
- When only a crop/ROI update is needed, it uses `FUN_180514800` to copy row spans into the destination. The helper uses explicit source/destination strides and byte counts; it is not a geometric registration routine.
- `FUN_1805271d0` reads 16-bit unsigned values and writes byte output using the 8-byte remap entries and a right shift by 7. Its pointer arithmetic includes an additional address offset equal to the first integer in its source descriptor. Until the descriptor layout and the source accessor are resolved, do not reduce this to a generic single-plane `uint16 -> uint8` conversion or infer that the stream is IR.

### Focused next extraction

Added `analysis/ExportFaceShiftMiddlePathV27.java` (commit `523c834c1c2c9535589a80360d2ce69a1571d6ca`). It targets only:

- `FUN_180528fd0` — middle image readiness/validity gate;
- `FUN_180529030` — source-buffer accessor;
- `FUN_180515560` — destination allocation/layout;
- `FUN_18052a9c0` — middle output installation;
- `FUN_18051b2e0` — common image-buffer allocation/resize;
- `FUN_180524ea0` and `FUN_180524130` — comparison accessors for the RGB and depth paths.

This is intentionally a narrow export, not another broad decompilation pass. The next decision depends on the exact source descriptor and buffer layout; the semantic label (IR or another intensity/auxiliary image) remains provisional.


## 11. V27 follow-up: middle-path buffer ownership and destination format (2026-11-30)

Source: `analysis/27.txt`, exported with all seven requested functions and final `V27 COMPLETE`.

### Source object is mutex-protected shared state

- `FUN_180528fd0` locks the mutex at object offset `+0x80`, reads the pointer at `+0x70`, unlocks, and returns whether it is non-null. It is an availability/presence check; it does not inspect dimensions or pixel validity.
- `FUN_180529030` takes the same lock and reads the same `+0x70` object. If null, it clears the two-word output descriptor. Otherwise it dispatches that object's virtual method at vtable byte offset `+0x08`, passing the output descriptor and two additional arguments. The exact descriptor layout and concrete implementation of that virtual method remain unresolved.
- The two helpers therefore expose a mutex-protected shared source object, not a raw pixel pointer stored directly in the middle-path wrapper.

### Destination is a single-channel 8-bit image

- `FUN_180515560` constructs `fs::two_d::Image<unsigned_char,1>`, initializes its image storage, and returns it through a shared-pointer-like pair. The template arguments establish one channel of unsigned 8-bit pixels.
- The constructor receives three independent integer values through `param_2`, `param_3`, and `param_4`; this export alone does not prove their semantic order as width, height, and stride.
- `FUN_18051b2e0` is a reusable image-buffer resize helper. Its object fields are consistent with width at `+0x00`, height at `+0x04`, data pointer at `+0x08`, allocator at `+0x10`, and initialized/owned flag at `+0x18`. If initialized and dimensions are unchanged it returns without reallocating; otherwise it frees old storage using the pooled allocator or aligned free, clears dimensions/pointer, and delegates allocation to `FUN_1805196f0`.
- This structure describes destination storage management. It does not establish the source descriptor's layout.

### Middle output installation and accessor comparison

- `FUN_18052a9c0` updates the shared data object at wrapper offset `+0x70`, under mutex `+0x80`. If no object exists, it creates one from the supplied shared object. If an object exists and its virtual method at vtable byte offset `+0x10` reports that modification is supported, it invokes its virtual setter at `+0x20`. Otherwise it logs an assertion that setting data only works for accessors supporting modification, emits a dump, and replaces the object.
- `FUN_180524ea0` returns the RGB/color subobject at `*(param_1 + 0x20) + 0xe8`.
- `FUN_180524130` returns the depth subobject at `*(param_1 + 0x20) + 0x60`.
- By comparison with V26, the middle accessor `FUN_180524120` returns the subobject at `*(param_1 + 0x20) + 0x170`. These are three distinct subobjects; their offsets alone do not identify physical stream types.

### What remains unknown

V27 does not reveal the concrete object behind the middle wrapper's `+0x70` pointer, the implementation of its virtual `+0x08` descriptor getter, or the meaning of the two-word descriptor returned to `FUN_1805271d0`. Consequently the source pixel pointer, row stride, base offset, and stream identity remain unconfirmed. The middle path remains **16-bit source to single-channel 8-bit destination**, with IR/intensity only a plausible hypothesis.

### Focused next extraction

Added `analysis/ExportFaceShiftMiddlePathV28.java` to inspect the concrete accessor/object helpers and the descriptor's producer/consumer path. It is limited to the middle consumer, its descriptor getter's likely object factories/accessors, the image allocator, and the relevant resampler. No broad export is needed.

No ABI/load/enumeration/frame-delivery/tracking milestone is established by V27.



## 12. V28 follow-up: middle-path descriptor and concrete image accessor (2026-11-30)

Source: `analysis/28.txt`. The export contains the requested target sections and final `V28 COMPLETE`.

### What V28 establishes

- `FUN_180515030` obtains the middle wrapper at `*(param_1 + 0x20) + 0x170`, checks availability, and asks `FUN_180529030` for its current shared source object/descriptor. On a rebuild it allocates a destination with `FUN_180515560`, processes it with `FUN_1805271d0`, then installs it through `FUN_180525a60`. On crop-only changes it uses `FUN_180514800`.
- `FUN_180529030` reads the shared object pointer at wrapper offset `+0x70` under mutex `+0x80`. If present, it calls that object's virtual method at vtable byte offset `+0x08`, passing a two-word output descriptor and two further arguments. If absent, the output descriptor is cleared.
- `FUN_180528230` explicitly constructs a `fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>` shared object. It wraps an image accessor and transfers/retains shared ownership. This proves that this helper creates a one-channel unsigned 8-bit RAM image accessor; it does not prove that the *input* middle stream is IR.
- `FUN_180527e30` is a move operation for a two-word shared-pointer-like object: it transfers both words and releases the previous control block. It is not a pixel conversion.
- `FUN_1805196f0` allocates image storage for `width * height` bytes (one byte per pixel), using a pooled allocator when available or 16-byte-aligned allocation otherwise.
- `FUN_1805271d0` uses a 16-byte argument structure containing output/crop dimensions and origin-like values, a remap table of 8-byte entries, a source descriptor whose first integer participates as an address offset and whose pointer field is used as a base, and an additional integer stride-like value. For each remapped coordinate it reads two unsigned 16-bit values from addresses separated by that descriptor offset, applies the two groups of bilinear weights, adds the results, shifts right by 7, and writes one output byte. The SIMD and scalar tails agree on this behavior.

### Important correction / precision

The middle resampler should **not** be described as a simple single-plane `uint16 -> uint8` conversion. The code visibly performs two 16-bit reads per mapped sample location, with one address formed by adding the descriptor's first integer to the other. The exact meaning of this offset (second plane, channel/field offset, or another layout detail) is still unresolved. Likewise, the exact semantic meaning and units/range of the 16-bit samples are unknown. IR remains only a plausible hypothesis.

### Current middle-path model

`middle wrapper (+0x170)` → mutex-protected shared object (+0x70/+0x80) → virtual descriptor getter (+0x08) → descriptor-driven 2x16-bit bilinear sampling → one-channel 8-bit output image → RAMAccessor/shared-object installation.

This is a stronger structural model, but the concrete implementation of the virtual descriptor getter and the source object's construction site are still missing. The RAMAccessor vtable symbol observed in `FUN_180528230` belongs to the shared control block template; it should not be mistaken for the source object's vtable.

### Focused next extraction

V29 should inspect only the remaining descriptor/object chain: `FUN_180525180` (caller/factory path), `FUN_180528bf0` (empty/reset path), `FUN_180527eb0` (accessor conversion), `FUN_180524bf0` (shared ownership construction), and `FUN_1805286d0` (RAMAccessor construction). If those do not expose the source virtual implementation, follow the concrete object's vtable from its allocation site rather than exporting more unrelated functions.

No physical stream identity, sample units, FaceShift ABI/load/enumeration, frame delivery, or end-to-end tracking milestone is established by V28.



## 13. V29 follow-up: shared middle-path object lifecycle (2026-11-30)

Source: `analysis/29.txt`, exported with all six requested functions and final `V29 COMPLETE`.

### Confirmed by V29

- `FUN_180529030` locks the middle wrapper's mutex at `+0x80`, reads its shared object pointer at `+0x70`, and calls that object's virtual method at vtable byte offset `+0x08` to fill a two-word output descriptor. If the object pointer is null, both descriptor words are cleared. The concrete vtable implementation is still not identified.
- `FUN_180528bf0` is the synchronized reset/destruction path for the same shared-object fields: under mutex `+0x80`, it clears `+0x78` and `+0x70`, then releases the previous shared object through its reference-count control block.
- `FUN_180527eb0` allocates a shared control block whose managed object type is explicitly `fs::two_d::Image<unsigned_char,1>`, initializes that image through `FUN_1805285f0`, and installs the pointer/control-block pair into a two-word shared owner via `FUN_180524bf0`.
- `FUN_1805286d0` constructs `fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>` and retains the shared owner. This confirms the installed destination accessor type is a one-channel unsigned 8-bit RAM image.
- `FUN_180524bf0` is generic two-word shared ownership assignment with reference-count release of the prior owner; it does not interpret image pixels or the descriptor.
- `FUN_180525180` copies the containing state, including separate subobjects at offsets `+0x60`, `+0xe8`, and `+0x170`, using distinct copy helpers. It is a state-copy routine, not the missing source descriptor implementation.

### Updated middle-path lifecycle model

`middle wrapper (+0x170)` → mutex-protected shared accessor/object (`+0x70`, mutex `+0x80`) → virtual descriptor getter (`vtable + 0x08`) → descriptor-driven two-uint16 sampling and bilinear remap → one-channel uint8 image → RAMAccessor/shared-owner installation.

The lifecycle/reset and output-accessor type are now clearer. The missing link is still the **concrete source accessor class** behind the virtual getter. The V29 `FUN_1805286d0` RAMAccessor vtable is the destination accessor template and must not be misidentified as the source object's vtable.

### Stream identity remains unresolved

The input samples are still not semantically identified. The middle resampler's two uint16 reads per mapped location and the descriptor's offset/stride fields remain unexplained. IR/intensity is still a hypothesis only. No physical stream identity, sample units/range, FaceShift ABI/load/enumeration, frame delivery, or tracking milestone is established by V29.

### Focused next step

V30 should follow the generic accessor factories and constructors referenced by V29 (`FUN_180528020`, `FUN_180528190`, `FUN_1805280c0`, `FUN_180527f50`, `FUN_180528310`, `FUN_1805283f0`, `FUN_180528760`, `FUN_1805287f0`) and the middle wrapper's install/update helpers (`FUN_18052a9c0`, `FUN_180525010`). The goal is to find the concrete source class/vtable or determine that the source object is created outside this wrapper. Keep this extraction narrow; do not export unrelated functions.


## 14. V30 follow-up: typed image/accessor factories and middle wrapper copying (2026-11-30)

Source: `analysis/v30`, complete export with all ten requested function sections and final `V30 COMPLETE`.

### Confirmed typed factories

V30 shows that the generic shared-image factories are strongly typed and distinct:

- `FUN_180528020` constructs a shared `fs::two_d::Image<unsigned_char,3>` object and initializes its image state through `FUN_180528660`.
- `FUN_180527f50` constructs a shared `fs::two_d::Image<unsigned_char,3>` and allocates its storage through `FUN_18050f760`.
- `FUN_180528190` constructs a shared `fs::two_d::Image<float,1>` and initializes it through `FUN_1805241c0`.
- `FUN_1805280c0` constructs a shared `fs::two_d::Image<float,1>` and allocates its storage through `FUN_18050f910`.
- `FUN_180528310` and `FUN_1805283f0` construct RAMAccessor wrappers for, respectively, `Image<unsigned_char,3>` and `Image<float,1>`. Their helpers `FUN_180528760` and `FUN_1805287f0` only retain/copy the corresponding shared owner; they do not implement the missing middle source descriptor.

These typed factory results cover RGB-like three-channel byte images and float depth-like planes, but none of these functions constructs the middle resampler's source descriptor or identifies its two uint16 sample fields. Do not map the middle path to IR from these factories.

### Middle wrapper copy/update semantics

- `FUN_180525010` copies the containing state and independently copies subobjects at `+0x60`, `+0xe8`, and `+0x170`, then resets the three destination shared objects. It also copies the adjacent state fields through `+0x245`. This is wrapper/state copy behavior, not a source pixel conversion.
- `FUN_18052a9c0` confirms the middle wrapper's data object at `+0x70) is a polymorphic accessor: if an existing accessor's virtual `+0x10` says it supports modification, virtual `+0x20` updates it; otherwise the code logs an assertion and replaces it with a new `fs::RAMAccessor<Image<unsigned_char,1>>`.
- `FUN_180528760` and `FUN_1805287f0` are RAMAccessor shared-owner copy helpers for RGB and float images, respectively. They are not the source object's virtual getter implementation.

### What V30 does not resolve

The middle source object behind `+0x70) still has no concrete class/vtable identified. The descriptor returned through virtual slot `+0x08), its two uint16 address streams, base offset, and stride remain unresolved. The three factory families above cannot establish IR, and the output type `Image<unsigned_char,1>` must not be confused with the input type.

### Focused next step

V31 should inspect the immediate caller/factory functions exposed by V30 xrefs: `FUN_1805295d0`, `FUN_1805299a0`, `FUN_1805296e0`, `FUN_180529a20`, `FUN_180528c90`, `FUN_180528d90`, `FUN_18052ab60`, and `FUN_18052ad00`. The goal is to determine which wrapper states create the RGB/depth accessors and whether the middle source object is initialized in a neighboring constructor or arrives from an external sensor interface. Keep this focused; no broad export.

No physical stream identity, sample units/range, ABI/load/enumeration/frame-delivery, or end-to-end tracking milestone is established by V30.


## 14. V30 — accessor factories and wrapper construction (2026-11-30)

Source: `analysis/v30` (blob `149b2f49f08d63f1a26368f6a8ff32845974bb89`).

- `FUN_180528020` allocates a shared-owned `fs::two_d::Image<unsigned_char,3>`; `FUN_180527f50` allocates the same 3-channel byte image with explicit dimensions and pooled storage.
- `FUN_180528190` and `FUN_1805280c0` allocate `fs::two_d::Image<float,1>`; the latter initializes width/height storage through `FUN_18050f910`.
- `FUN_180528310` / `FUN_180528760` create/copy the RGB `RAMAccessor<Image<unsigned_char,3>>`; `FUN_1805283f0` / `FUN_1805287f0` do the same for `RAMAccessor<Image<float,1>>`.
- `FUN_18052a9c0` is the update/install path for the middle wrapper's `+0x70` shared accessor, but V30 did not identify the concrete input accessor class or virtual descriptor getter.
- V30 therefore identifies image/accessor template families and confirms RGB/depth-style destination types; it does not identify the physical source behind the middle path.

## 15. V31 — RGB/depth producers and middle path remain distinct (2026-11-30)

Source: `analysis/v31` (blob `8422e2b1ee2e5bd1cb5272aa01074feed3c2530c`).

- `FUN_1805295d0` and `FUN_1805299a0` populate a 3-channel unsigned-byte image from an input pointer. With `param_5 == 3`, the path copies contiguous RGB-sized rows; otherwise it steps source elements by `param_5` and writes 3 bytes per output pixel. It then updates the RGB wrapper through `FUN_18052ab60`.
- `FUN_1805296e0` and `FUN_180529a20` populate a single-channel float image, either contiguous float data or strided float samples, and update the float/depth wrapper through `FUN_18052ad00`.
- `FUN_180528c90` and `FUN_180528d90` rebuild/copy the middle and RGB wrapper accessors from their current shared objects. The middle rebuild uses `FUN_180529030` → `FUN_180527eb0` → `FUN_18052a9c0`; RGB uses `FUN_1805290c0` → `FUN_180528020` → `FUN_18052ab60`.
- `FUN_18052ab60` installs a `RAMAccessor<Image<unsigned_char,3>>`; `FUN_18052ad00` installs a `RAMAccessor<Image<float,1>>`. These are independent typed paths.
- This strengthens RGB and float-depth path identification and confirms they have explicit producers. It does not prove that the middle 2xuint16 descriptor is IR, nor identify its concrete accessor class/vtable implementation. The middle input still appears to enter through a distinct shared-object interface.

## 16. Current boundary after V31

The reverse-engineered frame conversion/accessor model is substantially clearer, but no V30/V31 evidence establishes FaceShift plugin ABI compatibility, host loading/enumeration, frame delivery into FaceShift, or end-to-end tracking. Do not count these reverse-engineering findings as runtime integration tests. Preserve the provisional IR/intensity label for the middle path.


## 17. V32 unified discovery export prepared (2026-11-30; not yet executed)

- Script: `analysis/ExportFaceShiftDiscoveryV32.java`
- Script commit: `9cf4b66fd1336ca9c101a8ce6b67de0cd6020ac4`
- Purpose: replace several narrow export cycles with one deduplicated discovery pass.
- It inventories function names likely related to sensor/plugin lifecycle; reports xrefs to middle-path descriptor/accessor/conversion roots; dumps those roots and up to 80 unique direct caller functions.
- Root set includes middle wrapper getter/descriptor path, middle remap converter, shared accessor installation, and selected RGB/accessor comparison functions.
- Output is written directly to a user-selected file. The script has been committed but has **not** been run in Ghidra; no V32 findings or execution success are claimed yet.

## 18. Working protocol from V32 onward

- Maintain this findings file as the cumulative technical record after every analyzed export or verified test.
- Clearly distinguish confirmed facts, provisional hypotheses, negative findings, and untested proposals.
- Keep generated Ghidra scripts and their output files in the active work branch; prefer one consolidated export per meaningful research batch.
- Do not increase the project completion estimate for reverse-engineering discoveries alone when plugin ABI, host loading, frame delivery, or end-to-end tracking remain unverified.


## 19. V32 unified discovery results (2026-11-30)

- Output: `analysis/v32`; blob SHA `3020acc46e2340b4b079ff2bc2f71c5d27539758`; 141,822 characters; explicit `V32 START` and `V32 COMPLETE` markers.
- The export dumped 11 requested roots and 10 additional unique direct callers (21 functions total; `CALLER_FUNCTIONS_DUMPED=15` in the caller pass, with overlap/deduplication against roots). Lifecycle name inventory returned 9 matches.

### Confirmed middle-path facts
- `FUN_180515030` is the middle-path consumer. It calls `FUN_180529030` to obtain the source descriptor, then `FUN_1805271d0` to remap it into a newly created one-channel byte image. On dimension changes it allocates/rebuilds the output image; on a crop/ROI-only branch it uses `FUN_180514800` to copy the requested rectangle. It installs the result through `FUN_180525a60`.
- This confirms the descriptor getter is on the actual processing path, not only an availability probe. The two-word descriptor returned by `FUN_180529030` is consumed by `FUN_1805271d0` as a structured source description.
- `FUN_1805271d0` re-confirms two uint16 reads at each remapped source location: one at the base address and one at base plus the first descriptor integer; each is bilinearly weighted using the map's 128-normalized weights, summed, shifted right by 7, and written as one output byte. The descriptor's first integer is used as a byte-address offset; another integer is used as row stride. Do not infer IR or a particular sensor modality yet.
- `FUN_180529030` takes the middle wrapper's mutex at +0x80, reads shared object +0x70, and invokes its virtual method at vtable byte offset +0x08 to fill the descriptor. Null source clears both descriptor words.
- `FUN_18052a9c0` updates the middle wrapper's shared object +0x70 under the same mutex. It creates a RAMAccessor<Image<unsigned_char,1>> when empty; if an existing accessor reports mutable through vtable +0x10, it updates via vtable +0x20; otherwise it logs an assertion and replaces the accessor. This is the destination byte-image accessor path, not proof of the source accessor type.
- `FUN_180528c90` rebuilds a middle wrapper accessor from the current source object using `FUN_180529030` -> `FUN_180527eb0` -> `FUN_18052a9c0`. RGB and float/depth wrapper rebuilds are separate (`FUN_180528d90`, `FUN_180528e90`).
- `FUN_180525010` copies three distinct subobjects at offsets +0x60, +0xe8 and +0x170, and separately copies other state at +0x1f8 onward. This confirms independent depth/RGB/middle state containers but does not resolve the middle source modality.

### Plugin lifecycle lead
- Name inventory found `qt_plugin_instance` at `0x1804ffbd0` and `qt_plugin_query_verification_data` at `0x1804ffc50`. This is strong evidence the DLL uses Qt's plugin mechanism. The inventory did not find obvious FaceShift-named createSensor / enumerateSensor / initializeSensor symbols.
- Qt plugin entrypoints are leads, not yet proof of FaceShift host compatibility. Need inspect their implementations, Qt plugin metadata, plugin class/interface IID, and how the host discovers/loads this module.

### Limits / next targets
- V32 does not reveal the concrete source object's vtable implementation for the middle descriptor getter; source descriptor layout and stream identity remain unresolved. IR/intensity remains only a hypothesis.
- V32 has not established the FaceShift plugin ABI, host loading, device enumeration, frame delivery, or end-to-end tracking. No change to the provisional overall completion estimate.
- Next research batch should inspect Qt plugin metadata/entrypoints and the concrete vtable method at the source object's slot +0x08, including vtable data xrefs around `0x180661480`, `0x180661570`, `0x180661750`, and related RTTI/typeinfo. Keep this as one consolidated export.


## 20. V33 consolidated follow-up prepared (2026-11-30; not yet executed)

- Script: `analysis/ExportFaceShiftQtAndVtableV33.java`.
- Commit: `f4dc2af81c81544c337537ced3c8343b33a94f30`.
- One-pass targets: decompile Qt plugin entrypoints; inspect vtable/data regions and xrefs surfaced by V32; search defined strings/data for FaceShift, sensor, Kinect, plugin, IID/interface and modality clues; decompile recovered target/caller functions.
- Output goes directly to a user-selected file. This script is committed but has not yet been executed; no V33 result is claimed.


## 21. V33 Ghidra API compatibility correction (2026-11-30)

- User attempted to load V33 and Ghidra rejected two API usages before script execution: `Listing.getCodeUnits(start,end,true)` is not available in their Ghidra version, and base `CodeUnit` has no `getDataType()` method.
- Corrected `analysis/ExportFaceShiftQtAndVtableV33.java` in place. It now iterates with `Listing.getCodeUnits(start,true)` and stops after passing the requested end address; data type names are read only after checking `cu instanceof Data` and casting to `Data`.
- Correction commit: `2e195c8b27d54a3ea48d5b07c4ac93c4d14ed09c`.
- The prior V33 attempt did not execute; no V33 analysis output exists yet. User should replace/reload the corrected script from the branch and run it again.


## 22. V33 — Qt plugin identity, FaceShift IID and explicit IR stream (2026-11-30)

Output: `analysis/v33`, blob SHA `aacc243ed0267f99551870e79e77d8bbdb60e6a7`; V33 START/COMPLETE, 96 functions dumped.

### Confirmed plugin identity
- `qt_plugin_instance` at `0x1804ffbd0` lazily constructs a QObject-derived object via `FUN_1804fef70` and returns the singleton instance.
- `FUN_1804fef70` constructs `fs::MSKinectSensorPlugin`, sets its vtables, and initializes metadata strings: description “The plugin to connect to Microsoft Kinect sensors.”, name “Microsoft Kinect Sensor Plugin”, and key “MSKinectSensorPlugin”.
- `FUN_180513390` is the Qt meta-cast path. It recognizes both `SensorPlugin` and exact IID `com.faceshift.Plugin.SensorPluginInterface`, returning the interface subobject at `this+0x10`; other names fall through to `QObject::qt_metacast`.
- `qt_plugin_query_verification_data` returns Qt plugin verification data for Qt 4.8.6, Windows x64 MSVC release full-config. This is build/runtime compatibility metadata, not by itself proof that a current FaceShift host accepts the plugin.

### Confirmed sensor stream/settings declarations
- `FUN_180516ee0` constructs four named sensor streams: “Stream frames”, “Stream RGB”, “Stream Depth”, and “Stream IR”, each registered through `FUN_180521ee0` at distinct object offsets.
- It also registers independent settings “RGB scale”, “Depth scale”, and “IR scale”, and independent “Undistort color”, “Undistort depth”, and “Undistort IR” controls. This confirms IR is a first-class stream in this original plugin, not merely an inferred modality.
- The middle-path source still needs a direct link to the IR stream object/producer. The explicit IR declaration makes IR a substantially stronger candidate for the 16-bit-to-8-bit middle path, but is not yet a conclusive mapping.
- `FUN_18051a3a0` dispatcher listing shows multiple distinct virtual gates (byte offsets +0x08, +0x28, +0x48, +0x68, +0xe8, plus synchronized flags); do not infer modality from these offsets without tracing the stream accessor/producer chain.

### Important correction to V33 vtable subtask
- The selected addresses around `0x180661480`, `0x180661570`, `0x180661750`, etc. resolved mostly to PE runtime-function/unwind metadata, not the intended C++ vtables. Thus V33's data-region pass did not establish the source accessor's concrete vtable implementation. V33 did, however, successfully recover the Qt/interface/IR facts above through strings and xrefs.
- Next pass should inspect the actual plugin vtable storage around `0x1805c9b70` and `0x1805c9bd0`, plus IR setting/producer functions and the middle-path dispatcher chain.

V33 initial Ghidra API load failure and correction are documented in section 21. The corrected script executed successfully and the output is complete.


## 23. V34 prepared — IR stream and plugin ABI trace (2026-11-30)

- Created `analysis/ExportFaceShiftIRAndPluginABI_V34.java` (commit `78b53b18722dde27b2561ec85c1399eb43093247`).
- V34 focuses on the actual plugin vtable storage near `0x1805c9b70` and `0x1805c9bd0`, plus IR setting/registration functions (`FUN_1805137e0`, `FUN_180513920`, `FUN_180516ee0`), middle consumer/dispatcher (`FUN_180515030`, `FUN_18051a3a0`, `FUN_180522f80`), and relevant stream construction/registration helpers.
- It also revisits relevant metadata/data regions and writes directly to a user-selected output file.
- Script is committed but not yet executed. Expected output path: `analysis/v34`.


## 24. V34 — identificación directa de la ruta IR y correspondencia de ajustes (2026-11-30)

Resultado analizado desde `analysis/v34` (blob SHA `0f4441ee116867d132a9272efe6d7c3ee0f34c37`; export V34 START/COMPLETE, 100 funciones volcadas).

### Hallazgo principal: middle path = IR

V34 permite cerrar la identificación que V26–V33 habían dejado provisional:

- `FUN_180516ee0` registra explícitamente cuatro streams: `Stream frames`, `Stream RGB`, `Stream Depth` y `Stream IR`.
- En el mismo constructor, `IR scale` se crea con callback `FUN_180515b30` y selector/índice `4`; `Undistort IR` se crea con callback `FUN_180515bc0` y selector/índice `4` (a través de `FUN_180514780`). Los ajustes RGB y Depth usan índices `1` y `2`, respectivamente.
- `FUN_18051a3a0` despacha la ruta RGB cuando el gate virtual `+0x48` está activo y llama `FUN_180514de0`, usando CameraParameters en `+0x90` y flag en `+0x150`.
- El mismo dispatcher despacha la ruta intermedia cuando el gate virtual `+0xf0` está activo; llama `FUN_180515030`, pasando CameraParameters desde `+0x110` y flag desde `+0x190` (expresado en el decompilado como `param_1 + 400`).
- La ruta Depth se despacha por gate `+0x08` hacia `FUN_180515280`, con CameraParameters en `+0xd0` y flag en `+0x170`.
- La asociación de `+0xf0` / `+0x110` / `+0x190` con la tercera familia de parámetros coincide con el tercer ajuste `Undistort IR` (índice 4) y con el tercer ajuste de escala `IR scale` (índice 4). En conjunto, esto vincula directamente la ruta `FUN_180515030` con IR; deja de ser solo una inferencia por formato de píxel.

### Qué significa para el pipeline IR

La cadena IR confirmada queda así:

1. El plugin original expone IR como stream propio.
2. El dispatcher reconoce disponibilidad mediante el gate virtual `+0xf0`.
3. Obtiene el subobjeto de imagen asociado mediante `FUN_180524120`.
4. `FUN_180515030` solicita el descriptor de fuente con `FUN_180529030` y ejecuta `FUN_1805271d0` para remapear la fuente a una imagen destino `fs::two_d::Image<unsigned_char,1>`.
5. El remapeo lee dos muestras uint16 por posición, aplica dos grupos independientes de pesos bilineales (normalización 128) y produce un byte de salida. El layout exacto del descriptor y el significado físico de sus dos muestras todavía requieren confirmación; no simplificarlo a un único plano uint16.
6. El resultado se instala mediante `FUN_180525a60` en el accessor de imagen monocanal.

### Estado de certeza actualizado

- RGB/color: confirmado por constructor, gate `+0x48`, parámetros `+0x90` y consumer `FUN_180514de0`.
- Depth: confirmado por constructor, gate `+0x08`, parámetros `+0xd0` y consumer `FUN_180515280`.
- IR: confirmado por constructor y asociación coherente del gate `+0xf0`, parámetros `+0x110`, flag `+0x190`, ajuste `IR scale` e `Undistort IR` con índice 4, y consumer `FUN_180515030`.
- Sigue sin resolverse: clase concreta del accessor fuente IR, implementación de su vtable getter `+0x08`, semántica completa del descriptor de dos palabras, origen/offset de sus dos muestras uint16 y equivalencia de la calibración con Kinect v2.

### Nota sobre el alcance de V34

Las regiones propuestas como posibles vtables cerca de `0x180661480` y direcciones relacionadas son entradas `_IMAGE_RUNTIME_FUNCTION_ENTRY` de la tabla de funciones PE, no vtables C++ útiles. No deben reutilizarse como evidencia de identidad de accessor. El resto del dump aporta constructores de settings, wrappers de interfaz y funciones de sincronización, pero no resuelve por sí solo el descriptor fuente IR.

**Próxima investigación recomendada:** rastrear el productor concreto que instala el shared accessor fuente de IR y la implementación de su virtual `+0x08`; seguir los xrefs del gate `+0xf0` y del subobjeto `+0x170`, evitando volver a exportar los consumers ya entendidos.


## 25. V35 — siguiente export focalizado para el productor/accessor fuente IR

Preparado en la rama activa:

- Script: `analysis/ExportFaceShiftIRSourceV35.java`
- Commit: `4c330b7a064317449ffe05389f826e21419190b5`
- Objetivo: rastrear los xrefs/callers de la ruta IR ya identificada en V34, encontrar el productor del accessor fuente, y resolver la implementación concreta del virtual getter `+0x08` que llena el descriptor consumido por `FUN_1805271d0`.
- Roots: consumer IR `FUN_180515030`, dispatcher `FUN_18051a3a0`, getter/wrapper `FUN_180529030` / `FUN_180528fd0`, subobjeto accessor `FUN_180524120`, setter/shared-owner `FUN_18052a9c0`, constructors/accessors y productores de imagen conocidos.
- El script escribe directamente a un archivo seleccionado y exporta los roots más hasta 100 callers únicos; no depende de copiar una consola grande.

V35 todavía no fue ejecutado. No hay nuevos resultados de runtime ni evidencia adicional sobre la clase concreta del accessor. Ejecutar y guardar el resultado como `analysis/v35`.


## 26. V35 — IR source accessor: getter boundary confirmed, producer still unresolved

- Export: `analysis/v35`; goal was to trace the IR middle-path accessor source and concrete implementation of virtual getter `+0x08`.
- `FUN_180529030` locks wrapper mutex `+0x80`, reads shared object pointer `+0x70`, and when non-null calls that object's vtable entry `+0x08` with the output descriptor. When null, it clears both descriptor words. This confirms the descriptor is supplied by a polymorphic source accessor; it does not identify its concrete class.
- `FUN_180528fd0` is the synchronized presence check for the same shared object. `FUN_180524120` returns the middle/IR wrapper at containing-object offset `+0x170`.
- `FUN_180515030` uses the getter output in both full-remap and ROI-copy branches. Full remap calls `FUN_1805271d0` and installs the generated one-channel byte image via `FUN_180525a60`. The generated image type is not evidence for the source pixel format.
- `FUN_18052a9c0` is confirmed as destination-side storage management: it creates or updates a `RAMAccessor<Image<unsigned_char,1>>`; its virtual `+0x10` mutability check and `+0x20` setter concern the stored destination accessor, not the unknown incoming producer.
- New producer/queue lead: `FUN_180522f80` is called from the per-frame processing path and queries source frame virtual gates `+0x48` (RGB), `+0x08` (Depth), and `+0xf0` (IR). It maintains/uses queue-like structures and per-stream state. V35 did not yet prove which object is passed into the middle wrapper or resolve the source getter vtable.
- V35 did not identify the concrete vtable implementation for `+0x08`, descriptor word semantics, or meaning of the two uint16 samples consumed by `FUN_1805271d0`. Do not claim those are a particular Kinect v2 plane or calibration format.
- Next target V36: trace `FUN_180522f80` and helpers `FUN_180522e80`, `FUN_180522bd0`, `FUN_180522c20`, `FUN_180522840`, plus frame/interface virtual dispatch and assignments reaching the middle wrapper. Goal: identify the producer object and concrete accessor vtable, not merely the consumer.


## 27. V36 — targeted IR producer/queue trace prepared (not executed)

- Script: `analysis/ExportFaceShiftIRProducerV36.java`.
- Starts from V35 consumer/wrapper roots and adds `FUN_180522f80`, `FUN_180522e80`, `FUN_180522bd0`, `FUN_180522c20`, `FUN_180522840`, `FUN_180522a40`, `FUN_180522c60`, and `FUN_1805235e0` as queue/producer candidates.
- Expands caller-function capture to 140 functions and listing bound to 1800 instructions per captured function.
- Intended to resolve the per-frame object flow into the IR middle wrapper and concrete virtual descriptor getter. Script is prepared only; no V36 execution or findings claimed.



## 28. V36 — FrameCombiner y transferencia del accessor IR identificados (2026-11-30)

- Export: `analysis/v36`; ejecución completa confirmada por marcadores `V36 START` / `V36 COMPLETE`. Se volcaron 28 funciones caller y roots.
- Hallazgo principal: `FUN_180522f80` es una ruta de combinación temporal de frames (el propio binario incluye el literal de log `FrameCombiner.cpp`). Mantiene colas por fuente y compara timestamps mediante virtual `+0xa8`; el umbral de tolerancia se lee de `param_1+0xc4`. Cuando el frame entrante no contiene todos los streams solicitados, recorre frames en cola para completar el frame combinado.
- Las tres modalidades se reconocen por gates virtuales ya asociados a streams:
  - RGB: gate `+0x48`; copia accessor RGB mediante `FUN_180524ea0`, `FUN_180524140`, `FUN_1805258b0` y `FUN_180525a80`.
  - Depth: gate `+0x08`; la rama de Depth se reconoce al construir el conjunto de gates, aunque este fragmento V36 no muestra una copia equivalente de depth en el bucle de emparejamiento.
  - IR: gate `+0xf0`; si el frame acumulado no tiene IR y el frame candidato sí, obtiene el subobjeto IR con `FUN_180524120`, lo instala/copia en el frame acumulado mediante `FUN_180525a70`, obtiene el accessor del frame candidato mediante `FUN_180525620`, copia/retiene el shared object con `FUN_1805224e0` y lo instala con `FUN_180525a60`.
- Esta es la primera evidencia directa de productor/handoff para IR: el accessor fuente llega desde un frame candidato dentro del FrameCombiner y se instala en el subobjeto IR (+0x170) del frame acumulado. Por tanto, la fuente del descriptor no es un dato fabricado por el consumer `FUN_180515030`; viene del accessor IR asociado al frame original.
- `FUN_180522e80` compara timestamp del frame con el último timestamp guardado en cada stream queue y rechaza frames fuera de orden con el mensaje `frame out of order, ignoring`. `FUN_180522bd0`, `FUN_180522c20`, `FUN_180522840` y `FUN_180522c60` son helpers de acceso/lectura sincronizada a las colas.
- El getter `FUN_180529030` sigue siendo un dispatch virtual a offset `+0x08` del objeto compartido en el wrapper IR; V36 no recupera aún la clase concreta, vtable ni implementación de ese método. Tampoco define la semántica completa de las dos palabras del descriptor ni la procedencia física de las dos muestras uint16 que consume `FUN_1805271d0`.
- No se obtuvo prueba de integración FaceShift host, entrega de frames en tiempo real ni tracking end-to-end. V36 es reverse engineering estático del flujo interno, no test de ejecución del plugin.


## 29. V37 — siguiente export focalizado preparado (2026-11-30; pendiente de ejecución)

- Script: `analysis/ExportFaceShiftIRProducerV37.java`.
- Objetivo: seguir la transferencia confirmada en V36 desde `FUN_180525620` / `FUN_180525a70` / `FUN_1805224e0` hasta la construcción concreta del accessor IR, y resolver la implementación de vtable +0x08 que produce el descriptor.
- Roots adicionales: `FUN_180522dc0`, `FUN_180525620`, `FUN_180525a70`, `FUN_1805224e0`, `FUN_180525180`, `FUN_180524140`, `FUN_1805258b0`, `FUN_1805290c0`, `FUN_180529150`, `FUN_1805227f0`, `FUN_180522c40`, `FUN_180528a30` y `FUN_180522d40`, además de los roots V36.
- V37 no ha sido ejecutado. No se atribuyen aún una clase concreta ni un formato al descriptor IR.


## V37 — IR accessor handoff y frame type (2026-11-30)

Fuente: `analysis/v37`, export de Ghidra del binario `fs-1_MSKinectSensorPlugin.dll`. Script asociado: `analysis/ExportFaceShiftIRProducerV37.java`.

### Confirmado
- `FUN_180522f80` sigue siendo el FrameCombiner. Inspecciona en cada frame las gates virtuales RGB `+0x48`, Depth `+0x08` e IR `+0xf0`; cuando faltan streams, extrae candidatos de las colas y compara timestamps mediante virtual `+0xa8`, con tolerancia en `param_1+0xc4`.
- En el handoff IR, FrameCombiner obtiene el subobjeto IR/middle en `FUN_180524120`, ejecuta `FUN_180525a70` sobre el frame acumulado, obtiene el accessor del candidato con `FUN_180525620` y retiene/copia el par shared-pointer mediante `FUN_1805224e0` antes de instalarlo con `FUN_180525a60`. Esto confirma transferencia de propiedad/shared ownership del accessor de IR desde un frame candidato al frame acumulado; no es una conversión del contenido ni construcción del descriptor en el consumidor.
- `FUN_180525a70` delega a `FUN_18052a7a0` sobre el wrapper IR; `FUN_180525620` delega a `FUN_180529030`. Este último bloquea mutex `+0x80`, lee shared object `+0x70` y llama a su virtual `+0x08` para producir el descriptor de dos palabras. El wrapper expone el objeto polimórfico y no revela su clase concreta.
- `FUN_180525180` copia el estado del frame y llama por separado a los rebuild/copy helpers de Depth (`FUN_180528e90`, subobjeto `+0x60`), RGB (`FUN_180528d90`, `+0xe8`) e IR (`FUN_180528c90`, `+0x170`). Confirma que los tres wrappers se mantienen independientes al copiar frames.
- `FUN_180529150` es el getter análogo del wrapper Depth: misma estructura mutex/shared pointer/virtual `+0x08`; no identifica la clase concreta.
- `FUN_180522dc0` añade shared-pointer entries a una cola circular; `FUN_180522bd0` obtiene el elemento de cola más reciente y `FUN_180522c60` consume una entrada de la cola sincronizada bajo mutex. Estas rutinas apoyan el modelo de colas del FrameCombiner, no describen el formato de píxel IR.
- El inventario de nombres de V37 encuentra `IRGBDFrame` (constructor en `FUN_18052cf90`, destructor en `FUN_18050be20`) y `ICameraParameters`. Esto da un tipo de interfaz/frame para investigar, pero no demuestra que sea la clase concreta del accessor IR ni identifica su vtable.

### Límites / no demostrado
- V37 NO identifica la implementación concreta de virtual `+0x08` del accessor IR, la dirección/vtable de su clase, ni la semántica de las dos palabras del descriptor.
- Tampoco identifica cuáles son las dos muestras uint16 que lee `FUN_1805271d0`, su layout físico o si representan planos IR/depth u otra representación interna. Mantener la conclusión de V34: consumidor IR confirmado, fuente subyacente aún sin tipar.
- `FUN_18052a7a0` se identifica como destino de la delegación de `FUN_180525a70`, pero V37 no exportó su cuerpo. No inferir semántica más allá de la delegación observada.
- No hay evidencia nueva de integración con el host FaceShift, carga del plugin, entrega de frames en vivo ni tracking end-to-end.

### Próximo objetivo V38
Investigar el tipo `IRGBDFrame` y su relación con los objetos de stream/accessor: constructor/destructor, referencias de datos/RTTI/vtables y constructores que instalan los subobjetos RGB/Depth/IR. Prioridad: localizar qué clase concreta se entrega a `FUN_180525a60` para IR y qué método ocupa vtable `+0x08`. No clasificar automáticamente `IRGBDFrame` como el accessor.


## V38 — IRGBDFrame, RGBDFrame y separación entre frame/accessor (2026-11-30)

### Hallazgos confirmados
- `fs::IRGBDFrame` es una interfaz/base polimórfica: su constructor `FUN_18052cf90` instala `IRGBDFrame::_vftable_` en `0x1805cb3b0`; el destructor virtual `FUN_18050be20` restaura esa misma vtable. El constructor por sí solo no contiene campos de imagen ni demuestra que sea el accessor IR.
- `FUN_180524440` construye una clase derivada concreta `fs::RGBDFrame`: llama al constructor base `IRGBDFrame`, reemplaza el puntero de vtable por `RGBDFrame::vftable` en `0x1805ce728`, inicializa los campos base en offsets `+0x08/+0x10/+0x18` y reserva un objeto de estado de `0x248` bytes mediante `FUN_1805243d0`, guardándolo en `this+0x20`. Esto identifica un frame RGB-D concreto, no el accessor IR almacenado dentro del wrapper `+0x170`.
- `FUN_180525180` copia los subobjetos de estado de un `RGBDFrame` por rutas independientes: Depth `+0x60` vía `FUN_180528e90`, RGB `+0xe8` vía `FUN_180528d90` e IR `+0x170` vía `FUN_180528c90`. También copia metadatos/flags del bloque de estado. Refuerza que el frame contiene wrappers separados para cada stream.
- `FUN_180529030` sigue siendo el getter del descriptor del accessor guardado en el wrapper IR: mutex `+0x80`, shared object `+0x70`, llamada virtual `+0x08`. Si el puntero es null, devuelve dos palabras nulas. V38 no recupera la implementación concreta de ese virtual.
- `FUN_180525620` delega al getter sobre el subobjeto IR `+0x170`; `FUN_180525a70` delega a `FUN_18052a7a0`, que copia parámetros/dimensiones al wrapper. Esta última no es la instalación del accessor de frame y no debe confundirse con la implementación virtual del getter.
- `FUN_18051c840` realiza copia/clone de un objeto polimórfico guardado en un holder: usa virtual `+0x20` para liberar el destino anterior y virtual `+0x00` para clonar el objeto fuente. Esto es una ruta genérica de propiedad/clone; no identifica por sí sola el accessor IR.

### Conclusión V38
`IRGBDFrame` es la base de interfaz de los frames y `RGBDFrame` es una implementación derivada cuyo estado agrupa wrappers RGB, Depth e IR. La hipótesis de que `IRGBDFrame` sea directamente el accessor fuente IR queda descartada como identificación demostrada: el getter `FUN_180529030` trabaja sobre un objeto distinto alojado dentro del wrapper IR. V38 estrecha la búsqueda hacia la construcción del frame `RGBDFrame` y la clase concreta que se instala en su wrapper IR, pero no resuelve todavía esa clase.

### Límites / no demostrado
- No se exportó el contenido de las tablas de vtable `IRGBDFrame` (`0x1805cb3b0`) ni `RGBDFrame` (`0x1805ce728`) ni los slots de la clase derivada.
- No se identificó la clase concreta del accessor que implementa el virtual `+0x08` invocado por `FUN_180529030`.
- No se conoce la semántica de las dos palabras del descriptor ni el significado físico de las dos muestras `uint16` que usa `FUN_1805271d0`.
- Sin evidencia nueva de carga del plugin, entrega de frames en vivo o tracking end-to-end. V38 es análisis estático de la DLL.

### Próximo objetivo V39
Exportar las entradas de ambas vtables (`IRGBDFrame` y `RGBDFrame`), el destructor/operaciones virtuales de `RGBDFrame`, `FUN_1805243d0` y los constructores/rebuilders que inicializan los wrappers `+0x60/+0xe8/+0x170`. Rastrear las escrituras al shared object `+0x70` del wrapper IR y localizar el tipo concreto cuyo slot `+0x08` devuelve el descriptor. No etiquetar el accessor como `IRGBDFrame` sin una relación de tipos directa.


## V39 — vtables reales y composición de RGBDFrame (2026-11-30)

### Hallazgos confirmados
- El dump de memoria en `0x1805cb3b0` muestra la vtable de `IRGBDFrame`: primer slot `0x18050c370` (destructor/deleting-destructor thunk) y slots siguientes `_purecall`. Esto confirma que `IRGBDFrame` es una interfaz abstracta; no es una clase concreta de accessor ni contiene un getter descriptor implementado.
- La vtable de `RGBDFrame` empieza en `0x1805ce728` y sus slots apuntan a implementaciones concretas (p.ej. `FUN_180524b90`, `FUN_1805255e0`, `FUN_1805255c0`, `FUN_1805255b0`, `FUN_180525660`, `FUN_180525600`, `FUN_1805255f0`, `FUN_180525180`). No se debe confundir esta vtable de frame con la vtable del accessor alojado en cada wrapper.
- `FUN_180524440` instancia `RGBDFrame`: llama al ctor abstracto base, instala vtable `RGBDFrame`, y crea estado interno de `0x248` bytes mediante `FUN_1805243d0`. El cuerpo de `FUN_1805243d0` no quedó exportado en V39 (aunque su llamada está confirmada), así que el detalle de inicialización interna sigue pendiente.
- `FUN_180525180` copia el estado de frame: llama a helpers separados para wrappers Depth (`+0x60`), RGB (`+0xe8`) e IR (`+0x170`). Los tres helpers siguen el mismo patrón de sincronización/copia, pero invocan getters tipados diferentes.
- IR `FUN_180528c90`: toma el shared object del wrapper (`+0x70`) bajo mutex `+0x80`; si existe llama `FUN_180529030` para obtener su descriptor, crea `fs::Image<unsigned_char,1>` vía `FUN_180527eb0` y lo instala en el wrapper destino mediante `FUN_18052a9c0`. Si no hay objeto, limpia/reset del destino.
- RGB `FUN_180528d90` obtiene descriptor por `FUN_1805290c0`, crea `Image<unsigned_char,3>` y lo instala vía `FUN_18052ab60`.
- Depth `FUN_180528e90` obtiene descriptor por `FUN_180529150`, crea `Image<float,1>` y lo instala vía `FUN_18052ad00`.
- Por tanto, los tres subwrappers representan tipos de imagen destino distintos: IR = byte/1 canal; RGB = byte/3 canales; Depth = float/1 canal. El getter IR `FUN_180529030` sigue invocando el virtual `+0x08` sobre el objeto compartido fuente; V39 aún no identifica esa clase/vtable concreta.
- `FUN_18052a7a0` (llamada por `FUN_180525a70`) copia un bloque de parámetros/metadata y asigna `ICameraParameters`; no instala el accessor IR. Es un setter de parámetros del wrapper.

### Conclusión V39
V39 confirma que `IRGBDFrame` es abstracta y que `RGBDFrame` es la clase concreta de frame que agrupa tres wrappers tipados. La copia de frame materializa el wrapper IR como imagen destino `Image<unsigned_char,1>`, pero su accessor fuente continúa siendo una abstracción polimórfica distinta. La ruta exacta del accessor queda acotada a las escrituras del shared object `+0x70` del wrapper IR y su clase de implementación.

### Límites / no demostrado
- No se exportó correctamente el cuerpo de `FUN_1805243d0` (inicializador del bloque de estado de `0x248` bytes).
- La vtable concreta del objeto almacenado en wrapper IR `+0x70` no aparece identificada; `FUN_180529030` todavía hace llamada virtual a `+0x08` sin tipo concreto.
- No se resolvió la semántica de las dos palabras del descriptor ni el formato/orden de las dos muestras `uint16` leídas por `FUN_1805271d0`.
- Análisis estático solamente; no demuestra plugin cargable ni tracking.

### Próximo objetivo V40
Volcar `FUN_1805243d0` y los constructores/destructores del bloque de estado; ampliar el rastreo de escrituras a `wrapper IR +0x70` y de llamadas a `FUN_180529030`. Inspeccionar las vtables de los objetos `RAMAccessor` y de cualquier tipo que se pase a `FUN_18052a9c0`, separándolas de la vtable de `RGBDFrame`. Seguir también los constructores `FUN_180527eb0` y el tipo que implementa el descriptor virtual.


## V40 — accessor RAMAccessor identificado como candidato concreto y wrappers tipados (2026-11-30)

### Hallazgos confirmados
- FUN_180528230 crea un std::_Ref_count_obj<fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>> (control block) y construye el objeto administrado en puVar3+0x10 mediante FUN_1805286d0. El control block usa vftable 0x1805cf228; no confundir esa dirección con la vtable del objeto RAMAccessor.
- FUN_1805286d0 instala en el objeto fs::RAMAccessor<Image<unsigned_char,1>>::vftable ubicada en 0x1805cf1a8 y conserva una referencia compartida al Image subyacente. Esto identifica un tipo concreto de accessor de imagen byte/1 canal que el wrapper IR usa como almacenamiento actual.
- FUN_18052a9c0 crea ese RAMAccessor cuando el wrapper IR (+0x170) aún no tiene objeto en +0x70; si ya existe, consulta virtual +0x10 y, si responde true, invoca virtual +0x20 para actualizarlo. Si no soporta modificación, registra RELEASE ERROR y lo reemplaza con un nuevo RAMAccessor.
- FUN_180529030 (IR), FUN_1805290c0 (RGB) y FUN_180529150 (Depth) son estructuralmente equivalentes: bloquean mutex +0x80, leen shared object +0x70 y llaman a su virtual vtable+0x08 para producir el descriptor de dos palabras; si no hay objeto, limpian ambas palabras. El descriptor es una interfaz del objeto accessor, no un campo fijo del wrapper.
- FUN_180528c90 copia IR entre frames: llama FUN_180529030, crea Image<unsigned_char,1> mediante FUN_180527eb0 y lo instala en destino mediante FUN_18052a9c0. RGB usa Image<unsigned_char,3> y FUN_180528020; Depth usa Image<float,1> y FUN_180528190.
- FUN_1805286d0 demuestra que RAMAccessor<Image<unsigned_char,1>> mantiene shared ownership del objeto Image; no es el control block en sí. Es la primera clase concreta localizada que encaja con el getter virtual +0x08, pero falta inspeccionar la implementación de ese slot en 0x1805cf1a8.
- FUN_180524440 crea RGBDFrame con un bloque de estado de 0x248 bytes y llama FUN_1805243d0. V40 no exportó el cuerpo de ese constructor; solo confirma tamaño, asignación y llamada.
- La vtable IRGBDFrame (0x1805cb3b0) tiene destructor thunk seguido de slots _purecall; RGBDFrame (0x1805ce728) es implementación concreta. Su vtable no es la del RAMAccessor.
- FUN_180525180 copia wrappers Depth +0x60, RGB +0xe8, IR +0x170 independientemente, y también copia estado adicional +0x1f8 y campos +0x208..+0x245.

### Conclusión V40
Se localizó la primera clase concreta de accessor relevante: fs::RAMAccessor<Image<unsigned_char,1>> con vtable de objeto 0x1805cf1a8. FUN_180528230 y FUN_1805286d0 la instalan en el wrapper IR cuando se materializa/actualiza una imagen de un canal. Es el candidato principal para resolver el virtual descriptor getter +0x08; sin embargo V40 no volcó la tabla ni el método en esa dirección, por lo que no se debe afirmar aún que ese slot está completamente resuelto ni que todos los producers usan esa misma clase.

### Límites / no demostrado
- FUN_1805243d0 no se exportó como función independiente; no se conoce la inicialización completa del bloque 0x248.
- No se inspeccionó el cuerpo de la vtable RAMAccessor en 0x1805cf1a8 ni se verificó su slot +0x08.
- La semántica exacta de las dos palabras del descriptor y de los dos grupos de muestras uint16 de FUN_1805271d0 sigue abierta.
- Análisis estático únicamente; sin prueba de plugin cargable, frames FaceShift en vivo ni tracking.

### Próximo objetivo V41
Exportar explícitamente FUN_1805243d0; volcar memoria alrededor de 0x1805cf1a8 (vtable RAMAccessor IR) y sus slots, incluyendo referencias a funciones; inspeccionar implementaciones de +0x08, +0x10 y +0x20. Localizar vtables equivalentes para RAMAccessor<Image<unsigned_char,3>> y RAMAccessor<Image<float,1>>, y comprobar si los tres getters devuelven descriptor con layout común. Rastrear todos los callsites de FUN_18052a9c0 para separar accessor construido localmente de accessor que llega desde FrameCombiner.


## V41 — IR accessor vtable dump attempt (2026-11-30)

- Output: `analysis/v41` (Ghidra export; 340,593 characters).
- V41 reconfirmed the concrete IR storage wrapper path:
  - `FUN_180528230` allocates a shared control block whose managed object begins at `+0x10`, then calls `FUN_1805286d0`.
  - `FUN_1805286d0` writes `fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>::vftable` at `0x1805cf1a8`, and retains shared ownership of the underlying image.
  - Important distinction: `0x1805cf228` is the shared-control-block vtable, not the RAMAccessor object's vtable.
  - `FUN_18052a9c0` remains the IR wrapper's shared-accessor create/update path; `FUN_180529030` still dispatches descriptor retrieval through virtual slot `+0x08`.
- `IRGBDFrame` vtable at `0x1805cb3b0` is abstract: destructor thunk followed by `_purecall` entries. `RGBDFrame` concrete vtable at `0x1805ce728` has distinct methods for Depth/RGB/IR wrappers. This confirms the frame interface is not the IR source accessor.
- `FUN_180524440` constructs concrete `RGBDFrame`, installs vtable `0x1805ce728`, initializes base fields, allocates a 0x248-byte state block and calls `FUN_1805243d0`. V41 did not include the body of `FUN_1805243d0` in its final output, so its state initialization remains unresolved.
- **V41 limitation:** the output contains only the first three memory dumps (`0x1805cb3b0`, `0x1805ce728`, `0x1805ce700`). The later requested dumps around `0x1805cf1a8` / `0x1805cf020` are absent, so V41 did not actually enumerate the RAMAccessor vtable entries. The direct vtable address is established by constructor code, but virtual slot `+0x08` implementation remains unverified.
- The IR remapper `FUN_1805271d0` continues to read two separate groups of uint16 samples, apply separate bilinear weight groups, sum and shift right 7 into byte output. Source descriptor semantics and physical plane identity remain unknown.
- No claim of FaceShift host loading, live frame delivery, or tracking is supported by this static analysis.
- Next: V42 will make memory/reference dumping exception-safe, dump the exact RAMAccessor vtable and surrounding candidate vtables, trace xrefs to `0x1805cf1a8`, and explicitly export `FUN_1805243d0` plus the concrete accessor constructor/virtual methods if discoverable.


## V42 — RGBDFrame state initialization and failed extended memory dump (2026-11-30)

- Output: `analysis/v42` (344,633 characters; script reached `V42 COMPLETE`).
- **New concrete state-layout evidence:** `FUN_1805243d0`, called by `FUN_180524440` after allocating 0x248 bytes for `RGBDFrame`, initializes the state block:
  - `FUN_1805285b0(state + 0x60)` — Depth wrapper;
  - `FUN_1805285b0(state + 0xe8)` — RGB wrapper;
  - `FUN_1805285b0(state + 0x170)` — IR wrapper;
  - `FUN_18052b830(state + 0x1f8)` — additional frame state;
  - `FUN_18052af80(state + 0x208)` — additional state/metadata;
  - zeroes the 16-bit field at `state + 0x244`.
- `FUN_1805285f0` initializes/copies a pooled image buffer: clears its fields, obtains `fs::pooled_allocator()`, calls `FUN_18051b2e0` to size storage, then memcpy's the source bytes. This is an image-buffer helper, not evidence of the IR source accessor class.
- **Critical V42 script defect:** only three `V42 MEMORY` sections were emitted. In the committed Java source, the lines after the third dump were accidentally joined to the preceding `//` comment by literal characters `\\n`, so the intended dumps of `0x1805cf000`, `0x1805cf400`, `0x1805cf1a8`, `0x1805cf020`, `0x1805cf228` and the three address-xref calls were commented out. Therefore V42 still did not inspect the RAMAccessor vtable entries. The absence is a script-generation defect, not evidence that those addresses have no references.
- The `FUN_1805243d0` initialization confirms separate Depth/RGB/IR wrapper construction and their offsets, but does not identify the source accessor vtable or the descriptor semantics returned by virtual slot `+0x08`.
- No claim of FaceShift host loading, live frame delivery, or tracking is supported.
- Next: V43 corrects the accidental comment continuation, makes each memory dump independently visible, and prints explicit markers before/after every target dump and address-xref query. It will reuse the same analysis roots and keep the output as a single file.


## V43 — accessor vtables y virtual getter IR (2026-11-30)

- Output `analysis/v43` leído completo (360,198 caracteres; `V43 COMPLETE`, 43 funciones). La corrección de V43 sí ejecutó los volcados y xrefs que V42 había dejado comentados.
- El volcado exacto de la vtable en `0x1805cf1a8`, instalada por `FUN_1805286d0` en `fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>`, contiene slots:
  - `+0x00 -> FUN_180528b40`
  - `+0x08 -> FUN_180528f90`
  - `+0x10 -> FUN_18052aea0`
  - `+0x18 -> FUN_180528f90`
  - `+0x20 -> FUN_18052a9b0`
- Por tanto, la llamada virtual `vtable + 0x08` observada en `FUN_180529030` tiene ahora un candidato concreto y fuertemente respaldado para la instancia RAMAccessor: `FUN_180528f90`. Aún falta exportar/decompilar esa función para confirmar cómo llena los dos words del descriptor y si ese mismo tipo de accessor es el que llega al wrapper IR en todos los caminos.
- Vtable vecina en `0x1805cf000` comparte `+0x08 -> FUN_180528f90`, pero su slot `+0x00` es `FUN_180528ba0`; indica otro tipo/instancia compatible con la misma implementación de getter. No se debe asumir que es el productor IR sin rastrear constructores y xrefs.
- La vtable en `0x1805cf400` es distinta: `+0x00 -> FUN_18052c8a0`, `+0x08 -> FUN_18052c840`, y otras entradas incluyen `FUN_18052c960`, `FUN_18052c900`, `FUN_18052d040`, `FUN_18052d140`; no atribuirla al IR todavía.
- Xrefs a `0x1805cf1a8`: solo referencias de `FUN_1805286d0` y `FUN_180528880` (4 ubicaciones), coherente con construcción/copia de RAMAccessor. Xrefs a `0x1805cf020`: 0; esa dirección pertenece a texto/assert dentro del volcado de `0x1805cf000`, no es una vtable independiente. `0x1805cf228` sigue siendo el control block shared_ptr, no el accessor.
- Conclusión: V43 resuelve el destino candidato del virtual getter `+0x08` para RAMAccessor, pero no aún la semántica del descriptor, su layout exacto, ni el tipo concreto del accessor que FrameCombiner transfiere al IR wrapper.
- Siguiente análisis: exportar `FUN_180528f90`, `FUN_180528b40`, `FUN_180528ba0`, `FUN_18052aea0`, `FUN_18052a9b0`, además de `FUN_180528880` y xrefs/constructores asociados. Seguir también los destinos `FUN_18052c840/FUN_18052d140` por separado para descartar otras familias de accessor.


## V44 — RAMAccessor virtual getter: shared ownership pair, not pixel descriptor (2026-11-30)

Output: `analysis/v44` (SHA `ec8a5201b34c2eee4f58c2e1394a9d86ca9fb1b0`), complete: 44 caller functions dumped.

- V43 had identified the vtable at `0x1805cf1a8` as `fs::RAMAccessor<fs::two_d::Image<unsigned_char,1>>`, with slot `+0x08 -> FUN_180528f90`. V44 exports that method's body.
- `FUN_180528f90` zero-initializes a two-qword output at `param_2`, reads qwords from source object offsets `+0x08` and `+0x10`, increments the reference count at the control block's `+0x08`, then calls `FUN_180524bf0` to populate the output pair. This is shared-ownership copy/assignment behavior, not direct pixel-descriptor serialization.
- `FUN_180528a30` independently confirms the two-qword pair semantics: reads source pair `param_2[0..1]`, increments control-block refcount, assigns both qwords into destination, and releases the destination's prior control block. This is a shared-pointer-like pair (stored pointer + control block), not a width/stride pair by itself.
- `FUN_180528880` is the RAMAccessor<Image<uint8_t,1>> destructor path: it releases the shared control block at object offset `+0x10`, then restores the base `fs::Accessor<Image<uint8_t,1>>` vtable. `FUN_180528b40` invokes it and conditionally deletes the object.
- The alternate vtable family at `0x1805cf000` uses a different destructor/base vtable (`FUN_180528ba0` → `FUN_1805289a0`) but shares getter `FUN_180528f90`, mutable check `FUN_18052aea0`, and update entry `FUN_18052a9b0`. This suggests another specialization/layout shares the same shared-pair getter; its exact template type is not established here.
- A distinct family at `0x1805cf400` uses a different set of functions (`FUN_18052c840`, `FUN_18052c8a0`, `FUN_18052c900`, `FUN_18052c960`), each copying nine 32-bit values to/from a parameter object. This is not the same two-qword shared-pointer getter and should not be conflated with the IR RAMAccessor.
- Important limitation: V44 does **not** recover `FUN_180524bf0` itself, the concrete object/control-block types behind the pair, or the ultimate source data layout consumed downstream. The existing two-uint16 sampling behavior in `FUN_1805271d0` remains unresolved. Do not claim that V44 identifies the two sampled planes or descriptor field semantics.

### Next investigation

Export `FUN_180524bf0` and follow the actual object pointer copied out by `FUN_180528f90` into the producer path feeding the IR wrapper. Trace constructors/assignments of the source accessor object (including the alternate `0x1805cf000` family) and connect the resulting object to `FUN_1805271d0`'s two uint16 reads. Keep the scope narrow: one V45 script/output cycle.


## V45 — confirms shared_ptr-style ownership pair; source image type still unresolved (2026-11-30)

Output: `analysis/v45` (SHA `a594c14b01312a26c8cf65447f413aab35815b3f`), `CALLER_FUNCTIONS_DUMPED=75`, `V45 COMPLETE`.

- `FUN_180524bf0` is a generic two-qword shared-ownership assignment helper. It receives destination pair at `param_1`, incoming object pointer `param_2`, and incoming control block `param_3`; it releases the old control block with atomic reference-count decrements / virtual destruction when needed, then stores both incoming qwords. This supports the interpretation that `FUN_180528f90` returns a shared_ptr-like pair, not a width/stride descriptor.
- `FUN_180528f90` reads the object pointer from accessor offset `+0x08`, control block from `+0x10`, increments the control block's strong reference count at `+0x08`, and copies the pair through `FUN_180524bf0`.
- Critical distinction: the vtable at `0x1805cf1a8` is explicitly `RAMAccessor<Image<unsigned_char,1>>`, installed by the IR wrapper's destination update path `FUN_18052a9c0`. Its getter explains how that accessor exposes its owned Image object; it does **not** yet prove that the source object entering `FUN_5271d0` has the same image template or memory layout.
- `FUN_180528c90` rebuilds the IR wrapper by reading the existing shared accessor under mutex, calling `FUN_180529030` to copy its owned object pair, creating/rebuilding an `Image<unsigned_char,1>` via `FUN_180527eb0`, then installing it with `FUN_18052a9c0`. This is the IR output/cache rebuild path, not identification of the original producer's source image type.
- `FUN_1805271d0` remains consistent with the prior findings: it treats the first argument as an Image-like object (dimension at offset 0 and data pointer at +8), reads four `uint16` values per remapped pixel from two related base addresses, applies two separate 4-weight bilinear groups (weights normalized by 128), sums and shifts right 7, and writes byte output. The concrete source Image type and why it contains the two uint16 sample planes remain unresolved.
- `FUN_180522f80` again confirms the FrameCombiner's RGB/Depth/IR stream gates and its frame matching/queue handling. For IR handoff it obtains the candidate frame's IR wrapper and accessor, then copies/installs that shared object into the accumulated frame. This establishes the frame-to-frame handoff but does not name the concrete source accessor specialization.

### V45 conclusion / next step

The earlier wording “descriptor” should be treated cautiously: for the identified RAMAccessor specialization, virtual +0x08 returns a shared ownership pair pointing to an Image object. Do not equate that with the actual pixel descriptor or infer the source template type. Next trace the concrete accessor specialization and Image constructor at the **producer side** before the IR frame enters FrameCombiner, and correlate its Image layout with the two uint16 reads in `FUN_5271d0`.


## V46 — IR accessor chain vs. sensor-side frame/image producers

Output: `analysis/v46` (SHA `c551f4702d09e2c7f2de5ef71f718bdc8fa10334`), complete marker present; `CALLER_FUNCTIONS_DUMPED=78`.

- Reconfirmed the IR consumer chain: `FUN_180515030` checks the IR wrapper (`FUN_180524120` / `FUN_180528fd0`), obtains its source object via `FUN_180529030`, invokes `FUN_1805271d0`, then installs a newly allocated `Image<unsigned_char,1>` via `FUN_180525a60` / `FUN_18052a9c0`.
- `FUN_180528230` explicitly constructs `RAMAccessor<Image<unsigned_char,1>>`; its vtable is the destination/cache accessor used by the IR wrapper. It is not evidence that the incoming source accessor passed to `FUN_1805271d0` has the same specialization.
- `FUN_1805271d0` continues to show two uint16 sample streams per remapped output position, with two independent bilinear coefficient groups and normalization by 128. Source object type, two-plane meaning, and descriptor semantics remain unresolved.
- `FUN_180522f80` is confirmed as a timestamp-based FrameCombiner. It queries RGB/Depth/IR gates (+0x48/+0x08/+0xf0), compares candidate timestamps through virtual +0xa8, uses tolerance at combiner +0xc4, and carries per-stream queues. `FUN_180522e80` rejects non-increasing/out-of-order frames and logs “frame out of order, ignoring”.
- The V46 caller inventory exposed a separate sensor-side construction path worth tracing next: `FUN_1804fee90` constructs a shared `MSKinectSensorDriver`; `FUN_18050f680` allocates a 0x2a8-byte object via `FUN_18050b770` and wraps it as `MSKinectSensor`; `FUN_180509550` creates an `RGBDFrame`; `FUN_180509370` creates `Image<unsigned_char,3>`; `FUN_180509460` creates `Image<float,1>`. These are identified constructor/allocation roles, not yet proven as the IR source producer.
- V46 did not resolve the source accessor specialization or identify the meaning of the two uint16 reads. Next trace should follow `MSKinectSensorDriver`/sensor initialization and the xrefs/callers of the RGBDFrame and image constructors, rather than repeat the destination RAMAccessor analysis.
- Script-quality note: the V46 script's vtable-dump section contains a literal escaped newline after a line comment; V47 will repair this and add explicit xrefs/roots for the sensor-side constructors and initialization functions.



## V47 — next trace prepared (not yet executed)

- Added `analysis/ExportFaceShiftIRSourceV47.java` to follow the newly exposed sensor-side path: `MSKinectSensorDriver` construction (`FUN_180503a10` / `FUN_1804fee90`), `MSKinectSensor` construction (`FUN_18050b770` / `FUN_18050f680`), stream/frame initialization, and callers of `RGBDFrame` / RGB image / float image constructors (`FUN_180509550`, `FUN_180509370`, `FUN_180509460`).
- Retains the IR consumer and FrameCombiner roots for correlation, but adds xref discovery around these source-side roots. Also repairs escaped line breaks in the vtable/xref dump section so the subsequent dump statements are not swallowed by a 

## V48 — consolidated sensor-to-IR export prepared (not yet executed)

- Added `analysis/ExportFaceShiftIRSourceV48.java` as the single next Ghidra run. It consolidates the V47 sensor initialization, frame/image constructor, IR consumer, FrameCombiner, wrapper/accessor, and shared-ownership roots; V48 supersedes V47 for the next execution, so the user need not run both.
- Adds a bounded three-level caller-lineage pass (up to 180 nodes; up to 160 incoming references per node) rooted at plugin construction, driver construction, sensor construction/initialization, stream registration, RGBDFrame/image constructors, FrameCombiner, and IR consumer/accessor functions. This is intended to bridge the gap between isolated constructors and the actual sensor-to-frame producer call path.
- Retains direct xref/caller decompilation and function-name inventory. Duplicate root addresses are harmless because the function dump uses an entry-point de-duplication set.
- Corrects V47's literal backslash-n formatting in memory/xref section headers. Static sanity checks on V48: class/file name aligned, V48 markers present, no V47 markers, balanced braces, and the lineage pass is wired into `run()`. This is a source-level check only; V48 has not been compiled or executed in Ghidra.
- Expected output filename: `analysis/v48`. At the next PC session, run only V48 and save the complete output there; V47 need not be run separately.


### V48 static refinement
- Refinement after reviewing the first consolidated draft: the bounded caller-lineage pass now retains discovered upstream caller functions and merges them into the decompilation queue (after the direct root callers). This makes the three-level lineage useful not only as a name/reference map but also as candidate pseudocode for the sensor-to-frame producer path.
- The cap remains 180 lineage nodes and 140 decompiled caller functions overall; duplicate functions are suppressed by the existing entry-point set. Static checks after this refinement: class/file name aligned, no stale V47 markers, balanced braces, lineage capture and merge present. No Ghidra execution/compilation claimed.


## V46 re-analysis — sensor per-frame constructor path (static review)

A focused reread of the already committed `analysis/v46` pseudocode clarifies the sensor-side path and narrows what is still missing:

- `FUN_180510d40` is a per-frame sensor update path. After checking sensor/stream state and optionally running the one-shot calibration path, it obtains global clock time and creates an `fs::RGBDFrame` through `FUN_180509550`. It writes frame metadata/timestamp through virtual calls and copies two frame-side metadata blocks via `FUN_1805193f0` → `FUN_180524140` and `FUN_1805198a0` → `FUN_1805259f0`.
- In this same update, `FUN_180509460` constructs an `fs::two_d::Image<float,1>` for depth. The function reads uint16 values from the sensor depth buffer at `param_1+0x30`, shifts each right by 3, converts to float, and writes horizontally reversed rows before installing through `FUN_180524190`.
- `FUN_180509370` constructs an `fs::two_d::Image<unsigned_char,3>` for RGB. The function copies the three color channels from the sensor buffer at `param_1+0x38` in BGR-to-RGB order, ignores the fourth byte, horizontally reverses each row, and installs through `FUN_180525a80`.
- After those two image installations, the path clears two sensor-state bytes and invokes `FUN_18051a3a0` with argument `3`. This is a strong direct RGB+Depth frame-construction path, but the shown body does not construct or install the IR image. Do not infer that the IR producer is absent: the IR stream may be populated in a separate producer/dispatch path or through another callback.
- `FUN_180509550` allocates a shared `fs::RGBDFrame` control block and calls `FUN_180524440` for the frame object. `FUN_180509370` and `FUN_180509460` allocate pooled image objects of the concrete RGB3 and float1 specializations respectively. Their only direct code xrefs shown in V46 are the corresponding calls from `FUN_180510d40`.
- `FUN_18050f680` allocates a 0x2a8-byte sensor object using `FUN_18050b770`, wraps it as `fs::MSKinectSensor` using `FUN_180506d10`, then transfers shared ownership. The constructor body `FUN_18050b770` still needs V48 output for field layout and stream/callback initialization.
- V48 was expanded to include `FUN_180510990`, `FUN_180519350`, `FUN_1805193f0`, `FUN_1805198a0`, `FUN_180519c60`, `FUN_180506d10`, image storage helpers `FUN_18050f760` / `FUN_18050f910`, and sensor lifecycle callers `FUN_18050636e`, `FUN_180506e50`, `FUN_1805111d0`. The caller-lineage seeds now include the per-frame updater and its metadata helpers.

Interpretation boundary: these facts are from static pseudocode/listings in the existing V46 export, not a new Ghidra run. The sensor path strongly confirms Kinect v1 packed-depth and RGB conversion behavior; it does not establish that the IR source accessor uses either of these image types or that Kinect v2 should reproduce the v1 packed-depth conversion.


## V46 re-analysis — sensor lifecycle, callback and work queue leads

A second focused review of existing V46 pseudocode surfaced additional sensor-lifecycle infrastructure. These are static interpretations of the exported code, not runtime observations:

- `FUN_1804ff8e0` first copies a shared object from a holder at `this+0x68`. If absent, it calls `FUN_1804fee90` to create/obtain the driver object, transfers shared ownership into holder fields `+0x68/+0x70`, then returns a retained shared pointer. This is consistent with lazy initialization of a shared sensor/driver resource; exact class role should be verified from constructor/caller context.
- `FUN_1805158d0` allocates a shared `boost::signals2::scoped_connection` and moves a connection-like pair into it. This is evidence of signal/slot connection lifetime management, but the signal identity and callback target are not identified by this function alone.
- `FUN_18051bcc0` allocates a shared control block typed as `fs::BlockingQueue<std::pair<std::shared_ptr<fs::Sensor>, std::function<void()>>>`. This identifies a queue whose elements pair a Sensor shared pointer with a no-argument task. It is a strong lead for asynchronous sensor work/callback dispatch, not proof that the queue carries image frames or IR buffers.
- `FUN_1805145f0` wraps a `fs::GlobalClockSynchronizer` shared object; this may be relevant to frame timing, but no direct IR relation is established.
- `FUN_18050bb50` copies a sensor/config-like structure and several subobjects via `FUN_18050b320` and `FUN_18050b600`, then retains a shared pointer from source offsets around `+0x200`. Its exact fields and meaning remain unresolved.
- V48 now includes these functions and the helper routines `FUN_18050b320` / `FUN_18050b600`, with lineage seeds for the lazy driver holder, scoped connection, and typed BlockingQueue control block. This should help expose who creates the queue, who connects callbacks, and which task function is submitted.

Next reverse-engineering target: inspect callers and xrefs of the queue holder and connection wrapper, then identify the actual `std::function<void()>` target and the code that receives the resulting sensor/frame. Do not equate the task queue with the per-stream FrameCombiner queues until code shows that relationship.
