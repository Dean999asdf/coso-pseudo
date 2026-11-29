# Technical Log — FaceShift Kinect v2

Chronological evidence log. Distinguish confirmed observations from hypotheses.

## 2026-11-26 — Hardware baseline
- User reported Kinect Configuration Verifier sees Kinect v2 RGB and depth.
- USB 3.0 port identity was not established in that session.
- Constraint: avoid Zadig / broad driver replacement because the existing Kinect stack must remain usable.

## 2026-11-27 — libfreenect2 / OpenNI2 route
- User reported libfreenect2 0.2.0 and Protonect RGB + depth working smoothly; OpenGL viewer active.
- Chosen route: Kinect v2 → libfreenect2 → OpenNI2 → FaceShift; Unity explicitly out of scope.
- Prior investigation identified C:\KinectDev\libfreenect2\src\openni2\DeviceDriver.cpp.
- A prior suggested compatibility experiment was changing the OpenNI2 device name from Kinect to PS1080, while retaining VID 0x045E and PID 0x0601. Treat this as a proposed/tested-in-debugger compatibility clue, not proof that FaceShift accepts the device or that this patch is currently present.
- Prior WinDbg breakpoint at absolute address 00007ffb42995b2c did not trigger; likely ASLR/module-base mismatch. Recompute using current lm m fs_1_OpenNI2SensorPlugin output and the relevant RVA.

## 2026-11-28 — Ghidra / FaceShift plugin reverse engineering
- Main binary under investigation: MSKinectSensorPlugin.dll; Ghidra export previously supplied as fs-1_MSKinectSensorPlugin.dll.c.
- Functions explicitly under investigation: FUN_18050b770 and FUN_18050b880; intended next task is to inspect both decompilations and establish their call/data relationship, especially initialization/listening.
- Previously supplied WinDbg/disassembly clue at 18050b896: MOV dword ptr [RCX + 0x28], 2. Context/meaning not yet established; do not infer its semantic role without callers and object layout.
- Recovered decompilation FUN_18051a3a0 (available in prior chat/file search) processes frame data. It:
  - obtains a frame sequence/timestamp and adds a time sample to GlobalClockSynchronizer;
  - queries frame capabilities via virtual calls;
  - processes RGB/depth/other frame paths conditionally;
  - on a depth-enabled path, obtains depth data and emits the log/assert text "assert data failed. invalid depth" followed by dump handling if the depth pointer is null;
  - queues processed image data.
- This indicates a null depth pointer can cause a fatal path when depth processing is enabled. It does not prove this is the current crash without matching runtime stack/logs.
- A prior chat recovered a runtime note claiming serial 007406443747, depth 512x424, another requested depth mode 640x480, and module freenect2-openni2.dll. Re-verify against the original WinDbg log before treating as confirmed current state.

## Repository evidence
- Repo: https://github.com/Dean999asdf/coso-pseudo
- Default branch: main.
- Commit 056d3322d1ea8991a2e7f794d59a4777f9b953b2: “Add split FaceShift pseudocode”.
- Commit 3bdb32b4459a218045a01780fd1cf7a4b3616243: “Split FaceShift pseudocode into smaller chunks”.
- The split files are named coso.pseudo.part-* onward. The first two commits include overlapping naming styles (part-00 and part-000); inspect actual tree carefully and do not assume numeric names are unique/contiguous.
- README currently only says “FaceShift Kinect integration research”.

## Evidence discipline
For every new finding, record:
- date/time and tool (Ghidra, WinDbg, runtime test);
- binary/module and exact function/RVA/address;
- exact observation or relevant excerpt;
- interpretation, clearly marked as hypothesis if not proven;
- next test that would falsify/confirm it.

## 2026-11-28 — Direct inspection of split pseudocode (GitHub, part-047)
Source: `coso.pseudo.part-047`, fetched from the repository; functions and excerpts below were inspected directly.

### `FUN_18050b770` — `fs::MSKinectSensor` construction
- Sets the object's vtable to `fs::MSKinectSensor::vftable`.
- Allocates a `0x68`-byte helper object.
- Calls `FUN_18050b880` to initialize that helper object. Ghidra's displayed callee prototype only shows two parameters, while the caller passes more arguments; this signature/ABI discrepancy needs rechecking in Ghidra before interpreting the extra values.
- Stores the returned helper pointer at `param_1[0x54]`.
- Initializes several synchronization/state members through `FUN_1805212e0`, `FUN_1805213a0`, and repeated `FUN_18051de70` calls.
- This is constructor/setup code, not evidence by itself of a listening thread or callback registration.

### `FUN_18050b880` — helper object + frame buffer allocation
- Stores its second argument at `*param_1`, initializes two integer mode fields to `2` at offsets `+0x28` and `+0x2C`, and clears surrounding fields.
- The mode switch maps index `2` to width `0x280` (640) and height `0x1e0` (480); index `3` maps to 1280x960; indices 0 and 1 map to 80x60 and 320x240.
- Allocates one buffer at `param_1[6]` sized `width * height * 2` bytes and another at `param_1[7]` sized `width * height * 4` bytes.
- Strong interpretation: the helper defaults to 640x480 for both configured dimensions and allocates 16-bit and 32-bit per-pixel buffers. Exact semantic identity (depth vs color, pixel formats, whether these modes correspond to sensor outputs) still needs corroboration from consumers/callers.
- This is a concrete clue for the previously seen 640x480 request, but it does NOT yet prove a mismatch with libfreenect2's native 512x424 depth mode or identify the crash root cause.

### Cross-reference / caller clue
- In the same chunk, another function at approximately `18050c...` allocates a `0x2a8`-byte object and calls `FUN_18050b770`; inspect the complete function header and call context in Ghidra to identify the owning factory/constructor path.
- The chunk contains only the constructor's direct caller reference for `FUN_18050b770` and its internal call to `FUN_18050b880` in the inspected text.
- The previously noted instruction `MOV dword ptr [RCX + 0x28], 2` is consistent with the mode field initialized to 2 here, but address/function context must still be matched exactly before claiming they are the same instruction.

### Confidence
- Confirmed from pseudocode: vtable assignment, helper allocation, mode defaults, dimensions selected by mode, buffer allocation sizes.
- Hypothesis: first buffer is a 16-bit depth buffer and second is a 32-bit color/RGBA buffer.
- Not established: listener lifecycle, sensor enumeration, actual stream formats, runtime crash causality.

### Factory path identified
- The direct caller previously noted near `18050c...` is actually `FUN_18050f680` at `18050f680`.
- It allocates `0x2a8` bytes, calls `FUN_18050b770(local_18,param_2,param_3,param_4,param_5)`, then passes the resulting object through `FUN_180506d10`, `FUN_180524bf0`, and `FUN_18051b230`.
- This confirms `FUN_18050b770` is reached through a factory/shared-pointer style construction path. It still does not show a listening callback or prove which of the later calls starts streaming; those callees are the next targets.

## 2026-11-28 — Base `fs::Sensor` settings and callback wiring (part-047)

### `FUN_180516ee0` — base Sensor constructor
- Sets the object's vtable to `fs::Sensor::vftable`.
- Creates named sensor settings:
  - `Stream frames.`
  - `Stream color frames.` / `Stream RGB`
  - `Stream depth frames.` / `Stream Depth`
  - `Stream infra-red frames.` / `Stream IR`
  - `RGB scale`, `Depth scale`, `IR scale`
  - `Undistort color`, `Undistort depth`, `Undistort IR`
  - `Rotation`, `Principal Point Offset`, `Depth Cutoff`
- RGB, depth and IR scaling settings are initialized with defaults represented by float `1.0` and min/max-like values `0.1` (exact UI semantics need checking).
- Depth cutoff is initialized with `3000` (likely millimeters, but unit needs confirmation from consumers).
- Registers setting-change callbacks using `FUN_180515b30` and `FUN_180515bc0`.

### `FUN_180515b30` and `FUN_180515bc0` — settings callbacks
- Both obtain the sensor's helper object via `param_1[0x53]` and lock its mutex at offset `+0xA0`.
- `FUN_180515b30` calls `FUN_180521340`, then invokes the virtual method at sensor vtable offset `+0x10`.
- `FUN_180515bc0` calls `FUN_1805213a0`, then invokes the same virtual method at vtable offset `+0x10`.
- These are setting-change callbacks, not evidence of the frame-listener callback. The vtable method at `+0x10` is now a high-priority target: it likely applies a setting change / triggers reconfiguration, but this must be confirmed from the vtable and implementation.

### `FUN_180516ad0` — helper/state initialization
- Initializes a state structure, creates a mutex, and fills a rotation-mode list using `fs::RotationMode2String`.
- Not a listener start routine based on the inspected pseudocode.

### `FUN_180516c20` — additional sensor/device state object
- Copies three string-like constructor arguments and several scalar arguments into a state object.
- Constructs a `GlobalClockSynchronizer` with arguments including `100` and a forwarded parameter.
- Initializes mutexes and multiple Boost.Signals2 signal objects (two void() signals and two string-taking signals are visible in the decompilation).
- This suggests event/notification plumbing is present in the device/sensor state, but the exact events and consumers still need mapping.

### Interpretation / next pivot
- We now have direct evidence that the generic FaceShift Sensor API exposes independent RGB, Depth and IR stream toggles, plus scaling/undistortion settings.
- The next decisive step is to map `fs::MSKinectSensor::vftable`, especially virtual slots `+0x10` and any methods related to start/stop/update/listen; then follow the device-state signal connections.
- No claim yet that the native Kinect plugin itself starts a listener in any of the functions inspected so far.

## 2026-11-28 — MSKinectSensor destructor and vtable evidence

- `FUN_18050c4b0` is the MSKinectSensor destructor/deleting-destructor path. It reads the auxiliary object at `this[0x54]`, restores `fs::MSKinectSensor::vftable`, frees the two owned buffers at auxiliary offsets `+0x30` and `+0x38`, frees the auxiliary object, then calls `FUN_1805182e0(this)` for base-class cleanup.
- This independently confirms that the two buffers allocated by `FUN_18050b880` are owned by the MSKinectSensor helper object and are released with the sensor. Their exact pixel semantics are still not established.
- The inspected functions around `0x18050c0e0–0x18050c590` are mostly copy/destructor and math/geometry helpers; they do not expose the MSKinectSensor virtual method table.
- The only direct vtable evidence in this chunk is assignment of `fs::MSKinectSensor::vftable` in the constructor `FUN_18050b770` and destructor `FUN_18050c4b0`. The actual vtable slot contents are not present in the extracted pseudocode section, so do not infer the implementation of slot `+0x10` yet.
- To resolve slots, obtain the Ghidra Listing/data view for the global `fs::MSKinectSensor::vftable` (pointer array and target addresses), or export the vtable/data symbols separately. Then map each target address to its decompiled function.


## 2026-11-28 — Follow-up: factory path and constructor argument audit

Source: direct fetch of `coso.pseudo.part-047` from the repository default branch; inspected function bodies and exact call site.

### `FUN_18050f680` — factory/shared ownership path
- Allocates `0x2a8` bytes with `operator_new`.
- Calls `FUN_18050b770(local_18,param_2,param_3,param_4,param_5)`.
- Wraps/forwards the resulting object through `FUN_180506d10`, `FUN_180524bf0`, and `FUN_18051b230`.
- This confirms a factory/shared-pointer-style construction path for `fs::MSKinectSensor`; it does not prove stream startup or listener registration.

### `FUN_18050b770` → `FUN_18050b880` argument discrepancy
- The constructor calls `FUN_18050b880(local_18,param_5,param_3,param_4,uVar2,uVar3,uVar4,uVar5,uVar6)`.
- The exported decompilation prototype/body for `FUN_18050b880` declares and uses only `param_1` and `param_2`; it stores `param_2` at the helper object's first pointer-sized field and uses the mode fields initialized to 2 for buffer sizing.
- Therefore, only the first two formal parameters are evidenced as consumed by this decompilation. The additional apparent call arguments must not be treated as effective configuration until the Ghidra Listing/calling convention and function boundary are checked.
- The two mode fields are set to 2 at helper offsets `+0x28` and `+0x2C`; both mode branches select 640x480. Allocations are width*height*2 and width*height*4 bytes respectively.

### Vtable status
- `fs::MSKinectSensor::vftable` occurs as a symbol reference in the constructor and destructor bodies in part-047, but the pointer array itself is not present in this chunk.
- No virtual slot targets are confirmed by this fetch. In particular, slot `+0x10` must not yet be named as a start/stop/listener method.
- Next decisive evidence: export the global vtable data from Ghidra Listing/Data view (pointer array and target addresses), then map targets to decompilations.

### Confidence / limits
- Confirmed: factory allocation and constructor call chain above; helper initialization call and stored helper pointer at `this[0x54]`; apparent prototype/call-site discrepancy.
- Not established: listener lifecycle, stream startup, callback registration, actual semantics of both helper buffers, or crash causality.


### Repository chunk cross-check
- Fetched `coso.pseudo.part-046` and `coso.pseudo.part-048` from the default branch and searched their contents for `fs::MSKinectSensor::vftable`, `PTR_fs::MSKinectSensor`, and the constructor/destructor symbols.
- Neither adjacent chunk contained the MSKinectSensor vtable declaration/pointer array. Part-048 contains unrelated references into the `0x1805c...` address range, which are not sufficient to identify the table.
- Conclusion: the vtable cannot be reconstructed reliably from the currently inspected adjacent text chunks. The required next evidence is a direct Ghidra Listing/Data export or a dump of the global symbol's pointer entries.

## 2026-11-28 — Generic frame-processing path and invalid-depth assertion

Source: coso.pseudo.part-047, full decompilation of FUN_18051a3a0 at address 0x18051a3a0.

### FUN_18051a3a0 — frame ingestion / generic Sensor processing
- Takes param_2 as a shared-pointer-like frame object; obtains a frame sequence/index through virtual slot +0xC8 on its frame interface and uses it to select/update per-frame camera-parameter state.
- Samples the frame timestamp through virtual slot +0xA8, calls GlobalClockSynchronizer::add_time_sample, and invokes another frame-interface method at +0xD8.
- Locks the sensor-state mutex at param_1 + 0x298 + 0xA0.
- Checks stream/settings state and conditionally accesses color/IR/depth-related frame interfaces. In particular, the depth path calls virtual slot +0x40 on the frame interface to obtain depth data.
- If depth processing is enabled and the depth cutoff value is positive, a null result from virtual slot +0x40 triggers the explicit release assertion: assert data failed. invalid depth at Sensor.cpp line 0x28f, followed by dump generation.
- When depth data is non-null, the function obtains frame width and height from virtual slots +0x10 and +0x18, then calls FUN_180527c90(depth, width*height, cutoff).
- The function later builds/queues processed images and signals a completion path when queue counters match.

### Consequence for the Kinect v2 bridge
- Concrete failure contract: if FaceShift depth processing is active, its frame object must return a valid depth pointer through interface vtable slot +0x40; dimensions from +0x10 and +0x18 must agree with the allocated/returned depth buffer.
- The invalid-depth dump is consistent with a missing/null depth plane at the FaceShift frame abstraction boundary. It does not yet prove whether the cause is a disabled/unsupported stream, adapter returning null, failed acquisition, or bad lifetime.
- For the OpenNI2/libfreenect2 route, wrap each valid OpenNI depth frame in the FaceShift-compatible RGBD frame contract and keep backing memory alive for the complete consumer call. Do not pass a pointer to a temporary buffer.
- Do not disable the assertion or force a non-null dummy pointer; that would conceal a producer/consumer contract violation and risk invalid reads.

### FUN_180515b30 / FUN_180515bc0 — configuration callbacks
- Both lock the helper mutex at this[0x53] + 0xA0, update setting storage via FUN_180521340 or FUN_1805213a0, and dispatch virtual slot +0x10 on the sensor object.
- Confirms slot +0x10 is called when settings change; likely an apply/reconfigure callback, but exact implementation remains unknown until the vtable target is resolved.

### FUN_180516c20 — event/state object refinement
- Constructs a GlobalClockSynchronizer with nominal argument 100 and initializes a mutex at offset +0xA0.
- Constructs four Boost.Signals2 signal objects: two zero-argument void() signals and two void(const std::string&) signals. Their exact semantic names/consumers are not established by this function alone.

### Confidence and remaining gaps
- Confirmed: depth getter slot +0x40, width slot +0x10, height slot +0x18, and exact invalid-depth assertion condition in the generic processing path.
- Not established: concrete frame class vtable implementation, which adapter constructs the frame, or whether OpenNI2 driver currently returns null depth.
- Next: identify the concrete frame implementation behind param_2, inspect its vtable slots +0x10, +0x18, +0x40, +0xA8, +0xC8, +0xD8; then map the sensor vtable slot +0x10 and frame callback connection.

## 2026-11-28 — Original MSKinectSensor RGBDFrame producer path

Source: direct inspection of coso.pseudo.part-047 and coso.pseudo.part-048.

### FUN_180510d40 — frame construction and delivery
- This function checks sensor state under the mutex at param_1 + 0x298 + 0xA0, checks a sensor/helper state, and enters a frame-update path when the helper's update counters differ.
- It creates a shared fs::RGBDFrame through FUN_180509550. That function allocates a shared-control object and calls FUN_180524440; the latter invokes the IRGBDFrame base constructor and sets the object's vtable to fs::RGBDFrame::vftable.
- It obtains depth-related dimensions through FUN_180509460 using settings/metadata at helper state offsets +0x98 and +0x9c. It walks the sensor depth buffer at helper offset +0x30, reads ushort samples, shifts each sample right by 3, and writes float values into the prepared depth image.
- It obtains color dimensions through FUN_180509370 using offsets +0x10 and +0x14. It walks the color buffer at helper offset +0x38, reads four-byte pixels, and writes three-byte pixels in source byte order 2,1,0.
- It passes the prepared depth image to FUN_180524190 and the prepared color image to FUN_180525a80.
- It then calls FUN_18051a3a0(param_1,&local_1a0,3) with the shared frame object.
- This is direct evidence of a native sensor frame producer feeding the generic FaceShift frame-processing function. It is not evidence that the separate OpenNI2 bridge is working.

### fs::RGBDFrame construction and data setters
- FUN_180509550 allocates a shared object/control block, installs std::_Ref_count_obj<fs::RGBDFrame>::vftable, and invokes FUN_180524440.
- FUN_180524440 calls fs::IRGBDFrame::IRGBDFrame, then sets fs::RGBDFrame::vftable, initializes fields at offsets +0x08, +0x10, +0x18, and allocates a 0x248-byte internal state object at +0x20.
- FUN_180524190 calls FUN_18052ad00 on the internal state at frame +0x20 +0x60, then FUN_180524c80 to clear/update associated cached state.
- FUN_180525a80 calls FUN_18052ab60 on the internal state at frame +0x20 +0xe8.
- The exact mapping of these internal storage members to IRGBDFrame virtual getters, including slot +0x40, still needs to be established from the RGBDFrame vtable or getter call targets.
- The decompiler prototypes for FUN_180524190 and FUN_180525a80 appear to omit arguments used at their call sites. Verify their true signatures in Ghidra Listing before assigning parameter semantics.

### Implications for the invalid-depth assertion
- Previous finding remains: FUN_18051a3a0 invokes frame-interface slot +0x40 for depth and asserts if it returns null while depth processing is active and cutoff is positive.
- New evidence shows the original MSKinectSensor update path constructs an fs::RGBDFrame, populates a depth image from its helper depth buffer, and passes the frame into that processor.
- Therefore, next inspect the conditions guarding FUN_180510d40, the dimensions/validity returned by FUN_180509460, and whether the source buffer at helper +0x30 can be empty or unavailable. Then resolve the RGBDFrame virtual slot +0x40 to confirm it exposes the storage populated through FUN_180524190.
- The conversion ushort >> 3 is confirmed as an operation; its physical unit/calibration is not established.
- The color byte reorder 2,1,0 is confirmed; the source FOURCC/pixel format is not established.

### Progress recalibration
- Current end-to-end estimate: approximately 35%.
- Historical ~60% estimate is retained as a prior session statement, not treated as current verified completion.
- Rationale: hardware/libfreenect2 capture is working, and substantial native FaceShift internals are now mapped; OpenNI2 enumeration, FaceShift device enumeration, stable stream delivery, sustained tracking, and reproducible final build are still unverified.
- No implementation code, compilation, or runtime test was completed in this analysis pass.


### Follow-up — typed image planes and accessor behavior (part-047 / part-048)
- FUN_180509460 constructs a shared fs::two_d::Image<float,1> object. It initializes the image using three supplied dimension/stride-like values; the exact argument-to-width/height/stride mapping should be checked at the caller and in the image constructor.
- FUN_180509370 constructs a shared fs::two_d::Image<unsigned_char,3> object, likewise using three supplied values.
- In FUN_180510d40, the depth image is populated with one float per source depth sample after ushort >> 3; the color image is populated with three unsigned bytes per pixel after selecting source bytes 2,1,0 from a four-byte source pixel.
- FUN_18052ad00 and FUN_18052ab60 are the accessor update paths used by the depth and color setters respectively. Both inspect the current accessor and, when it supports modification, call its virtual update method at offset +0x20. Otherwise they log an assertion-like release error and create a replacement accessor.
- Both accessor helpers begin with a null-shared-pointer check (*param_2 == 0) and call FUN_180528bf0 before returning. The exact effect of that helper and whether it clears, preserves, or invalidates an existing plane remains to be resolved.
- Confidence: image element types are directly confirmed by the shared_ptr control-block vtable names. Do not infer physical depth units, OpenNI2 source format, or null-plane semantics from these types alone.


## Architecture correction — native libfreenect2 plugin is the selected route (2026-11-28)
**Authoritative project architecture: Kinect v2 → libfreenect2 → native FaceShift sensor plugin.** Do not pursue OpenNI2, freenect2-openni2.dll, NiViewer, or Unity. Any earlier OpenNI2 route notes are retained only as historical investigation and are not current requirements.

### Recovered prior-session design state
The user explicitly selected path B: implement a native FaceShift plugin that consumes libfreenect2 directly while preserving FaceShift's existing downstream frame processing. Prior-session estimate was ~55%:
- MSKinect architecture: ~85%.
- Buffers/synchronization: ~80%.
- Native libfreenect2 bridge design: ~70%.
- Native bridge implementation: 0%.
- Integration testing: 0%.

### Acquisition and synchronization routines
- FUN_18050f3e0 waits on event handle at param_1[3]; FUN_18050f2e0 waits on a separate event at param_1[4].
- Each routine invokes a device virtual method at vtable offset +0x48 to obtain a frame/accessor, then invokes an accessor method at +0x28 to retrieve payload metadata/data.
- If the returned accessor reports data available, each routine copies the payload into a distinct helper-owned buffer (param_1[6] vs param_1[7]), sets a distinct ready flag (byte offset +0x40 vs +0x41), stores metadata and a timestamp/frame token. Verify exact byte offsets in Listing before coding because decompiler pointer indexing can be misleading.
- Both release the accessor through virtual slot +0x38 and release the acquired device frame through device virtual slot +0x50.
- Do not label which routine is depth vs color until checking concrete device stream configuration/callers; the two routines are structurally parallel.
- FUN_180510990 coordinates the two acquisition paths. It chooses wait timeout 0x33 or 0x11 depending on timestamp ordering, retries the other stream if the first timed wait fails, and returns success only when timestamp delta is below DAT_1805cbb70 and both ready flags at helper offsets +0x40 and +0x41 are nonzero.
- FUN_180510d40 consumes the paired buffers and constructs the original fs::RGBDFrame, then calls generic processing FUN_18051a3a0. This establishes the intended replacement seam: replace the original acquisition/device-specific side with libfreenect2 while preserving the existing FaceShift frame construction/processing where compatible.
- FUN_18050fb20 is called from FUN_180510d40 when a helper state flag is set; it updates camera geometry/calibration-related values and derives configured output dimensions from settings. Its full role should be understood before reusing or bypassing it.
- Exact stream identity, timestamp units, frame metadata layout, and precise offsets affected by compiler/decompiler pointer indexing remain to be confirmed from Listing and call sites.
- Keep the original ushort >> 3 depth conversion and BGR-like byte reorder as observations of the legacy producer, not yet a proven libfreenect2 conversion recipe. Kinect v2 libfreenect2 depth arrives in a different representation; design explicit conversions only after verifying units and target calibration.

