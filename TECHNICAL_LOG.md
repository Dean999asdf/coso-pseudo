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


## 2026-11-29 — Calibrated remap-grid trace and strict synchronizer boundary

Sources: `coso.pseudo.part-048` (SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`), functions `FUN_180526df0` (0x180526df0), `FUN_1805270c0` (0x1805270c0), `FUN_180523c70` (0x180523c70), `FUN_180523ce0` (0x180523ce0), `FUN_180526a80` (0x180526a80), and `FUN_180526b40` (0x180526b40). Adapter edits on branch `work/2026-11-29-remap-sync`.

### Remap pipeline — direct observations
- `FUN_180526df0` copies the supplied `CameraParameters<float>`, calls `FUN_1805266c0` with the requested scale, allocates an output map using the scaled dimensions, then iterates every output pixel.
- Per output pixel, it builds a coordinate object from integer x/y, scale, and the constants +0.5/-0.5, calls `FUN_1805270c0`, then calls `FUN_180523c70` using the original camera parameters. The returned coordinate pair is stored in the map.
- `FUN_180523c70` calls `FUN_180525d90` (pixel-to-camera normalized coordinates), `FUN_180523ce0` (float distortion/projection model), and `FUN_180525d50` (camera-to-pixel coordinates). Thus the map is camera-model-aware and includes the distortion transform; it is not a plain width/height resize.
- `FUN_180526a80` builds the temporary map via `FUN_180526df0`, then calls `FUN_180526b40`. The latter converts floating source coordinates into clamped neighboring integer coordinates and four bilinear interpolation weights stored per output pixel.
- `FUN_1805270c0`'s decompiled field accesses combine an input coordinate, a +0.5 term, division by the supplied scale, and a -0.5 term. Interpreting the stack object initialization in `FUN_180526df0`, the likely pixel-center relation is `(coord + 0.5) / scale - 0.5` independently for x/y. Confidence: medium pending raw Listing/structure recovery; do not treat the decompiler's pointer arithmetic as a fully recovered source-level struct.
- `FUN_18051b5b0` iterates camera records with stride 0x210 and conditionally rebuilds several per-camera maps through `FUN_180526a80`. Its exact caller and whether this is the MS Kinect producer's active path are not established by this chunk. Do not claim the Kinect adapter already uses this remap.

### Adapter correctness fix — strict timestamp threshold
- The recovered `FUN_180510990` accepts a synchronized pair only when absolute timestamp delta is strictly less than `DAT_1805cbb70`; equality is rejected (the loop continues while delta is greater than or equal to the threshold).
- Updated `adapter/FramePairSynchronizer.hpp` on this branch from `delta > max_delta_` to `delta >= max_delta_`, with an explanatory comment.
- Added tests for exact-threshold rejection and threshold-minus-one acceptance, including the signed timestamp extreme boundary.
- Host-side g++ C++17 build with `-Wall -Wextra -Wpedantic -Werror -fsanitize=address,undefined` passed on a local reconstruction matching the committed synchronizer logic. This was not a fresh-checkout build of the committed files and is not an MSVC/libfreenect2/FaceShift build.
- The synchronizer remains a one-pending-frame-per-stream staging primitive. Its discard/replacement policy is not yet proven equivalent to the original event-driven waiter loop; this edit only aligns the strict comparison boundary.

### Status / limits
- Source analysis advanced; the global planning estimate remains ~55%. No native FaceShift plugin source, ABI shim, MSVC build, FaceShift load, or hardware integration test was completed.
- Original `coso.pseudo`, `fs-1_MSKinectSensorPlugin.dll.c`, original DLL and Release V1.0 were not edited. Only the separate experimental adapter synchronizer and its test were changed on the work branch.
- Commits: synchronizer comparison `19b52282449f15bc77a70a50e5395ee2718e4fb7`; boundary test `b5d23797589f20ea764a7b6a20958042acb6fef3`; follow-up comment/test correction `ad70cd887a71ee16957ea35271572f1c1d97cd0a` and `9eb87f48dd8e545d808a0d42bb45424c43b95bb1`.


## 2026-11-29 — Recovered 8-byte bilinear remap entry

Source: `coso.pseudo.part-048`, function `FUN_180526b40` at 0x180526b40 (full body inspected).

### Directly observed layout
- Destination map dimensions are copied from the floating-coordinate map; an array of one 8-byte entry is allocated per output pixel.
- Entry offsets written by the function:
  - +0: 16-bit source x base index (decompiler type `short`).
  - +2: 16-bit source y base index.
  - +4: weight for top-left sample.
  - +5: weight for top-right sample.
  - +6: weight for bottom-left sample.
  - +7: weight for bottom-right sample.
- Source base indices are clamped to [0, source_width-2] and [0, source_height-2].
- Fractional x/y components are clamped to [0, DAT_1805cbb40]. The exact constant value is not present in the inspected function body and remains unresolved.
- Before byte conversion, the four products are calculated in row-major neighborhood order:
  - top-left: (limit_y - fy) * (limit_x - fx)
  - top-right: (limit_y - fy) * fx
  - bottom-left: fy * (limit_x - fx)
  - bottom-right: fy * fx
  Each is multiplied by DAT_1805ce9c0 and offset by DAT_1805cbb30 before integer conversion. The code then adjusts individual byte weights to reconcile their sum with its target. The exact scale/rounding constants and target should be recovered from the global data section before implementing a numerically equivalent generator.
- The entry's 8-byte layout is now represented in `adapter/FaceShiftBilinearMapEntry.hpp`; a static-layout/byte-order test was added at `adapter/tests/FaceShiftBilinearMapEntryTests.cpp`.
- C++17 g++ compile and run passed with `-Wall -Wextra -Wpedantic -Werror -fsanitize=address,undefined`. This validates the newly authored struct/test, not binary equivalence against the FaceShift executable.
- No remap generation algorithm or camera calibration was added to the production adapter. The struct is a documented ABI-independent data-format model only.

### Confidence and open points
- 8-byte size, field offsets, clamping of integer base coordinates, and weight storage order: high confidence (direct stores in decompiled body).
- Exact fraction upper bound, weight scale, rounding offset, target sum, and the consumer's interpretation of the entry: unresolved.
- This generic remap function's use by the MS Kinect sensor path is still unproven.


## 2026-11-29 — Camera-record map slots and stream-index guard

Additional direct inspection of `FUN_18051b5b0` and its immediately following function `FUN_18051bab0` in `coso.pseudo.part-048`.

- `FUN_18051b5b0(param_1, flags)` iterates a vector of camera records whose element stride is 0x210 bytes; the vector count is computed from (end-begin)/0x210.
- Three flag bits independently enable map rebuilds: bit 0 tests `param_1+0x150`, bit 1 tests `param_1+0x170`, and bit 2 tests `param_1+0x190` (decimal 400).
- The three output map objects are written at per-record offsets +0x1a0, +0x1c0, and +0x1e0 respectively.
- The corresponding camera-parameter sources are based at per-record offsets +0x10, +0x90, and +0x118. The first source is copied/normalized via a CameraParameters<float> vtable object; the second and third use `FUN_18050b320` to construct/convert parameter objects before calling `FUN_180526a80`.
- The target map dimensions/scale are obtained from `FUN_180521bb0` on three different state offsets: `param_1+0x90`, `param_1+0xd0`, and `param_1+0x110`.
- This proves three separately configured map pipelines exist per camera record. It does not identify their semantic stream names (RGB/depth/IR/etc.) or prove that this is the MS Kinect device's active path.
- Immediately following `FUN_18051b5b0`, `FUN_18051bab0(param_1,index)` locks the camera-record container and checks that index is nonnegative and less than the record count. It logs "stream index out of bounds for camera" and returns false when invalid. This is a bounds validator, not evidence of a direct caller relationship to `FUN_18051b5b0`.
- No ABI, plugin source, original decompiler files, or Release V1.0 artifacts were modified.


## 2026-11-29 — Adjacent camera configuration path inspected

Source: `coso.pseudo.part-047`, function `FUN_18050fb20` at 0x18050fb20.

- This routine configures camera dimensions from enumerated resolution choices: 80×60, 320×240, 640×480, and 1280×960 (the selected values are stored in camera-state fields before further setup).
- It computes additional camera geometry using `DAT_1805cbb30`, `DAT_1805cbb34`, and `DAT_1805cbb40`. This is evidence that these globals participate in camera/projection setup beyond the bilinear-map builder; their values and exact meanings must be recovered from data/initialization references, not inferred from names or one formula.
- The function is adjacent to the generic camera/registration machinery, but this alone does not establish a call relationship to `FUN_18051b5b0` or an MS Kinect stream role.
- GitHub code search for `FUN_18051b5b0` and the three globals returned no indexed matches (the repository search indexes the default branch, while this investigation is on the work branch); neighboring pseudo chunks were therefore fetched and scanned directly. The caller chain and raw .rdata/global initializers remain unresolved.
- No code or binary artifacts changed in this investigation; this entry records source findings only.


## 2026-11-29 — Cross-chunk search for camera-map caller

- Scanned the available `coso.pseudo.part-*` chunks on the work branch (parts 001–052, including the previously inspected 047–048 and 049–052) for direct textual references to `FUN_18051b5b0` and related map functions/globals.
- No direct callsite to `FUN_18051b5b0` was found outside its own function definition in the available decompiler corpus. The search also did not reveal a direct textual reference to `FUN_18051bab0` outside its definition.
- This is a bounded negative result: it does not prove the routine is unused. Possible explanations include indirect calls, callback/function-pointer dispatch, missing pseudo chunks, or call references represented only in Ghidra xref metadata rather than decompiled text.
- Consequently, do not infer the owner class or Kinect relationship from adjacency or the three-slot layout. Next trace the containing state object's constructor/destructor, vtable/RTTI, and raw xrefs in Ghidra; if available, export xref listings for the function address and its callers.
- Attempted to fetch the previously named `fs-1_MSKinectSensorPlugin.dll.c` at repository root on this branch; GitHub returned 404, so its current path/branch availability must be resolved before using it as a source. No substitute file was assumed.
- No source code or binary artifacts were modified in this investigation.


## 2026-11-29 — SensorDriver worker loop and update dispatch rechecked

- Re-read the complete definitions in `coso.pseudo.part-048` for `FUN_18051c4c0`, `FUN_18051bf60`, `FUN_18051d6c0`, `FUN_18051d7e0`, `FUN_18051d990`, and `FUN_18051d500`.
- `FUN_18051c4c0` constructs the generic `SensorDriver` state and allocates a 0x68-byte worker object through `FUN_18051bf60`. That initializer constructs the `Thread` subobject at worker +0x28, installs the `SensorDriverThread` vftable there, stores the driver reference at +0x38, and wires two callback/signal objects at +0x48 and +0x58. This confirms ownership/association, but does not by itself prove when the OS thread is started.
- `FUN_18051d6c0` is a queue producer: under the queue locks it increments the pending count, signals the condition variable, and appends the supplied callback payload to the linked list. It is distinct from the periodic sensor traversal.
- `FUN_18051d7e0` is a worker-loop candidate: it waits/pops from the queue, invokes the retrieved callable through its virtual call, then repeatedly calls `FUN_18051d500` while the stop flag remains clear. `FUN_18051d990` has a closely related loop with a different object layout/guard; neither is assigned to a vtable slot without the raw table.
- `FUN_18051d500` walks the registered-sensor tree while holding the registry mutex. For each node it calls `FUN_18051b540` on the sensor; when that returns nonzero, it invokes that sensor object's vtable slot +0x08. Thus +0x08 is the concrete per-sensor update dispatch point. `FUN_180510d40` remains a strong behavioral match for the MSKinect implementation, but the exact vtable pointer still needs .rdata proof.
- Important concurrency consequence for the replacement design: the original dispatch holds the registry mutex across the sensor virtual call. Do not copy this lock scope into the libfreenect2 implementation without checking lock ordering; the native adapter should avoid calling device or frame-processing code while holding its registry/container lock.
- Remaining evidence gap: raw `fs::SensorDriverThread::vftable` and `fs::MSKinectSensor::vftable` pointer arrays, thread start/stop/join implementation, and callsites that trigger the worker lifecycle. The available pseudo text cannot prove those slot mappings or teardown ordering.
- No code, binary, build, or runtime test changed in this batch. Global planning estimate remains ~55%; no implementation/integration milestone is claimed.


## 2026-11-29 — Worker teardown and queue cleanup inspection

- Rechecked `FUN_18051c600`, `FUN_18051c6b0`, `FUN_18051c7b0`, `FUN_18051c8b0`, `FUN_18051cb90`, and `FUN_18051cce0` in `coso.pseudo.part-048`.
- `FUN_18051c7b0` is the `SensorDriver` destruction path: it restores the base `SensorDriver` vftable, destroys/frees the object at driver +0x10 through `FUN_18051c6b0`, and destroys/frees the object at driver +0x08 through `FUN_18051c600`.
- `FUN_18051c6b0` tears down several Boost.Signals2 connection/subscription objects (calls `FUN_180517eb0` and repeated `FUN_180517f20`), destroys a mutex, releases a shared reference, clears a stored callable/object and frees associated storage. It is the worker-side cleanup path, but the pseudo alone does not prove that it stops/joins a running OS thread before releasing those resources.
- `FUN_18051c600` releases two shared references, calls `fs::Thread::~Thread` on the subobject at driver-worker +0x28, and clears the small-string field. This establishes that the Thread base destructor is reached during that object's cleanup; it still does not reveal the exact stop/join semantics because the destructor is an unresolved thunk/import wrapper in this export.
- `FUN_18051cce0` resets the blocking queue's linked list and releases each queued item's callback/shared ownership. `FUN_18051c8b0` invokes it as part of the BlockingQueue destructor before destroying its synchronization primitives. This is a queue-clear/destruction operation, not evidence that a worker has already exited.
- `FUN_18051cb90` contains a separate loop that removes queued nodes, releases their callable/shared ownership, and decrements the pending count under locks. Its exact external caller/lifecycle role is not established by this pseudo slice.
- Key safety conclusion: destructor order and queue cleanup are visible, but there is no proof yet that thread termination/join happens before queue, signal connections, or sensor state are destroyed. The adapter must explicitly implement stop-request -> wake blocked worker -> join -> disconnect callbacks -> drain/release queued frames and device resources; this is a conservative design requirement, not a claim that FaceShift uses this exact sequence.
- No code or runtime artifacts changed. No MSVC build, FaceShift load, or hardware test performed. Global planning estimate remains ~55%.


## 2026-11-29 — Synchronizer mismatch/reacquisition regression coverage

- Re-read `adapter/FramePairSynchronizer.hpp` and its existing test file on branch `work/2026-11-29-remap-sync` before editing.
- Added focused regression cases to `adapter/tests/FramePairSynchronizerTests.cpp` for both timestamp-order mismatch directions: discard the older pending plane, retain the newer one, then successfully pair it with a newly published counterpart.
- Added a stale-publication case proving an older timestamp cannot overwrite a newer pending plane, followed by a valid pair check.
- Commit: `dbdc92c8a0619da312908ab9e11961cb22200669`.
- This is test-source progress only. The tests have **not** been executed in this session; no compiler result is claimed. The one-pending-plane replacement policy remains a provisional adapter policy, not a proven byte-for-byte reproduction of the original event waiters.
- No original pseudocode, decompiler export, DLL, or Release V1.0 file was modified. Overall planning estimate remains approximately 55%.


## 2026-11-29 — MSKinectSensor constructor and legacy buffer-mode model

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050b770` (0x18050b770), `FUN_18050b880` (0x18050b880), and related producer/acquisition routines.

### Constructor facts directly visible in pseudocode
- `FUN_18050b770` writes `fs::MSKinectSensor::vftable` to the sensor object's first pointer-sized field, allocates a 0x68-byte helper, and stores its returned pointer at `param_1[0x54]` = sensor offset +0x2A0.
- The helper initialization in `FUN_18050b880` sets two independent selectors at +0x28 and +0x2c to value 2. The corresponding allocation branches map selector 0/1/2/3 to 80×60 / 320×240 / 640×480 / 1280×960.
- The first staging allocation is `width*height*2` and is stored at helper +0x30. The second is `width*height*4` and is stored at helper +0x38. Combined with the prior `FUN_18050fb20` state mapping, these are the depth and color mode/buffer paths respectively; preserve the distinction between legacy staging format and Kinect v2 native frame format.
- Default selector 2 therefore allocates a 640×480 2-byte-per-pixel plane and a separate 640×480 4-byte-per-pixel plane.
- `FUN_180510d40` accesses the helper through sensor +0x2A0 before the synchronization/update work. This ties the constructor's helper allocation to the known sensor update path.

### Adapter code added
- Added `adapter/LegacySensorMode.hpp`: ABI-independent selector-to-dimensions mapping and overflow-checked depth/color staging byte-size calculation. It deliberately does not model the FaceShift C++ object layout, Kinect native dimensions, registration, or calibration.
- Added `adapter/tests/LegacySensorModeTests.cpp`: checks all four selector mappings, both byte counts, and invalid selector handling.
- Local C++17 compile/run passed with `-Wall -Wextra -Wpedantic -Werror -fsanitize=address,undefined` using the exact committed header/test contents. This is a standalone host compiler test, not MSVC, libfreenect2, FaceShift, or hardware integration.
- Commits: header `7d2735d00f95218d0cf98c4b7848f89f7e5395fa`; test `fd5fe6c5d914524a404f5e401bce10d4944cf2c4`.

### ABI cautions and next work
- The decompiler currently renders `FUN_18050b880` as a two-parameter function even though its callsite in `FUN_18050b770` passes additional arguments. Treat this as a prototype/callsite typing discrepancy; do not assign semantics to the extra arguments without raw disassembly/calling-convention verification.
- The constructor proves the MSKinectSensor vftable pointer is installed, but does not expose its raw slot array. It does not yet prove the plugin-interface ABI or registration entry point.
- Next inspect the full sensor constructor/destructor pair and helper teardown, then map exact helper offsets consumed by `FUN_18050f2e0`, `FUN_18050f3e0`, and `FUN_180510d40`. In parallel, obtain raw Ghidra .rdata/RTTI/vftable pointer arrays and xrefs; do not infer virtual signatures from the update behavior alone.
- Original pseudocode exports, original DLL, and Release V1.0 remain unmodified. Global project planning estimate remains ~55%; no native plugin, FaceShift load, or Kinect delivery milestone is claimed.


## 2026-11-29 — Legacy staging-helper release routine located

Additional inspection of `coso.pseudo.part-047` identified `FUN_18050bd20` (0x18050bd20): it receives a pointer to a helper object, calls `operator_delete__` on the pointers stored at helper offsets +0x30 and +0x38, then deletes the helper object itself. These offsets match the two allocations observed in `FUN_18050b880` (depth and color staging buffers). This is a strong structural match for the helper/buffer release routine, but its caller and exact C++ ownership wrapper are not yet established from this pseudo chunk; do not assign it as the sensor destructor without xref evidence.

Next: export raw xrefs/callers for `FUN_18050bd20` and the sensor destructor candidate(s), confirm the helper pointer at sensor +0x2A0 is passed to this deleter, and establish shutdown ordering before coding production ownership. Keep the helper's native object layout opaque in the adapter; only the verified dimensions/byte-count model is implemented.


## 2026-11-29 — MSKinectSensor deleting-destructor path confirmed

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050c4b0` (0x18050c4b0), `FUN_18050bd20`, `FUN_18050f2e0`, `FUN_18050f3e0`, and `FUN_180510d40`.

### Sensor teardown evidence
- `FUN_18050c4b0(undefined8 *param_1,uint param_2)` reads the helper pointer from `param_1[0x54]` (sensor +0x2A0), writes `fs::MSKinectSensor::vftable` to the sensor's first pointer, frees helper allocations at +0x30 and +0x38, then frees the helper.
- It then calls `FUN_1805182e0(param_1)` to clean up additional sensor state. If bit 0 of `param_2` is set, it also calls `operator_delete(param_1)`. This is strong direct evidence of a deleting-destructor-style routine; do not assume more about its virtual slot until the vtable array/callsite is exported.
- `FUN_18050bd20` independently frees the same two helper buffers and helper allocation, but it is not needed as the sensor destructor identification now that `FUN_18050c4b0` explicitly performs this sequence.
- No xref to `FUN_18050bd20` was found in the adjacent pseudocode chunks 046 and 048 or elsewhere in chunk 047 beyond its own definition. Its actual caller remains unresolved.

### Capture-buffer roles clarified
- `FUN_18050f2e0` waits on helper handle at +0x20 and copies acquired data into helper +0x38 (the 4-byte-per-pixel staging buffer); `FUN_18050f3e0` waits on helper handle at +0x18 and copies into helper +0x30 (the 2-byte-per-pixel staging buffer).
- `FUN_180510d40` subsequently reads helper +0x30 as 16-bit depth samples, converts each sample using `sample >> 3` to float, and reads helper +0x38 as 4-byte pixels while writing three color bytes per output pixel in reversed channel order. This independently supports depth at +0x30 and color at +0x38.
- The capture routines also call through the underlying device object's vtable at offsets +0x48 and +0x50, and through a secondary interface at +0x28 and +0x38. These are observed call offsets only; exact virtual method signatures and interface types still require vtable/RTTI evidence.

### Consequence for implementation
- The sensor-owned helper has a clear lifecycle boundary: constructor allocates it, capture/update paths consume its buffers, and `FUN_18050c4b0` releases both buffers and helper before completing sensor cleanup.
- Adapter implementation should mirror safe ownership and shutdown ordering, but must not reproduce FaceShift's private object layout or call these private routines. Keep native Kinect v2 capture buffers separate from the legacy 640×480 staging buffers.

### Remaining work
- Export raw vtable pointer arrays and xrefs to `FUN_18050c4b0` to establish its virtual slot and exact deleting-destructor dispatch.
- Inspect `FUN_1805182e0` and adjacent sensor cleanup routines to enumerate handles, events, device interfaces, and synchronization objects; establish whether capture is stopped before helper memory is released.
- Keep global project planning estimate at **~55%**. This is a reverse-engineering milestone, not a native plugin/build/integration milestone.


## 2026-11-29 — Base Sensor cleanup order inspected; shutdown hazard flagged

Source: `coso.pseudo.part-047`, `FUN_1805182e0`, `FUN_1805195c0`, `FUN_180519960`, `FUN_180518190`, and `FUN_1805180b0`.

- `FUN_1805182e0`, called by the MSKinectSensor deleting-destructor `FUN_18050c4b0`, first changes the vtable to `fs::Sensor::vftable`, queries state through `FUN_1805195c0(param_1[1] + 0xa0)`, and if that returns true calls `FUN_180519960` on the same state object.
- `FUN_180519960` obtains an interface through `FUN_180519cc0`, calls virtual offsets +0x10, writes a byte-sized false value at interface offset +8, then calls virtual +0x18. The exact interface contract is not yet identified; describe this only as a conditional state/shutdown sequence, not as proven stream-stop semantics.
- After that conditional sequence, `FUN_1805182e0` releases the sensor's device/helper state at `param_1[0x53]` through `FUN_180518190`, destroys several embedded synchronization/container members, and releases the object at `param_1[1]` through `FUN_1805180b0`.
- Important ordering observation: `FUN_18050c4b0` frees the RGB/depth staging helper at sensor +0x2A0 **before** calling `FUN_1805182e0`. Therefore the destructor alone does not prove that capture threads have already stopped before staging memory is released. The real shutdown caller and thread-quiescence guarantee remain critical unknowns.
- `FUN_18050fac0` is a separate stop/close-looking routine: it invokes a device vtable method at +0x20, then closes helper event handles at +0x18 and +0x20. Do not yet conflate it with the conditional state sequence in `FUN_1805182e0`; establish call order/callers first.
- Implementation consequence: stop and join all libfreenect2 capture/processing workers and prevent callbacks/publication before releasing any staging buffers or sensor-owned state. This is a conservative adapter safety rule, not a claim that FaceShift's original implementation uses the same thread model.

Next: inspect `FUN_18050fac0` callers and raw xrefs to `FUN_18050c4b0`; identify the interface/vtable returned by `FUN_180519cc0`, then recover the device and sensor vtable arrays. Keep project estimate at **~55%**.


## 2026-11-29 — Native device initialization sequence mapped (partial)

Source: `coso.pseudo.part-047`, direct inspection of `FUN_18050f000`, `FUN_18050fac0`, `FUN_18050f2e0`, and `FUN_18050f3e0`.

- `FUN_18050f000` serializes initialization with the mutex at sensor +0x298 +0xA0. It first calls the device object's vtable offset +0x18 with argument `0x22`; on success it creates an event at helper +0x18.
- It then calls device vtable offset +0x30 with stream-kind argument `4` and selector at helper +0x28; after success it creates a second event at helper +0x20 and calls the same vtable offset +0x30 with stream-kind argument `1` and selector at helper +0x2C.
- After both configuration calls succeed, it calls device vtable offset +0x38 with helper +0x08 and flag `0x20000`, clears helper timestamp/state fields +0x50/+0x58, initializes downstream state, and sets helper byte +0x64 to 1.
- The consumer routines corroborate the helper layout: `FUN_18050f3e0` waits on +0x18 and writes the 2-byte staging buffer at +0x30; `FUN_18050f2e0` waits on +0x20 and writes the 4-byte staging buffer at +0x38. The stream-kind values 4 and 1 are observed constants; their exact symbolic meanings are not yet proven.
- `FUN_18050fac0` invokes device vtable offset +0x20, then closes the two event handles at helper +0x18 and +0x20. It is a strong stop/handle-cleanup candidate, but the pseudocode chunk does not expose its caller or establish whether it is always called before the deleting destructor.
- Failure handling in `FUN_18050f000` returns false when any setup call fails. The pseudocode shown does not visibly unwind every partially-created event/stream at each failure point; inspect surrounding callers/exception cleanup before designing rollback semantics.

### Adapter implications
- Model the two independent stream configurations and their separate event/ready paths, but map Kinect v2 stream kinds to libfreenect2 frames explicitly rather than copying the legacy numeric constants as if they were libfreenect2 identifiers.
- Treat `+0x18` and `+0x20` as two independent synchronization handles. Shutdown must stop device activity and quiesce consumers before closing handles or freeing staging buffers, regardless of whether the original code's caller guarantees that ordering.
- Device virtual offsets +0x18, +0x20, +0x30, +0x38, and +0x48 are now observed in initialization, stop, and acquisition paths; signatures and interface identity remain unverified until raw vtable/RTTI evidence is available.

Next: trace the external caller of `FUN_18050f000` and `FUN_18050fac0`, recover the underlying device vtable, and inspect the error/partial-initialization paths. Keep global project planning estimate at **~55%**.


## 2026-11-29 — Driver discovery and sensor registration path identified

Sources: `coso.pseudo.part-047` functions `FUN_180506250`, `FUN_180506be0`, `FUN_18050f680`, `FUN_18050b770`, `FUN_180506d10`; `coso.pseudo.part-048` function `FUN_18051b490`.

### Discovery path
- `FUN_180506250(param_1)` locks the driver mutex at `*(param_1+8)+0x40`, invokes `Ordinal_5` to obtain a count, then iterates candidates through `Ordinal_6(index, *(param_1+0x18))`.
- For each successful candidate retrieval it calls the candidate interface at vtable offset +0xD0; on the selected candidate it invokes vtable offset +0x10. The exact COM/SDK method names are not present in the pseudocode, so keep the ordinals and vtable offsets as raw observations.
- If no candidate is accepted, it reports that no Microsoft Kinect SDK-compatible 3D sensor is available. When a candidate is selected, it logs “MS Kinect device connected.”
- It then calls `FUN_18050f680`, which allocates a 0x2A8-byte `fs::MSKinectSensor` object and calls its constructor `FUN_18050b770`. It registers the resulting shared pointer under the name “Microsoft Kinect” via `FUN_18051b490`, passing the manager subobject at `*(param_1+8)+0x30`.
- `FUN_18051b490` takes the manager mutex at `sensor-manager + 0x298 + 0xA0`, replaces the stored shared pointer at manager +0x20, and releases the previous shared pointer. This confirms the sensor is published through a manager-owned shared pointer, not simply retained as a raw allocation.
- `FUN_180506360` and `FUN_18050636e` contain near-duplicate fragments of the same discovery/registration sequence, likely compiler/decompiler exception or continuation artifacts. Do not treat them as independent discovery implementations until their raw control-flow boundaries are recovered.

### Driver-side release path
- `FUN_180506be0(param_1)` locks the same driver mutex, checks the device interface stored at `param_1+0x18`, calls its vtable offset +0x10, and clears the stored pointer. This is a strong device-interface release/close candidate, but the exact method name and its call order relative to sensor teardown remain unresolved.

### Architectural consequence
- Separate three layers in the adapter design: (1) backend device discovery/open, (2) FaceShift-facing sensor object creation/registration, and (3) stream initialization/acquisition. The original code itself separates the driver discovery callback from sensor construction and the later stream setup routine `FUN_18050f000`.
- For the libfreenect2 implementation, discovery/open will be owned by the backend adapter; the FaceShift-facing sensor wrapper should be registered only after backend initialization succeeds. If registration fails, release the backend and all partially created resources.
- The original driver checks for an SDK-compatible Microsoft Kinect device. The exact SDK API is not reconstructed; do not attempt to reproduce these proprietary ordinals. The new plugin must use libfreenect2 exclusively as already agreed.

### Remaining questions
- Recover the caller/registration mechanism that schedules `FUN_180506250` and the shutdown caller of `FUN_180506be0`.
- Determine whether the driver release routine runs before the FaceShift sensor deleting destructor, and establish the exact ownership relationship between the driver-held SDK interface and the sensor's helper/device pointer.
- Recover the manager/plugin vtables and exact registration interface before writing ABI-facing code.

Project estimate remains **~55%**; this is meaningful discovery/ownership progress, but the new native backend and FaceShift ABI bridge are not implemented or compiled.


## 2026-11-29 — Generic container callbacks separated from sensor lifecycle

Additional inspection of `coso.pseudo.part-047`:
- `FUN_180505ba0` traverses an ordered tree and erases nodes through `FUN_1805057c0`; `FUN_180505c80` and `FUN_180505d90` perform ordered-tree lookup/relink/erase operations using a two-component integer key. These are container implementation routines, not Kinect stream capture functions.
- `FUN_180506020` and `FUN_180506130` run under a `CRITICAL_SECTION`, walk entries in that container, call per-entry virtual methods at +0x10 and +0x18, and conditionally remove entries. Their role is generic entry/observer maintenance; no direct link to `FUN_18050f000`, `FUN_18050fac0`, or frame acquisition has been established.
- `FUN_180504150` and `FUN_180504170` are small callback wrappers that gate calls to those two maintenance routines using counters at offsets +0x114..+0x11C of a surrounding object. This is evidence of a callback/notification layer, but not enough to identify it as the MS Kinect driver scheduler.
- A textual scan of `coso.pseudo.part-045` through `part-052` still finds no caller references for `FUN_180506250`, `FUN_180506be0`, `FUN_18050f000`, or `FUN_18050fac0` outside their own definitions in part-047. This does not rule out indirect vtable dispatch or references in unscanned data/raw disassembly.

Do not label these container/callback routines as the sensor scheduler without vtable, RTTI, or raw control-flow evidence. Next investigation should pivot to constructor/vtable data and registration of the driver callback object. Progress remains **~55%**; no production plugin code or FaceShift ABI integration was added in this pass.


## 2026-11-29 — MSKinectSensorDriver construction and owned interface slot

New evidence from `coso.pseudo.part-047`:
- `FUN_180503a10` is the `fs::MSKinectSensorDriver` constructor: it first calls base initialization `FUN_18051c4c0`, installs `fs::MSKinectSensorDriver::vftable`, allocates an 8-byte holder, initializes the holder to null, and stores it at object offset `+0x18` (`param_1[3]`).
- `FUN_1804fee90` allocates a shared-control/object block (`0x30` bytes), marks its control block as `std::_Ref_count_obj<fs::MSKinectSensorDriver>`, constructs the driver at `puVar1 + 2` via `FUN_180503a10`, and packages it through `FUN_180524bf0`. This confirms the driver is created as a shared-owned object in this path, rather than being a bare stack object.
- `FUN_180504d60` is the driver deleting-destructor-style routine: it restores the driver vtable, deletes the holder stored at `+0x18`, calls base cleanup `FUN_18051c7b0`, and conditionally deletes the driver allocation when bit 0 of its flags is set.
- This explains the storage shape used by `FUN_180506250`/`FUN_180506be0`: offset `+0x18` is a separately allocated pointer holder whose contained pointer is populated/cleared by the discovery/release routines. The holder's allocation and null initialization are now directly evidenced. The exact device-interface type and method at vtable `+0x10` remain unknown.
- The constructor alone does not reveal where `FUN_180506250` is registered or invoked. `FUN_1804fee90` is a shared-object construction helper; its own presence is not proof of scheduler registration. Textual xref scans across parts 045–052 still show no external callsite for `FUN_180506250` or `FUN_180506be0`.

Next: inspect the `fs::MSKinectSensorPlugin` virtual methods and plugin initialization/destruction path to find where the driver shared pointer is stored and how its callbacks are connected. Preserve the raw function names and offsets until the vtable contents/call targets are recovered. Project estimate remains **~55%**; no native backend or ABI bridge has been implemented.


## 2026-11-29 — V17–V19 evidence consolidation and first acquisition implementation

### Reverse-engineering evidence carried forward

Sources: `analysis/v17.txt`, `analysis/V18.txt`, and `analysis/v19.txt` on repository `main`.

- `FUN_180510990` coordinates the two event-backed acquisition callbacks. The recovered coordinator checks both stream-ready flags at helper offsets `+0x40` and `+0x41`, compares timestamp/counter fields at `+0x50` and `+0x58`, and accepts only a strict delta below its threshold. Exact units and the numeric threshold are not yet established.
- `FUN_180510d40` consumes the two helper buffers, builds an `fs::RGBDFrame`, converts the 16-bit depth source by shifting right three bits into float output, converts four-byte color input into three-byte output, mirrors both rows horizontally, clears the ready flags, and calls `FUN_18051a3a0`. The shift is confirmed as an operation, not as a physical-unit or invalid-pixel interpretation.
- `FUN_18050f2e0` and `FUN_18050f3e0` wait on separate event handles, retrieve frame/accessor data through a device virtual call, copy into separate helper buffers, set separate ready flags, record metadata/timestamp fields, and release temporary frame/accessor ownership. The buffer-to-stream identity is not yet proven from the evidence recorded here.
- `FUN_18050fb20` configures camera/image geometry using mode fields at helper `+0x28` and `+0x2c`; supported branches include multiple output dimensions. Do not replace this geometry stage with an uncalibrated resize.

### Source implementation added on branch `work/2026-11-29-remap-sync`

- `adapter/Libfreenect2Capture.hpp`: RAII wrapper around libfreenect2 v0.2.0 `Freenect2`, `Freenect2Device`, and `SyncMultiFrameListener`. It enumerates/opens a device, registers Color and Depth listeners, starts/stops/closes the device, validates incoming frame status/layout, copies frame bytes before releasing the frame map, unwraps the shared 32-bit timestamp timeline, and returns a synchronized owned `FramePair`.
- `adapter/FaceShiftPlaneConverter.hpp`: converts float depth and BGRX/RGBX color into FaceShift-compatible single-channel float and three-channel byte planes, applying the observed horizontal mirror. Invalid/non-positive float depth values are normalized to zero as an adapter policy; this policy still needs runtime compatibility validation.
- `adapter/FaceShiftRgbdPlanes.hpp`: transactionally converts a pair without resizing/registering the different source resolutions.
- `adapter/CMakeLists.txt` and tests: pure tests for pairing, timestamp unwrapping, pixel conversion and paired-plane conversion; optional compile-only probe for libfreenect2 headers.

### API facts checked against upstream libfreenect2 v0.2.0 headers

- `Frame::Depth` is 512x424 float depth in millimeters; non-positive, NaN and infinity are documented as invalid/missing.
- `Frame::Color` is 1920x1080 BGRX or RGBX.
- Frame timestamps are uint32 values documented as approximately/exactly 0.1 ms ticks; the wrapper keeps the threshold explicit in those ticks rather than inventing a tolerance.
- `SyncMultiFrameListener` collects the requested frame types and caller must release the returned `FrameMap`; the wrapper uses a scope guard to do so.
- `Frame` has no row-stride field in this API; the wrapper derives tightly packed row bytes from width and bytes-per-pixel for the documented decoded formats.

### Verification and limits

- GitHub source commits were created on `work/2026-11-29-remap-sync`; no new Ghidra output is required from the user.
- No C++ build has been executed in this environment. The CMake tests and optional SDK compile probe are committed but remain unrun.
- No Kinect runtime test, FaceShift load test, native Qt plugin, ABI-compatible sensor implementation, or end-to-end tracking test exists yet.
- No claim is made that the experimental float-depth conversion is numerically identical to the original Kinect SDK `uint16 >> 3` representation. Validate values/units against real frames and the original consumer before integration.
- Original binary, source evidence, and Release V1.0 remain untouched.



### Build automation note

- Added `.github/workflows/adapter-tests.yml` to run the pure CMake/CTest suite on Ubuntu and Windows for pushes to the active `work/**` branches and pull requests targeting `main`.
- Added `adapter/README.md` with the acquisition flow, build commands, timestamp-threshold caveat, and explicit non-goals.
- At the time of this log update, GitHub's Actions runs endpoint returned zero runs for the work branch. Therefore CI execution/result is pending and no test pass is claimed.


### CI result — pure adapter tests passed

- Workflow: `RGB-D adapter tests`; run ID `46328729785`; tested commit `3ed9d22e9c9b9c08fc3ab36637b227f6c6f55ffd`.
- Both jobs completed successfully: Windows and Ubuntu. Each passed CMake configure, C++ build, and CTest.
- Scope is limited to the SDK-independent tests. The `Libfreenect2Capture.hpp` SDK compile probe is conditional and was not part of this run; no Kinect hardware or FaceShift runtime was involved.
- A later documentation-only push has a separate CI run in progress; the successful run above is the verified test result for the adapter implementation/test sources.


### Stream identity resolved by cross-function buffer dataflow (V17 + V19)

- `FUN_18050f2e0` copies its acquired frame payload into helper buffer `+0x38` and sets ready flag `+0x41`. `FUN_180510d40` consumes `+0x38` as four-byte-per-pixel color input and writes three-byte color output. Therefore `FUN_18050f2e0` is the **color callback** (high confidence).
- `FUN_18050f3e0` copies into helper buffer `+0x30` and sets ready flag `+0x40`. `FUN_180510d40` consumes `+0x30` as 16-bit depth input and shifts each sample right by three before writing float output. Therefore `FUN_18050f3e0` is the **depth callback** (high confidence).
- This resolves callback identity from producer-to-consumer dataflow. It does not independently prove the semantic meaning of the numeric stream arguments 4 and 1 passed during device stream setup; those API enum values remain separate.

## 2026-11-29 — libfreenect2 v0.2.0 header API cross-check and Windows probe

### Source evidence
- Cross-checked against the upstream OpenKinect/libfreenect2 v0.2.0 source release commit `83f88b4`.
- `include/libfreenect2/libfreenect2.hpp` declares the used device/context methods: `enumerateDevices`, `openDevice(serial)`, `openDefaultDevice`, `setColorFrameListener`, `setIrAndDepthFrameListener`, `start`, `stop`, and `close`.
- `include/libfreenect2/frame_listener_impl.h` declares `FrameMap`, `SyncMultiFrameListener(unsigned int)`, `waitForNewFrame(FrameMap&, int)`, and `release(FrameMap&)`.
- `include/libfreenect2/frame_listener.hpp` declares the frame fields consumed by the adapter: `width`, `height`, `bytes_per_pixel`, `data`, `timestamp`, `status`, and `format`; it also declares `Frame::Float`, `Frame::BGRX`, and `Frame::RGBX`. The v0.2.0 timestamp comment says roughly or exactly 0.1 millisecond per tick.
- The release header identifies Depth as 512x424 float millimeters and Color as 1920x1080 BGRX or RGBX. Actual runtime values still need measurement on the user's installation/device.

### Change made
- Added `adapter/validate-libfreenect2.ps1`, which checks the include directory and invokes CMake to compile only `libfreenect2_capture_compile`.
- Updated `adapter/README.md` with the Windows invocation and an explicit statement of what the probe does not validate.

### Confidence and limits
- Confidence: high that the adapter references methods and members present in the upstream v0.2.0 headers.
- Not yet verified: compile against the user's installed header tree, link against the installed library, live Kinect frame delivery, measured timestamp deltas, registration, or FaceShift ABI/load.
- No Python/PyGhidra or additional Ghidra dump is needed for this validation step.

## 2026-11-29 — Installed libfreenect2 headers compile on user Windows toolchain

- User ran the optional CMake compile probe from `C:\KinectDev\faceshiftkinect` against `C:\KinectDev\libfreenect2\include`.
- First attempt found the public header but failed because `libfreenect2/config.h` is generated under `C:\KinectDev\libfreenect2\build\libfreenect2\config.h`; the include root is `C:\KinectDev\libfreenect2\build`.
- After adding that build root through `CMAKE_CXX_FLAGS=/IC:/KinectDev/libfreenect2/build`, Visual Studio 18 / MSVC 19.51 successfully compiled `Libfreenect2CaptureCompile.cpp` and produced `libfreenect2_capture_compile.lib`.
- This verifies compile-time compatibility of the adapter header with the installed header tree only; it does not verify linking, runtime capture, frame contents, registration, or FaceShift plugin loading.
- Follow-up automation discovers the generated include root in the standard sibling `build` directory and passes it through a dedicated CMake cache variable instead of global compiler flags.

### User-run Windows verification — 2026-11-29

- Actual user environment: Windows 10 target SDK, Visual Studio 18 2026 generator, MSVC 19.51.36257.0.
- `validate-libfreenect2.ps1 -IncludeDir C:\KinectDev\libfreenect2\include` passed and compiled `Libfreenect2Capture.hpp` against the user's generated config header.
- `cmake --build ... --config Release` built all four pure test executables; `ctest --output-on-failure` reported 4/4 passed.
- The SDK build inventory found `freenect2.lib`, `freenect2-openni2.lib`, and runtime DLLs `freenect2.dll`, `freenect2-openni2.dll`, `libusb-1.0.dll`, `turbojpeg.dll`, and `glfw3.dll`.
- Added optional CMake target `libfreenect2_device_probe`, gated on explicit include/import-library paths. It copies DLLs only from an explicitly supplied runtime directory and reports live Color+Depth dimensions, formats, status, timestamps, timestamp deltas, and pair rate.
- The probe has not yet been built or run. No hardware/runtime or FaceShift compatibility claim is made.


## 2026-11-29 — Physical Kinect v2 sustained capture (600 paired maps)

- User ran `libfreenect2_device_probe.exe 007406443747 600` against the connected Kinect v2.
- Enumeration found one valid device; open/start and stop/close completed successfully.
- Received 600 paired Color+Depth maps: depth 512x424 `Float`, color 1920x1080 `BGRX`, both 4 Bpp and status 0.
- Summary: 0 nonzero-status pairs, 0 incomplete maps, 0 wait timeouts; elapsed 40.616 s; consumed valid-pair rate 14.77/s.
- Absolute Color/Depth timestamp delta min/mean/max = 179/179.67/180 ticks (~17.9–18.0 ms per libfreenect2 v0.2.0 timestamp documentation).
- Startup emitted one RGB packet-size/sequence mismatch and two depth packet-loss notices. They did not produce invalid frame statuses, incomplete maps, or listener timeouts; nevertheless packet-perfect transport is not established.
- The displayed timestamp of successive sampled pairs advances ~533–534 ticks (~53 ms), not consistent with 14.77/s. The current probe reports only per-pair color-vs-depth delta, not consecutive-frame gaps. Add separate depth/color timestamp-gap distributions and compare wall-clock consumption against sensor timestamp cadence before setting queue/drop policy.
- This confirms sustained live acquisition, not lossless transport, calibrated registration, FaceShift calibration compatibility, plugin load, or tracking.
- Detailed report: `reports/2026-11-29-kinect-v2-sustained-capture.md`.


## 2026-11-29 — Registration diagnostic source added (runtime pending)

- Added `tests/Libfreenect2RegistrationProbe.cpp`, including `libfreenect2/registration.h`, and optional CMake target `libfreenect2_registration_probe`.
- The probe uses factory calibration returned by `device->getIrCameraParams()` and `device->getColorCameraParams()` after successful `start()`, then calls `Registration::apply(color, depth, &undistorted, &registered)` for each paired map.
- Expected API output grid, per libfreenect2 v0.2.0 docs: undistorted depth 512x424 and registered color 512x424 on the depth grid. The probe also counts finite positive depth pixels, invalid depth pixels, nonzero registered-color pixels, reports depth range, and computes a color checksum.
- The input frames are validated against observed runtime modes (512x424 Float and 1920x1080 BGRX/RGBX); the raw listener frames are released only after registration finishes.
- Documentation explicitly cautions that libfreenect2's registration uses a reverse-engineered factory-parameter formula and is not evidence of FaceShift calibration/coordinate compatibility.
- **Not yet compiled or executed** against the user's local SDK/hardware. Do not claim the new target works until user build/runtime output confirms it.


## 2026-11-29 — User runtime validation of libfreenect2 Registration

**Source:** user's PowerShell build/run transcript for `adapter/tests/Libfreenect2RegistrationProbe.cpp` on Windows, Kinect v2 serial `007406443747`.

### Observed execution
- CMake configure completed and generated the Visual Studio project under `adapter/build-libfreenect2-sdk`.
- Target `libfreenect2_registration_probe` compiled and linked successfully with the installed SDK import library.
- Device enumeration found one valid Kinect v2. Open/start, 120 registration iterations, stop/close all completed.
- Processed pairs: 120; listener wait timeouts: 0.
- Input modes: depth 512x424, Float, 4 Bpp; color 1920x1080, BGRX/RGBX, 4 Bpp.
- Output modes: undistorted depth 512x424, Float, 4 Bpp; registered color 512x424, BGRX, 4 Bpp.
- Aggregate valid depth pixels: 23,787,150; invalid depth pixels: 2,263,410. Per-frame means: 198,226.25 valid and 18,861.75 invalid, out of 217,088 pixels.
- Output depth min/max: 508.849 / 4,486.64 mm.
- Aggregate nonzero registered-color pixels: 20,218,591; per-frame mean: ~168,488.26.
- Registered-color checksum: `6460199373183031660`.

### Interpretation / confidence
- **High confidence:** the installed libfreenect2 SDK and physical Kinect successfully execute the factory-parameter `Registration::apply` path and produce populated 512x424 output planes for all 120 processed pairs.
- **Not established:** geometric accuracy against a known target, exact color/depth pixel correspondence, FaceShift's expected intrinsics/extrinsics or coordinate orientation, compatibility with the original Kinect SDK depth `uint16 >> 3` conversion, or production suitability.
- The run logged one RGB packet-size/sequence mismatch and depth packet-loss messages (1 packet and 3 packets in the visible log). These warnings did not prevent 120 output pairs, but they preclude claiming packet-perfect transport.
- The probe output does not include wall-clock elapsed time or consecutive input timestamp-gap distributions; do not infer registration throughput or sensor cadence from this run.

### Next falsification/confirmation work
1. Recover/compare FaceShift's original camera intrinsics, extrinsics, image dimensions, projection convention, and any undistortion/remap settings against the libfreenect2 factory registration parameters.
2. Build a deterministic geometric test (known planar/checkerboard target at measured distance) and inspect registered color/depth alignment, not just nonzero counts/checksum.
3. Extend acquisition telemetry separately to report consecutive Color and Depth timestamp gaps and wall-clock processing rate; keep packet-loss warnings visible.
4. Keep registration as a separate optional stage until calibration compatibility is demonstrated. Do not silently replace raw planes or claim the plugin is ready.

**Implementation status:** diagnostic source compiled and was runtime-tested successfully on the user's machine. No production FaceShift plugin, ABI bridge, FaceShift load, or facial tracking has been implemented/tested by this result.


## 2026-11-29 — Capture probe extended with per-stream timestamp-gap telemetry (runtime pending)

- Updated `adapter/tests/Libfreenect2DeviceProbe.cpp` to track consecutive valid Color timestamps and consecutive valid Depth timestamps independently.
- For each stream, the probe now reports minimum/mean/maximum gap and the 12 most frequent exact gap values. These are separate from the within-pair Color-vs-Depth timestamp delta and wall-clock pair rate.
- Gap subtraction is unsigned 32-bit arithmetic to handle ordinary timestamp wraparound. Statistics cover consecutive valid frames received by the listener; if frames are skipped upstream or between listener deliveries, a gap can span multiple sensor periods. The histogram is diagnostic evidence, not a direct hardware frame-loss counter.
- Updated `adapter/README.md` with the telemetry definition and PowerShell rebuild/run command for a 600-pair repeat.
- **Status:** source/documentation committed; this new version has not yet been compiled or run on the user's machine. The earlier 600-pair capture result remains valid for the old probe but did not include these gap distributions.


## 2026-11-29 — Runtime results: 600-pair per-stream timestamp-gap probe

**Evidence:** complete PowerShell transcript supplied by the user after rebuilding the updated device probe. Device serial: 007406443747.

### Acquisition result
- 600 valid Color+Depth pairs.
- 0 pairs with nonzero frame status.
- 0 incomplete frame maps.
- 0 listener wait timeouts.
- Elapsed wall-clock time: 40.706 s; observed valid-pair delivery rate: 14.74 pairs/s.
- Every sampled frame retained the established formats: Depth 512x424 Float, 4 Bpp; Color 1920x1080 BGRX, 4 Bpp.

### Timing
- Within-pair absolute Color-vs-Depth timestamp delta: min/mean/max = 179 / 179.67 / 180 ticks.
- Color consecutive received-frame timestamp gaps: min/mean/max = 533 / 534.22 / 1067 ticks; n=599. Exact histogram: 533:399, 534:199, 1067:1.
- Depth consecutive received-frame timestamp gaps: min/mean/max = 533 / 534.22 / 1067 ticks; n=599. Exact histogram: 533:399, 534:199, 1067:1.
- With the libfreenect2 v0.2.0 documented approximate 0.1 ms/tick, the common gap is ~53.3–53.4 ms and the single doubled gap is ~106.7 ms.
- First-to-last depth timestamp span: 1,709,508 - 1,389,508 = 320,000 ticks (~32.0 s). This differs from 40.706 s wall-clock duration by ~8.706 s.

### Interpretation and caveats
1. The Color and Depth gap distributions are identical in this listener's paired delivery, while within-pair skew remains tightly bounded at 179–180 ticks. This is strong evidence that the listener is delivering consistently paired streams.
2. The observed common timestamp gap (~53.4 ms) corresponds to ~18.7 delivered pairs/s by device timestamps, whereas wall-clock delivery is 14.74 pairs/s. Do **not** equate either figure with the sensor's native cadence: the probe samples frame maps delivered to its consumer, and listener buffering, upstream frame selection/drop behavior, processing load, or clock-rate assumptions have not been isolated.
3. The ~8.7 s difference between timestamp span and wall time is not itself a measured queue latency. The timestamp clock and steady wall clock have no established common origin; more instrumentation is needed to measure per-frame arrival time and backlog/drain behavior.
4. One RGB parser packet-size/sequence mismatch appeared at startup. No depth packet-loss warning appeared in this run. Absence of parser warnings does not prove lossless USB transport.
5. A single 1067-tick gap is approximately twice the common gap; it is consistent with one skipped delivery interval, but does not identify where or why it occurred.

### Recommended next diagnostic
- Add host steady-clock arrival timestamps immediately after each successful waitForNewFrame, then report inter-arrival min/mean/max and compare host-time and device-time spans over the same sample.
- If possible, record listener queue depth or perform a controlled consumer-speed experiment (normal processing vs deliberate brief sleeps) to distinguish upstream cadence from consumer/backlog effects.
- Keep Color/Depth within-pair delta and independent per-stream gaps as separate metrics.
- Do not adjust synchronization thresholds or claim sensor frame loss from these statistics alone.

Detailed human-readable report: reports/2026-11-29-kinect-v2-timestamp-gaps.md.


## 2026-11-29 — Host-arrival timing instrumentation

**Source:** `adapter/tests/Libfreenect2DeviceProbe.cpp`, `HostArrivalStats` and the successful `SyncMultiFrameListener::waitForNewFrame` path.

- Added a `steady_clock` timestamp immediately after each successful paired listener wait. This is deliberately captured before frame lookup, validation, printing, or `listener.release`, so it approximates the time at which the paired map becomes available to this consumer.
- Added host arrival span and min/mean/max pair inter-arrival reporting. Existing Color and Depth device timestamp histograms and within-pair delta remain independent and unchanged.
- **Confidence:** source-level instrumentation is present. **Not yet confirmed:** Windows compilation, runtime values, and whether the prior 8.7-second difference is due to listener delivery, processing, or timestamp semantics.
- **Measurement boundary:** host arrival is not USB packet arrival or sensor exposure time. It also cannot by itself reveal how many frames were queued or dropped internally.
- **Next falsification step:** compile the target and run 600 pairs. Compare host arrival span/rate with the device timestamp span and the prior 40.706-second wall-clock duration. Preserve parser warnings; do not infer exact frame loss from the current telemetry.
\n\n## 2026-11-29 — Timestamp scale correction from host-clock correlation\n\n**New user measurement:** 600 paired maps, 40.681 s total elapsed, 40,000.20 ms between first and last successful listener returns, host inter-arrival mean 66.78 ms (599 intervals), device timestamp gap mean 534.22 ticks for both Color and Depth. Pair skew remained 179–180 ticks.\n\nThe v0.2.0 `frame_listener.hpp` comment says `roughly or exactly 0.1 millisecond`, but it must not be treated as an exact scale. Current upstream libfreenect2 documentation specifies 0.125 ms/tick and typical increments of ~533 ticks at 15 Hz. This scale independently matches the user's data: 534.22 × 0.125 ms = 66.7775 ms; 320,000 ticks × 0.125 ms = 40,000 ms.\n\n**Correction to earlier analysis:** the previously reported ~8.7 s difference (320,000 ticks interpreted as 0.1 ms versus 40.7 s wall time) was caused by applying an imprecise header comment as an exact conversion. It is not evidence of listener queue latency. The measured host arrival cadence and device timestamp cadence agree at about 15 pairs/s. The one 1067-tick gap seen in the prior run is still an isolated gap in the frames received by the listener; this alone does not prove an exact sensor-frame drop count.\n\nKeep all synchronizer thresholds in raw ticks; do not hardcode a millisecond conversion into the adapter. For human-readable reports, use 0.125 ms/tick as the empirically corroborated scale and disclose that the installed v0.2.0 header comment is less precise.\n\n**Next engineering task:** resume reconstruction of `FUN_18050fb20` and compare its coordinate/calibration contract against libfreenect2 `Registration`. No further host-arrival probe is currently required.\n

## 2026-11-29 — Geometry bridge checkpoint (repository/source audit)

Branch: `work/2026-11-29-remap-sync`. Sources directly fetched from this branch: `adapter/FaceShiftPlaneConverter.hpp`, `adapter/FaceShiftRgbdPlanes.hpp`, `adapter/FaceShiftBilinearMapEntry.hpp`, `adapter/CMakeLists.txt`, `adapter/tests/FaceShiftPlaneConverterTests.cpp`, `adapter/tests/FaceShiftRgbdPlanesTests.cpp`, and `adapter/tests/Libfreenect2RegistrationProbe.cpp`.

### Source facts
- `FaceShiftPlaneConverter.hpp` converts Kinect v2 float depth (millimetres) into a tightly packed float plane and normalizes non-finite/non-positive values to 0. It reverses each row horizontally.
- The same converter accepts BGRX32 or RGBX32, drops the fourth byte, emits RGB24, and reverses each row horizontally.
- `FaceShiftRgbdPlanes.hpp` is deliberately format-only: it converts the paired planes transactionally and preserves their independent dimensions. It does not register, resize, or geometrically align them.
- `BilinearMapEntry` models an 8-byte record: signed 16-bit source x/y followed by four 8-bit bilinear weights. Its comment correctly limits the claim to recovered storage layout; it does not implement camera projection or prove that all Kinect paths use the map.
- CMake currently defines four host-side unit-test targets and optional SDK compile, device-capture, and registration probes. The registration probe uses libfreenect2 factory camera parameters and outputs undistorted depth plus color registered onto the 512x424 depth grid.
- The converter tests verify row mirroring, channel order, stride handling, invalid depth normalization and transactional conversion. The pair tests explicitly verify that differing depth/color dimensions remain unchanged. These tests do not validate calibration or geometric correspondence.

### Engineering interpretation / guardrails
- Horizontal mirroring is encoded in both color and depth conversion based on the recovered legacy frame-builder behavior. Keep it isolated and covered by tests; do not add a second mirror in any future geometry stage.
- Do not feed 1920x1080 raw color and 512x424 depth as if they were pixel-aligned. Do not resize either plane to 640x480 as a substitute for calibration.
- libfreenect2 Registration has been run successfully on hardware (120/120 pairs in the recorded probe), but this proves API/runtime execution only, not equivalence to the original Kinect v1 depth-to-color mapping.
- The original v1 mapping function's virtual call at interface offset +0x60 remains unresolved at the target/prototype level. The old function's depth*8 argument is a strong packed-NUI-depth interpretation, not a v2 conversion recipe.

### Status
- Repository source audit completed; no adapter source behavior changed in this checkpoint.
- No build or runtime test was run during this documentation-only audit.
- No FaceShift Qt plugin ABI/load, FaceShift enumeration, frame delivery, or tracking pass is confirmed.

### Next falsifiable milestone
Build a reproducible geometric-validation input set: capture synchronized raw color/depth and Registration outputs while a checkerboard or planar target is held at a measured distance and several image positions. Record camera parameters, timestamps, orientation, target corner coordinates, and expected reprojection error. Compare the native depth-to-color mapping direction against libfreenect2's color-on-depth-grid output before choosing the FaceShift frame dimensions or wiring registration into the adapter.


## 2026-11-29 — Resolve the original Kinect v1 mapper virtual method (+0x60)

Source inspected directly: `coso.pseudo.part-047`, `FUN_18050fb20` at `0x18050fb20`, especially the virtual call in its per-point loop.

### Identification
- The call is made through the sensor/device interface vtable at byte offset `+0x60` (x64 pointer slot 12).
- Microsoft Kinect for Windows SDK 1.8 documentation lists `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution` as the method that maps a depth-space pixel to a color-space pixel. Its parameter contract is: color resolution, depth resolution, optional image-view area, depth X, depth Y, packed depth value, output color X, output color Y.
- An independent binding declaration exposes the same method at vtable method index 12 and lists the same parameter order. Together with the binary's `+0x60` call offset, this is a high-confidence identification of the virtual target as `INuiSensor::NuiImageGetColorPixelCoordinatesFromDepthPixelAtResolution`.
- References consulted: Microsoft Learn, `INuiSensor Interface` (https://learn.microsoft.com/en-us/previous-versions/windows/kinect-1.8/hh855326(v=ieb.10)); method signature listing (https://fossies.org/linux/fpcbuild/fpcsrc/packages/winunits-base/src/libkinect10.pp).

### Call-site argument evidence
- The decompiler explicitly displays the first two method arguments as helper fields at offsets `+0x2c` and `+0x28), followed by `0`. Given the SDK signature, these are respectively the color-resolution selector and depth-resolution selector; the null is the optional image-view-area pointer.
- Before the indirect call, the code rounds the generated point's X and Y coordinates into `local_258` and `local_250`, and constructs `local_248` as the depth value shifted left by 3. This is consistent with the SDK's `lDepthX`, `lDepthY`, and packed `USHORT usDepthValue` inputs.
- The decompiler prepares two output LONG locations (`local_228` and `local_200`) via local pointer slots `local_238` and `local_240`. This uncertainty was resolved by the V19 Listing: the first output argument pColorX points to `[RSP+0x78]`; the second pColorY points to `[RSP+0x50]`. See the V19 ABI section below.
- The original selectors are both set to 2 in `FUN_18050b880`; selector 2 maps to 640x480. Here the first selector `+0x2c` is color resolution and `+0x28` is depth resolution by the SDK method signature.

### Interpretation and limits
- This resolves the *identity and semantic direction* of the legacy mapping operation: Kinect v1 depth pixel + packed depth → Kinect v1 color pixel coordinates. It does not make the Kinect v1 API usable with Kinect v2 data.
- The `depth << 3` argument remains specific to the packed Kinect v1 NUI depth representation. Never reproduce it for libfreenect2 float-millimetre depth.
- The call's HRESULT-style result is checked with `if (-1 < iVar8)`; only successful mappings proceed into the following coordinate/transform accumulation path.
- This confirms the old plugin uses per-point depth-to-color mapping, not merely a generic resize. It does not yet establish that libfreenect2's color-on-depth-grid Registration is pixel-equivalent.

### Next falsification/confirmation step
The V19 Listing resolved the outgoing registers, stack slots and output pointer order. Remaining work is to trace the startup calibration result into subsequent frame processing, then validate Kinect v2 geometry independently. Do not alter adapter geometry until measured evidence supports it.

### Work performed
Documentation/reverse-engineering only. No source code changed, no build/test run, and no FaceShift integration claim.


## 2026-11-29 — Distinguish FaceShift lens-remap tables from depth-to-color mapping

Sources inspected: `coso.pseudo.part-048`, `FUN_18051b5b0` (`0x18051b5b0`), `FUN_180526a80` (`0x180526a80`), `FUN_180526df0` (`0x180526df0`), `FUN_180526b40` (`0x180526b40`), `FUN_180523c70` (`0x180523c70`), `FUN_180525d90` (`0x180525d90`), `FUN_180523ce0` (`0x180523ce0`), and `FUN_180525d50` (`0x180525d50`).

### Pipeline recovered
- `FUN_18051b5b0` updates three separate camera-parameter remap images per frame slot (slot stride `0x210`), stored at offsets `+0x1a0`, `+0x1c0`, and `+0x1e0` from the per-slot base. Each is generated by `FUN_180526a80` using a distinct `CameraParameters<float>` object and a scale value returned by `FUN_180521bb0`.
- `FUN_180526a80` creates a temporary two-dimensional float coordinate map with `FUN_180526df0`, then converts that coordinate map to 8-byte bilinear entries with `FUN_180526b40`. The latter receives the source image width and height as its final two parameters.
- `FUN_180526df0` iterates every pixel of the destination map, constructs pixel-center coordinates, and calls `FUN_180523c70` to transform each coordinate into a floating-point source coordinate.
- `FUN_180525d90` normalizes pixel coordinates using focal lengths and principal-point offsets.
- `FUN_180523ce0` applies a radial/tangential distortion model (the formula uses radial powers and cross-axis terms, consistent with radial coefficients plus tangential terms; coefficient labels/order still require the CameraParameters field definition).
- `FUN_180525d50` projects the distorted normalized coordinate back into pixel coordinates using focal lengths and principal point.
- `FUN_180526b40` clamps the source top-left integer coordinate to `[0,width-2]` and `[0,height-2]`, computes fractional offsets, generates four bilinear weights, and balances the rounded 8-bit coefficients to a total of 128 (`0x80`), as corrected in the 2026-11-29 normalization addendum below.
- This is a camera-model lens-distortion/remap-table pipeline. It is **not** the Kinect v1 depth-pixel→color-pixel mapper identified at `FUN_18050fb20` +0x60. Keep these two geometries separate.

### Bilinear entry layout confirmed
- `+0`: clamped source x0 (int16)
- `+2`: clamped source y0 (int16)
- `+4`: top-left weight
- `+5`: top-right weight
- `+6`: bottom-left weight
- `+7`: bottom-right weight
- The formulas show weights are derived from the fractional source coordinate and a scale constant; their exact constant symbols are not yet resolved from the global data export. The balancing logic confirms a total of 128 (`0x80`) after quantization; this corrects the earlier 255 wording.
- This confirms the storage layout in `adapter/FaceShiftBilinearMapEntry.hpp`, while narrowing its semantic role to per-camera lens remapping/undistortion.

### Remaining uncertainty
- The three remap slots likely correspond to RGB, depth and IR camera paths, consistent with the generic FaceShift sensor's three image streams, but exact slot-to-stream identity should be tied to the settings/consumer code before assigning names.
- Exact constants behind `DAT_1805ce9c0`, `DAT_1805cbb40`, and `DAT_1805cbb30` were not resolved here.
- This pipeline does not replace or answer the v1 depth-to-color mapper call's trailing argument/output order.

### Next test
Trace consumers of the three per-slot map buffers and the `FUN_18051a3a0` image-processing path to prove which stream uses each map. Then locate the global constant data and record exact weight scaling/rounding. Keep all three maps distinct from the v1 depth-to-color mapping and from v2 Registration.


## 2026-11-29 — Corrected bilinear-weight normalization

Source re-inspected: `coso.pseudo.part-048`, complete pseudocode for `FUN_180526b40` at `0x180526b40`.

### Directly observed behavior
- Each destination map pixel stores a clamped source top-left coordinate `(x0,y0)` as two signed 16-bit values, followed by four unsigned 8-bit bilinear coefficients.
- The four coefficients are calculated in this order:
  - `+4`: `(1-fy) * (1-fx)` (top-left)
  - `+5`: `(1-fy) * fx` (top-right)
  - `+6`: `fy * (1-fx)` (bottom-left)
  - `+7`: `fy * fx` (bottom-right)
- After initial quantization, the code computes `(wTL - 0x80) + wTR + wBL + wBR`. It increments or decrements non-saturated coefficients until that residual reaches zero. Therefore the intended post-correction invariant is **sum(weights) = 0x80 = 128**, not 255.
- The earlier 255 statement in this log and geometry notes was incorrect and is superseded by this direct arithmetic evidence.

### Constants and limits
- The source uses `DAT_1805ce9c0` as the weight scale, `DAT_1805cbb40` as the fractional clamp (also used in camera math), and `DAT_1805cbb30` as the initial quantization offset.
- Their exact bit patterns/float values are not established by the currently inspected pseudocode. Do not label them 128.0 / 1.0 / 0.5 until the Ghidra data listing confirms those values.
- The correction loop establishes a target sum of 128 independently of the unresolved scale and offset constants. Saturation edge cases should be tested against the original binary before writing a clone.

### Work performed
Reverse-engineering and documentation correction only. No adapter behavior changed, no build/test run, and no FaceShift integration claim.


## 2026-11-29 — Recover resolution modes and mapper output storage

Source: complete pseudocode for `FUN_18050fb20` from `coso.pseudo.part-047`.

### Resolution selectors
The function reads:
- `param_1[0x54] + 0x28` as the color-resolution selector.
- `param_1[0x54] + 0x2c` as the depth-resolution selector.

Both selectors use the same explicit table:
| Selector | Width | Height |
|---:|---:|---:|
| 0 | 80 | 60 |
| 1 | 320 | 240 |
| 2 | 640 | 480 |
| 3 | 1280 | 960 |
| other | 0 | 0 |

The width/height values are separately stored for the color and depth sides. This extends the earlier observation that selector 2 means 640x480.

### Mapper outputs — current confidence
Immediately before the virtual call, the decompiler shows:
- `local_238 = local_228`
- `local_240 = local_200`

The SDK method signature orders its final output arguments as `pColorX`, then `pColorY`. The V19 Listing confirms pColorX points to `[RSP+0x78]` and pColorY points to `[RSP+0x50]`; do not infer the mapping from local variable names alone.

### Still open
- Trace the post-call calibration result and the frame-processing consumer; the V19 Listing has already confirmed the call ABI and output pointer order.
- Trace the success branch after the mapper call. It uses returned values in subsequent coordinate/transform calculations, but exact clipping, output convention and final coordinate dimensions are not yet established.
- The function's switch proves selectable source dimensions, not which resolution the deployed configuration used at runtime.

### Work performed
Source pseudocode analysis and documentation only. No build, test, hardware capture or adapter behavior change.


## 2026-11-29 — V19 Listing closes the Kinect v1 mapper call ABI

New primary evidence: `analysis/v19.txt` on `main`, blob SHA `77aafe61ab0eb180c8c05454632c804a2786aec0`, generated by commit `1a305b5c6d53fc7604caf338e8d7297857969e6f`. The export includes actual x64 instructions for `FUN_18050fb20`, especially `0x180510470–0x180510509`.

### Confirmed Windows x64 call layout at 0x180510504
- `RCX = R10`: `INuiSensor*` / interface `this`.
- `RDX = *(DWORD*)(config + 0x2c)`: color resolution selector.
- `R8D = *(DWORD*)(config + 0x28)`: depth resolution selector.
- `R9D = 0`: null `NUI_IMAGE_VIEW_AREA*`.
- `[RSP+0x20]`: rounded depth X.
- `[RSP+0x28]`: rounded depth Y.
- `[RSP+0x30]`: rounded depth sample shifted left by 3 (16-bit store).
- `[RSP+0x38]`: pointer to output `colorX`, address `[RSP+0x78]`.
- `[RSP+0x40]`: pointer to output `colorY`, address `[RSP+0x50]`.
- The indirect call is `CALL qword ptr [RAX + 0x60]`; `TEST EAX,EAX; JS ...` skips the success path for negative HRESULT.

The point record floats are rounded sign-aware: the float at `[R14-0x8]` becomes depth X, `[R14-0x4]` becomes depth Y, and `[R14]` becomes packed depth before shifting its low 16 bits left by 3. The rounding uses global `DAT_1805cbb30`; its exact value remains to be read from Ghidra data.

### Correct selector association
- Helper `+0x28` = depth resolution selector.
- Helper `+0x2c` = color resolution selector.
- The method call places color selector in RDX and depth selector in R8, matching the SDK method signature. This supersedes the reversed selector association accidentally written in an earlier note in this session.

Both selector tables are 0→80x60, 1→320x240, 2→640x480, 3→1280x960. Initialization value 2 therefore selects 640x480 for both streams.

### Confirmed post-call horizontal coordinate convention
On successful HRESULT:
- Depth X is used as `depthWidth - 1 - depthX`; depth Y has no corresponding Y inversion in this visible step.
- Returned color X is used as `colorWidth - 1 - colorX`; returned color Y is used directly.
- The resulting coordinates then pass through a 3x3 inverse-camera transform (`FUN_1805128f0`) and additional vector/matrix helpers (`FUN_18050b190`, `FUN_180511fb0`, `FUN_1805112a0`). This is not merely a direct coordinate copy or resize.
- This proves horizontal X mirroring at this point in the legacy path, but not the final output convention after all subsequent transforms.

### Status
Method identity, vtable offset, register arguments, stack arguments, output pointer destinations, selector roles and visible horizontal X convention are now recovered from actual Listing. Remaining geometry work: identify runtime-selected resolutions, finish tracing the post-call transform/output consumer and validate libfreenect2 geometry with measured targets. No adapter code or runtime behavior changed.


## 2026-11-29 — V19 evidence snapshot and V20 transform exporter

- Copied the exact `analysis/v19.txt` Listing snapshot from `main` into this work branch so the ABI evidence is available without merging the heavily diverged branches. Snapshot content SHA: `77aafe61ab0eb180c8c05454632c804a2786aec0`.
- Added `analysis/ExportKinectMapperTransformV20.java`. It is a focused Ghidra exporter for the mapper success path, matrix/vector transform helpers, downstream output functions, generic RGB-D consumer, the three camera-remap builder chain, xrefs, and raw bytes for the unresolved global constants.
- V20 has been committed but has **not** been run in Ghidra. Its output is expected at `analysis/v20.txt` after the user runs it and saves the script output. No compilation, CTest, hardware test or adapter behavior change was performed in this batch.


## 2026-11-29 — Mapper call is a flag-gated calibration routine, not the per-frame registration path

Source: `FUN_180510d40` and `FUN_18050fb20` pseudocode in `coso.pseudo.part-047`, plus the V19 Listing snapshot `analysis/v19.txt`.

### Trigger and lifecycle
- `FUN_180510d40` checks byte `[param_1 + 0x2a0 + 0x64]`. Only when this byte is nonzero does it call `FUN_18050fb20(param_1)`.
- At the end of `FUN_18050fb20`, the code clears that same byte at `[param_1[0x54] + 0x64]`.
- After the conditional calibration call, `FUN_180510d40` continues into `FUN_180510990` frame-pair synchronization, RGB/depth plane conversion and `FUN_18051a3a0` generic frame processing.
- This is strong evidence that `FUN_18050fb20` is a flag-gated calibration/update operation, not the normal per-pixel registration stage executed for every incoming frame. The exact producer/meaning of the flag is still open.

### Calibration sample construction
- `FUN_18050fb20` creates a grid by iterating both grid indices from -2 through +2 (5×5 positions).
- At each grid position it appends synthetic 3D points at four fixed depths: 600, 800, 1000 and 1200 (float constants `0x44160000`, `0x44480000`, `0x447a0000`, `0x44960000`). This yields up to 100 calibration points before mapper success filtering.
- For each point it calls the Kinect v1 depth-to-color mapper to obtain a color-pixel correspondence, applies the inverse 3×3 camera matrix (`FUN_1805128f0`) and vector transforms (`FUN_18050b190`, `FUN_180511fb0`), then collects point/correspondence arrays.
- It calls `FUN_18050f1f0` with calibration flag mask `0x305`. That routine constructs `fs::SensorCalibration`, configures its parameter set, computes residuals and invokes `FUN_180507fd0` with `0xfa` as an argument. The precise meaning of the solver argument remains unresolved.

### Architecture consequence
Do not port the legacy +0x60 mapper as if it were the normal Kinect v2 image registration algorithm. It is used inside a conditional calibration workflow. For Kinect v2, first determine whether FaceShift requests this calibration path and what calibration object/parameters the generic frame pipeline actually consumes. libfreenect2 factory registration remains a separate v2 geometric stage and must be validated independently.

### Work performed
Pseudocode cross-function analysis and documentation only. No adapter behavior, build, test or hardware capture changed.


## 2026-11-29 — Calibration flag producer identified: sensor startup

Additional source: `FUN_18050f000` in `coso.pseudo.part-047`.

- `FUN_18050f000` performs Kinect v1 initialization/stream setup. After both stream-open calls succeed, it initializes the calibration helper state and writes byte `[param_1+0x2a0+0x64] = 1`.
- `FUN_180510d40` checks this byte before normal frame-pair processing and invokes `FUN_18050fb20` when it is set.
- `FUN_18050fb20` clears the same byte at its exit.

This resolves the flag producer and strongly identifies the mapper/calibration path as a one-shot startup calibration after sensor initialization, rather than an externally requested or per-frame registration step. It may run again after a subsequent sensor reinitialization. Calibration-result storage/consumption still needs tracing.


V20 exporter scope was expanded to include the startup flag producer (`FUN_18050f000`), `SensorCalibration` setup/solver helpers, depth/color `Image<T,C>` construction and plane installation (`FUN_180509460`, `FUN_180509370`, `FUN_180524190`, `FUN_180525a80`), camera-parameter extraction/copy helpers, and the `FrameCombiner` queue path (`FUN_180522f80`, `FUN_180522e80`). This is still an unexecuted exporter; no V20 output exists yet.


## 2026-11-29 — V20 confirms the legacy RGB-D plane conversion in the normal frame path

Source: `analysis/v20.txt`, especially the complete Listing range for `FUN_180510d40` (addresses `0x180510d40–0x1805111c6`). This is machine-code evidence, not a decompiler-only interpretation.

### Normal frame path and ordering
- `FUN_180510d40` checks the one-shot startup calibration flag at helper offset `+0x64`; if set, it calls `FUN_18050fb20`. It then calls `FUN_180510990` to obtain/pair the streams before constructing image planes.
- Depth image construction uses `FUN_180509460`, then fills the FaceShift float plane and installs it with `FUN_180524190`.
- Color image construction uses `FUN_180509370`, fills the FaceShift 3-channel plane and installs it with `FUN_180525a80`.
- It then calls `FUN_18051a3a0` with mode/flags argument `3`. Thus the two image planes are handed to the generic FaceShift frame consumer after conversion.

### Depth plane conversion (machine-code observations)
- Source base is loaded from helper `+0x30`; row width/height are read from the depth stream descriptor at `+0x98` and `+0x9c`.
- Each source sample is read as an unsigned 16-bit value, shifted right by 3 (`SHR AX,0x3`), converted to float, and stored in the destination float plane.
- Destination horizontal index is computed as `width - 1 - x`; each row is therefore mirrored horizontally.
- This matches the Kinect v1 packed NUI depth convention: low three player-index bits are discarded and the remaining depth quantity is preserved. It is not a Kinect v2 conversion rule; the existing libfreenect2 adapter receives Float depth in millimetres and must not shift it.

### Color plane conversion (machine-code observations)
- Source base is loaded from helper `+0x38`; color width/height are read from the color stream descriptor at `+0x10` and `+0x14`.
- The loop reads four bytes per source pixel, writes source byte 2 to destination channel 0, byte 1 to channel 1, and byte 0 to channel 2. The fourth byte is ignored. This is a 4-channel BGRX/BGRA-like input to 3-channel RGB output conversion.
- Destination horizontal index is `width - 1 - x`; color is also mirrored horizontally.
- The depth and color dimensions are read independently from their respective stream descriptors. This function does not resize either plane to the other's dimensions and does not invoke the Kinect v1 depth-to-color mapper for each pixel.

### Geometry implication and remaining uncertainty
- The confirmed normal frame path performs independent per-plane conversion and horizontal mirroring before calling `FUN_18051a3a0`. The one-shot `FUN_18050fb20` calibration operation occurs earlier when the startup flag is set.
- This does **not** yet prove that no calibration/lens correction is applied inside `FUN_18051a3a0` or a downstream consumer. Trace that consumer and the three lens-remap map consumers before deciding whether raw independently sized planes are the final runtime contract.
- V20's exported `FUN_18051a3a0`/remap content is incomplete in the saved output (only selected large Listing bodies are visible despite the exporter reporting 34 unique functions). Use a narrower follow-up export rather than inferring absent behavior.

### Porting consequence
The current adapter's Float-mm depth handling and RGB24 conversion are directionally compatible with the observed output *types*, but exact source units, pixel mirroring and camera processing must be checked at the FaceShift consumer boundary. Do not apply the legacy `>>3` operation to libfreenect2 Float depth. Ensure each plane is mirrored exactly once, and preserve independent source dimensions until downstream requirements are proven.

Work performed: V20 Listing inspection and documentation only. No adapter code, build, tests or physical-device capture changed.


V21 follow-up prepared: `analysis/ExportFaceShiftFrameConsumerV21.java`. Unlike the broad V20 listing exporter, it requests decompilation for `FUN_18051a3a0`, startup calibration/parameter helpers, the three-map builder and projection/remap functions; it also exports xrefs and a focused Listing for the frame consumer. V21 has been committed but not run. Its purpose is to resolve whether calibration state and per-camera lens-remap maps affect normal frames after `FUN_180510d40` installs the independent RGB/depth planes.


## 2026-11-29 — V21: three lens-remap tables are consumed in the normal frame path

Source: `analysis/V21.txt` (blob `9259dfc63f995dd4e355d7a952d118ddd3eefd2b`), focused Ghidra decompilation and Listing. This is reverse-engineering evidence only; no adapter source, build, test or device capture changed.

### Confirmed map generation
- `FUN_18051b5b0` builds three separate maps for the active frame slot. Their storage offsets are `+0x1a0`, `+0x1c0` and `+0x1e0`, with per-slot stride `0x210`.
- The three builders receive distinct CameraParameters objects rooted at `param_1+0x90`, `param_1+0xd0` and `param_1+0x110`. Their exact semantic stream identity is not yet established.
- Each map is generated through `FUN_180526a80` → `FUN_180526df0` → `FUN_180526b40`. `FUN_180526df0` iterates the destination map dimensions, evaluates a coordinate for each destination pixel through `FUN_180523c70`, and stores a pair of float source coordinates. `FUN_180523c70` performs camera normalization, distortion and reprojection via `FUN_180525d90`, `FUN_180523ce0` and `FUN_180525d50`.
- `FUN_180526b40` clamps the integer source base to the valid 2x2 neighborhood, stores x/y as int16 and quantizes four bilinear coefficients. Its correction logic balances the coefficient total to `0x80` (128), not 255.

### Confirmed normal-frame consumption
- The Listing for `FUN_18051a3a0` loads the active slot's three maps and passes them to three distinct processing routines: map `+0x1a0` to `FUN_180514de0`, map `+0x1e0` to `FUN_180515030`, and map `+0x1c0` to `FUN_180515280`.
- The same branches load camera parameters from `param_1+0x90`, `param_1+0x110` and `param_1+0xd0` respectively. This proves the lens-remap maps are not dead startup metadata: they are passed into the normal frame consumer.
- The Listing also shows three calls to `FUN_180524f90` with distinct camera-parameter structures, but the exact role of those calls and the three stream identities require decompilation of their callees and surrounding frame-consumer code.

### Boundaries and unresolved questions
- Do not identify the three maps as RGB/depth/IR yet. Their exact stream identity, pixel formats and consumer semantics are not resolved by V21.
- Do not conflate these camera lens-distortion remaps with the Kinect v1 depth-to-color mapper in `FUN_18050fb20` or with libfreenect2 Registration.
- V21 does not establish where the `fs::SensorCalibration` solver output is stored or whether it modifies the CameraParameters used by these maps.
- The frame consumer was exported as a Listing, not a complete decompilation suitable for reconstructing all control/data flow. V22 should decompile `FUN_180514de0`, `FUN_180515030`, `FUN_180515280`, `FUN_180524f90`, and the relevant calibration state accessors, and include the full decompilation of `FUN_18051a3a0` if Ghidra can provide it.

Porting consequence: the current adapter's RGB24 and Float-mm planes are only the input-plane conversion layer. The FaceShift path applies additional camera-specific remapping in its normal frame consumer, so a geometry-equivalent adapter must either reproduce the appropriate per-camera remap or prove that Kinect v2 Registration plus the selected output grid replaces it. No such equivalence is established yet.


V22 exporter prepared and committed: `analysis/ExportFaceShiftFrameConsumerV22.java` (commit `364541163322937625a1bac46b3a310fea4c6e90`). It targets the three remap consumers, shared geometry helper, full `FUN_18051a3a0` decompilation/Listing, and calibration/CameraParameters helpers. Script is prepared but not yet executed.