### Native bridge implementation implications
- Use libfreenect2 listener/callback or equivalent acquisition to receive synchronized color/depth frames directly.
- Preserve independent frame lifetimes until both are safely copied or referenced by FaceShift.
- Match the legacy helper's expected output dimensions, pixel layout, timestamps, and readiness semantics, but do not assume 512x424 depth and 1920x1080 color can be copied directly into legacy 640x480 buffers.
- Avoid blocking FaceShift's processing thread on USB acquisition; use a dedicated acquisition worker and bounded/latest-frame handoff only if compatible with the original lifecycle.
- No native plugin source, binary, build, or runtime integration was completed in this update.

 
## 2026-11-28 — Session continuity checkpoint (authoritative ~55% baseline)

This is the carry-forward checkpoint for subsequent sessions. The current planning estimate is **approximately 55% overall**; this supersedes the older 35% and 60% estimates elsewhere in this chronological log, which remain historical records only. Do not revise the estimate without evidence that changes a completion milestone.

**Selected architecture:** Kinect v2 → libfreenect2 → native FaceShift sensor plugin → existing FaceShift downstream frame-processing path where compatible. OpenNI2, freenect2-openni2.dll, NiViewer, and Unity are excluded from the implementation plan.

**Estimate breakdown:** MSKinect architecture reverse-engineering ~85%; buffers/synchronization understanding ~80%; native libfreenect2 bridge design ~70%; bridge implementation 0%; integration/runtime tests 0%.

**Evidence state:** libfreenect2 0.2.0 RGB+depth capture in Protonect is user-reported working. FUN_18050f3e0 and FUN_18050f2e0 are the parallel acquisition routines; their stream identities are not yet resolved. FUN_180510990 coordinates paired readiness/timestamps; timestamp units and DAT_1805cbb70 tolerance remain unknown. FUN_180510d40 constructs the original fs::RGBDFrame and forwards it to FUN_18051a3a0. The exact worker start/stop/ownership lifecycle around param_1 + 0x2a0 remains the next investigation target.

**Implementation status:** no native plugin code has been implemented or compiled in this checkpoint; no new-plugin enumeration, RGB/depth integration, or sustained tracking test has been demonstrated. Do not describe the plugin as built or working.

**Required recordkeeping:** every substantive future analysis batch must be appended here with source/function/address, observed behavior, confidence, and unresolved questions. Update NEXT_STEPS.md for the next concrete task. Update PROGRESS.md only when milestone evidence or the planning estimate changes. Repository commits—not chat continuity—are the durable record.

## 2026-11-28 — Acquisition setup/stop lifecycle evidence (part-047)

Source: direct fetch and inspection of `coso.pseudo.part-047` from the repository. Addresses below are Ghidra virtual addresses from the exported pseudocode.

### `FUN_18050f000` at `0x18050f000` — stream setup / start candidate
- Takes the sensor object and locks the mutex at `*(param_1 + 0x298) + 0xA0`.
- Calls the device object's virtual slot `+0x18` with argument `0x22`; only continues when the returned status is nonnegative.
- Creates a manual-reset, initially nonsignaled event (`CreateEventW(..., TRUE, FALSE, ...)`) and stores it at acquisition-helper offset `+0x18`.
- Calls device virtual slot `+0x30` with stream selector `4` and a mode/config field at helper `+0x28) (Ghidra expresses it as `puVar2[5]`).
- Creates a second manual-reset event at helper offset `+0x20`, then calls device slot `+0x30` with selector `1` and a mode/config field at helper `+0x2C`.
- Calls device virtual slot `+0x38` with the device's first stored argument and `0x20000`.
- Resets timestamp/frame-token fields at helper offsets `+0x50` and `+0x58`; queues a type-3 command/event through `FUN_180517a50` and `FUN_1805111d0`; sets helper byte `+0x64 = 1`.
- Strongly consistent with stream initialization/startup, but the MSKinectSensor vtable slot mapping is not yet recovered. Do not label selectors 4 and 1 as depth/color yet; resolve the concrete device API/enums first.

### `FUN_18050fac0` at `0x18050fac0` — stop candidate
- Calls the device object's virtual slot `+0x20`.
- Closes the two event handles stored at helper offsets `+0x18` and `+0x20`.
- Strongly consistent with stopping the device and releasing the event wait handles. Exact class-vtable slot and call path still need confirmation.

### Acquisition waiters and synchronization — confirmed structure, ownership still open
- `FUN_18050f3e0` waits on helper handle `+0x18`; on signal it calls device slot `+0x48` with stream argument from helper `+0x08), reads accessor slot `+0x28`, copies payload into helper buffer `+0x30), sets ready byte `+0x40`, stores metadata at `+0x44), timestamp/token at `+0x50), then releases accessor via `+0x38` and frame via device slot `+0x50`.
- `FUN_18050f2e0` is parallel: waits on helper handle `+0x20`, uses helper stream argument `+0x10), copies into helper buffer `+0x38), sets ready byte `+0x41`, stores metadata at `+0x48), timestamp/token at `+0x58), and releases corresponding accessor/frame.
- `FUN_180510990` pairs the two streams by timestamp and ready flags. The two acquisition functions are structurally parallel, but their semantic stream identities are still not established.
- Search of this chunk found `CreateEventW` and `WaitForSingleObject`, but no `CreateThread`, `_beginthreadex`, `SetEvent`, or `ResetEvent`. Therefore this chunk does not identify who dispatches/runs the acquisition waiters or signals the events. Do not claim the two functions themselves are dedicated worker threads.

### Adjacent lifecycle observations
- `FUN_1805182e0` is the base `fs::Sensor` destructor path. It checks task state through `FUN_1805195c0` and, if active, calls `FUN_180519960` before destroying the base sensor helper. This is evidence of a separate generic sensor task/lifecycle, but it is not yet proven to be the owner of `FUN_180510d40` or the two acquisition waiters.
- `FUN_180519960` obtains a task object and calls its virtual slots `+0x10` and `+0x18), clearing a state byte between them. The task object's vtable/implementation remains unidentified.
- `FUN_180513240` takes the sensor mutex and invokes both acquisition functions with timeout zero; it looks like a nonblocking/manual poll path, but its role and callers need verification.

### Confidence / unresolved
- High confidence: event handles, event offsets, selectors 4 and 1, setup calls, stop call, buffers/ready flags, timestamp fields, and stop closing the two handles are directly visible in pseudocode.
- Medium confidence: `FUN_18050f000` is the start/setup method and `FUN_18050fac0` is its stop counterpart; confirm through the MSKinectSensor vtable pointer array/callers.
- Unresolved: which selector is depth vs color; meaning of device slots +0x18/+0x20/+0x30/+0x38/+0x48/+0x50; who runs the waiters; who signals the events; whether the base Sensor task invokes the frame-update method; and exact shutdown ordering.
- No native plugin code was written, compiled, or runtime-tested in this analysis batch.


## 2026-11-28 — Resolve acquisition stream roles from buffer consumers

Source: `coso.pseudo.part-047`, functions `FUN_18050b880` (0x18050b880), `FUN_18050f000` (0x18050f000), `FUN_18050f3e0` (0x18050f3e0), `FUN_18050f2e0` (0x18050f2e0), and `FUN_180510d40` (0x180510d40).

### Strong stream-role mapping
- `FUN_18050b880` initializes the acquisition helper with two separately allocated payload buffers. For the constructor's configured mode value 2, the dimension lookup is 640 × 480. The first allocation is `width × height × 2` bytes; the second is `width × height × 4` bytes.
- `FUN_18050f3e0` waits on the first event at helper +0x18, requests a frame using helper stream argument +0x08, and copies payload into helper buffer +0x30 (the first allocation).
- `FUN_18050f2e0` waits on the second event at helper +0x20, requests a frame using helper stream argument +0x10, and copies payload into helper buffer +0x38 (the second allocation).
- `FUN_180510d40` consumes helper buffer +0x30 as 16-bit samples, converts them to float depth pixels, and installs the result through the depth-image setter `FUN_180524190`.
- The same function consumes helper buffer +0x38 as 4-byte pixels, copies three channels into the output color image, and installs it through color-image setter `FUN_180525a80`.
- Therefore the acquisition routines can now be identified with high confidence by their downstream payload contracts: **`FUN_18050f3e0` is the depth path; `FUN_18050f2e0` is the color path.** This classification is based on buffer sizes and actual consumer interpretation, not on guessed Kinect SDK enum values.
- In `FUN_18050f000`, the first stream is opened with selector 4 and the second with selector 1. Given the consumer mapping above, selector 4 is associated with the depth path and selector 1 with the color path in this FaceShift device wrapper. The meaning of the underlying API enum values remains unverified.

### Lifecycle / worker correction
- `FUN_18050f000` creates two manual-reset, initially nonsignaled events, opens/configures the two streams, invokes device slot +0x38 with flag `0x20000`, resets the two stream timestamps, queues a type-3 command, and marks the acquisition helper active.
- `FUN_18050fac0` invokes device slot +0x20 and closes both event handles.
- `FUN_180510d40` is not merely a generic frame constructor: it is the sensor update/poll path. It checks the sensor-enabled state, calls `FUN_180510990` to wait for a synchronized depth+color pair, then converts both buffers, clears both ready flags, and calls `FUN_18051a3a0`. This establishes the direct call sequence inside the update routine, but does not reveal the outer scheduler/thread that invokes it.
- `FUN_180513240` is a separate explicit zero-timeout poll helper: under the sensor mutex it calls color waiter `FUN_18050f2e0(...,0,...)` and depth waiter `FUN_18050f3e0(...,0)`, then unlocks. Its callers are not established.
- `FUN_1805182e0` is the base `fs::Sensor` destructor and stops a generic task object via `FUN_180519960` if `FUN_1805195c0` reports it active. The task vtable/relationship to the MSKinect update method remains unresolved; do not label this as the acquisition worker.
- The exported pseudocode chunk contains the named `fs::MSKinectSensor::vftable` reference in constructor/destructor code, but does not include the actual read-only vtable pointer array. Thus exact MSKinectSensor virtual slot indices for start, stop, and update cannot yet be read from this text export.

### Confidence and remaining unknowns
- High confidence: depth/color identity of the two waiter routines by their buffers and downstream typed consumers; two-buffer size distinction; update routine's synchronized pair → conversion → flag reset → generic ingest order.
- Medium confidence: selector 4 maps to the depth stream and selector 1 to color within this wrapper, because the setup order aligns with waiter buffer use. Do not equate these numeric selectors to Kinect SDK constants until device implementation is found.
- Still unresolved: actual vtable array and slot mapping; outer caller/scheduler for `FUN_180510d40`; event signaling mechanism; device-interface implementations for slots +0x18/+0x20/+0x30/+0x38/+0x48/+0x50; timestamp units and tolerance; and exact buffer stride/metadata contract.
- No native plugin code was written, compiled, or runtime-tested in this batch. Global planning estimate remains ~55%.


## 2026-11-28 — Generic SensorDriver thread and queue identified

Source: `coso.pseudo.part-048`, especially `FUN_18051bf60`, `FUN_18051c1d0`, `FUN_18051be10`, `FUN_18051d6c0`, `FUN_18051d5f0`, `FUN_18051d7e0`, `FUN_18051d990`, and `FUN_18051d500`.

### Confirmed framework-level worker infrastructure
- `FUN_18051c4c0` constructs an `fs::SensorDriver`: allocates a driver-state object with `FUN_18051c1d0` and a worker object with `FUN_18051bf60`.
- `FUN_18051bf60` constructs a `fs::Thread` subobject at offset +0x28 and replaces its vptr with `fs::SensorDriverThread::vftable`. It also stores the driver/owner pointer at +0x38 and initializes two callbacks/signals through `FUN_18051cdb0` and `FUN_18051ce20`.
- `FUN_18051c1d0` initializes a `BlockingQueue<pair<shared_ptr<fs::Sensor>, std::function<void()>>>` at offsets +0x30/+0x38, a mutex at +0x40, a 1000-valued field at +0x48, and multiple Boost.Signals2 members.
- `FUN_18051d6c0` enqueues an item into that blocking queue, increments the queue count, signals its condition variable, and inserts a list node holding the queued item.
- `FUN_18051d5f0` blocks waiting for an item, removes the head node, and returns the dequeued pair/item. This is real queue consumer infrastructure, not just a task-state flag.
- `FUN_18051d7e0` and `FUN_18051d990` are worker-loop-shaped routines: they wait/dequeue through the queue interface, process a queued callable object via virtual slot +0x10, release it via slot +0x20, and check the thread stop state at owner/thread offset +0x21. The two loops are structurally similar but their exact relation to the SensorDriverThread vtable has not yet been proven.
- `FUN_18051d500` walks a registered collection under a mutex, checks each registered sensor-driver object's active state via `FUN_18051b540`, and when active calls virtual slot +0x08 on that object. This is evidence of a framework sensor-driver polling/update pass. It does not yet prove that the call reaches `FUN_180510d40`.
- `FUN_18051c6b0` tears down the SensorDriver worker and its signals/queue-related state. `FUN_18051c7b0` is the SensorDriver destructor path that destroys its worker and state allocations.

### What this resolves / what remains
- Resolved: FaceShift has a generic `fs::SensorDriverThread` and a blocking work queue carrying sensor shared pointers plus zero-argument callbacks. The earlier search in part-047 missed it because it was in part-048.
- Strong candidate: the generic worker loop performs queued callback work and periodically polls registered active sensor-driver objects.
- Still unproven: which `SensorDriverThread::vftable` entry maps to `FUN_18051d7e0` or `FUN_18051d990`; whether the +0x08 call in `FUN_18051d500` dispatches to the MSKinect update routine `FUN_180510d40`; and the exact callback/queue producer path from MSKinect start/setup.
- Do not yet claim the worker directly calls `FUN_180510d40`. Need map sensor driver registration and the concrete object's vtable/callers.
- No libfreenect2 implementation, build, or runtime test was completed. Planning estimate remains ~55%.


## 2026-11-28 — SensorDriver registry dispatch linked to MSKinect update candidate

Sources: `coso.pseudo.part-048` (`FUN_18051d500`, `FUN_18051b540`) and `coso.pseudo.part-047` (`FUN_180510d40`, `FUN_18050c4b0`, `FUN_18050f000`).

### Registry dispatch
- `FUN_18051d500` locks the SensorDriver state's registry mutex at driver-state +0x40, walks a tree/list of registered entries, and obtains each sensor object from entry offset +0x40 (decompiler expression `plVar5[8]`).
- For each sensor, it calls `FUN_18051b540(sensor)`, which locks `sensor + 0x298 + 0xA0` and reads enabled byte `sensor + 0x298 + 0x6D`.
- If enabled, `FUN_18051d500` invokes the sensor object's first non-destructor virtual method at vtable byte offset +0x08, with no explicit arguments.
- `FUN_180510d40(sensor)` begins by locking the exact same sensor mutex and checking the exact same enabled byte at `sensor + 0x298 + 0x6D`. If enabled, it performs stream wait/synchronization, conversion, and `FUN_18051a3a0` ingestion.
- This is strong convergent evidence that `FUN_180510d40` is the concrete implementation behind the sensor object's virtual +0x08 update callback. However, because the actual `fs::MSKinectSensor::vftable` pointer array is not included in the text export, keep the mapping marked **high-confidence candidate, not formally proven** until the vtable data is inspected.
- The same enabled-state predicate is independently checked immediately before dispatch and inside `FUN_180510d40`, which is consistent with a framework update callback and a defensive method-level guard.

### Lifecycle and threading implications
- The generic driver registry traversal holds the registry mutex while invoking the sensor virtual method. The update callback itself briefly takes/releases the sensor mutex before entering the acquisition path. The bridge must preserve object lifetime and avoid introducing a lock-order inversion between registry and sensor/device locks.
- `FUN_18050f000` starts/configures the device streams and sets helper active byte +0x64. `FUN_180510d40` is called by the generic update dispatch candidate; it does not itself create a dedicated acquisition thread in the inspected pseudocode.
- The worker queue and periodic registry pass are separate framework mechanisms: queued `std::function<void()>` work is consumed by the SensorDriverThread loop, while `FUN_18051d500` iterates registered active sensor objects.
- Exact MSKinect vtable entry, registration insertion/removal path, and worker start/stop sequencing still require the read-only vtable array and xrefs/callers.

### Confidence
- High confidence: registry iteration calls virtual slot +0x08 on enabled sensor objects; `FUN_18051b540` and `FUN_180510d40` use identical mutex and enabled byte.
- High-confidence candidate: MSKinect slot +0x08 dispatches to `FUN_180510d40`.
- Unresolved: exact vtable pointer-array proof; sensor registration source; how driver periodic pass is scheduled relative to queue worker; shutdown ordering.
- No native libfreenect2 bridge code, build, or runtime test completed. Planning estimate remains ~55%.


## 2026-11-28 — Worker loop and shutdown semantics refined

Sources: `coso.pseudo.part-048` (`FUN_18051bf60`, `FUN_18051d7e0`, `FUN_18051d990`, `FUN_18051c600`, `FUN_18051c7b0`, `FUN_18051c1d0`) and `coso.pseudo.part-047` (`FUN_1805049e0`).

### Worker loop
- `FUN_18051c1d0` initializes driver state and sets integer field +0x48 to 1000. `FUN_18051c4c0` passes this value into `FUN_18051bf60`; the thread constructor stores it at thread-object +0x40.
- `FUN_18051d7e0` obtains the queue interface from thread +8 / driver state and calls its virtual +0x10 wait/dequeue method with the +0x40 timeout value.
- When a queued callable is returned, the worker invokes callable virtual +0x10, releases it through virtual +0x20, sets local wait value to zero, and calls `FUN_1805049e0(driver_state + 0xa0)`.
- After the queue wait/processing branch, if stop flag at thread owner +0x21 is still false, it calls `FUN_18051d500` to update registered sensors.
- The queue interface wait receives 1000 as its timeout/config value. Treat this as a 1000-unit wait parameter (likely milliseconds by API convention, but units are not proven by this pseudocode alone).
- The alternate `FUN_18051d990` loop is structurally similar but has a different owner/queue offset arrangement; which one is the actual SensorDriverThread vtable entry still requires vtable inspection.

### Thread construction and teardown
- `FUN_18051bf60` constructs `fs::Thread` at thread object +0x28, installs `fs::SensorDriverThread::vftable`, stores SensorDriver owner at +0x38 and timeout/config at +0x40.
- Constructor prepares two Boost.Bind callable objects using labels `LAB_18051d9f0` and `LAB_18051da00`, then connects callbacks/signals through `FUN_18051cdb0` and `FUN_18051ce20`. RTTI helper `FUN_18051d3c0` identifies one callable as `bind_t<void, mf0<void, fs::SensorDriver>, value<fs::SensorDriver*>>`; the precise member target behind the local label is not recovered.
- `FUN_18051c600` releases two shared callback/connection objects and calls `fs::Thread::~Thread` on the Thread subobject. It does not expose the internals of the Thread destructor, so do not claim a proven join/stop sequence from this function alone.
- `FUN_18051c7b0` destroys the worker object first via `FUN_18051c600`, then destroys driver state via `FUN_18051c6b0`. This establishes worker-object teardown precedes driver-state teardown in the SensorDriver destructor path, but not the exact underlying thread join guarantees.
- `FUN_18051c6b0` releases signals, mutex, shared objects, and registry storage after worker teardown.

### Revised interpretation
- The worker is a general task-queue consumer with periodic sensor-registry dispatch. It is not evidence of a separate Kinect capture thread.
- Sensor update should remain a bounded callback that consumes available synchronized frames; a libfreenect2 listener/producer can run independently, but ownership, stop order, and queue handoff must be designed explicitly.
- Shutdown order proven only at object destruction level: worker object teardown before driver-state destruction. Exact device stop (`FUN_18050fac0`) relative to sensor unregister and thread join remains unresolved.


## 2026-11-28 — Worker dispatch cross-check and registry distinction

Sources: `coso.pseudo.part-048` (`FUN_18051d500`, `FUN_18051d7e0`, `FUN_18051d990`, `FUN_18051bf60`, `FUN_18051dcd0`, `FUN_18051b2c0`, `FUN_18051d6c0`) and `coso.pseudo.part-047` (`FUN_18051a230`, `FUN_180510d40`).

### Confirmed cross-reference
- Both worker-loop candidates `FUN_18051d7e0` and `FUN_18051d990` contain a call to `FUN_18051d500` after their queue wait/processing path, guarded by the worker stop-state byte. This confirms that the periodic sensor-registry pass is part of both candidate loop bodies; it does not identify which loop is installed in `fs::SensorDriverThread::vftable`.
- The two loops use different owner/queue offsets and similar queue-wait/callable-release logic. Actual vtable data remains required before selecting one as the concrete thread entry.
- `FUN_18051d500` is defined only once in this text export and its only textual call sites are the two worker-loop candidates. This is evidence about the exported chunk's call references, not proof that no indirect or omitted caller exists elsewhere in the binary.

### Important correction: do not conflate two registries
- `FUN_18051b2c0(settingOwner, setting)` wraps a call to `FUN_18051a230(*(settingOwner + 8) + 0x38, &local)`.
- The body of `FUN_18051a230` in part-047 performs an append into a dynamically growing contiguous array/vector (copies one 8-byte element and advances the end pointer; grows storage through `FUN_180519140` when full). It is not the linked-tree registry traversed by `FUN_18051d500`.
- `FUN_18051dcd0` constructs a `fs::SensorSettingBase` object and, when its owner argument is non-null, calls `FUN_18051b2c0`. Therefore this vector is a SensorSetting registration collection, distinct from the tree of sensor objects polled by `FUN_18051d500`.
- Previous shorthand that described `FUN_18051b2c0` as a queue/callback producer was inaccurate. It appends a setting object to the owner's vector. Do not use it as evidence for the `BlockingQueue` producer path.
- The actual queue insertion routine remains `FUN_18051d6c0`; no caller was found in the available part-048 text by direct textual search. Its caller may be in another pseudocode chunk or represented by an indirect/interface dispatch.

### Constructor callbacks
- `FUN_18051bf60` creates two callable objects around `LAB_18051d9f0` and `LAB_18051da00`, then passes them through `FUN_18051da20` and connection helpers `FUN_18051cdb0` / `FUN_18051ce20`.
- The label bodies are not present as ordinary function sections in the available export, so their bound member targets are still unknown. The constructor's use of the same `param_2` owner pointer is visible, but callback meaning must not be guessed.
- `FUN_18051c7b0` still establishes destruction order at the object level: worker object teardown (`FUN_18051c600`) precedes driver-state teardown (`FUN_18051c6b0`). It does not expose whether `fs::Thread::~Thread` joins, requests stop, or merely releases a handle.

### Confidence and status
- High confidence: both candidate worker loops invoke the periodic registry pass; the setting vector populated by `FUN_18051b2c0` is separate from the sensor tree traversed by `FUN_18051d500`.
- Still unresolved: actual SensorDriverThread vtable mapping, concrete sensor tree insertion/removal, queue producer call path, callback thunk targets, and Thread join/stop semantics.
- No native libfreenect2 source implementation, build, or runtime test was performed. Overall planning estimate remains ~55%.


## 2026-11-28 — SensorDriver callback wiring narrowed

Source: `coso.pseudo.part-048` (`FUN_18051bf60`, `FUN_18051d3c0`, `FUN_18051cdb0`, `FUN_18051ce20`, `FUN_18051c1d0`, `FUN_18051c7b0`).

- RTTI helper `FUN_18051d3c0` identifies the callable type created for `LAB_18051d9f0` as `boost::bind_t<void, boost::_mfi::mf0<void, fs::SensorDriver>, boost::_bi::list1<boost::_bi::value<fs::SensorDriver*>>>`. This establishes that this callable wraps a zero-argument `void` member function on `fs::SensorDriver`, with the driver pointer bound as its receiver. The exact member-function address is still hidden behind the local thunk and is not identified by the RTTI descriptor.
- `FUN_18051bf60` similarly constructs a second callable around `LAB_18051da00`, but the available RTTI helper only positively identifies the first callable's type. Do not assume the second target has the same signature/meaning without its thunk metadata.
- `FUN_18051cdb0` connects one callable to a signal-like object at driver-state +0x50; `FUN_18051ce20` connects the other to a signal-like object at driver-state +0xd0. The state constructor `FUN_18051c1d0` initializes Boost.Signals2 objects at these offsets (among others). Exact signal semantics and emitters are not yet identified.
- This narrows the thread lifecycle investigation: SensorDriver owns at least two signal-connected zero-argument callback pathways, one definitely a `void()` member callback. It does not yet prove which one starts, stops, or wakes the worker.
- `FUN_18051d460` is a move/copy helper for the type-erased callable storage; it is not a business-logic callback.
- Confidence: high for callable type and signal offsets; unresolved for exact member target, second callable type, signal emission sites, and thread start/stop semantics. No implementation/build/runtime test; estimate remains ~55%.


## 2026-11-28 — Worker timing and signal connections refined

Source: `coso.pseudo.part-048` (`FUN_18051c4c0`, `FUN_18051c1d0`, `FUN_18051bf60`, `FUN_18051d7e0`, `FUN_18051d990`, `FUN_18051c600`, `FUN_18051c7b0`).

- `FUN_18051c4c0` constructs `fs::SensorDriver` state (0x130 bytes) and a `fs::SensorDriverThread` object (0x68 bytes), passing the driver owner and the state field at offset +0x48 into the thread constructor.
- `FUN_18051c1d0` sets state +0x48 to integer 1000 and +0x4c to its constructor argument. The worker constructor stores its fourth argument at worker +0x40; both candidate worker loops pass that value as the queue wait parameter. Thus 1000 is the configured queue wait interval supplied to the worker. Its time unit/precise wait API semantics are not yet independently established.
- Each worker loop attempts a timed queue wait/dequeue through queue virtual slot +0x10. When no item is obtained, it invokes `FUN_1805049e0` on driver-state +0xa0 and then calls `FUN_18051d500` while stop-state remains false. The exact meaning of the call at +0xa0 is unresolved; it may be a wake/notification primitive, but do not label it without the target object's type.
- Constructor connects two callable objects to state signals +0x50 and +0xd0 through `FUN_18051cdb0` and `FUN_18051ce20`. State constructor initializes several additional signals at +0x70,+0x90,+0xb0,+0xf0, plus a string-argument signal at +0x110. This confirms +0x50/+0xd0 are two members of a larger signal set; their semantic names are not recoverable from offsets alone.
- `FUN_18051c600` releases two shared/callable fields then invokes `fs::Thread::~Thread`. `FUN_18051c7b0` destroys the worker object before driver state. No explicit join/stop call is visible in these wrapper functions; the behavior of `fs::Thread::~Thread` must be inspected before designing teardown guarantees.
- No thunk body/member pointer target, signal emission site, actual worker vtable mapping, or queue producer path has been resolved. No native bridge implementation/build/runtime test. Estimate remains ~55%.



## 2026-11-28 — Revisión de FUN_1805049e0 y límite de fs::Thread::~Thread

Fuente: `coso.pseudo.part-047` (`FUN_1805049e0`, `FUN_180506130`, `FUN_1804ffe20`, `FUN_180505d90`) y `coso.pseudo.part-048` (`FUN_18051d7e0`, `FUN_18051d990`, `FUN_18051c600`, `FUN_18051c820`).

- Corrección importante: `FUN_1805049e0` no debe describirse como una simple señal/evento de wake-up. Su cuerpo entra en una `CRITICAL_SECTION` en `param_1 + 0x18), accede a un contenedor ordenado/tree y a referencias compartidas, inspecciona elementos mediante llamadas virtuales (+0x10 y +0x18), y actualiza/recorre la estructura.
- `FUN_180506130`, llamada desde `FUN_1805049e0`, vuelve a tomar la misma sección crítica, puede inicializar/reconstruir el contenedor y recorre nodos consultando estado de objetos. `FUN_180505d90` realiza búsqueda/inserción/ajuste de nodos por clave. `FUN_1804ffe20` recorre un rango y llama helpers de actualización/limpieza de flags. Esto apoya que el objeto en `SensorDriver state +0xa0` es una estructura de mantenimiento/registro/cache con acceso sincronizado; su tipo/nombre semántico exacto sigue sin estar probado.
- Ambos worker-loop candidatos llaman esta rutina solo cuando el timed dequeue no devuelve item (`iVar6 == 0` / `iVar7 == 0`), y luego hacen el pase periódico `FUN_18051d500`. No traducir esta llamada directamente a condition_variable/event en el bridge.
- `fs::Thread::~Thread` aparece como un thunk/dispatch no recuperado en `FUN_18051c820` (“Could not recover jumptable… Too many branches”). El wrapper `FUN_18051c600` solo demuestra que el destructor base se invoca; no revela stop/join/detach. La inspección textual de part-047/048 y 049-052 no resolvió el cuerpo concreto.
- Los dos loops `FUN_18051d7e0` y `FUN_18051d990` siguen siendo variantes estructuralmente equivalentes; sin datos de vtable no se selecciona uno como entry point definitivo.
- No se implementó código nativo ni se hizo build/runtime test. Estimación global permanece ~55%.


## 2026-11-28 — Corrección decisiva: FUN_1805049e0 es emisión Boost.Signals2

La inspección del constructor `FUN_18051c1d0` cambia la interpretación anterior del argumento de `FUN_1805049e0`:
- El state de `fs::SensorDriver` contiene señales Boost.Signals2 `signal<void()>` en offsets `+0x50`, `+0x70`, `+0x90`, `+0xb0`, `+0xd0`, `+0xf0`; cada objeto signal ocupa el par vptr + shared implementation pointer (por ejemplo `+0x90/+0xa0`).
- `FUN_18051c1d0` inicializa explícitamente la señal en `+0x90` con su implementación compartida en `+0xa0`. Los worker loops `FUN_18051d7e0` y `FUN_18051d990` llaman `FUN_1805049e0(*(state + 0xa0))` en el camino de timed dequeue sin item. Por lo tanto, con alta confianza, `FUN_1805049e0` es el operador/invocador interno de Boost.Signals2 (emite la señal y despacha slots), no un registry tree ni un evento Win32.
- El mismo patrón aparece en `FUN_180506250`: llama `FUN_1805049e0(*(driver_state + 0x60))`, que corresponde a la implementación compartida de la señal `+0x50`, después de actualizar/registrar el sensor conectado. Refuerza la identificación como emisión de señal.
- `FUN_18051bf60` conecta callbacks Boost.Bind a las señales en `+0x50` y `+0xd0` mediante `FUN_18051cdb0` y `FUN_18051ce20`. No se ha demostrado todavía qué slots están conectados a `+0x90`, la señal emitida por el worker en el camino sin item.
- Corrección explícita: la anterior descripción de `FUN_1805049e0` como rutina de mantenimiento de un árbol/registro fue incorrecta. Los árboles que aparecen en el cuerpo son la infraestructura interna de slots/conexiones de Boost.Signals2.
- No implementar un event/condition_variable en sustitución de esta señal hasta conocer los subscribers y su contrato.
- El destructor `fs::Thread::~Thread` sigue sin resolverse; no hay prueba de join/detach/stop. No hay implementación, build ni runtime tests. Estimación ~55%.


## Continuación de reverse engineering — conexiones Boost.Signals2 (2026-11-28)

Se inspeccionó la cadena de registro de slots y los constructores del worker en `coso.pseudo.part-047` y `part-048`.

### Evidencia nueva

- `FUN_18051bf60` construye `fs::SensorDriverThread`, instancia su subobjeto `fs::Thread` en `+0x28`, fija `fs::SensorDriverThread::vftable`, guarda el owner/driver en `+0x38` y el argumento de worker en `+0x40`.
- En ese constructor se crean dos callables distintos y se conectan explícitamente:
  - `FUN_18051cdb0` conecta el callable `LAB_18051d9f0` a la señal `fs::SensorDriver` state `+0x50`.
  - `FUN_18051ce20` conecta `LAB_18051da00` a la señal state `+0xD0`.
- Ambos helpers invocan `FUN_1805194b0` sobre el objeto señal y luego almacenan el objeto de conexión mediante `FUN_1805158d0`. Esto confirma el camino de conexión de slots Boost.Signals2 para esas dos señales. La RTTI ya observada identifica el primer callable como `boost::bind_t<void, boost::_mfi::mf0<void, fs::SensorDriver>, ...>`: callback miembro void() de `fs::SensorDriver`; todavía no se resolvió la dirección exacta del método.
- `FUN_1805194b0` deriva al impl pointer de la señal y a `FUN_1805194e0`, que toma una critical section y delega en `FUN_180519f00`. Esta última manipula el estado/lista interna de conexiones/slots. Por el contexto de los callers, es infraestructura de registro de conexión, no un registro de sensores de la aplicación.
- En los chunks disponibles `part-047` a `part-052`, las únicas conexiones explícitas del worker localizadas son las señales `+0x50` y `+0xD0`. No se encontró todavía una conexión explícita a `+0x90`, aunque el worker emite esa señal en el camino de timeout/no-item. Esto no demuestra que no tenga subscribers: pueden conectarse desde código no incluido en estos chunks o mediante otra ruta.
- La envoltura decompilada `FUN_1805194b0` muestra menos parámetros que los callers y el destino `FUN_1805194e0`; no usar su prototipo C decompilado como ABI definitivo. Los callers pasan más argumentos de los que Ghidra refleja en la firma recuperada.

### Consecuencia para el análisis

Queda confirmado el mapa parcial: worker constructor → callable → helper de conexión → señal Boost.Signals2. El siguiente paso es resolver los cuerpos/thunks `LAB_18051d9f0` y `LAB_18051da00`, así como buscar otros sitios de conexión para `+0x90` y las señales restantes. No cambia aún el diseño del plugin nativo ni el porcentaje global: no hay implementación/build/runtime test.


## Worker loop — semántica de ejecución y camino idle (2026-11-28, continuación)

Se volvió a inspeccionar el cuerpo completo de `FUN_18051d7e0` y `FUN_18051d990` en `part-048`.

### Confirmado por el flujo de control

- Ambos bucles consultan el objeto de cola mediante su vtable slot `+0x10`, pasando el parámetro almacenado en el worker en `+0x40` como espera/timeout y un flag cero. El valor inicial de ese parámetro viene del driver state `+0x48`, inicializado a `1000` por `FUN_18051c1d0`. Esto confirma que 1000 se usa como argumento de espera de la cola, pero la unidad temporal exacta no está demostrada.
- Cuando la cola devuelve un item, el loop obtiene/retiene el callable del item y ejecuta su virtual slot `+0x10`; luego libera/destruye el item/callable por slot `+0x20`.
- Si el dequeue temporizado no obtiene item (el parámetro local de espera queda en cero), el loop llama `FUN_1805049e0(*(driver_state + 0xA0))`, es decir, emite la señal Boost.Signals2 cuyo objeto signal está en `+0x90`.
- Mientras el estado stop del thread siga falso, ambos loops llaman `FUN_18051d500`, que recorre el árbol/registro de sensores bajo mutex y, para cada objeto que pasa `FUN_18051b540`, invoca su vtable slot `+0x08`. Esto es evidencia directa de un camino periódico de polling/update de sensores.
- La equivalencia de ese slot `+0x08` con `FUN_180510d40` sigue siendo una hipótesis de alta confianza por el papel de update observado en part-047, no una correspondencia probada: falta la tabla vtable concreta o el objeto derivado exacto.
- Los dos loops son estructuralmente muy similares; `FUN_18051d990` incluye un guard temprano si su referencia interna `+0x10` es null. No se debe elegir uno como entry point real sin recuperar la vtable y el camino de arranque.

### Límites actuales

- No se encontró en los chunks `part-047`–`part-052` otra conexión explícita a la señal `+0x90`.
- `LAB_18051d9f0` y `LAB_18051da00` son callables type-erased; el RTTI confirma el tipo Boost.Bind del primero, pero la dirección del método miembro no está recuperada. `FUN_180519b40` retorna cero, lo que lleva al constructor a preparar el callable manager en la dirección `0x1805cd4a9`; el cuerpo de ese manager no está presente como función legible en los chunks.
- El destructor del worker llama `fs::Thread::~Thread`, pero el código de ese destructor/dispatch no está recuperado con suficiente detalle para afirmar join, detach o política de parada.

Implicación: el contrato observado del driver incluye ejecución de trabajos en cola más polling de sensores en el camino idle. El adaptador libfreenect2 deberá respetar el lifecycle/serialización que se termine de confirmar; no copiar todavía una política de threads especulativa.


## MSKinectSensor derivado y registro en SensorDriver — 2026-11-28

Se inspeccionó la cadena de construcción/registro del sensor Kinect original en part-047, enlazándola con el polling descubierto en part-048.

### Identidad y estructura del objeto

- FUN_180516ee0 es el constructor de la base fs::Sensor: instala inicialmente fs::Sensor::vftable y construye los settings/streams genéricos del sensor. Entre los nombres aparecen "Stream frames", "Stream RGB", "Stream Depth" y "Stream IR", además de escalas, undistortion, rotación y cutoff.
- FUN_18050b770 construye el derivado fs::MSKinectSensor: llama a FUN_180516ee0, reemplaza el vptr por fs::MSKinectSensor::vftable, crea un helper de 0x68 bytes mediante FUN_18050b880 y guarda el objeto/helper en param_1[0x54], offset 0x2A0.
- FUN_18050b880 inicializa el helper de streams. En el modo observado (selector 2) crea el buffer depth de 640×480×2 bytes y el buffer color de 640×480×4 bytes.
- FUN_18050c4b0 es el destructor del derivado: libera los buffers del helper en offsets +0x30/+0x38, libera el helper y delega en FUN_1805182e0 para destruir la parte base fs::Sensor.
- El constructor instala fs::MSKinectSensor::vftable, pero el array de entradas de esa vtable no está contenido en el pseudocódigo de funciones disponible. Por tanto, no se puede asignar aún una dirección de función concreta a su slot +0x08.

### Registro del sensor en el driver

- FUN_180506250 es un camino de descubrimiento/registro de dispositivo: consulta el enumerador SDK mediante Ordinal_5/Ordinal_6, obtiene el dispositivo compatible y usa el nombre "Microsoft Kinect" como clave de registro.
- Construye el sensor compartido mediante FUN_18050f680 → FUN_18050b770, registra/actualiza la entrada del árbol del driver mediante FUN_18051b490 y emite la señal Boost.Signals2 del driver state +0x50 mediante FUN_1805049e0(*(state+0x60)).
- El árbol recorrido por FUN_18051d500 contiene por tanto objetos de sensor; para cada entrada activa (FUN_18051b540) se ejecuta el slot virtual +0x08 del objeto guardado en plVar5[8].
- Con esto queda probada la cadena conceptual: descubrimiento del Kinect → construcción de fs::MSKinectSensor → registro en el driver → polling virtual periódico. La identidad exacta del método virtual llamado en +0x08 sigue pendiente de recuperar la vtable en .rdata/RTTI/Listing.
- FUN_180510d40 continúa siendo el candidato de alta confianza para el update del Kinect porque procesa el par RGB-D y entrega fs::RGBDFrame a FUN_18051a3a0; no se ha demostrado todavía que sea exactamente la entrada MSKinectSensor vtable +0x08.

### Consecuencia para el puente libfreenect2

La abstracción que debemos reproducir no es solamente un callback de frames: el driver original registra un objeto fs::Sensor derivado y el worker lo visita periódicamente mediante una interfaz virtual. El diseño nativo deberá mantener un objeto sensor/adapter con lifecycle y update serializado compatibles, además de entregar frames RGB-D válidos. No se deben copiar todavía resoluciones ni conversiones del SDK original: 640×480 es el modo del helper original, mientras libfreenect2 expone flujos Kinect v2 con geometrías/formats distintos.

### Límite de evidencia

El pseudocódigo confirma el constructor/destructor y la llamada virtual +0x08, pero no contiene las entradas de fs::MSKinectSensor::vftable. Próxima acción de reverse engineering: en Ghidra abrir .rdata, localizar el símbolo/RTTI de fs::MSKinectSensor::vftable, exportar las primeras entradas y resolver qué función ocupa +0x08; después comparar su destino con FUN_180510d40. No se cambia la estimación global ni se declara código implementado.


## Refinamiento: asociación del sensor vs árbol de sensores — 2026-11-28

Se inspeccionaron FUN_18051b490 y FUN_18051b540 en part-048 para no confundir la asociación del sensor con el registro ordenado que recorre el worker.

- FUN_18051b540 recibe un objeto sensor, toma su mutex en el estado apuntado por sensor+0x298 (mutex en +0xA0) y devuelve el byte de estado en ese mismo estado +0x6D. Es un chequeo de enabled/active del sensor; coincide con el byte que FUN_180510d40 consulta antes de procesar frames.
- FUN_18051d500 llama a FUN_18051b540(plVar5[8]) y solo si devuelve true ejecuta el vtable slot +0x08 del objeto sensor. Por tanto, el worker hace polling/update únicamente para sensores habilitados.
- FUN_18051b490 no debe describirse como la inserción en el árbol: recibe el sensor compartido y un contexto del driver, bloquea el estado base del sensor y reemplaza dos campos de shared_ptr en el estado asociado al sensor. Es una asociación/configuración sensor-driver; el pseudocódigo disponible no basta para bautizar con precisión esos dos campos.
- La inserción/actualización de la entrada por nombre "Microsoft Kinect" ocurre inline dentro de FUN_180506250: busca la clave en el árbol bajo el mutex del driver, crea el nodo si falta y almacena el sensor compartido en los campos del nodo (puVar15[8]/puVar15[9]). Después emite la señal +0x50.
- Esto afina la cadena: discovery SDK → construcción del sensor → asociación de contexto con FUN_18051b490 → inserción/actualización por nombre en el árbol del driver → signal +0x50 → worker recorre árbol, comprueba enabled y llama virtual +0x08.

Corrección de redacción para el checkpoint anterior: FUN_18051b490 es asociación/configuración del sensor con contexto del driver; no es por sí misma la inserción del nodo del árbol. El árbol se modifica dentro de FUN_180506250.


## Start diferido y configuración geométrica del sensor — 2026-11-28

Se siguió la llamada FUN_18050fb20 desde FUN_180510d40 y se comparó con FUN_18050f000.

### Secuencia confirmada

1. FUN_18050f000 toma el mutex del estado base del sensor, consulta el dispositivo por su vtable +0x18 con argumento 0x22, crea los eventos de depth/color, configura los streams mediante vtable +0x30 con selectors 4 y 1, invoca vtable +0x38 con flag 0x20000, encola el comando tipo 3 y marca helper +0x64 = 1.
2. FUN_180510d40, en su camino de update, comprueba el estado habilitado base_state+0x6D; si helper +0x64 está activo llama a FUN_18050fb20 antes de intentar obtener el par sincronizado con FUN_180510990.
3. FUN_18050fb20 comprueba flags base_state+0x6C/+0x6D, toma la configuración de resolución RGB y Depth del objeto en sensor+0x2A8 (helper +0x28/+0x2C) y mapea los valores 0..3 a 80×60, 320×240, 640×480 y 1280×960.
4. La rutina actualiza dimensiones en el contexto de cámara (state+0x70), calcula parámetros intrínsecos/proyección usando constantes globales y genera una malla de puntos/rayos. Durante el bucle consulta el dispositivo mediante su vtable +0x60, pasando los selectores/dimensiones configurados. La semántica exacta del método SDK +0x60 aún no está identificada.
5. Al terminar, construye/actualiza estructuras auxiliares de geometría/calibración, llama al sensor mediante su vtable +0x10 con argumento 3 y limpia helper +0x64 = 0.
6. En FUN_180510d40, después de esa fase diferida, FUN_180510990 espera/sincroniza los buffers depth y color; solo si ambos están listos y sus timestamps pasan la tolerancia se construye fs::RGBDFrame.

### Interpretación y límites

- FUN_18050fb20 es una fase de configuración/reconfiguración diferida disparada una vez después de que FUN_18050f000 marca el helper. No es el camino ordinario de copia de cada frame.
- FUN_18050f000 configura/activa la adquisición; FUN_18050fac0 llama al dispositivo por vtable +0x20 y cierra ambos eventos. Los significados exactos de las entradas SDK +0x18/+0x20/+0x30/+0x38/+0x60 siguen pendientes.
- La resolución 640×480 observada es el ajuste inicial del helper; la rutina admite cuatro escalones de resolución. No trasladar estas dimensiones directamente a libfreenect2: deben mapearse a las geometrías reales Kinect v2 y al contrato de FaceShift.
- El hallazgo fortalece la relación de FUN_180510d40 con el polling del sensor, pero no prueba que sea exactamente el slot +0x08 de fs::MSKinectSensor::vftable. La tabla .rdata sigue siendo la prueba pendiente.
- No se modifica la estimación global ni se declara implementación/build/runtime test.


## Confirmación del driver Kinect concreto — 2026-11-28

Se localizó la construcción de fs::MSKinectSensorDriver en part-047:

- FUN_180503a10 construye primero la base mediante FUN_18051c4c0(param_1,param_2,1,param_4,...), que es el constructor genérico fs::SensorDriver ya analizado.
- Después instala fs::MSKinectSensorDriver::vftable y crea/inicializa un campo interno adicional en param_1[3].
- FUN_1804fee90 asigna el bloque de shared control y llama a FUN_180503a10 para construir el objeto compartido de fs::MSKinectSensorDriver.
- Esto enlaza inequívocamente el worker genérico SensorDriverThread con el driver concreto MS Kinect; no es una clase genérica no relacionada.
- La tabla vtable sigue sin exportarse como array en estos pseudocódigos. El constructor solo evidencia el puntero simbólico instalado, no sus entradas ni la dirección exacta del método update.

Cadena de objetos con evidencia ahora: fábrica shared_ptr FUN_1804fee90 → constructor derivado FUN_180503a10 → constructor base SensorDriver FUN_18051c4c0 / worker FUN_18051bf60 → árbol de sensores poblado por FUN_180506250 → MSKinectSensor FUN_18050b770 → polling virtual +0x08 por FUN_18051d500.


## Continuación de auditoría de exports — fragments 049–052 (2026-11-28)

Se reanudó el análisis desde el checkpoint de driver/sensor Kinect y se inspeccionaron directamente desde GitHub los archivos `coso.pseudo.part-049` a `coso.pseudo.part-052` (rama `main`).

### Resultado verificable

- Los cuatro fragmentos fueron descargados y examinados por búsqueda textual de `fs::MSKinectSensor`, `fs::SensorDriverThread`, `FUN_180510d40`, `FUN_18050fac0`, `LAB_18051d9f0` y nombres de vtable.
- No se encontró en esos fragmentos el array de punteros de `fs::MSKinectSensor::vftable` ni el de `fs::SensorDriverThread::vftable`; tampoco aparecieron nuevos cuerpos de las funciones Kinect/lifecycle buscadas. La ausencia se limita a estos exports de pseudocódigo y no demuestra que las tablas no existan en el binario.
- En `part-052` sí aparece `Unwind_1805c1c2c`, que llama a `fs::Thread::~Thread((Thread *)(*(longlong *)(param_2 + 0xe0) + 0x28))`. Es una ruta de unwind que referencia el destructor, no su implementación. No aporta evidencia para afirmar join, detach, stop o wake.
- Por tanto, el bloqueo probatorio continúa siendo la extracción desde Ghidra de .rdata/RTTI/Listing (punteros de vtable y referencias cruzadas), no más lectura de estos mismos pseudocódigos.

### Decisión técnica

No se asignan slots virtuales por orden de funciones ni se inventa el destino del slot +0x08. `FUN_180510d40` sigue siendo candidato de alta confianza para el update del sensor por su comportamiento, pero la equivalencia con `fs::MSKinectSensor::vftable[1]` continúa sin confirmación directa. Tampoco se diseña el teardown del adaptador suponiendo join del thread original.

### Estado de implementación

Esta tanda fue solo auditoría de evidencia disponible. No se modificó código del plugin, no se compiló nada y no se ejecutó una prueba runtime. No se tocaron los binarios originales, el Release V1.0 ni la instalación funcional de libfreenect2/Protonect. Estimación global conservada en ~55% según el checkpoint autoritativo; no se suma progreso de implementación por inspeccionar pseudocódigo.

### Próxima acción mínima

Obtener de Ghidra, en export separado y pequeño: (1) las entradas iniciales de `fs::MSKinectSensor::vftable`; (2) las entradas de `fs::SensorDriverThread::vftable`; (3) referencias cruzadas al constructor `FUN_18050b770` y a `FUN_180503a10`; (4) Listing/código de `fs::Thread::~Thread` y su dispatch de start/stop. Con esos datos se puede cerrar el mapa virtual/lifecycle y pasar al contrato de integración sin adivinar.


## 2026-11-28 — Qt plugin ABI and FaceShift interface identification

Source: coso.pseudo.part-047, fetched from the repository's default branch and inspected directly. No original DLL was modified and no build/runtime test was performed.

### Loader exports confirmed

- qt_plugin_instance at 0x1804FFBD0 is present as a named function. It lazily allocates 0x88 bytes and constructs the plugin object through FUN_1804fef70, caching the QObject pointer with QMetaObject::changeGuard.
- qt_plugin_query_verification_data at 0x1804FFC50 returns exactly: pattern=QT_PLUGIN_VERIFICATION_DATA; version=4.8.6; debug=false; buildkey=Windows x64 msvc release full-config.
- This establishes the original plugin's Qt plugin entrypoint and its Qt build-compatibility fingerprint. It does not, by itself, prove that a replacement built with a different Qt ABI or toolchain will load.

### FaceShift interface identity confirmed

- FUN_1804fef70 constructs a QObject at the object base and initializes an fs::SensorPlugin subobject at +0x10 using FUN_180513440; it then installs fs::MSKinectSensorPlugin::vftable at both subobject addresses.
- The plugin metadata strings include name Microsoft Kinect Sensor Plugin and description The plugin to connect to Microsoft Kinect sensors. A third three-character metadata string is sourced from DAT_1805c9c2c; its literal value was not resolved here.
- FUN_180513390 (Qt metacast path) accepts the names fs::MSKinectSensorPlugin, SensorPlugin, and com.faceshift.Plugin.SensorPluginInterface. For SensorPlugin and that interface IID it returns param_1 + 0x10, identifying the interface subobject offset.
- Therefore the plugin contract is not merely a generic C factory: it is a Qt plugin instance exposing FaceShift's SensorPlugin interface under IID com.faceshift.Plugin.SensorPluginInterface.
- Full fs::SensorPlugin virtual method list, vtable targets, required Qt headers/libraries, and the exact compiler/runtime compatibility still need to be recovered. Do not fabricate method prototypes.

### Worker/sensor constructor evidence rechecked

- FUN_18051bf60 constructs fs::SensorDriverThread: it constructs the fs::Thread subobject at worker +0x28, installs fs::SensorDriverThread::vftable, stores a driver reference at +0x38 and a 32-bit parameter at +0x40, and initializes two callback/connection objects at +0x48 and +0x58.
- FUN_18051d7e0 and FUN_18051d990 are two substantial worker-loop routines. They obtain work through a queue object's virtual slot +0x10, execute/release type-erased callables, and emit/dispatch the idle signal path through FUN_1805049e0. Which routine is the actual thread entrypoint remains unconfirmed.
- FUN_18051d6c0 increments a counter, signals a condition variable, and enqueues a callable under mutexes; FUN_18051d500 walks registered sensors and calls sensor virtual slot +0x08 when the sensor enabled gate is set.
- The wrapper FUN_18051c960 calls the fs::Thread::~Thread thunk, but the actual destructor/jump-table body is not recovered. Do not assume join/detach/stop behavior.

### Consequence for implementation

The plugin ABI investigation is materially narrowed: target the Qt 4.8.6 plugin mechanism and FaceShift SensorPlugin IID/interface, not a guessed export-only C ABI. Before writing the class implementation, recover the complete SensorPlugin interface vtable/method signatures and identify the Qt 4.8.6 x64 MSVC headers/import libraries or compatible exact ABI. Continue separately with the sensor vtable and worker shutdown contract.

No plugin source code, compilation, or runtime validation was completed in this audit. Overall estimate remains ~55%; implementation/build/runtime milestones remain incomplete.


## 2026-11-28 — Candidate SensorPlugin driver-factory method

Source: coso.pseudo.part-047, function FUN_1804ff8e0 at 0x1804FF8E0.

Observed behavior:
- The function accepts a plugin-like object as param_1 and an output shared_ptr-like object as param_2.
- It queries an object/container at param_1 + 0x68 through FUN_180519c60 using param_3 and param_4.
- When the lookup returns no object, it constructs an fs::MSKinectSensorDriver shared object through FUN_1804fee90, passing param_1 + 8 as constructor context.
- It updates/caches shared ownership at plugin offsets +0x68 and +0x70, then copies the selected shared object to the caller's output.
- FUN_1804fee90 allocates the shared control/object block and invokes FUN_180503a10, the confirmed fs::MSKinectSensorDriver constructor.

Interpretation (high confidence for behavior, not for virtual slot/name):
- FUN_1804ff8e0 is a strong candidate for the plugin interface method that provides/creates the sensor driver, with caching keyed by the two trailing arguments. The exact C++ method name, parameter types, and vtable slot are not established because the plugin vtable array is not present in the pseudocode export.
- This connects the Qt FaceShift plugin object directly to the concrete MS Kinect driver construction path: plugin method candidate FUN_1804ff8e0 → shared driver factory FUN_1804fee90 → MSKinectSensorDriver constructor FUN_180503a10 → base SensorDriver/worker FUN_18051c4c0/FUN_18051bf60.
- Do not implement a guessed method signature. Recover the fs::SensorPlugin vtable and the caller/interface header before defining the replacement class.

No code, build, or runtime test was performed. Overall estimate remains ~55%; implementation and integration are still incomplete.


## Correction — FUN_1804ff8e0 cache semantics (2026-11-28)

A follow-up read of FUN_180519c60 in part-047 corrects the prior description of FUN_1804ff8e0:
- FUN_180519c60 has a two-argument body and only copies the shared_ptr-like pair from its first argument to its output. It does not inspect param_3/param_4 or perform a keyed lookup.
- Therefore FUN_1804ff8e0 is best described as a lazy singleton-style driver provider: it copies the cached shared driver from plugin member +0x68 (object pointer) / +0x70 (control block); if empty, it constructs one through FUN_1804fee90 and caches it; then returns a shared_ptr copy to the caller.
- The trailing param_3/param_4 passed at the call site are ignored by the recovered callee body and must not be interpreted as cache keys.
- The exact virtual slot and public method signature are still unknown. Behavioral confidence: high for lazy cached driver creation/return; method name and ABI remain unconfirmed.

This correction supersedes the preceding log entry's wording that suggested a cache keyed by the trailing arguments.


## 2026-11-28 — SensorPlugin interface-layout follow-up (part-047)

Source: fetched `coso.pseudo.part-047` from the repository default branch and inspected the Qt metacast, SensorPlugin construction/destruction, and nearby helper functions.

### Confirmed observations
- `FUN_180513440` constructs the `fs::SensorPlugin` subobject and writes `fs::SensorPlugin::vftable` at its offset zero. It initializes three string-like metadata members at subobject offsets `+0x08`, `+0x28`, and `+0x48` (each appears as a 0x20-byte MSVC string object in this layout).
- The constructor is called for the plugin object at `QObject + 0x10`; `FUN_180513390` returns this `+0x10` subobject for the metacast names `SensorPlugin` and `com.faceshift.Plugin.SensorPluginInterface`.
- `FUN_180513500` is the matching cleanup path: it frees the three string members, and its final vptr write names `fs::SensorPluginInterface::vftable`. `FUN_180513590` also explicitly installs that interface vtable during interface cleanup.
- `FUN_180513600` and `FUN_180513610` are tiny pointer-adjustment functions returning their input plus `0x48` and `0x28`, respectively. They are candidate this-adjustor/interface thunks based on their shape and location, but their exact interface/slot ownership is not proven without the vtable pointer arrays and XREFs.
- The plugin class constructor `FUN_1804fef70` installs `fs::MSKinectSensorPlugin::vftable` at both the QObject root and the SensorPlugin subobject at `+0x10`. This is consistent with a QObject/plugin multiple-inheritance layout, but does not disclose the virtual method ordering.

### What this does not establish
- No contents of `fs::SensorPlugin::vftable`, `fs::SensorPluginInterface::vftable`, or `fs::MSKinectSensorPlugin::vftable` were recovered from these pseudocode chunks.
- The three strings are observed storage members; their precise semantic labels should not be assigned from offsets alone.
- The `+0x28` and `+0x48` adjustment functions must not yet be mapped to particular interface methods.
- `FUN_1804ff8e0` remains a strong candidate for lazy driver-provider behavior, but its virtual slot and exact public method name are still unknown.

### Next confirmation step
Use Ghidra Listing/Data view (not decompiler pseudocode) to export the complete pointer arrays for all three plugin-related vtables, including symbol addresses, entry order, relocation/target addresses, and any RTTI/base-class descriptors. Then resolve each target and identify which vtable entries point to `FUN_1804ff8e0`, `FUN_180513600`, and `FUN_180513610`. Do not define the replacement C++ interface until this is done.

Confidence: high for the constructor/destructor writes and metacast offset; medium for interpreting the +0x28/+0x48 functions as adjustor thunks; unresolved for vtable slot order and ABI method signatures.


## 2026-11-28 — SensorDriver worker wiring cross-check (part-048)

Source: direct re-fetch of `coso.pseudo.part-048`; inspected `FUN_18051bf60`, `FUN_18051cdb0`, `FUN_18051ce20`, `FUN_18051d500`, `FUN_18051d6c0`, `FUN_18051d7e0`, and `FUN_18051d990`.

- `FUN_18051bf60` constructs the `fs::Thread` base subobject at worker +0x28, installs `fs::SensorDriverThread::vftable`, stores the owning driver at +0x38 and a 32-bit parameter at +0x40.
- It creates callables from `LAB_18051d9f0` and `LAB_18051da00`, then passes them to `FUN_18051cdb0` and `FUN_18051ce20`.
- `FUN_18051cdb0` subscribes the first callable to the signal implementation at driver-state +0x50; `FUN_18051ce20` subscribes the second to +0xd0. This proves the two subscriptions and storage offsets, but not the bound method targets or lifecycle semantics.
- `FUN_18051d6c0` is a queue producer: it locks queue mutexes +0x20/+0x10, increments a waiter/count field, signals the condition variable at +0x18, inserts a callable list node through `FUN_18051bc70`, increments queue length at +0x30, and unlocks.
- `FUN_18051d7e0` and `FUN_18051d990` both contain worker-loop-shaped queue-consumer code. Both invoke a virtual queue operation at +0x10, execute/release returned type-erased callables, take the idle path through `FUN_1805049e0`, and call `FUN_18051d500` while the stop flag is clear. Their object/member paths differ; the pseudocode does not establish which is installed in the actual worker vtable.
- `FUN_18051d500` locks the sensor registry/tree at driver-state +0x40, iterates entries, checks the sensor active byte through `FUN_18051b540`, and invokes sensor virtual slot +0x08 for active entries. The concrete MS Kinect slot target remains unconfirmed.
- `FUN_18051c960` is only a deleting-destructor thunk calling `fs::Thread::~Thread`; no stop/join guarantee is established.

Interpretation: the two callback subscriptions are distinct from the queue condition-variable signal. Do not label either signal start/stop until the thunk targets and emit sites are resolved. No vtable arrays, implementation code, build, or runtime test were obtained in this batch. Next: export thunk bytes/member-pointer constants, the `fs::SensorDriverThread::vftable`, and emit-site XREFs for driver signals +0x50/+0xd0.


## 2026-11-28 — SensorDriver construction and worker-loop comparison (part-048)

Source: direct inspection of `coso.pseudo.part-048`, functions `FUN_18051c4c0`, `FUN_18051bf60`, `FUN_18051d7e0`, and `FUN_18051d990`.

- `FUN_18051c4c0` sets the object vptr to `fs::SensorDriver::vftable`, constructs its state object via `FUN_18051c1d0`, allocates a 0x68-byte worker object, and constructs that worker via `FUN_18051bf60`. This confirms the SensorDriver owns/creates the SensorDriverThread as part of its constructor path.
- The call to `FUN_18051bf60` is decompiled with five apparent arguments while its displayed prototype shows four parameters. Treat this as a decompiler prototype/extra-register discrepancy; do not infer a fifth formal parameter without checking the call-site disassembly and Windows x64 register/stack usage.
- Worker constructor `FUN_18051bf60` installs `fs::SensorDriverThread::vftable` on its `fs::Thread` subobject at +0x28, stores the driver at +0x38 and a 32-bit value at +0x40, and subscribes two generated callables to driver-state signals +0x50 and +0xd0.
- Worker-loop comparison: `FUN_18051d7e0` loads its driver/state pointer directly from `param_1 + 0x10` and then uses a state member at +0x40 for the queue wait. `FUN_18051d990` first guards `param_1 + 0x10` against null, then follows an additional +0x10 indirection before accessing the same stop/wait state. The loops otherwise share queue-consumer, callable execution/release, idle dispatch, and sensor traversal behavior.
- This extra-indirection difference is consistent with distinct wrapper/object layouts or adapter entrypoints, but does not identify which function is installed as the actual thread entrypoint. No entrypoint assignment or worker vtable data is present in this pseudocode chunk.
- Keep the two functions as separate candidates. Next inspect the actual `fs::SensorDriverThread::vftable` array, references to both functions, and the thread-start routine that stores/invokes its callable.
- No implementation, build, or runtime validation was performed; overall progress remains ~55%.


## Worker infrastructure ownership audit — 2026-11-28
- Re-inspected the full worker/driver-related region of `coso.pseudo.part-048`, including `FUN_18051c1d0`, `FUN_18051c4c0`, `FUN_18051c600`, `FUN_18051c6b0`, `FUN_18051c7b0`, `FUN_18051bf60`, `FUN_18051d7e0`, `FUN_18051d990`, and nearby queue helpers.
- `FUN_18051c1d0` initializes the driver state: a tree/list sentinel at +0x20, a blocking queue at +0x30, a mutex at +0x40, a 1000-valued field at +0x48, and multiple Boost.Signals2 signal objects beginning at +0x50. It does not visibly start a thread.
- `FUN_18051c4c0` allocates the driver state (0x130 bytes) and a separate worker object (0x68 bytes), then constructs the worker with `FUN_18051bf60`. The worker constructor installs `fs::SensorDriverThread::vftable` at its embedded Thread subobject +0x28 and stores the driver pointer at worker +0x38. This confirms ownership/construction, not thread launch.
- `FUN_18051c600` destroys two shared callback/connection holders and then calls `fs::Thread::~Thread` on the embedded Thread subobject. The wrapper itself contains no visible explicit stop/join call; termination semantics remain inside the unavailable Thread implementation/destructor.
- `FUN_18051c7b0` destroys the worker object before the driver-state object, establishing the driver's object teardown order at this wrapper level. Do not infer whether the underlying OS thread has already stopped.
- `FUN_18051d3c0` contains RTTI for a Boost.Bind callable targeting a zero-argument `fs::SensorDriver` member function. This is evidence of a bound driver callback type, but does not by itself identify either worker-loop candidate or the actual thread start entrypoint.
- `FUN_18051d7e0` and `FUN_18051d990` remain structurally similar worker-loop candidates; no vtable pointer array or direct call/reference evidence in this export selects one. The extra null guard and indirection in `FUN_18051d990` remain an unresolved layout difference.
- `FUN_18051bf60` connects two Boost.Signals2 callbacks through `FUN_18051cdb0` and `FUN_18051ce20`; their bind thunks `LAB_18051d9f0` and `LAB_18051da00` are not exported as named function bodies in this pseudocode chunk. Their exact target members remain unresolved.
- Next confirmation requires Ghidra Listing/Data: concrete `fs::SensorDriverThread::vftable` entries, XREFs to both loop candidates, and the `fs::Thread` start/stop/join implementation. Also inspect raw x64 call-site bytes for `FUN_18051bf60`: the constructor call appears to carry an extra argument beyond the decompiler's four-parameter prototype, so no fifth-argument meaning is assigned.
- No plugin implementation, compile, or runtime test was performed. Overall estimate remains ~55%.


## BlockingQueue / worker-loop contract refinement — 2026-11-28
- Confirmed from `FUN_18051be10` that the queue object is `fs::BlockingQueue<std::pair<std::shared_ptr<fs::Sensor>,std::function<void()>>>`: it installs the concrete BlockingQueue vtable, initializes a count, two mutexes, a condition variable, and a linked-list sentinel.
- `FUN_18051d6c0` is the producer path: lock queue mutexes, increment the waiter/count field, signal the condition variable, allocate/construct a list node carrying the submitted value, and increment queue length at +0x30. This is consistent with asynchronous task submission, not direct sensor frame delivery.
- `FUN_18051d5f0` is a blocking dequeue path: waits via `FUN_18051caf0`, locks the queue list, copies/moves the head node payload through `FUN_18051bed0`, unlinks/frees the node, and decrements queue length. Worker loops call the queue interface virtual slot +0x10 to obtain work; this slot is therefore the dequeue operation for this concrete queue interface.
- `FUN_18051d500` separately iterates the driver's sensor registry under the state mutex at driver-state +0x40. For each registered sensor, it checks the active flag through `FUN_18051b540`, then calls that sensor object's virtual slot +0x08. This is the confirmed periodic sensor-update dispatch call-site; the target function in `fs::MSKinectSensor::vftable` remains to be extracted.
- `FUN_18051cdb0` connects a callback to driver-state signal +0x50; `FUN_18051ce20` connects another callback to signal +0xd0. These are distinct signal subscriptions, but the actual callable bodies remain anonymous thunks `LAB_18051d9f0` and `LAB_18051da00` in the exported pseudocode.
- Both worker candidates use the queue interface's +0x10 operation, execute the retrieved callable via its type-erased function interface, release the callable, call `FUN_1805049e0` when the queue reports no item, and invoke `FUN_18051d500` while the stop flag is clear. They remain unranked without vtable/XREF/start evidence.
- No evidence yet identifies the actual `fs::Thread` start operation. The SensorDriver constructor creates the worker object; that alone does not prove it starts the OS thread. The base Thread constructor/destructor and any launch method remain unresolved.
- No implementation/build/runtime validation performed. Progress estimate remains ~55%.


## MS Kinect device startup/stop and worker-constructor audit — 2026-11-28
- Re-read the complete exported bodies of `FUN_18050b770`, `FUN_18050b880`, `FUN_18050f000`, and `FUN_18050fac0` in `coso.pseudo.part-047`, plus the worker/driver constructors in `coso.pseudo.part-048`.
- `FUN_18050b770` explicitly installs `fs::MSKinectSensor::vftable` at the sensor object's first pointer and stores a helper object at sensor offset +0x2A0 (the decompilation's `param_1[0x54]`). This is another confirmation of the vptr location, but the actual vtable QWORD array is not present in the pseudocode export.
- `FUN_18050f000` is a concrete original-device startup/configuration routine: it locks the helper mutex at sensor/helper state +0xA0, invokes a device-interface virtual method at +0x18, creates an event handle, invokes the device-interface virtual method at +0x30 with stream selector 4 and a stored mode, creates a second event, invokes the same +0x30 slot with selector 1 and another stored mode, then invokes device-interface slot +0x38 and marks the helper's initialized flag. Exact meaning of selectors 4 and 1, and exact device-interface ABI, remain unresolved.
- `FUN_18050fac0` is the matching stop/cleanup path at this abstraction level: calls device-interface virtual slot +0x20, then closes the two event handles stored in the helper. This is evidence for the original Kinect SDK device lifecycle, not evidence about the separate `fs::SensorDriverThread` OS-thread lifecycle.
- The startup routine's two stream configuration calls are strong targets for recovering the original RGB/depth mode negotiation. Next trace the device-interface vtable and the values stored in helper offsets +0x18/+0x20/+0x28/+0x2C, then correlate selectors 4 and 1 with the source buffer consumers in `FUN_180510d40`.
- Reconfirmed `FUN_18051d500` invokes sensor virtual slot +0x08 for each active registered sensor; `FUN_18050b770` confirms the relevant sensor vptr but does not expose its entries. The Ghidra Listing/Data export of `fs::MSKinectSensor::vftable` is still mandatory to resolve the target.
- `FUN_18051c4c0` calls `FUN_18051bf60` with an apparent fifth stack argument `0xfffffffffffffffe`; the worker constructor's exported prototype only declares four parameters and does not consume that extra value in its pseudocode body. Record the exact call-site operand, but do not assign it semantic meaning without raw call-site disassembly and ABI validation.
- No native adapter code, compilation, or runtime test was performed. Keep the overall planning estimate at ~55%.


## Correlation of original Kinect stream selectors with RGB-D buffers — 2026-11-28
- Cross-checked `FUN_18050f000`, `FUN_18050b880`, and the complete `FUN_180510d40` producer body in `coso.pseudo.part-047`.
- The first device stream configuration call uses selector 4 and mode field at helper +0x28. The corresponding helper buffer at +0x30 is allocated at two bytes per pixel by `FUN_18050b880`; `FUN_180510d40` reads it as `ushort`, shifts each sample right by 3, converts it to float, and installs the result as the `Image<float,1>` depth plane via `FUN_180524190`.
- The second device stream configuration call uses selector 1 and mode field at helper +0x2C. Its helper buffer at +0x38 is allocated at four bytes per pixel; `FUN_180510d40` reads four source bytes per pixel, reorders bytes 2,1,0 into a three-channel destination, and installs it as `Image<unsigned_char,3>` color via `FUN_180525a80`.
- Therefore the strongest evidence-based mapping is **selector 4 → depth stream/buffer (+0x30)** and **selector 1 → color stream/buffer (+0x38)**. This mapping is supported by allocation sizes and actual downstream consumers, not merely by naming. Exact SDK enum names, source pixel format, and physical depth units remain unverified.
- The original acquisition chain is now linked across constructor defaults/mode fields, SDK stream configuration, buffer allocation, depth/color conversion, RGBDFrame plane setters, and `FUN_18051a3a0` processing. This materially reduces uncertainty in the original producer contract, but does not implement the libfreenect2 adapter or prove the sensor virtual method at +0x08.
- No build or runtime test was performed; keep overall planning estimate ~55%.


## Per-stream event acquisition routines verified — 2026-11-28
- Inspected complete bodies of `FUN_18050f2e0` and `FUN_18050f3e0` in `coso.pseudo.part-047` and correlated their fields with `FUN_18050b880`, `FUN_18050f000`, and `FUN_180510d40`.
- `FUN_18050f3e0` waits on the event handle stored at helper +0x18 (decompilation as `param_1[3]`), asks the device interface for the frame associated with the stream handle at helper +0x08 (slot +0x48), locks/maps the returned frame through another interface (slot +0x28), copies `local_54` bytes into helper buffer +0x30, sets helper flag +0x40, records metadata/timestamp fields at +0x44/+0x50, releases the mapped frame through slot +0x38, and returns the frame to the device interface through slot +0x50.
- `FUN_18050f2e0` is the parallel color path: waits on event handle helper +0x20 (`param_1[4]`), uses stream handle helper +0x10 (`param_1[2]`), copies the mapped frame into helper buffer +0x38, sets flag +0x41, records metadata/timestamp at +0x48/+0x58, then releases the mapped frame and returns the frame to the device interface.
- The two event/stream paths are therefore distinct and symmetric: depth path is +0x18 event / +0x08 stream / +0x30 buffer / +0x40 ready flag; color path is +0x20 event / +0x10 stream / +0x38 buffer / +0x41 ready flag. This corroborates selector 4 → depth and selector 1 → color from actual frame acquisition, not just downstream conversion.
- The exact virtual interface method signatures, frame pixel format/stride, and units still need verification. Do not assume `memcpy` byte count equals tightly packed image size without inspecting the returned frame metadata and dimension fields.
- `FUN_18050fb20` is a further processing/calibration routine: under the sensor-state mutex it builds geometric point arrays using both configured resolutions, calls a device-interface virtual slot +0x60 for per-point depth queries, invokes `FUN_18050f1f0` with a `0x305` flag, then calls sensor virtual slot +0x10 with argument 3 and clears helper flag +0x64. This is not the periodic update slot +0x08; it is a distinct sensor virtual call site likely related to settings/reconfiguration, pending vtable extraction.
- No vtable arrays were recovered from the pseudocode text; the actual `.rdata` data listing remains required to resolve sensor and device interface slots. No adapter implementation/build/runtime test was performed; progress remains ~55%.


## 2026-11-28 — ABI-independent RGB-D staging scaffold

Source: new file adapter/FramePairSynchronizer.hpp (commits 4b0d278, then arithmetic hardening 8be9661).

- Added a standalone C++17 header with no FaceShift or libfreenect2 includes. This intentionally isolates the transport/synchronization primitive from the still-unresolved FaceShift plugin ABI.
- PlaneView describes a source plane using pointer, accessible byte count, width, height, row stride, bytes-per-pixel, layout tag, and timestamp. publish_depth / publish_color copy the full stride-aware payload into owned storage, so the producer may release/recycle its source frame after publication.
- Validation rejects null data, zero dimensions/BPP, undersized stride, multiplication overflow, and insufficient source byte count.
- The synchronizer retains at most one pending plane per stream, rejects out-of-order timestamps, and emits a pair only when the absolute timestamp delta is within a caller-supplied tolerance. If the pair is outside tolerance, it discards only the older pending plane and waits for a newer counterpart.
- Timestamp subtraction was hardened to avoid signed-overflow UB across the full signed 64-bit timestamp range. The pair reports an unsigned absolute delta and which stream timestamp is newer.
- This is a transport primitive only: it does not convert Kinect depth units, resize 512x424 depth to another geometry, infer color channel order, calibrate, call FaceShift, or define any plugin vtable.
- No compiler/build/test was run in this environment. The code is unverified and must be compiled/tested in the target Windows x64 toolchain before use. No original DLL, pseudocode chunks, or Release V1.0 was changed.
- Overall estimate remains ~55%; this is preparatory implementation, not completion of the native plugin milestone.

Confidence: high that the source implements the stated bounded-copy/synchronization behavior by inspection; unverified by compilation or runtime tests.



### RGB-D scaffold hardening follow-up

- Rechecked the committed header after the first arithmetic-edit attempt and found the intended replacement had not landed in the file; corrected the actual source in commit 6dc5451.
- Timestamp difference now uses unsigned arithmetic after signed ordering, avoiding signed-overflow undefined behavior for the full int64_t range.
- Source span validation now requires only stride * (height - 1) + visible_row_bytes, because the final source row need not include trailing padding. Owned storage retains a uniform stride and zero-fills unused final-row padding; only visible bytes are read from the source.
- This is source inspection only. Compilation and unit tests remain outstanding.



## 2026-11-28 — Synchronizer source correction and first compile/test pass

- Fixed a malformed literal "\\n" that had accidentally been written into the FramePair declaration in the initial header edit. The declaration is now two normal C++ member declarations; commit f73477a.
- Added adapter/tests/FramePairSynchronizerTests.cpp (commit 6e837e7) covering padded rows with a final source row lacking trailing padding, pair timestamp/tolerance, truncated input, undersized stride, per-stream out-of-order rejection, stale-depth discard, full int64 timestamp endpoint arithmetic, and reset.
- Ran g++ in C++17 mode with -Wall -Wextra -Wpedantic -Werror and AddressSanitizer + UndefinedBehaviorSanitizer against a local working copy matching the fetched committed header and the test translation unit include layout. The harness passed.
- Important qualification: this was a Linux g++ host-side test of the standalone primitive, not the Windows/MSVC target build, not a libfreenect2 integration test, and not a FaceShift plugin build. The test harness source is committed; target-specific verification remains open.
- The first harness attempt failed because the test itself tried to publish an older color timestamp after a newer one, correctly triggering the intended out-of-order guard. The test sequence was corrected to publish a newer depth frame after the stale-depth discard; the corrected harness passed.
- No original DLL, pseudocode chunks, or Release V1.0 was modified. Overall project estimate remains ~55%.



## libfreenect2 v0.2.0 API contract checked against tag — 2026-11-28

Source revision: OpenKinect/libfreenect2 tag v0.2.0.
- include/libfreenect2/frame_listener.hpp (blob c03b6d95a56e54093eeebc75846bd5ffc0e181ae)
- src/frame_listener_impl.cpp (blob f4f8a97166b2d49c3aca9992e8781ed8e1552b92)
- include/libfreenect2/libfreenect2.hpp (blob 5dbf6a0f52400c8d58773f94decb2a83408e0808)

Verified API details:
- Frame::Depth is documented as 512x424 float depth, in millimeters; invalid/missing values include non-positive, NaN and infinity.
- Frame::Ir is 512x424 float; it is not the depth plane requested by the FaceShift RGB-D path.
- Frame::Color is documented as 1920x1080 BGRX or RGBX. Frame::Format has Float, BGRX and RGBX enumerators; each color pixel is four bytes.
- Frame metadata has width, height, bytes_per_pixel, data, uint32_t timestamp, sequence, status and format. It exposes no row-stride member.
- Frame::Frame in frame_listener_impl.cpp allocates width * height * bytes_per_pixel plus alignment when no external data is supplied; data is aligned. This supports the library's tightly packed row layout for its own allocated frames, but a caller-provided external Frame buffer must still honor that contract.
- FrameListener::onNewFrame returns true only when the listener takes ownership of the Frame. The new bridge copies synchronously and MUST return false regardless of whether publication succeeded, leaving frame reclamation/reuse with libfreenect2.
- v0.2.0 header describes timestamp unit as "roughly or exactly 0.1 millisecond". Earlier notes in this session incorrectly stated 0.125 ms based on a newer branch header; that value is NOT used for v0.2.0. Treat timestamp values as a shared device clock in approximate 0.1-ms ticks; measure real deltas before setting tolerance.

New adapter source:
- adapter/TimestampUnwrapper32.hpp extends the wrapping uint32 timestamp to a shared signed timeline. One instance must be shared between the color and depth listeners; late pre-wrap frames are mapped behind the high-water mark without moving it.
- adapter/Libfreenect2FrameListener.hpp adds separate Depth/Color listener instances. It validates stream type, status, pixel format, BPP, dimensions and size arithmetic; maps Depth Float to DepthF32 and Color BGRX/RGBX to BGRX32/RGBX32; computes contiguous byte count because Frame exposes no stride; copies into FramePairSynchronizer; always returns false (no ownership transfer).
- The listener bridge is source-only at this stage; it has not been compiled against an installed libfreenect2 v0.2.0 SDK, exercised with a device, or integrated with FaceShift.
- Host-side g++ C++17 ASan/UBSan tests passed for synchronizer and uint32 timestamp unwrapper. No Windows/MSVC, library-link, or runtime test.
- Overall estimate remains ~55%.



## Frame listener bridge follow-up — ownership, pixel formats, and test — 2026-11-28

- Added adapter/Libfreenect2FrameListener.hpp and adapter/tests/Libfreenect2FrameListenerTests.cpp.
- Corrected PixelLayout to distinguish BGRX32/RGBX32; X is an unused byte, not an alpha channel.
- Checked v0.2.0 processing sources: TurboJPEG allocates 1920x1080x4 and marks Frame::BGRX; Tegra marks Frame::RGBX; VAAPI marks Frame::BGRX. The CPU depth processor allocates 512x424x4 and marks Frame::Float. The listener accepts BGRX or RGBX for color and Float for depth.
- The listener validates type/status/format/BPP/dimensions/size arithmetic, uses one shared TimestampUnwrapper32, copies through FramePairSynchronizer, and returns false unconditionally because the bool means ownership transfer, not "accepted frame".
- Host-side C++17 syntax/logic smoke test passed with warnings-as-errors and ASan/UBSan against an SDK-shaped stub interface. This does NOT replace compilation against the actual v0.2.0 headers/library.
- Important limitation: Frame has no stride field. The bridge currently treats rows as tightly packed (stride = width * bytes_per_pixel), consistent with the public Frame metadata and normal CPU/TurboJPEG paths. Any custom backend with padded row pitch cannot be safely supported through this generic bridge unless its pitch is known separately; validate the selected pipeline on target hardware.
- Timestamp note: the v0.2.0 API says roughly or exactly 0.1 ms per tick. Do not translate the earlier mistaken 0.125 ms statement into a threshold.
- No device test, Windows/MSVC build, or FaceShift integration. Overall estimate remains ~55%.



### Test fixture correction after format enum tightening

- Updated FramePairSynchronizerTests to use a four-byte BGRX32 color plane rather than a generic three-byte RGB24 fixture, matching the libfreenect2 v0.2.0 source mapping.
- Extended Libfreenect2FrameListenerTests to exercise both BGRX and RGBX backends. Both host-side smoke tests pass with C++17 warnings-as-errors and ASan/UBSan against local copies of the current adapter logic and an SDK-shaped stub.
- These remain host-side tests only; the exact SDK binary and Windows/MSVC build are not yet tested.


## 2026-11-28 — RGB-D producer contract cross-check (Ghidra export)

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`. Inspected `FUN_180510d40`, `FUN_180510990`, `FUN_180509460`, and `FUN_180509370`.

- `FUN_180509460` creates a reference-counted `fs::two_d::Image<float,1>`; its constructor path `FUN_18050f910` receives width, height and a one-channel image argument.
- `FUN_180509370` creates a reference-counted `fs::two_d::Image<unsigned_char,3>`; its constructor path `FUN_18050f760` receives width, height and a three-channel image argument.
- In `FUN_180510d40`, depth source is a `ushort*` at helper +0x30. Each uint16 sample is shifted right by 3, converted to float, and written into the float image. This directly confirms the original producer's encoded-uint16-to-float conversion.
- Color source at helper +0x38 is read as four bytes per pixel. Destination is three bytes per pixel, written as dest[0]=src[2], dest[1]=src[1], dest[2]=src[0]. This proves channel reversal at this boundary, but does not alone prove the source FOURCC or whether source memory is BGRX or RGBX.
- Both images are assigned to the new `fs::RGBDFrame` (depth via `FUN_180524190`, color via `FUN_180525a80`); helper flags +0x40/+0x41 are cleared and `FUN_18051a3a0` is called synchronously. Source storage must remain valid through that processing call.
- Depth and color dimensions come from distinct sensor-state fields (+0x98/+0x9c vs +0x10/+0x14); do not assume they are identical.
- `FUN_180510990` alternates `FUN_18050f2e0` and `FUN_18050f3e0`, compares timestamps at helper +0x50/+0x58, and uses threshold `DAT_1805cbb70`. If the difference exceeds it while both flags +0x40/+0x41 are set, it loops for another acquisition. Threshold value/units remain unresolved.

Integration implications (not implemented):
- libfreenect2 v0.2.0 depth is float millimetres; FaceShift's original producer expects uint16 encoded values converted using `>> 3`. Never pass the float plane directly into that conversion. A candidate compatibility encoding is validated integer millimetres shifted left by 3, but this is only a hypothesis until range, invalid-pixel policy, clipping and calibration are verified.
- Normalize color explicitly. libfreenect2 can provide BGRX or RGBX; the original conversion reverses bytes 0 and 2. Determine expected output order from downstream consumers or a known-good original Kinect frame before implementing per-format conversion.
- Keep staging format-preserving and add a separate conversion stage.
- No code changed in this audit; no actual SDK/MSVC/plugin/hardware build. Overall estimate remains ~55%.


## 2026-11-28 — Original MS Kinect stream selector mapping confirmed

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`; inspected `FUN_18050f000`, `FUN_18050f3e0`, `FUN_18050f2e0`, and `FUN_18050fac0`.

- `FUN_18050f000` creates the first event at helper +0x18 and calls device vtable slot +0x30 with selector 4 and the first configured mode. It then creates the second event at helper +0x20 and calls the same slot with selector 1 and the second configured mode.
- The first setup uses helper fields +0x08 (device selector argument), +0x10 (configured mode), +0x18 (event), and +0x30 (owned 16-bit buffer). The second uses +0x10? [see caveat below] and helper +0x38 (owned four-byte buffer); retain exact field mapping from the decompilation rather than assigning SDK enum meanings.
- `FUN_18050f3e0` waits on helper event +0x18, acquires using device slot +0x48 and selector stored at helper +0x08, copies into helper buffer +0x30, sets flag +0x40, stores a timestamp at +0x50, then releases via device slot +0x50.
- `FUN_18050f2e0` waits on helper event +0x20, acquires using device slot +0x48 and selector stored at helper +0x10, copies into helper buffer +0x38, sets flag +0x41, stores a timestamp at +0x58, then releases via device slot +0x50.
- Cross-check with `FUN_180510d40`: +0x30 is read as uint16 depth and +0x38 as four-byte color. Therefore selector 4 is the depth-associated stream and selector 1 the color-associated stream **inside this FaceShift wrapper**. Do not equate these selector integers with libfreenect2 stream enums or Kinect SDK constants.
- `FUN_18050fac0` invokes device vtable slot +0x20 (stop candidate) and closes the two event handles at helper +0x18/+0x20. The exact virtual method ABI and shutdown guarantees still depend on resolving the concrete device vtable.
- This maps the legacy wrapper's stream identity and event/buffer pairing. It does not establish the exact device implementation, timestamp unit, or libfreenect2 conversion.

Correction for field interpretation: `FUN_18050f000` uses pointer arithmetic in decompiler output; rely on the explicit call arguments and offsets above. The second selector is read from helper +0x10; the second mode from helper +0x20? Verify raw Listing before assigning all helper mode offsets. The confirmed conclusions are selector 4 → depth buffer +0x30, selector 1 → color buffer +0x38, event handles +0x18/+0x20, and timestamps +0x50/+0x58.


### Field-offset clarification for the stream setup mapping
A follow-up reread of the exact `FUN_18050f000` call arguments resolves the provisional offset note above:
- Depth-associated setup: selector storage at helper +0x08; event handle at +0x18; mode value at +0x28; destination buffer +0x30; ready flag +0x40; timestamp +0x50.
- Color-associated setup: selector storage at helper +0x10; event handle at +0x20; mode value at +0x2c; destination buffer +0x38; ready flag +0x41; timestamp +0x58.
The setup calls device vtable +0x30 with selector 4 and mode at +0x28, then selector 1 and mode at +0x2c. The waiter bodies independently confirm the selector storage, event, buffer, ready flag and timestamp offsets. This clarification supersedes the provisional offset uncertainty in the preceding stream-selector entry.

## 2026-11-28 — RGBDFrame image setter ownership verified (part-048)

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected `FUN_18052ad00`, `FUN_18052ab60`, `FUN_1805283f0`, `FUN_180528310`, `FUN_1805287f0`, `FUN_180528760`, and `FUN_180528bf0`.

- `FUN_18052ad00` is the depth-image setter path: for a non-null image shared pointer it creates `RAMAccessor<Image<float,1>>` using `FUN_1805283f0` and installs it in the depth accessor slot at CameraData +0x70. For a null image it calls `FUN_180528bf0`, which clears the accessor slots and releases the prior shared accessor.
- `FUN_18052ab60` is the color-image setter path: it creates `RAMAccessor<Image<unsigned_char,3>>` via `FUN_180528310` and installs it in the color accessor slot. A null image similarly clears the accessor.
- `FUN_1805287f0` and `FUN_180528760` initialize the corresponding RAMAccessor and increment the image shared-control-block reference count before storing the image pointer/control block. This confirms shared ownership of the image object; the setter does not make an immediate deep pixel copy.
- If an existing accessor reports that it supports modification (virtual slot +0x10 returns true), the setter calls its virtual slot +0x20 with the new image. If it does not support modification, the code logs an assertion/dump and replaces the accessor with a RAMAccessor.
- Consequence: the image backing storage must remain valid while its shared image object is retained by the RAMAccessor. A bridge can use owned image buffers and shared ownership, but must never publish a null depth image when depth processing is enabled. A null setter call actively removes the corresponding accessor and can recreate the invalid-depth assertion at the consumer boundary.
- This evidence verifies shared image/accessor ownership semantics, not the full FaceShift plugin ABI or the exact vtable layout of RGBDFrame.


### Depth conversion design refinement — direct float image is preferable
The earlier `mm << 3` idea applies only if reproducing the legacy helper's intermediate uint16 buffer byte-for-byte. It is not required by the downstream frame contract. `FUN_180509460` constructs `Image<float,1>`, and `FUN_180510d40` fills it by converting the legacy uint16 samples with `>> 3`. Since libfreenect2 v0.2.0 already supplies `Frame::Depth` as float millimetres, the preferred native path is to populate the FaceShift float image directly from that float plane, subject to validation that units/range and calibration match the original path. Do not quantize to uint16 and shift back unless a later ABI constraint forces reuse of the old helper buffer. Invalid values (<=0, NaN, infinity) need an explicit policy; the non-null-pointer assertion alone does not define how per-pixel invalid samples are handled.

## 2026-11-28 — Depth cutoff units and invalid-sample handling clue

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected `FUN_180527c90` at 0x180527c90 and its call from `FUN_18051a3a0` in part-047.

- `FUN_18051a3a0` calls `FUN_180527c90(depth_float_ptr, width*height, cutoff)` after obtaining the non-null depth image data pointer. The cutoff is a float derived from the Depth Cutoff setting (default initialized to 3000 in the base Sensor settings constructor).
- `FUN_180527c90` walks the float depth plane in place and replaces samples greater than the cutoff with 0.0f; values at or below the cutoff are preserved. This supports (but does not independently prove) that the FaceShift depth float values and default cutoff are in millimetres, matching libfreenect2's documented float-mm depth representation.
- This strengthens the preferred direct path: populate FaceShift `Image<float,1>` from libfreenect2 float-mm depth, then let the existing FaceShift depth-cutoff path operate. Do not insert a uint16 `<<3` round trip unless a later compatibility boundary requires it.
- The routine does not explicitly reject NaN, infinity, zero, or negative values in the visible comparison path. Since NaN compares false to `cutoff < sample`, NaNs are not converted to zero by this function. Define and test an explicit invalid-depth policy before forwarding raw libfreenect2 samples.
- This does not resolve color channel semantics, depth-to-color registration, or the exact RGBDFrame/plugin ABI. No code/build/runtime test was performed; overall estimate remains ~55%.


## 2026-11-28 — MSKinectSensor update-slot candidate and object layout cross-reference

Source: `coso.pseudo.part-047` SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd` and `coso.pseudo.part-048` SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`.

- `FUN_18051d500` traverses the active sensor collection; for each active sensor it invokes vtable byte offset +0x08 on the sensor object. This is the confirmed SensorDriver periodic-dispatch call site.
- `FUN_180510d40` is a strong candidate for the `MSKinectSensor` implementation behind that dispatch: it checks sensor state, calls RGB/depth synchronizer `FUN_180510990`, calls global-clock timestamping, creates the FaceShift RGBDFrame, converts legacy uint16 depth to `Image<float,1>`, converts four-byte color to `Image<unsigned_char,3>`, and submits the frame to the processing pipeline. Its object accesses include helper pointer at `this+0x2a0` and sensor/driver state at `this+0x298`. This semantic match is strong, but the vtable array is not present in the pseudo-C export, so the +0x08 -> FUN_180510d40 mapping is NOT ABI-confirmed yet.
- `FUN_18050b770` installs `fs::MSKinectSensor::vftable` at object offset 0 and stores a separately allocated 0x68-byte helper at object +0x2a0. It also initializes additional sensor members/containers at offsets beginning +0x70 and beyond.
- `FUN_18050c4b0` is the MSKinectSensor deleting-destructor path: it restores the MSKinectSensor vftable, frees helper-owned allocations at helper +0x30 and +0x38, deletes the 0x68-byte helper, calls `FUN_1805182e0(this)` for remaining base/member cleanup, and optionally deletes the sensor object.
- Device helper setup `FUN_18050f000` uses the helper's device pointer and invokes that device object's own virtual slots: +0x18 (query/configure capability with 0x22), +0x30 (configure stream selector 4 then 1), +0x38 (start/enable with flags 0x20000), and shutdown `FUN_18050fac0` invokes +0x20. These are slots on the nested device interface, not the MSKinectSensor vtable; keep the two vtables separate.
- Required next proof: obtain the actual .rdata address point and QWORD array for `fs::MSKinectSensor::vftable`, resolve its +0x08 entry, and compare it to `FUN_180510d40`. Also obtain base-class RTTI and neighboring entries to distinguish deleting destructor, ordinary destructor and interface adjustments.
- No ABI source was synthesized and no plugin code/build/runtime test was performed. Overall estimate remains ~55%.


## 2026-11-29 — RGBDFrame CameraData accessor slots cross-referenced

Sources: `coso.pseudo.part-047` (SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`) and `coso.pseudo.part-048` (SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`); inspected `FUN_180510d40`, `FUN_1805243d0`, `FUN_180524130`, `FUN_180524120`, `FUN_180524ea0`, `FUN_180524190`, `FUN_180525a80`, `FUN_180524de0`, `FUN_180524e20`, and `FUN_180524e10`.

- `fs::RGBDFrame` construction allocates a 0x248-byte CameraData-like object at frame +0x20. Its constructor initializes three independent accessor-bearing blocks at CameraData +0x60, +0xe8, and +0x170.
- The existing producer's depth setter wrapper `FUN_180524190` installs an `Image<float,1>` accessor at CameraData +0x60 through `FUN_18052ad00`. The accessor getter `FUN_180524130` returns this same +0x60 block.
- The producer's color setter wrapper `FUN_180525a80` installs an `Image<unsigned_char,3>` accessor at CameraData +0xe8 through `FUN_18052ab60`. `FUN_180524ea0` returns this +0xe8 block.
- A third accessor block exists at CameraData +0x170; `FUN_180524120` returns it. Its exact semantic type is not established here. The Kinect RGB-D producer `FUN_180510d40` only populates the depth and color accessors, so do not label the third block as IR/confidence or populate it without further evidence.
- Clear wrappers are distinct: `FUN_180524de0` clears the depth accessor, `FUN_180524e20` clears the color accessor, and `FUN_180524e10` clears the third accessor. This independently corroborates the three-block layout.
- Integration implication: the Kinect v2 replacement should initially mirror only the two planes demonstrably populated by the original producer, while preserving the frame's full object layout and shared image ownership. This narrows the RGBDFrame data mapping but does not expose a constructible public ABI or prove any vtable slot.
- No code/build/runtime test performed; overall estimate remains ~55%.


## 2026-11-29 — Legacy sensor mode dimensions and calibration setup

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`; inspected full `FUN_18050fb20` and its caller in `FUN_180510d40`.

- Deferred setup reads two independent mode selectors from the sensor configuration object at +0x28 and +0x2c. Each selector maps as follows: 0 → 80×60, 1 → 320×240, 2 → 640×480, 3 → 1280×960; invalid values map dimensions to zero in the visible code.
- The first selector populates the depth dimensions in sensor state +0x98/+0x9c. The second populates color dimensions at +0x10/+0x14. The frame producer uses these exact fields to allocate/fill its depth and color images respectively. This is stronger evidence that depth and color output sizes are separately configurable, not inherently identical.
- `FUN_18050fb20` also updates camera parameter/intrinsic fields, builds per-pixel/projective mapping data, and calls the nested device object's vtable slot +0x60 with mode/configuration arguments. It then calls the outer sensor object's vtable slot +0x10 with argument 3 and clears the deferred-setup flag at sensor config +0x64. The concrete targets and complete ABI of these virtual slots remain unresolved.
- Integration consequence for Kinect v2: libfreenect2 supplies native depth 512×424 and color 1920×1080, while the legacy FaceShift producer is parameterized by these independent mode dimensions. A replacement cannot assume raw native dimensions are always the dimensions expected by FaceShift. It must either preserve native sizes only if the surrounding FaceShift configuration accepts them, or implement a deliberate resampling/registration path that also updates matching intrinsics and calibration. Do not simply resize planes without transforming their camera parameters.
- This finding does not establish which mode FaceShift will request in the intended setup, nor does it prove the meaning of device slot +0x60. No code/build/runtime test performed; estimate remains ~55%.


## 2026-11-29 — RGB-D pair wait policy reconstructed

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`; exact decompilation of `FUN_180510990`, `FUN_18050f3e0`, and `FUN_18050f2e0`.

- The pair loop compares helper timestamps at +0x50 (depth) and +0x58 (color), chooses the older stream for the first wait, and calls its corresponding acquire routine with a 0x33 ms timeout. If that wait does not yield a frame, it tries the other stream with a 0x11 ms timeout.
- After acquisition it computes the absolute timestamp difference. It repeats while the difference is greater than or equal to global double `DAT_1805cbb70`, or either ready flag (+0x40 depth / +0x41 color) is false. It reports success only when both streams are ready and delta is strictly less than that global threshold.
- The return's low byte is the success boolean; the higher bits carry a delta-related value but the inspected caller `FUN_180510d40` tests the return as a boolean only.
- Both acquire routines wait on per-stream Win32 events, acquire a device frame through nested device vtable +0x48, obtain a mapped buffer through a helper accessor, copy the frame bytes into FaceShift-owned buffers, record the frame timestamp, release the mapped buffer, and release the device frame through nested device vtable +0x50. Depth and color use distinct buffer/event/timestamp slots.
- This validates the intended synchronizer behavior at a high level (independent latest frames, timestamp gating, owned copies, and release before downstream processing). Our adapter's timestamp threshold must be calibrated to the units/value of `DAT_1805cbb70`; that global's initializer/value is not present in the inspected function excerpt, so no numeric tolerance should be hardcoded from the legacy wait timeouts.
- No SDK/MSVC/FaceShift build or hardware run performed. Overall estimate remains ~55%.


## 2026-11-29 — Default legacy Kinect output modes recovered

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`; exact decompilation of `FUN_18050b770`, `FUN_18050b880`, and `FUN_18050f000`.

- `FUN_18050b880` initializes both independent mode selectors to integer 2: helper +0x28 (depth selector) and +0x2c (color selector). The mode table maps selector 2 to 640×480 for each stream.
- Therefore the original MS Kinect sensor's constructor defaults are 640×480 depth and 640×480 color, even though the supported selector table also includes 80×60, 320×240, and 1280×960.
- The helper allocates the depth staging buffer as 2 bytes/pixel and color staging buffer as 4 bytes/pixel at these selected dimensions. This matches the downstream legacy conversion: uint16 depth values shifted right by 3 into FaceShift float-mm images, and four-byte color pixels converted to three channels.
- `FUN_18050f000` later starts the configured streams using selectors 4 (depth) and 1 (color), resets timestamps, configures the device, and marks deferred camera setup pending. These selectors remain wrapper/device API identifiers, not the mode numbers above.
- Major integration implication: initial compatibility target should reproduce 640×480 output planes, not expose libfreenect2's native 512×424 and 1920×1080 dimensions directly. Depth resampling must preserve millimetre values and invalid-pixel semantics; color scaling and depth-to-color registration must follow the camera model/calibration. Do not infer that independent resize to 640×480 alone provides geometric registration.
- This recovers constructor defaults but does not establish whether users can change modes at runtime or which exact registration algorithm the original plugin uses. No code/build/runtime test performed; overall estimate remains ~55%.


## 2026-11-29 — Calibration/mapping pipeline dissected one level further

Source: `coso.pseudo.part-047`, SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`; inspected `FUN_18050fb20`, `FUN_1805128f0`, `FUN_18050b190`, `FUN_180511fb0`, and `FUN_18050f1f0`.

- `FUN_18050fb20` first derives camera intrinsics from mode width/height and global calibration constants (notably `DAT_1805cbb30`, `DAT_1805cbb34`, and `DAT_1805cbb40`). It stores focal/principal-point-like values in the CameraParameters object, then builds a calibration sample set at multiple Z depths (600, 800, 1000 mm) across a grid of image-plane positions.
- For each sample, it invokes the nested device object's vtable slot +0x60 with the device configuration's color/depth selectors and sample coordinates. On success, it transforms/projects the returned point and appends a mapping sample. This is a strong indication that slot +0x60 performs a device-specific coordinate mapping/projection needed to relate the two streams, but its exact signature, direction, units, and semantics remain unproven without the concrete device vtable/implementation.
- `FUN_1805128f0` computes the inverse of a 3×3 matrix (cofactor/determinant form) scaled by global `DAT_1805cbb40`; it is used while preparing the calibration transform. This supports that the mapping path includes explicit matrix inversion, not just independent resizing.
- `FUN_18050f1f0` packages the generated samples and camera parameter object into a downstream calibration/map update path (`FUN_18050b9a0`, `FUN_180510a60`, `FUN_180510820`, `FUN_180507fd0`, `FUN_180509910`, cleanup). The complete semantic contract of that package remains to be decoded.
- Implementation consequence: the new Kinect v2 adapter needs calibrated depth↔color geometry (libfreenect2 registration/calibration or equivalent) and then a controlled resampling into the legacy 640×480 FaceShift output modes. A naive resize is explicitly insufficient. Preserve original calibration metadata and verify transform direction using known points.
- Next reverse-engineering target: recover the nested device vtable +0x60 target and the global calibration constants/initializers; compare their behavior with libfreenect2 registration APIs. Do not hardcode guessed focal lengths or transform values.
- No code/build/runtime test performed; overall estimate remains ~55%.


## 2026-11-29 — Camera lens-distortion model located

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected `FUN_180523e50` and `FUN_1805267d0`.

- `FUN_180523e50` maps a 3D point into normalized image coordinates (x/z, y/z), then applies a nonlinear radial/tangential lens-distortion model using multiple double-valued camera parameters stored in the object around offsets +0xb8 through +0xf0, before applying focal/principal-point-like terms at +0xc8/+0xd0. Exact member names/order still need constructor/setter cross-reference.
- The radial component is a ratio of polynomial expressions in r²; the remaining terms include x², y² and xy cross terms consistent with a Brown-Conrady-style distortion formulation. This is strong evidence that the original calibration path models lens distortion, not only a pinhole camera.
- If input Z is zero, the function passes the point through unchanged. Otherwise output z is set to 1 and x/y become distorted image coordinates.
- `FUN_1805267d0` computes and clamps a centered crop/ROI rectangle against supplied image bounds. It is an image-geometry utility, not the depth/color registration operation itself.
- Integration implication: use libfreenect2's calibrated registration/camera parameters as the primary Kinect v2 geometric model; do not substitute a simplistic focal-only pinhole projection. If FaceShift requires its own camera model, populate/convert the distortion parameters consistently and validate projected landmarks against known captures.
- Exact coefficient convention and mapping direction remain unconfirmed; no coefficient values are guessed. No code/build/runtime test performed; estimate remains ~55%.


## 2026-11-29 — CameraParameters<double> layout and projection chain

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected `FUN_180525b20`, `FUN_180523fd0`, `FUN_180523e50`, `FUN_180525bc0`.

- `FUN_180525b20` is the constructor for `fs::CameraParameters<double>`. It sets refcount-like fields at +0x08/+0x0c to 1, stores image dimensions at +0x08/+0x0c, and initializes the double parameter block beginning +0x10. The visible defaults form identity-like 3×3 matrices in the first parameter groups and zero-valued remaining coefficients, with additional unit diagonal entries at later offsets. Do not yet assign semantic names to every slot.
- `FUN_180525bc0` compares dimensions (+0x08/+0x0c) and then compares three parameter ranges beginning +0x10, +0x34, and +0x58. This confirms the object contains grouped calibration data, not merely width/height.
- `FUN_180523fd0` takes a 3D point and first applies a 3×4 affine transform assembled from double values at offsets +0x58..+0xb0 (three output rows, translation terms at +0xa0/+0xa8/+0xb0). It then calls `FUN_180523e50` to project/distort the transformed point, followed by a sampling/lookup routine `FUN_1805239a0`.
- Combined with `FUN_180523e50`, the chain is now: 3D point → affine coordinate transform → perspective divide → nonlinear lens distortion → image/map lookup. This makes the distinction between extrinsic transform and intrinsic/distortion model explicit.
- Caution: `FUN_180523e50` reads camera-model values at +0xb8..+0xf0, beyond the 0xb8-byte CameraParameters<double> object initialized by `FUN_180525b20`. Therefore `FUN_180523fd0`'s param_1 is likely a containing/extended camera object or a related layout; do not assume all offsets belong to the bare CameraParameters object until call-site/type cross-reference confirms it.
- Integration implication: libfreenect2's registration/calibration provides the Kinect v2 extrinsics/intrinsics; an adapter must preserve the transform direction and lens coefficient convention when adapting to FaceShift. Avoid copying raw coefficient arrays by guessed offsets.
- Exact coefficient semantics, calibration values, and the concrete nested device vtable +0x60 target remain unresolved. No code/build/runtime test performed; estimate remains ~55%.


## 2026-11-29 — CameraParameters float conversion and extended distortion structure resolved

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected exact decompilation of `FUN_180523ab0`, `FUN_180523c10`, `FUN_180525d90`, `FUN_180525d50`, `FUN_180523c70`, and `FUN_1805266c0`.

- `FUN_180523ab0` constructs/copies an `fs::CameraParameters<float>` object from a double-precision source: copies the two dimension fields (+0x08/+0x0c) and the 13 float parameter slots beginning +0x10 through +0x60, installs the float vtable, and zeroes trailing pointer-sized fields. This proves a float CameraParameters representation and an explicit conversion/copy path exists. It does not by itself prove which sensor path invokes it.
- `FUN_180523c10` initializes an extended double camera object: calls the `CameraParameters<double>` base constructor, then explicitly zeroes eight qwords at +0xb8, +0xc0, +0xc8, +0xd0, +0xd8, +0xe0, +0xe8, +0xf0. These are exactly the extra fields read by `FUN_180523e50` during double-precision projection/distortion. The earlier apparent overread beyond the 0xb8-byte base object is therefore explained: the projection function receives the extended camera structure, not merely the base CameraParameters object.
- `FUN_180525d90` maps a pixel-like coordinate into normalized camera coordinates using focal terms at +0x10/+0x20 and principal-point offsets at +0x18/+0x24; it sets z=1. `FUN_180525d50` performs the inverse mapping (normalized x/z,y/z scaled by those focal terms and shifted by principal-point offsets). These establish the basic float camera projection pair, while other parameter slots likely encode additional matrix/skew data and should not be named without full cross-reference.
- `FUN_180523c70` composes the inverse pixel mapping, the float distortion/projective routine `FUN_180523ce0`, and the forward pixel mapping. This confirms a parallel float-precision projection/distortion path exists alongside the double path.
- `FUN_1805266c0(camera, scale)` scales focal terms (+0x10,+0x20), scales principal-point offsets (+0x18,+0x24) with a half-pixel adjustment using global `DAT_1805cbb30`, and scales dimensions (+0x08/+0x0c) with signed half-up/away-from-zero rounding using the same global. This is a concrete camera-calibration resize helper; it is stronger evidence than a simple image resize. The global half-pixel constant's numeric value remains unresolved and must not be guessed.
- Integration consequence: if output images are resampled to FaceShift's legacy 640x480 mode, camera intrinsics must be transformed with the corresponding camera resize operation/convention, including half-pixel center adjustment. Keep distortion coefficients and extrinsics coherent; do not resize only the pixel arrays.
- Remaining work: identify callers of `FUN_180523ab0` and `FUN_1805266c0`, map all 13 float calibration fields and eight extended distortion fields to the Kinect v2 calibration model, and determine whether FaceShift consumes float or double calibration in the MS Kinect path. No actual ABI/build/hardware milestone; overall estimate remains ~55%.


## 2026-11-29 — Camera resize helper is used to build a remap grid

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; cross-referenced callers `FUN_180526df0` and `FUN_18051b5b0`.

- `FUN_180526df0(output_map, source_camera, scale)` copies the source `CameraParameters<float>` fields into a temporary float camera, calls `FUN_1805266c0` with the requested scale, allocates/initializes an output map using the scaled dimensions, then iterates over every output pixel.
- For each output pixel it builds a pixel-center coordinate (the decompiler's constants include +0.5 and -0.5 terms), calls `FUN_1805270c0` to form the intermediate coordinate, then calls `FUN_180523c70` with the original camera to map through inverse intrinsics → float distortion/projection → forward intrinsics. The resulting coordinate pair is stored in the map. This is a camera-aware remap-grid generator, not just metadata scaling.
- Therefore FaceShift has a concrete precedent for resolution conversion: resize the camera model and generate a per-pixel mapping back into the original calibrated image. This is directly relevant to converting Kinect v2 native captures to the legacy output mode while preserving the camera geometry.
- `FUN_18051b5b0` also copies/converts CameraParameters<float> from calibration records and installs updated camera parameters through `FUN_180526a80`; it handles multiple camera records in a loop (record stride 0x210) and selects conversion/copy paths based on state flags. The precise identity of each record and its relation to the MS Kinect producer remains to be mapped.
- Implementation consequence: do not implement a generic bilinear resize as the final geometric stage. Build an output-to-input remap using the calibrated intrinsics/distortion model, or use libfreenect2's registration/remapping where it is demonstrably equivalent; then verify the transform direction and pixel-center convention.
- No device vtable +0x60 target, raw vtables, build, plugin load, or hardware validation was obtained. Overall estimate remains ~55%.
## 2026-11-29 — Strict timestamp-boundary audit and remap-coordinate follow-up

Sources: `adapter/FramePairSynchronizer.hpp`, `adapter/tests/FramePairSynchronizerTests.cpp`, and `coso.pseudo.part-048` (`FUN_1805270c0`, `FUN_180523c70`, `FUN_180526df0`, `FUN_1805266c0`, `FUN_18051b5b0`).

- Audited the committed synchronizer against the original FaceShift pairing rule recorded above: FaceShift accepts only when `abs(depth_ts - color_ts) < DAT_1805cbb70`. The current adapter source used `if (delta > max_delta_)`, which incorrectly accepted equality. This contradicted the intended strict boundary and the earlier session note claiming it had already been corrected.
- Corrected the implementation to reject `delta >= max_delta_`, retaining the existing policy of discarding only the older pending plane on a mismatch.
- Added a regression case with tolerance 5 and timestamp delta exactly 5; it expects rejection, then publishes a replacement depth frame at delta 4 and expects acceptance.
- GitHub commits: header fix `4955deef0dbff5ad086658f3ed18bb4a5561915c`; regression test `9c626b623d3cbda74dde662c7a8c9e8c863075ec`.
- Test execution status: **not run in this session**. The source and test were committed, but no compiler invocation or CI result was obtained; do not report this correction as runtime-tested.
- Re-inspected `FUN_180526df0`: it allocates a map at the resized camera dimensions, iterates output pixels, constructs a per-pixel coordinate helper, invokes `FUN_1805270c0`, then maps through `FUN_180523c70` using the original camera and stores two floats per output pixel. `FUN_180523c70` is explicitly inverse pixel projection (`FUN_180525d90`) → distortion/projection (`FUN_180523ce0`) → forward pixel projection (`FUN_180525d50`).
- This establishes that the remap is generated per output pixel and uses a camera projection round-trip. The exact coordinate helper field semantics, mapping direction, and whether this remap is the MS Kinect's depth/color registration remain unresolved; no formula or Kinect calibration values are inferred from the decompiler's opaque helper layout.
- `FUN_18051b5b0` copies/converts camera records and installs updated camera parameters via `FUN_180526a80`; its records are stride `0x210`, with several camera groups updated according to bit flags. Their identities and relation to the MS Kinect producer remain unproven.
- No native plugin code, MSVC build, FaceShift load, or hardware integration test was performed. Overall estimate remains ~55%.

## 2026-11-29 — Acquisition lifecycle and driver-dispatch cross-check

Inspected the committed pseudocode directly in `coso.pseudo.part-047` and `coso.pseudo.part-048` (not Ghidra raw Listing data):

- `FUN_18050f000` is the concrete stream-start/setup routine. Under the sensor mutex at `this+0x298+0xa0`, it calls nested device vtable slot `+0x18` with selector `0x22`; creates an auto-reset event at helper `+0x18`; configures device slot `+0x30` with selector `4` and helper mode at `+0x28`; creates second event at helper `+0x20`; configures slot `+0x30` with selector `1` and helper mode at `+0x2c`; then calls device slot `+0x38` with helper `+0x08` and flag `0x20000`. It clears helper timestamps +0x50/+0x58 and sets helper +0x64 active. Return success follows the final start call. This strengthens the selector mapping (4 depth-associated, 1 color-associated) but does not identify the underlying device SDK enum values.
- `FUN_18050fac0` calls nested device slot `+0x20` (stop), then closes event handles helper +0x18 and +0x20. The pseudocode does not show an explicit join for the two wait routines; do not assume that closing events alone safely terminates callback/waiter execution.
- `FUN_18050f3e0` and `FUN_18050f2e0` each wait on their respective event, call device slot `+0x48` to acquire a frame, call acquired-frame slot `+0x28` to obtain data/metadata, copy to helper buffers +0x30 (depth) or +0x38 (color), set ready flags +0x40/+0x41 and timestamps +0x50/+0x58, then release via frame slot +0x38 and device slot +0x50. This confirms copy-before-release behavior.
- `FUN_180513240` is a separate nonblocking poll method: it takes the same sensor mutex and calls both wait routines with timeout 0. This proves a polling entry point exists, but its external callers were not present in the inspected pseudocode parts, so its runtime role remains unresolved.
- `FUN_18050f680` allocates the 0x2a8 sensor object, constructs it via `FUN_18050b770`, wraps it in shared ownership, and passes it through `FUN_18051b230`. This is a strong registration/ownership path candidate; the implementation of `FUN_18051b230` still needs inspection to establish the destination registry.
- `FUN_18051d500` walks the sensor registry under the driver-state mutex and invokes virtual slot +0x08 on each eligible sensor. `FUN_18051d7e0` and `FUN_18051d990` are near-duplicate worker loops: both wait on a queue-like object, execute queued callable payloads, and call `FUN_18051d500` while the stop flag remains clear. The actual `fs::SensorDriverThread::vftable` raw pointer array is still needed to decide which body is the dispatched run method and to map stop/start slots.
- `FUN_18051bf60` initializes `fs::SensorDriverThread` and connects two Boost.Signals2 callbacks using thunks `LAB_18051d9f0` and `LAB_18051da00`; thunk machine-code/member-pointer payloads are still required to identify the callbacks.
- Corrected the stale API comment in `adapter/FramePairSynchronizer.hpp` to state the strict `< max_delta_` contract explicitly. Commit `1868cf1f454bd2a3234eef67a385f6efb1fdcaf9`.
- No Ghidra Listing/vtable dump, compiler run, native plugin build, FaceShift load, or hardware test was available/performed in this batch. Global planning estimate remains ~55%.

## 2026-11-29 — Sensor registration and worker queue ownership (continued)

- Corrected the earlier interpretation of `FUN_18051b230`: it is a shared_ptr assignment/copy helper (copies the control-block reference and releases the previous target); it is **not** the sensor-registry insertion routine.
- Located the actual connection path in `FUN_180506250` (with a compiler-generated continuation also represented by `FUN_180506360` / `FUN_18050636e`). It creates the `fs::MSKinectSensor` through `FUN_18050f680`, calls `FUN_18051b490` to store a shared reference to the driver-side object in the sensor state under the sensor mutex, then inserts/updates a node in the driver's ordered tree at `*(driver_state + 0x20)`. The tree key is the string `"Microsoft Kinect"`; its value is the sensor shared_ptr. This is the concrete registry path behind `FUN_18051d500`'s traversal.
- `FUN_18051b490` itself locks the sensor helper mutex at `sensor+0x298+0xa0`, copies the supplied shared_ptr into the sensor state fields at `sensor_state+0x18/+0x20`, and unlocks. It does not perform the tree insertion.
- The worker's queue type is explicitly `fs::BlockingQueue<std::pair<std::shared_ptr<fs::Sensor>, std::function<void()>>>`. `FUN_18051d6c0` is the enqueue path: it increments the queue count, signals the condition variable, and links a newly constructed list node. The worker bodies `FUN_18051d7e0` / `FUN_18051d990` call queue virtual slot +0x10 to wait/pop and execute the queued callable; the pair's shared_ptr keeps the sensor alive during queued work. They then call `FUN_18051d500` for periodic sensor dispatch while the stop flag is clear.
- `FUN_18051d5f0` removes a queued/list node under the queue mutex; exact external call role should still be confirmed from XREFs. `FUN_18051cdb0` and `FUN_18051ce20` create callback/connection objects from two driver-side signal members at offsets +0x50 and +0xd0 respectively; the actual callback semantics remain unresolved until the thunk bodies/member-function pointer payloads are decoded.
- This narrows registration and lifetime ownership, but does not establish unregister/shutdown ordering or the actual run-loop vtable slot. No raw vtable dump, build, plugin load, or Kinect runtime validation was performed. Overall planning estimate remains ~55%.


## 2026-11-29 — SensorDriver teardown and queue destruction audit

- Inspected the fs::SensorDriver ownership layout. FUN_18051c4c0 constructs its state object via FUN_18051c1d0 and a separate fs::SensorDriverThread via FUN_18051bf60. The thread object is stored separately from the driver state.
- FUN_18051c7b0 is the SensorDriver destructor path: it destroys/frees the thread object first (FUN_18051c600), then destroys/frees the driver state (FUN_18051c6b0). This establishes destructor member order, but not the thread's stop/join guarantee.
- FUN_18051c600 releases the thread object's two shared callback/connection holders and then calls fs::Thread::~Thread. The actual base destructor implementation is an unresolved external/indirect target in this pseudocode; do not claim it joins or stops the thread until its implementation is inspected.
- FUN_18051c6b0 tears down the driver's signal-related members, queue-interface/list state, and owned references. FUN_18051c8b0 is the BlockingQueue destruction path: it calls FUN_18051cce0 to detach and destroy all queued nodes, then destroys the queue mutex/condition variables. FUN_18051cce0 releases each node's callable target and shared_ptr control block. This flush is destructive, not evidence of a wake/join protocol.
- FUN_18051cdb0 and FUN_18051ce20 are invoked by FUN_18051bf60 to establish two Boost.Signals2 connections between the driver and its thread. The connection members are subsequently released in FUN_18051c600; the precise callback actions remain unproven. RTTI helper FUN_18051d3c0 names a bound zero-argument member function of fs::SensorDriver, but the target method still needs to be mapped to a vtable/slot or code pointer.
- Separate device-enumeration shutdown: FUN_180506be0 locks the enumeration mutex, invokes the enumerated device's virtual slot +0x10 (stop), and clears the stored device pointer. This is distinct from per-sensor stream stop FUN_18050fac0; no ordering between these paths is established yet.
- Critical unresolved safety question: does fs::Thread::~Thread stop/join before SensorDriver state and queue are destroyed? Need inspect its actual implementation and raw vtable/call graph. Until then, do not mirror destructor order in the new plugin or assume queue destruction is race-free. No build/load/runtime validation; overall estimate remains ~55%.


## 2026-11-29 — SensorDriver signal subscriptions and teardown boundary

- Re-inspected `FUN_18051c1d0`: the driver state constructs seven Boost.Signals2 signals at offsets +0x50, +0x70, +0x90, +0xB0, +0xD0, +0xF0 and +0x110. The first six are zero-argument `void()` signals; +0x110 carries a string reference.
- `FUN_18051cdb0` subscribes a callback to the signal at state +0x50; `FUN_18051ce20` subscribes a second callback to state +0xD0. Their connection holders are retained in the SensorDriverThread object at +0x48 and +0x58, then released by `FUN_18051c600` before the embedded `fs::Thread` base destructor is called.
- Constructor creates these callables from `LAB_18051d9f0` and `LAB_18051da00`, but their target member methods are still not recovered. Do not assign start/stop semantics to either signal yet.
- `FUN_18051c600` only proves connection-holder release and subsequent base-destructor invocation. The decompiler resolves `fs::Thread::~Thread` as an unresolved jump-table/indirect dispatch, so join/stop/detach behavior remains unknown.
- `FUN_18051c6b0` destroys the driver's seven signal objects, queue/mutex-related state, and registered tree. `FUN_18051cce0` drains queued nodes and releases each queued callable and sensor shared ownership; it does not prove worker wakeup or join.
- `FUN_18051d500` still establishes periodic sensor dispatch through virtual slot +0x08 while holding the registry mutex. The exact worker vtable entry and safe shutdown sequence remain unresolved.
- No native plugin code, real libfreenect2 SDK build, FaceShift load, or hardware integration test was performed. Overall planning estimate remains ~55%.


## 2026-11-29 — Adapter synchronizer test audit (local GCC/ASan/UBSan)

- Fetched and inspected adapter/FramePairSynchronizer.hpp, adapter/TimestampUnwrapper32.hpp, and adapter/tests/FramePairSynchronizerTests.cpp from the repository. The staging code is ABI-independent and copies visible rows into owned storage; the pair comparator implements the recovered strict condition abs(delta) < tolerance.
- Reconstructed the fetched headers and test source in a temporary local directory and compiled with GCC C++17 using -Wall -Wextra -Wpedantic -Wconversion -Wsign-conversion -fsanitize=address,undefined. This is a host-side test of the fetched adapter code, not a Windows/MSVC plugin build.
- The first run exposed a test expectation error, not a synchronizer defect: the test configured tolerance to UINT64_MAX but expected a timestamp delta exactly equal to UINT64_MAX to be accepted. That contradicts the strict FaceShift condition (delta >= tolerance is rejected).
- Corrected adapter/tests/FramePairSynchronizerTests.cpp in commit ff53c9a75305c00ae3be3dbbd47d096901b0cf76: now explicitly verifies rejection at the exact UINT64_MAX boundary and acceptance at UINT64_MAX - 1, which also exercises full signed-range subtraction without overflow.
- Re-ran the corrected reconstructed test under GCC C++17 + AddressSanitizer + UndefinedBehaviorSanitizer: PASS. The GitHub test file was updated, but the repository's Windows build/test workflow has not been run.
- No plugin implementation or binary was changed; no FaceShift load or Kinect runtime test was performed. Overall planning estimate remains ~55%.
- Next: obtain raw Ghidra .rdata QWORD/vtable and RTTI evidence for fs::SensorDriverThread, fs::Thread, fs::MSKinectSensor, and nested device interface; this is still the blocker to implementing a safe lifecycle/ABI-compatible native plugin.


## 2026-11-29 — libfreenect2 v0.2.0 RGB/depth timestamp provenance

Sources inspected directly through the GitHub connector at upstream release commit 83f88b4 (libfreenect2 v0.2.0): include/libfreenect2/frame_listener.hpp, src/rgb_packet_processor.cpp, and src/depth_packet_processor.cpp.

- The v0.2.0 public Frame struct declares timestamp as uint32_t and documents its unit only as roughly/exactly 0.1 millisecond. Do not import the 0.125 ms unit documented by newer upstream master into the user's pinned v0.2.0 build.
- The RGB processor assigns frame->timestamp = packet.timestamp. The depth processor assigns depth_frame->timestamp = packet.timestamp and also copies packet.timestamp to the IR frame. Thus RGB and depth frame timestamps originate from the same packet.timestamp field in the same release's processing path; this is strong evidence that the two streams are comparable on the Kinect device timeline.
- This supports using one shared TimestampUnwrapper32 instance for both color and depth callbacks, rather than independent unwrap states or host callback-arrival times. The existing adapter comment requiring one shared instance is directionally correct.
- Exact tick duration, timestamp source generation, wrap/reset behavior at device restart, and the numeric FaceShift tolerance DAT_1805cbb70 remain unresolved. Keep tolerance configurable in raw device ticks; do not convert to milliseconds or choose a hard-coded threshold until packet timestamp production and the original threshold are recovered.
- No plugin source or binary changed in this investigation. This is upstream source inspection, not a live Kinect timestamp capture or Windows integration test.


## 2026-11-29 — Ghidra full-dump RTTI inventory recovered

- Recovered the complete `faceshift_ghidra_dump.txt` blob from GitHub by SHA after `fetch_file` returned an empty content field. The blob is non-empty (5,386,553 characters); the prior empty response was a connector retrieval issue, not an empty repository file.
- The `.rdata` TypeDescriptor inventory explicitly contains `fs::MSKinectSensorPlugin`, `fs::SensorPluginInterface`, `fs::SensorPlugin`, `fs::MSKinectSensorDriver`, `fs::SensorDriver`, `fs::MSKinectSensor`, `fs::Sensor`, `fs::IRGBDFrame`, `fs::SensorCalibration`, `fs::SensorDriverThread`, and `fs::Thread`. It also identifies `fs::BlockingQueue<pair<shared_ptr<fs::Sensor>, function<void()>>>` and its `QueueInterface` base type.
- This independently confirms the named C++ runtime types participating in the plugin/driver/sensor/worker architecture and the queue payload type. It does **not**, by itself, establish inheritance offsets, vtable slot order, thread entry point, or stop/join behavior; TypeDescriptors are not Complete Object Locators or vtable contents.
- The dump's `SYMBOLS` section lists many vftable and vftable_meta_ptr locations, but the first pass has not yet mapped those addresses to the relevant RTTI Complete Object Locator records and QWORD function arrays. Avoid assigning a specific vtable to SensorDriverThread or Thread until those references are correlated.
- New immediate task: correlate the RTTI TypeDescriptor addresses above with x64 MSVC RTTI structures (Complete Object Locator / Class Hierarchy Descriptor / Base Class Array) and the vftable_meta_ptr entries; then extract only the relevant vtable QWORDs and resolve worker dispatch. Continue to treat thread shutdown as unproven.
- No source implementation, binary, build, FaceShift load, or Kinect runtime milestone changed. Overall estimate remains ~55%.


## 2026-11-29 — libfreenect2 v0.2.0 listener format contract cross-check

Sources inspected directly at the upstream `v0.2.0` tag:
- `include/libfreenect2/frame_listener.hpp`
- `src/cpu_depth_packet_processor.cpp`
- `src/opencl_depth_packet_processor.cpp`
- `src/turbo_jpeg_rgb_packet_processor.cpp`
- Adapter: `adapter/Libfreenect2FrameListener.hpp` and `adapter/tests/Libfreenect2FrameListenerTests.cpp`

Verified observations:
1. The v0.2.0 public Frame contract defines `Depth` as 512×424 float samples in millimeters; non-positive, NaN and infinity are invalid/missing depth values. The frame format enum includes `Float` and the frame status is zero on success.
2. Both CPU and OpenCL depth processors allocate 512×424 frames with four bytes per pixel and set `format = Frame::Float`; both assign the source packet timestamp to the depth frame before listener delivery.
3. The TurboJPEG RGB processor allocates 1920×1080 four-byte pixels and sets `format = Frame::BGRX`; it copies packet timestamp before listener delivery. The public API also defines `RGBX`, so retaining explicit BGRX/RGBX handling is valid, but RGBX production was not established for the inspected TurboJPEG processor.
4. The existing listener's depth-format validation (`Depth` + `Float` + 4 bytes/pixel) matches the CPU/OpenCL v0.2.0 implementations. Its color validation accepts BGRX/RGBX and 4 bytes/pixel; BGRX is directly confirmed for TurboJPEG. Returning false correctly leaves frame ownership with libfreenect2, while the synchronizer copies visible pixel bytes synchronously.
5. The header documents timestamps as roughly/exactly 0.1 ms, and the inspected CPU/OpenCL depth and TurboJPEG RGB paths copy packet timestamps into output frames. This supports a common device timestamp domain, but does not settle exact tick duration, reset/wrap behavior, or FaceShift's numeric tolerance.

Confidence: high for the stated v0.2.0 source-level format/ownership behavior. This is not a live capture test and does not prove which packet pipeline the user's Protonect configuration selected at runtime.

No adapter code changed in this batch; no compile, FaceShift build/load, or Kinect runtime test was performed. Overall estimate remains ~55%.

Next confirmation: identify the exact packet pipeline selected by the user's libfreenect2 build/configuration and add a real listener capture test that records frame type, format, dimensions, bytes-per-pixel, status, timestamp progression and invalid-depth statistics. Keep the primary FaceShift ABI blocker active: raw .rdata QWORD arrays/RTTI for SensorDriverThread, Thread, MSKinectSensor and the nested device interface.


## 2026-11-29 — Recheck newly visible MSKinect export and vtable evidence

Repository tree rechecked. `fs-1_MSKinectSensorPlugin.dll.c` IS present on main (blob SHA `7fd6552eabd83d8c893cd2a7aa00f5f35b241400`, 25,498 bytes). Earlier statement that it was absent was incorrect; correction recorded here.

Inspection of the complete C export shows it is a Ghidra type/declaration export, not a function pseudocode or raw .rdata/vtable dump. It contains MSVC RTTI type definitions (`_s__RTTICompleteObjectLocator`, `_s__RTTIClassHierarchyDescriptor`, `_s__RTTIBaseClassDescriptor`), TypeDescriptor, and generic Windows/Qt/FaceShift placeholder structures. Searches in this file find no `MSKinectSensor`, `SensorDriverThread`, or vftable symbol instances; thus it supplies RTTI structure layouts but not the target vtable entries or class-specific RTTI records.

Newly cross-checked evidence in `coso.pseudo.part-047`:
- `FUN_18050b770` installs `fs::MSKinectSensor::vftable` at object offset 0, allocates a 0x68-byte nested object and initializes it via `FUN_18050b880`; stores its result at `param_1[0x54]` (byte offset 0x2A0). It then initializes several embedded members at offsets corresponding to `param_1 + 0x70`, `+0x110`, `+0x150`, `+0x170`, and `+0x190` (derived from indexed pointer arithmetic in this constructor; precise member types still require cross-reference).
- `FUN_18050b880` initializes a 0x68-byte nested object and allocates two image buffers. Its resolution selector value is initialized to 2; switch mapping shows selector 2 => 0x280 × 0x1e0 (640×480), selector 3 => 0x500 × 0x3c0 (1280×960), selector 1 => 320×240, selector 0 => 80×60. This is strong evidence about this nested object's buffer allocation, but the semantic identity of the selector and pixel formats is not yet proven.
- `FUN_1804fef70` constructs `fs::MSKinectSensorPlugin`, initializes QObject, writes the plugin vftable at object offset 0 and again at +0x10 (multiple-inheritance/interface subobject), and sets fields at +0x78 and +0x80 to zero. The embedded strings identify the plugin as "Microsoft Kinect Sensor Plugin".
- `FUN_1804ff200` is the matching destructor path: rewrites the two plugin vptrs, releases shared ownership at +0x80, destroys the QObject-derived subobject at +0x10, then calls QObject destructor.

Additional evidence in `coso.pseudo.part-048`:
- `FUN_18051bf60` calls `fs::Thread::Thread` on the subobject at +0x28 and then overwrites that subobject's vptr with `fs::SensorDriverThread::vftable`; stores constructor arguments at +0x38 and +0x40. It initializes two callback/closure pairs through `FUN_180519b40` and `FUN_18051da20`, and creates two associated objects at +0x48 and +0x58 through `FUN_18051cdb0` and `FUN_18051ce20`. This is a concrete constructor/layout lead, not yet a complete thread shutdown/join proof.

Important limitation: the pseudo files show named vtable references in constructors but not the actual ordered function-pointer arrays. No class-specific COL/CHD/BCA records or raw .rdata QWORD entries have yet been recovered from the current repository tree. The C file's generic RTTI structs alone do not close that gap.

No source code changed, no binary/Release V1.0 modified, and no compile or runtime test performed. Overall estimate remains ~55%; confidence increased in plugin/object construction layout, but ABI vtable slots and lifecycle remain unresolved.


## 2026-11-29 — Ghidra .rdata vftable inventory
- Read the full 5,386,553-byte `faceshift_ghidra_dump.txt` blob (SHA `152e492fc407a8c86805a4bc15b6c923cc2a3ed2`); prior direct raw fetch failed because the file is large, but GitHub blob retrieval succeeded.
- The dump has .rdata symbols and vftable metadata: each `vftable_meta_ptr` points at a COL address, followed by a `vftable` pointer array whose slot count is exported. However, the array contents are collapsed as `pointer[N] | null`; actual function-pointer QWORDs are missing. COL/CHD/BCA records are similarly declared but their field values are omitted.
- TypeDescriptors are present: MSKinectSensor `0x18064c8f0`; SensorDriverThread `0x18064df60`; Thread `0x18064df90`. Their presence does not establish vtable ownership.
- Confirmed candidate vftable pair `0x1805cbcf0` (COL `0x18060b018`, 5 slots) and `0x1805cbd20` (COL `0x18060a8b8`, 5 slots) sits near plugin metadata and is consistent with the two vptr writes at +0/+0x10 in `FUN_1804fef70`; do not assign primary/secondary roles until COL contents or exact constructor addresses are exported. `FUN_1804fef70` uses the same symbolic vftable label for both writes.
- Focused candidate Kinect/driver region includes vftables `0x1805cccf0` (7 slots), `0x1805ccd30` (4), `0x1805ccd58` (4), `0x1805ccd80` (4), `0x1805ccda8` (7), `0x1805ccde8` (7), `0x1805cce28` (4), `0x1805cce50` (4), `0x1805cce78` (5), `0x1805ccea8` (5), `0x1805cced8` (5), `0x1805ccf08` (5), `0x1805ccf38` (7), `0x1805ccf78` (7), `0x1805ccfb8` (7), plus `0x1805cd3d8` (3), `0x1805cd3f8` (3), `0x1805cd418` (6), `0x1805cd450` (6), `0x1805cd488` (4), `0x1805cd510` (6). These are candidates only, not class assignments.
- Added `analysis/VFTABLE_RDATA_INVENTORY.md` with candidate addresses, COL pointers, slot counts, caveats, and exact required next export.
- Next: export raw QWORD entries and decoded COL/CHD/BCA from Ghidra; use constructor xrefs to associate exact class tables; then map SensorDriverThread run/stop slots and Thread destructor dispatch. No source, DLL, or Release V1.0 modified; no build/runtime test. Overall remains ~55%.


## 2026-11-29 — Worker loop and sensor dispatch semantics
- Re-read complete `coso.pseudo.part-048` worker/queue functions and cross-referenced `FUN_18051b540` in the same part.
- `FUN_18051d7e0` and `FUN_18051d990` share the same control-flow shape: check a stop byte at captured context +0x21; wait/pop through the queue interface's virtual slot at vptr+0x10; if an item is returned, invoke the stored callable through its vtable slot at +0x10; if the wait reports timeout (`iVar6 == 0`), call `FUN_1805049e0` with a driver-owned signal object; while not stopping, call `FUN_18051d500` to dispatch registered sensors. These are worker-loop implementations, but their precise association to the two closure callbacks / concrete thread virtual slot is still not established.
- `FUN_18051d500` locks the driver registry mutex, traverses the ordered sensor registry, and for each registered sensor calls `FUN_18051b540`; when that returns nonzero it invokes the sensor object's virtual function at vptr+0x08. This identifies a periodic sensor-dispatch slot offset, not the concrete method name or table entry target.
- `FUN_18051b540` obtains a nested object pointer at sensor-relative +0x298, locks its mutex at nested+0xA0, reads a byte at nested+0x6D, then unlocks. This byte gates the virtual +0x08 dispatch. It is likely an active/ready state flag, but retain neutral naming until the owning field and writers are cross-referenced.
- The worker's queue call is a virtual method at queue vptr+0x10 with a timeout argument and output item; on success it invokes the queued callable at callable vptr+0x10. This confirms queued-task execution plus timed waiting and periodic sensor iteration. Do not confuse these queue/callable vtable slots with `SensorDriverThread` slots.
- Thread teardown remains unresolved: `fs::Thread::~Thread` at `0x18051c820` is emitted as a thunk/jump with an unrecovered target. `FUN_18051c600` releases two signal connection holders and then calls that destructor; no evidence yet proves wakeup/join ordering. Keep shutdown implementation blocked pending actual base-thread destructor target and thread-start/run dispatch.
- No source code or binary modified, no build/runtime test. Overall remains ~55%.


## 2026-11-29 — Adapter source audit / timestamp restart caveat

Inspected current repository sources directly:
- `adapter/FramePairSynchronizer.hpp`
- `adapter/TimestampUnwrapper32.hpp`
- `adapter/Libfreenect2FrameListener.hpp`
- `adapter/tests/FramePairSynchronizerTests.cpp`
- `adapter/tests/Libfreenect2FrameListenerTests.cpp`

Findings:
1. The listener validates stream type, status, depth Float format / 4-byte samples, color BGRX/RGBX / 4-byte pixels, non-null data, nonzero dimensions, and size arithmetic before publishing. It returns false after synchronous copying, consistent with not taking ownership of libfreenect2 Frame objects.
2. Both stream listeners are designed to share one `TimestampUnwrapper32` and one `FramePairSynchronizer`. The common timestamp high-water mark is mutex-protected; late pre-wrap samples are mapped backward without moving the high-water mark.
3. The unwrapper has no explicit device-restart/clock-reset protocol. A sufficiently large backward raw timestamp is interpreted as an older sample under the half-range rule. This is an unresolved lifecycle edge case, not a demonstrated runtime failure. Do not add heuristic reset behavior until device restart semantics and callback quiescence are established.
4. The synchronizer copies visible row bytes into owned buffers, validates row span/stride arithmetic, rejects per-stream out-of-order timestamps, and uses strict `delta < max_delta`. The existing tests cover strict equality and signed timestamp extremes.
5. This audit found no evidence that the adapter currently performs Kinect v2 registration, depth/color remapping, FaceShift calibration conversion, or legacy 640x480 staging. Those remain separate implementation tasks; native Kinect v2 frames are 512x424 float-mm depth and 1920x1080 BGRX color in the inspected libfreenect2 v0.2.0 paths.

Confidence: high for source-level behavior described above. This was a source audit only; no files in the adapter were changed, no new compile/test was run, and no FaceShift runtime test occurred. Overall estimate remains ~55%.

Next: establish restart/stop callback quiescence before defining timestamp reset; design calibrated registration/remap from Kinect v2 depth/color into the FaceShift 640x480 output convention; keep raw Ghidra vtable/COL/CHD/BCA export and Thread stop/join proof as the ABI gate. Do not write guessed FaceShift vtable slots or teardown code.


## 2026-11-29 — Added focused Ghidra RTTI/vftable exporter

- Added `analysis/ExportMsvcRttiVtables.py` (commit `f7acd83bf43e70c1042a3cb96e40704460d38b29`). It iterates the candidate vftable addresses from `analysis/VFTABLE_RDATA_INVENTORY.md`, reads each raw QWORD slot, resolves function/symbol labels where available, decodes the preceding x64 MSVC Complete Object Locator, follows its Class Hierarchy Descriptor and Base Class Array, prints base TypeDescriptor names/PMDs, and lists constructor/code references to each table.
- The candidate addresses remain explicitly unassigned until the exported COL TypeDescriptor and constructor references agree. The script does not infer method semantics.
- Execution status: script committed but **not run in Ghidra** in this session. Output, API compatibility with the user's Ghidra build, and any resulting class/slot assignments remain unverified. No original DLL, Release V1.0, or adapter source was modified. No build or runtime test. Overall remains ~55%.


## 2026-11-29 — Worker callback RTTI and lifecycle export follow-up

Re-opened the actual source chunks rather than relying only on prior summaries:
- `coso.pseudo.part-048`: `FUN_18051bf60`, `FUN_18051c600`, `FUN_18051c7b0`, `FUN_18051d3c0`, `FUN_18051d7e0`, `FUN_18051d990`, `FUN_18051d500`, `FUN_18051d6c0`, `FUN_18051cce0`.
- `coso.pseudo.part-047`: `FUN_18050f000`, `FUN_18050fac0`, `FUN_18050f3e0`, `FUN_18050f2e0`, `FUN_180510990`, `FUN_180510d40`, `FUN_180506250`, `FUN_180506be0`.

Newly recorded detail:
1. `FUN_18051d3c0` is a Boost.Bind RTTI/type-info helper for `bind_t<void, mf0<void, fs::SensorDriver>, list1<value<fs::SensorDriver*>>>`. This establishes that the stored callback object is a zero-argument member-function bind targeting `fs::SensorDriver`; it does **not** reveal which member-function pointer is bound. The thunk/code and embedded member pointer still need raw Listing/disassembly.
2. `FUN_18051c600` releases two connection holders (thread object fields corresponding to the subscriptions made at driver-state +0x50 and +0xd0) and then calls `fs::Thread::~Thread`. `FUN_18051c7b0` destroys this thread object before destroying the driver state. This is destructor order only; it still does not prove that the base Thread destructor stops/wakes/joins.
3. The two worker candidates remain distinct code bodies with the same broad queue/periodic-dispatch shape. No choice between them is justified without the SensorDriverThread raw vtable and constructor/start call graph.
4. Reconfirmed `FUN_18050f000` opens the first stream with selector 4 and second with selector 1, creates two manual-reset events, invokes device vtable +0x38 with 0x20000, and sets helper active byte +0x64. `FUN_18050fac0` calls device vtable +0x20 then closes both events. These are call-site semantics; concrete nested-device vtable implementations remain unknown.
5. Reconfirmed `FUN_180510d40` consumes the depth helper buffer at +0x30 as ushort values shifted right by 3 into float Image<float,1>, and the color helper buffer at +0x38 as four-byte pixels reordered into three-byte Image<unsigned_char,3>. The native libfreenect2 adapter therefore must not blindly feed float-mm / BGRX directly into those legacy helper buffers; a future native implementation can instead construct equivalent typed RGBDFrame planes only after calibration, dimensions, and units are resolved.

Added `analysis/ExportWorkerLifecycle.py` (commit `015e8c489b1653d887e466372e2cfc610482af6a`) to export disassembly, containing-function bounds, and incoming references for the callback labels, Thread destructor thunk, worker candidates, periodic dispatcher, queue enqueue, and lifecycle functions. It has **not** been executed in Ghidra; its output and API compatibility remain unverified.

No native adapter/plugin code changed, no compile/test or FaceShift runtime test was performed, and original DLL/Release V1.0 remain untouched. Overall estimate remains ~55%.


## 2026-11-29 — Precise SensorDriverThread subscription mapping

Re-inspected `FUN_18051bf60`, `FUN_18051cdb0`, `FUN_18051ce20`, and the callback RTTI helper `FUN_18051d3c0` in `coso.pseudo.part-048`.

New source-level conclusions:
1. The SensorDriverThread constructor creates exactly two connection holders at object offsets `+0x48` and `+0x58`.
2. `FUN_18051cdb0` subscribes the first holder to the signal object at `*(param_1 + 8) + 0x50`.
3. `FUN_18051ce20` subscribes the second holder to the signal object at `*(param_1 + 8) + 0xD0`.
4. Both pass the constructor's callback closure into `FUN_1805194b0`, then store the returned connection via `FUN_1805158d0`. The callback closure type helper `FUN_18051d3c0` confirms a Boost.Bind `void (fs::SensorDriver::*)()` target. The concrete member-function pointers remain encoded in the callback thunks `LAB_18051d9f0` and `LAB_18051da00`, so the semantic identity of each signal is still unresolved.
5. `FUN_18051c600` releases two connection holders before calling the Thread base destructor. Its `param_1` is an adjusted subobject pointer in the destructor chain, so do not equate its qword indices directly with the constructor's full-object offsets. The reliable connection layout facts are the constructor's explicit destinations +0x48/+0x58; the destructor adjustment still needs normalization from raw disassembly.

Important correction: the constructor's signal source offsets are state-relative +0x50 and +0xD0, not proof of what those signals mean. Need locate their emitters and correlate the two member-function pointers.

No Ghidra run, no raw thunk bytes, no vtable slot data, no build/test/runtime change. Original binary and Release V1.0 untouched. Overall estimate remains ~55%.


## 2026-11-29 — Driver-state signal types resolved

Inspected `FUN_18051c1d0` (constructor for the state object passed to `SensorDriverThread`) and correlated it with the two subscription helpers.

The constructor explicitly installs Boost.Signals2 vftables for the following signals:
- `state +0x50`: `signal<void()>` — first worker subscription.
- `state +0x70`: `signal<void()>`.
- `state +0x90`: `signal<void()>`.
- `state +0xB0`: `signal<void()>`.
- `state +0xD0`: `signal<void()>` — second worker subscription.
- `state +0xF0`: `signal<void()>`.
- `state +0x110`: `signal<void(const std::string&)>`.

For each signal, the object stores a vftable pointer at the listed offset and a separately allocated signal implementation holder beginning at offset +0x10. The first worker connection therefore subscribes to the first void signal (+0x50); the second subscribes to the fifth void signal (+0xD0). This establishes their types and ordinal positions, **not their business semantics** (e.g. started/stopped/frame-ready); those still require locating emit call sites and resolving the bound member methods in the callback thunks.

Updated `analysis/ExportWorkerLifecycle.py` to include the state constructor and both subscription helpers in the evidence export. The script is still not executed in Ghidra. No vtable, thread stop/join behavior, plugin code, compile/test or runtime integration is claimed. Original DLL and Release V1.0 untouched; overall progress remains ~55%.


## 2026-11-29 — SensorDriverThread constructor and worker context
Re-inspected the complete `FUN_18051bf60` constructor and the two worker-loop candidates in `coso.pseudo.part-048`.

New evidence:
1. `FUN_18051bf60` initializes the base `fs::Thread` subobject at full-object offset +0x28, then writes `fs::SensorDriverThread::vftable` there. It stores the supplied driver/state pointer at +0x38 and the constructor's 32-bit argument at +0x40.
2. The constructor creates a first Boost.Bind closure using thunk label `LAB_18051d9f0` and the driver pointer, subscribes it to state signal +0x50, and stores the connection at full-object +0x48. It then creates a second closure using `LAB_18051da00`, subscribes it to state signal +0xD0, and stores the connection at +0x58. This ties each thunk to a specific signal subscription structurally, but does not reveal the member-function pointer encoded by either thunk.
3. `FUN_18051bf60` contains no visible direct call that starts/runs the Thread. Do not infer that constructing SensorDriverThread launches it.
4. Both `FUN_18051d7e0` and `FUN_18051d990` contain a timed queue wait/pop, invoke queued callable vptr+0x10 on success, call `FUN_1805049e0` when the wait returns zero, and dispatch registered sensors through `FUN_18051d500` while the captured stop byte remains clear. Their control-flow shapes are similar, but this pseudocode alone does not identify which is the concrete SensorDriverThread entry or map either callback thunk to a worker.
5. `FUN_18051c960` is a deleting-destructor wrapper that calls `fs::Thread::~Thread`. It does not resolve the separate thunk target at `0x18051c820` or prove wakeup/join behavior. `FUN_18051c600` still releases both signal connections before invoking the Thread base destructor.

Next falsification/confirmation step: run `analysis/ExportWorkerLifecycle.py` in the loaded Ghidra program, capture raw disassembly and incoming references for both callback labels and the Thread destructor thunk, then export `fs::SensorDriverThread::vftable` and `fs::Thread::vftable` QWORD arrays with COL/CHD metadata. The constructor call graph must also be searched for an explicit Thread start/run operation. No Ghidra script execution is claimed in this update.

No native adapter/plugin source changed, no build or runtime test occurred, and original DLL/Release V1.0 remain untouched. Overall planning estimate remains ~55%.


## 2026-11-29 — SensorDriver owner construction chain
Inspected `FUN_18051c4c0` alongside `FUN_18051c1d0` and `FUN_18051bf60`.

New structural evidence:
1. `FUN_18051c4c0` is the `fs::SensorDriver` construction path: it writes the SensorDriver vptr, allocates a `0x130`-byte state object and initializes it through `FUN_18051c1d0`, then allocates a `0x68`-byte SensorDriverThread object and initializes it through `FUN_18051bf60`.
2. The state constructor sets a 32-bit value at state +0x48 to `1000` and stores its second constructor argument at +0x4c. The worker constructor stores its fourth visible argument at worker +0x40. The SensorDriver construction call passes the state +0x48 value in that argument position. This establishes a 1000-valued worker configuration field at construction; do not call it a proven queue timeout until the captured worker context/parameter mapping is confirmed in raw disassembly.
3. The worker allocation size `0x68` is consistent with the layout already observed: Thread base subobject at +0x28, driver pointer at +0x38, config at +0x40, and two connection holders at +0x48/+0x58. This is a useful full-object layout cross-check, not proof of thread startup or teardown semantics.
4. The worker constructor still has no visible explicit start call. The construction chain shown here only establishes allocation and initialization.

This narrows the next investigation to the callers/continuation around SensorDriver construction and the exact thread-start dispatch, rather than guessing signal meanings. Ghidra raw vtable entries and the callback/destructor thunk output are still required. No Ghidra execution, native code change, build, or runtime test is claimed. Original DLL/Release V1.0 untouched; overall estimate remains ~55%.


## 2026-11-29 — Lifecycle exporter strengthened
Updated `analysis/ExportWorkerLifecycle.py` (commit `9b203e8`) to include the `FUN_18051c4c0` SensorDriver owner constructor, print raw instruction bytes beside disassembly, and enumerate outgoing references for each dumped instruction. This should make the callback-thunk and destructor-jump inspection more actionable and expose direct calls in the construction path. The script remains unexecuted in Ghidra; API compatibility and output are unverified. No reverse-engineering conclusions are upgraded solely by this exporter change.


## 2026-11-29 — MSKinectSensorDriver factory and signal-emission trace

Sources: direct inspection of coso.pseudo.part-047 functions FUN_1804fee90, FUN_180503a10, FUN_180506250, and FUN_1805049e0; cross-reference with coso.pseudo.part-048 functions FUN_18051c1d0, FUN_18051cdb0, FUN_18051ce20, FUN_18051d7e0, and FUN_18051d990.

1. FUN_1804fee90 is a shared-ownership factory for fs::MSKinectSensorDriver: it allocates a ref-count block, constructs the driver through FUN_180503a10, and returns it through the shared-pointer helper. This is a concrete factory path, not just an isolated constructor.
2. FUN_180503a10 calls the base fs::SensorDriver constructor FUN_18051c4c0, then installs fs::MSKinectSensorDriver::vftable and allocates an additional pointer-sized member at full-object +0x18. Its deleting-destructor path is FUN_180504d60, which frees that member and calls FUN_18051c7b0 for base cleanup.
3. FUN_180506250 is explicitly attributed by its log construction to MSKinectSensorDriver.cpp, line 0x52. It calls imported SDK ordinals Ordinal_5 and Ordinal_6, uses virtual calls at offsets +0xD0 and +0x10 on the enumerated SDK object, and logs “MS Kinect device connected.” The ordinal meanings and SDK interface method names are not decoded here.
4. On the successful discovery path, FUN_180506250 creates the legacy fs::MSKinectSensor via FUN_18050f680, registers it through FUN_18051b490, and then calls FUN_1805049e0 with the signal implementation pointer at driver-state +0x60.
5. FUN_18051c1d0 establishes that state +0x50 is a boost::signals2::signal<void()> whose implementation pointer is at +0x60. Therefore the discovery path directly invokes the implementation for the first worker-subscribed signal (+0x50). This is strong evidence that the first signal is associated with the device-discovery/registry-update path; keep its semantic label provisional until the bound member thunk is decoded.
6. The two worker-loop candidates FUN_18051d7e0 and FUN_18051d990 call the same FUN_1805049e0 dispatcher with an implementation pointer at driver-state +0xA0. In the state constructor this is the implementation for the third signal<void()>, at state +0x90. Thus the periodic worker path dispatches state signal +0x90, not +0x50. This corrects any broad interpretation that the worker-loop call was necessarily the same signal as the first subscription.
7. The worker constructor subscribes to state +0x50 and +0xD0. The +0x50 signal has a confirmed call site in the MS Kinect device-discovery path. No emitter for +0xD0 has yet been identified, and neither thunk’s actual bound member-function pointer has been recovered.

Interpretation / limits:
- FUN_1805049e0 is used as the signal-slot dispatch/invocation routine for the implementation objects; exact Boost.Signals2 internal symbol naming is not available in the pseudocode, but its use with the known signal implementation storage and slot iteration is consistent with signal emission.
- The original MS Kinect driver relies on an imported Kinect SDK enumeration interface (ordinal calls) before constructing/registering the sensor. This confirms the legacy driver is not simply a generic frame adapter; its device-discovery layer must be replaced or bypassed for libfreenect2.
- No ABI slots, callback member identities, Thread start/stop/join semantics, or native plugin implementation are newly proven. No Ghidra exporter was executed. Original DLL and Release V1.0 untouched. Overall estimate remains ~55%.

Next: identify the call site(s) that invoke the +0xD0 implementation (state +0xE0), recover the two callback thunk machine-code bodies/member pointers, and inspect the MSKinectSensorDriver vtable QWORDs. Then trace the explicit driver/thread start path and base Thread teardown before designing replacement lifecycle.


## 2026-11-29 — Driver status-message signal identified

Follow-up inspection of FUN_180506250 and its two error branches established another signal role. When Kinect SDK enumeration fails or no compatible device is found, FUN_180506250 calls FUN_180504760 with the implementation holder at driver-state +0x120 and a string message. FUN_18051c1d0 establishes that this holder belongs to state signal +0x110, whose type is signal<void(const std::string&)>.

The messages include “No MS Kinect SDK compatible 3D sensor available. Please attach a Kinect for Windows ...”. Therefore +0x110 is demonstrably used as a user-facing status/error-message signal in the legacy Kinect driver. This does not identify the two zero-argument worker callbacks or the +0xD0 emitter.

This also distinguishes the two signal-dispatch helpers: FUN_1805049e0 is used with void() signal implementation holders (+0x60 for state signal +0x50 in the discovery-success path; +0xA0 for state signal +0x90 in periodic worker loops), while FUN_180504760 is used with the string-argument signal implementation holder (+0x120 for state signal +0x110). Keep all remaining signal semantics provisional unless their call sites show the emitted arguments and context.

No source/build/runtime milestone; overall estimate remains ~55%.


## 2026-11-29 — MSKinectSensorDriver SDK interface cleanup candidate

Inspected FUN_180506be0 in coso.pseudo.part-047. It locks the base driver-state mutex at state +0x40, checks the derived object's pointer-holder at full-object +0x18, and when the stored SDK interface pointer is non-null calls that interface's virtual slot +0x10 and clears the stored pointer. This is consistent with releasing/clearing the legacy SDK interface reference, but the interface type and exact virtual method name are not recovered; treat “Release” as a hypothesis based on the common COM vtable layout, not a confirmed symbol.

This complements FUN_180506250: the derived MSKinectSensorDriver owns a pointer-holder at +0x18, uses imported SDK ordinals and SDK virtual slot +0xD0 during discovery, and creates/registers the legacy MSKinectSensor. The SDK-facing interface lifecycle is therefore a separate concern from FaceShift's SensorDriver worker and its Boost.Signals2 signals.

Extended analysis/ExportWorkerLifecycle.py (commit 76be620) to include the derived driver factory/constructor, discovery method, interface-release candidate, deleting destructor, and both signal-dispatch helpers. This exporter update is not a Ghidra execution; no output has yet been collected. Progress remains ~55%; no native implementation/build/runtime milestone.


## 2026-11-29 — Re-audit of fs-1_MSKinectSensorPlugin.dll.c

Source: fetched the current main-branch file `fs-1_MSKinectSensorPlugin.dll.c` directly from GitHub (blob SHA `7fd6552eabd83d8c893cd2a7aa00f5f35b241400`, 25,498 bytes).

Observed:
- The file is a Ghidra C type/declaration export. It contains generic MSVC RTTI layouts (including `_s__RTTICompleteObjectLocator`, `_s__RTTIClassHierarchyDescriptor`, `_s__RTTIBaseClassDescriptor`, `PMD`, and `TypeDescriptor`) plus placeholder declarations for Qt/FaceShift interfaces and assorted Windows structures.
- It does not contain decompiled function bodies, raw `.rdata` vftable QWORD arrays, decoded COL/CHD/BCA instance values, or resolved virtual-call targets.
- Consequently, this file alone cannot identify the concrete `fs::SensorDriverThread`, `fs::Thread`, `fs::MSKinectSensor`, plugin-interface, or nested device-interface vtable slots. It is useful as a type-layout reference only.
- This matches the earlier inventory finding: the separate `faceshift_ghidra_dump.txt`/inventory identifies candidate addresses and TypeDescriptor anchors, but a raw Listing/Data export is still required to establish class-to-vftable associations and slot targets.

Interpretation:
- Do not treat the presence of RTTI struct declarations or placeholder interface types as evidence of a recovered ABI.
- The current active blocker remains the unexecuted Ghidra exporters and missing raw `.rdata`/RTTI instance data, not the lack of another C declaration dump.

Next confirmation step:
- In the original Ghidra program, run `analysis/ExportMsvcRttiVtables.py` and `analysis/ExportWorkerLifecycle.py`; commit their actual console output. Verify the exporter output contains raw slot targets, COL/CHD/BCA values, constructor XREFs, thunk disassembly and incoming references before assigning any virtual method semantics.

No source implementation, compilation, plugin load, or runtime test occurred. Original DLL and Release V1.0 remain untouched. Overall estimate remains ~55%.


## 2026-11-29 — Reinspection of the legacy RGB-D producer: plane orientation

Source: fetched current `coso.pseudo.part-047` from main (blob SHA `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`) and extracted the complete `FUN_180510d40` body at `0x180510d40`; cross-checked acquisition functions `FUN_18050f3e0` and `FUN_18050f2e0`.

New direct observations from `FUN_180510d40`:
1. Depth source is read as `uint16_t`; each sample is converted to float by `sample >> 3`.
2. For each depth row, destination starts at `row * width + (width - 1)` and the destination pointer decrements for each source sample. This is a **horizontal reversal of each row** (left-right mirror), not a vertical row reversal.
3. Color source is read as four bytes per pixel. For each row, destination index is likewise `row * width + (width - 1 - x)`, so color is also horizontally mirrored.
4. The color channel assignment is explicit: destination byte 2 receives source byte 0, destination byte 1 receives source byte 1, destination byte 0 receives source byte 2. The fourth source byte is skipped. This is a channel-order permutation plus X-byte removal; do not assign RGB/BGR labels to the original SDK source solely from this pseudocode.
5. The depth image is constructed as `Image<float,1>`; the color image is `Image<unsigned_char,3>`. Both output image dimensions come from the sensor settings stored under the helper at sensor +0x298 +0x70.
6. `FUN_180510990` is called before frame construction; the two acquisition routines copy their SDK frame payloads into helper buffers +0x30 (depth) and +0x38 (color), set ready flags +0x40/+0x41, and store per-stream timestamp/counter fields. This reconfirms the previously mapped producer/consumer seam.

Adapter implication:
- A replacement must reproduce the legacy horizontal mirror and byte-channel permutation at the FaceShift output boundary, unless a separately verified FaceShift coordinate convention proves the transformation is already applied elsewhere.
- Do not implement a naive resize from libfreenect2's 512x424 depth and 1920x1080 color. Calibrated registration/remapping is still required before producing the legacy configured plane dimensions.
- The `>> 3` conversion is proven as a bit operation only. Physical units, depth validity encoding, calibration, clipping and invalid-pixel semantics remain unresolved.
- The original SDK source channel names remain unresolved; the raw permutation is confirmed.

Confidence: high for horizontal mirroring, 16-bit shift, 4-to-3-byte channel permutation and output image types; unresolved for source color FOURCC, depth units/validity and calibration.

No implementation, compilation or runtime test occurred. Original DLL and Release V1.0 untouched. Overall estimate remains ~55%.


## 2026-11-29 — SensorDriverThread construction and worker callback evidence

Source: current `coso.pseudo.part-048`, blob SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; inspected complete decompilations at `0x18051bf60`, `0x18051c1d0`, `0x18051c4c0`, `0x18051c600`, `0x18051c6b0`, `0x18051c7b0`, `0x18051d7e0`, `0x18051d990`, and `0x18051d500`.

Confirmed from code:
1. `FUN_18051c4c0` constructs a `fs::SensorDriver` object. It allocates a 0x130-byte state object via `FUN_18051c1d0` and a 0x68-byte worker object via `FUN_18051bf60`; the worker receives the driver pointer, a second constructor argument, and the state field at driver-state +0x48.
2. `FUN_18051bf60` constructs the `fs::Thread` base at worker +0x28 and then writes `fs::SensorDriverThread::vftable` at that same subobject. It stores the owning SensorDriver pointer at worker +0x38 and a 32-bit argument at +0x40.
3. The worker constructor creates two Boost.Signals2 callback/connection objects using callable labels `LAB_18051d9f0` and `LAB_18051da00`, and connects them through `FUN_18051cdb0` and `FUN_18051ce20` into worker members +0x48 and +0x58. This establishes two signal subscriptions/callback closures, but their exact semantic event names and actual machine-code bodies are not in this pseudocode export.
4. `FUN_18051c600` releases the two stored shared-pointer/callback members at worker offsets +0x60 and +0x50, then calls `fs::Thread::~Thread` on the Thread subobject at +0x28. The SensorDriver destructor `FUN_18051c7b0` destroys/deletes worker first, then destroys/deletes the 0x130-byte state object.
5. `FUN_18051c1d0` initializes seven no-argument Boost.Signals2 signals at state offsets +0x50, +0x70, +0x90, +0xb0, +0xd0, +0xf0, and one string-argument signal at +0x110. The worker callback connections are associated with signal-connection helper calls but this decompilation alone does not map each signal member to an event label.
6. `FUN_18051d7e0` and `FUN_18051d990` are two distinct worker-loop bodies. Both repeatedly inspect a stop/state byte at nested object +0x21, wait/pop through a queue-like vtable slot +0x10, execute callable slot +0x10 and cleanup slot +0x20, dispatch a Boost.Signals2 signal via `FUN_1805049e0` on a zero result, and invoke periodic sensor registry dispatch `FUN_18051d500`. Similarity is confirmed; which concrete vtable slot selects which loop still requires the raw SensorDriverThread vtable and thread-start callsite.
7. `FUN_18051c820` is exported as a destructor thunk that Ghidra cannot decompile beyond an unresolved indirect jump. The actual Thread destructor implementation, stop-byte mutation, wakeup, and join semantics remain unproven.

Important limitation:
- The two `LAB_18051d9f0` / `LAB_18051da00` callback labels are closure callables passed into Boost bind machinery, not evidence that their address is the worker run() virtual slot. Do not conflate callback closures with Thread::run.
- No vtable raw slots, thread launch callsite, join/wakeup proof, code implementation, build, or runtime test was recovered in this pass.

Next evidence needed from Ghidra:
- Run `ExportMsvcRttiVtables.py` and `ExportWorkerLifecycle.py` on the original loaded program and provide the full console output. For the lifecycle exporter, ensure target `0x18051c820` resolves to the actual thunk plus inspect its jump destination; add the containing function and xrefs for the Thread start/join/stop methods discovered from the Thread vtable.
- Export the full raw QWORD table for the TypeDescriptor-associated `fs::SensorDriverThread` and `fs::Thread` vtables, including COL/CHD/BCA, then correlate constructor xrefs.
- Trace the caller of Thread start and all writes to nested stop byte +0x21; identify any event/condition-variable signal and wait/join path.

No source implementation, compilation, plugin load, or runtime test occurred. Original DLL and Release V1.0 untouched. Overall estimate remains ~55%.

## 2026-11-29 — Ghidra script runtime correction (PyGhidra)

- User reported that Script Manager could see ExportMsvcRttiVtables.py and ExportWorkerLifecycle.py but refused to load them because both required the Jython extension.
- Corrected the script metadata from #@runtime Jython to #@runtime PyGhidra in both existing files under analysis/. Script logic, candidate addresses, and evidence-only interpretation were otherwise preserved.
- Updated files: analysis/ExportMsvcRttiVtables.py and analysis/ExportWorkerLifecycle.py.
- GitHub commits: acd5c302acfd320e2d0748641fb59ab7f363a3b5 and c4732b2107bd97f106a74661f3b76dbdc8fb23d7.
- Important runtime requirement: changing the header alone does not make a standard Ghidra launch run PyGhidra. Launch Ghidra using <GhidraInstallDir>\support\pyghidraRun.bat on Windows, then refresh Script Manager and execute the scripts. This assumes a Ghidra release with integrated PyGhidra support.
- No script execution against the user's Ghidra project has yet been observed; the port is committed but still needs user-side execution and output review. If PyGhidra is unavailable in the installed Ghidra version, report the exact Ghidra version before choosing a compatibility route.
- Correction: the scripts were already present in the repository; the earlier statement that they were absent was incorrect. The actual failure was the Jython runtime directive.
- No binary, Release V1.0, plugin source, or runtime test was modified/completed by this correction.

## 2026-11-29 — Ghidra exporters converted to Java

- Added `analysis/ExportMsvcRttiVtables.java` and `analysis/ExportWorkerLifecycle.java` as standalone Java `GhidraScript` implementations of the two prior Python exporters.
- Preserved the candidate vftable addresses/slot counts and worker lifecycle target addresses. The scripts remain evidence collectors; they do not assign class identities or infer unresolved virtual/lifecycle semantics.
- Removed the Python/PyGhidra versions so Script Manager no longer presents the obsolete scripts that required a Python runtime.
- Java scripts have been committed but **have not yet been compiled or executed inside the user's Ghidra installation**. The next validation is to refresh the Script Manager, run both scripts, and capture their console output. If Java compilation reports an API mismatch, fix the Java source against the installed Ghidra version.
- No original DLL, Release V1.0, native plugin source, or runtime behavior changed. Overall planning estimate remains ~55%.


## 2026-11-29 — Ghidra Java exporters executed; SensorDriverThread RTTI resolved

- User successfully ran both Java GhidraScript exporters; both outputs terminate with `Finished!`.
- Archived the exact outputs under `analysis/ExportMsvcRttiVtables.txt` and `analysis/ExportWorkerLifecycle.txt`; removed their root-level duplicates. Added interpretation in `analysis/GHIDRA_EXPORT_REVIEW_2026-11-29.md`.
- RTTI now positively identifies vftable `0x1805cd3d8` as `fs::SensorDriverThread`; CHD lists `fs::Thread` as its base. Slots: +0x00 `FUN_18051c960` (deleting-destructor wrapper), +0x08 `FUN_18051d7d0`, +0x10 `FUN_18051d990`. The exact role of the latter two still requires entry disassembly; do not label them start/stop/run yet.
- The separate table `0x1805cd3f8` is RTTI-identified as `fs::SensorDriver`, with three `_purecall` slots; constructor `FUN_18051c4c0` installs it on the driver object. This is not the worker vtable.
- Callback thunk bytes resolved: `0x18051d9f0` copies state +0x4c to worker +0x40; `0x18051da00` copies state +0x48 to worker +0x40 only when state +0x28 is null. Worker loop reads worker +0x40 before its queue wait. Exact timeout semantics/units still need full call-site analysis.
- Thread destructor `FUN_18051c820` is a jump through IAT slot `0x1805c9608` (external ordinal 0x0e); target semantics remain unresolved. No stop/wakeup/join guarantee is proven.
- Expanded `analysis/ExportWorkerLifecycle.java` to include vtable entry `0x18051d7d0` and 100 instructions from worker loop `0x18051d7e0`; rerun it for the next evidence batch.
- No native adapter, build, DLL load, or hardware integration milestone. Overall estimate remains ~55%.


## 2026-11-29 — Focused teardown export V2

Source: `analysis/ExportThreadTeardown.txt`; Ghidra Java script `ExportThreadTeardownV2.java` completed successfully. The log also includes the prior V1 compile error from the stale script file; V2 itself reached `Finished!`.

- `FUN_18051c7b0` destroys the worker pointer at driver +0x10 first: calls `FUN_18051c600(worker)`, then frees worker storage. It next destroys state pointer at driver +0x08 through `FUN_18051c6b0`, then frees state storage.
- `FUN_18051c600` releases shared/connection holders at worker +0x60 and +0x50, then calls the Thread base destructor thunk `0x18051c820` with `this = worker+0x28`. It then releases its string-like member and clears its first byte.
- The destructor thunk at `0x18051c820` tail-jumps through IAT `0x1805c9608`, Ghidra external location `EXTERNAL:0000000e`. This same IAT slot is called by `FUN_18051c960` and `FUN_18051c600`. DLL/name/semantics remain unresolved.
- Derived `SensorDriverThread` vtable slot +0x08 target `0x18051d7d0` is a two-byte `RET 0`; the worker loop body begins at `0x18051d7e0`. Slot +0x10 remains `FUN_18051d990`, which branches to the loop body when its `[this+0x10]` pointer is non-null.
- This confirms object destruction order, not safe thread shutdown. No explicit stop, wake, or join is proven. Do not implement teardown based on this alone.
- Next: inspect full function at `0x18051c840`, decode PE import/IAT `0x1805c9608`, export the `fs::Thread` base vftable and constructor/start references. No native implementation/build/runtime milestone; overall remains ~55%.


## 2026-11-29 — Thread base/import follow-up V3

Source: `analysis/ExportThreadBaseV3.txt`; V3 script completed. The log contains a stale compile error for the old V1 teardown script, but V3 itself reached its completion marker.

- `FUN_18051bf60` passes `worker+0x28` to imported IAT `0x1805c9600`, external symbol `Thread`; immediately afterward it writes derived vftable `0x1805cd3d8` at the same subobject address.
- `FUN_18051c820` tail-jumps through IAT `0x1805c9608`, external symbol `~Thread`. Thus base construction and destruction are both imported. Supplying DLL and implementation semantics remain unknown; destructor naming alone does not prove join/wait/stop.
- The derived constructor then stores owner at +0x38 and 32-bit argument at +0x40 and installs two signal connections. No explicit thread-start call appears in this derived constructor; imported base-constructor behavior remains unknown.
- `FUN_18051c840` is a shared-pointer-like member assignment/ownership helper operating at +0x18, not a thread shutdown routine. `FUN_18051c830` is the `_Mtx_destroy` import thunk.
- Next: resolve import-library metadata for `Thread`/`~Thread` at IAT `0x1805c9600/0x1805c9608` and inspect the provider's implementation/exports. Keep shutdown implementation blocked until stop/wakeup/join semantics are evidenced. No native build/runtime milestone; estimate remains ~55%.


## 2026-11-29 — Thread provider resolved by Ghidra import metadata V4/V5

Sources: `analysis/ExportThreadImportsV4.txt` and `analysis/ExportThreadImportOwnersV5.txt`; both exports completed successfully.

- V4 enumerated external libraries and showed `FS-1_COMMON.DLL` as an external library in the plugin's import metadata. Its iterator count was reported as -1, so V4 alone did not enumerate that library's locations reliably.
- V5 directly queried Ghidra's `EXTERNAL:0000000d` and `EXTERNAL:0000000e` symbol addresses. Each has exactly one FunctionSymbol in namespace `FS-1_COMMON.DLL::fs::Thread`.
- Constructor: `Thread`, original MSVC decorated import `??0Thread@fs@@QEAA@XZ`, library `FS-1_COMMON.DLL`, Ghidra external address `EXTERNAL:0000000d`.
- Destructor: `~Thread`, original MSVC decorated import `??1Thread@fs@@UEAA@XZ`, library `FS-1_COMMON.DLL`, Ghidra external address `EXTERNAL:0000000e`.
- This resolves the provider DLL and exact decorated symbol names. It does not expose the implementation body or establish whether the destructor stops, wakes, joins, or waits for the worker.
- The `getAddress` values printed by V5 are Ghidra external-location addresses, not proof of executable implementation addresses inside the provider DLL.

Next evidence: obtain the exact matching `FS-1_COMMON.DLL` binary from the same FaceShift installation/version, import it into Ghidra, and inspect the decorated constructor/destructor plus the base `fs::Thread` vftable and related start/stop/wait methods. Do not implement thread teardown until synchronization semantics are established. Static analysis only; no native bridge/build/runtime milestone; estimate remains ~55%.
