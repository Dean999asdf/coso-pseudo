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


## 2026-11-29 — Camera remap generation and lookup-table packing traced one layer deeper

Source: `coso.pseudo.part-048`, SHA `b070e0bbbae7efb7aec7b00bb2ff3249750af92d`; directly inspected `FUN_180526a80`, `FUN_180526df0`, `FUN_1805270c0`, `FUN_180523c70`, `FUN_180523ce0`, and `FUN_180526b40`, plus the complete body of `FUN_18051b5b0`.

- `FUN_180526a80` is a concrete remap-map builder: it creates a temporary coordinate map with `FUN_180526df0`, then converts/packs it with `FUN_180526b40` using the source camera dimensions.
- `FUN_180526df0` copies the source float CameraParameters, applies the requested output scale through `FUN_1805266c0`, allocates an output map at the scaled dimensions, and visits every output pixel. It supplies explicit +0.5 and -0.5 pixel-center terms and the scale to `FUN_1805270c0`, then maps the resulting coordinate through `FUN_180523c70` using the original camera parameters. Thus the generated map is camera-aware and maps each output pixel back through the original projection/distortion model; it is not a plain width/height resize.
- `FUN_180523c70` composes float-camera inverse pixel mapping (`FUN_180525d90`), nonlinear projection/distortion (`FUN_180523ce0`), and forward pixel mapping (`FUN_180525d50`). `FUN_180523ce0` uses radial polynomial and tangential/cross terms. This confirms the remap's geometry depends on the original calibration object.
- `FUN_180526b40` converts each float coordinate into a packed interpolation representation: clamped integer source x/y are stored as 16-bit values, and four fractional interpolation weights are quantized into four byte fields. Exact downstream consumer/API identity is not yet proven; describe this as a packed 2x2 interpolation map, not as a confirmed OpenCV ABI.
- `FUN_18051b5b0` contains three separately gated remap-generation paths per camera record (record stride 0x210). They write map-related state at record offsets +0x1a0, +0x1c0, and +0x1e0, using three sensor parameter groups at +0x90, +0xd0, and +0x110. The flags derive from bits 0, 1, and 2 of its mask argument. The stream/semantic identity of these three map families is not established; do not label them RGB/depth/IR without further cross-reference.
- The available pseudocode export contains the function body but no caller/XREF for `FUN_18051b5b0`; therefore its exact place in the MS Kinect deferred setup path is still unproven. The function is evidence of FaceShift's camera-map update mechanism, not proof that a particular generated map is consumed by `FUN_180510d40`.
- Integration implication: use libfreenect2 registration as the Kinect v2 geometric source, then reproduce the required FaceShift output-map/resampling convention only after the specific camera record and map consumer are identified. Do not wire the packed map into the plugin based on layout resemblance alone.
- No plugin source implementation, SDK/MSVC build, FaceShift load, or hardware test was performed. Overall estimate remains ~55%.


## 2026-11-29 — libfreenect2 v0.2.0 frame contract verified against tagged source

External source checked at the exact `v0.2.0` tag:
- `include/libfreenect2/frame_listener.hpp`: https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/include/libfreenect2/frame_listener.hpp
- `src/cpu_depth_packet_processor.cpp`: https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/cpu_depth_packet_processor.cpp
- `src/turbo_jpeg_rgb_packet_processor.cpp`: https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/turbo_jpeg_rgb_packet_processor.cpp
- `src/frame_listener_impl.cpp`: https://github.com/OpenKinect/libfreenect2/blob/v0.2.0/src/frame_listener_impl.cpp

Findings:
- The public `Frame` has `size_t width/height/bytes_per_pixel`, `unsigned char* data`, `uint32_t timestamp`, `uint32_t sequence`, `status`, and `format`; it exposes no row-stride member. Its timestamp unit is documented as roughly/exactly 0.1 ms per tick.
- `Frame::Depth` is documented as 512x424 float millimetres. Non-positive, NaN, and infinity depth values are documented as invalid/missing. `Frame::Color` is 1920x1080 BGRX or RGBX.
- `FrameListener::onNewFrame` returns true only when the listener takes ownership; returning false leaves reuse/deletion to libfreenect2. The adapter's copy-then-return-false ownership model matches this contract.
- The v0.2.0 CPU depth processor constructs row-major `Mat<float>` output over `depth_frame->data`; its matrix uses `x_step = sizeof(ScalarT)` and `y_step = width * x_step`. The depth output is 512x424, tightly packed in this CPU path.
- The TurboJPEG RGB processor creates a 1920x1080 BGRX Frame and decompresses with explicit pitch `1920 * tjPixelSize[TJPF_BGRX]`; this color path is also tightly packed. This does not establish pitch behavior for VAAPI/Tegra/other optional backends.
- This confirms the current listener's format/timestamp assumptions for the v0.2.0 CPU-depth + TurboJPEG-color path, including direct float-mm depth input. It does not remove the need to test the exact installed build/backend and real callback behavior.
- No adapter source was changed, no target SDK/MSVC build was performed, and no hardware/FaceShift test was performed. Overall estimate remains ~55%.


## 2026-11-29 — Added ABI-independent RGB-D conversion stage and host smoke tests

Files added on research branch:
- `adapter/FaceShiftPlaneConverter.hpp`
- `adapter/tests/FaceShiftPlaneConverterTests.cpp`

Implementation:
- Added a conversion from the synchronizer's owned `DepthF32` plane into a tightly packed `float` millimetre plane. It preserves dimensions/timestamp and normalizes non-positive, NaN, and infinite samples to 0.0f.
- Added BGRX32 and RGBX32 to RGB24 conversion. BGRX writes source channels [2,1,0] to RGB; RGBX preserves [0,1,2]. The unused fourth byte is discarded, not interpreted as alpha.
- Both converters validate layout, bytes-per-pixel, row stride, payload span, and size arithmetic before reading. They support padded source rows and produce tightly packed outputs.
- Added tests for padded rows, float-mm preservation, invalid depth normalization, BGRX/RGBX channel ordering, unused fourth-byte handling, truncated payload rejection, and unsupported layouts.
- Host compile/test: `g++ -std=c++17 -Wall -Wextra -Werror -fsanitize=address,undefined` passed using a local test shim with the repository's exact `OwnedPlane` / `PixelLayout` field contract. This is a logic/syntax smoke test, not yet a build against the unmodified repository header, libfreenect2 SDK, MSVC, or FaceShift.
- The converter is not yet wired into `Libfreenect2FrameListener` or a FaceShift frame/accessor producer. Color RGB ordering is based on the original producer's observed [2,1,0] copy and remains subject to confirmation against a known-good original frame/consumer.
- No original binary or Release V1.0 was modified. Overall planning estimate remains ~55%; no FaceShift ABI/build/load/runtime milestone has changed.


## 2026-11-29 — Plugin QObject / SensorPlugin subobject layout recovered from constructor and qt_metacast

Source: coso.pseudo.part-047, SHA b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd; inspected FUN_1804fef70 (constructor), FUN_180513390 (qt_metacast implementation), FUN_180513440 (SensorPlugin base construction), FUN_180513500 (base destruction), and FUN_180513590.

Confirmed facts:
- FUN_1804fef70(QObject*) first constructs QObject at the object address, then constructs the SensorPlugin base at this + 0x10 through FUN_180513440.
- The derived constructor writes fs::MSKinectSensorPlugin::vftable at both this + 0x00 and this + 0x10. The destructor restores those same two vfptrs before teardown.
- FUN_180513390, the recovered qt_metacast body, recognizes both the class name SensorPlugin and Qt interface IID com.faceshift.Plugin.SensorPluginInterface; for either, it returns the adjusted pointer QObject_this + 0x10. The concrete class name fs::MSKinectSensorPlugin returns the unadjusted QObject pointer.
- This is strong evidence for two base/subobject views at offsets 0 and 0x10 and establishes the required Qt interface pointer adjustment. It is not yet a full vtable slot map: raw .rdata function-pointer arrays and RTTI complete-object-locator data are still absent from the pseudocode exports.
- FUN_180513440 initializes three string-like fields in the SensorPlugin subobject at offsets +0x08, +0x28, and +0x48 relative to that subobject. The derived constructor passes (in order) display name Microsoft Kinect Sensor Plugin, an unresolved 3-character string at DAT_1805c9c2c, and description The plugin to connect to Microsoft Kinect sensors. Do not identify the 3-character field as a version until the data string is recovered.
- FUN_180513500 destroys those three string fields and transitions the base vfptr to fs::SensorPluginInterface::vftable; FUN_180513590 is the interface-base destructor stub. This corroborates a distinct interface/base subobject, but still does not expose its complete virtual method order.
- No plugin ABI shim or vtable was implemented from guesses. The native plugin remains blocked on raw vtable arrays, RTTI, and method signatures.

## 2026-11-29 — Added a standalone CMake test harness and pair-conversion stage

Files added:
- adapter/FaceShiftRgbdPlanes.hpp: transactional conversion of a synchronized FramePair into FaceShift depth/color staging planes. It deliberately accepts different depth and color dimensions and does no geometric registration/resampling.
- adapter/tests/FaceShiftRgbdPlanesTests.cpp: verifies independent dimensions, per-stream timestamps, pair delta/newer flag, invalid-depth normalization, channel order, and destination unchanged on failure.
- adapter/CMakeLists.txt: standalone C++17 CTest harness for the synchronizer, plane converter, and pair converter tests; optionally compiles the listener contract test when LIBFREENECT2_INCLUDE_DIR is supplied.
- These new files were committed to the research branch. The CMake harness and new tests have not yet been executed in this environment; do not report them as passing. No target SDK/MSVC compile or hardware test occurred.


## 2026-11-29 — Pair conversion regression test: corrected padded-row fixture

- Ran a host-side C++17 warnings-as-errors + ASan/UBSan smoke test for the plane converter and the new pair conversion helper using the local adapter-compatible header copies available in the runtime.
- The first pair test run correctly failed: the test fixture declared an 8-byte color row stride but supplied only 2 bytes of padding between 4-byte pixels, so its second row began at the wrong byte offset. This was a test-data bug, not a converter bug.
- Corrected adapter/tests/FaceShiftRgbdPlanesTests.cpp to provide four padding bytes after the first row and a full 16-byte two-row source buffer. Re-ran the local host smoke test: converter and pair conversion assertions passed.
- Scope limitation: this is not yet execution of the repository's CMake/CTest targets against exact fetched branch files, nor a build against the real libfreenect2 SDK/MSVC. Keep that distinction in future status reports.


## 2026-11-29 — CMake Release-mode test assertion issue found and fixed

- Exercised the new standalone test harness in a local mirror with GCC 14.2.0 and CMake 3.31.6.
- First Release build failed under -Werror because CMake's Release configuration defines NDEBUG, compiling away assert() expressions and leaving variables set-but-unused. This also would have silently disabled test assertions if warnings had not stopped the build.
- Updated adapter/CMakeLists.txt to undefine NDEBUG for test targets in both compiler branches: /UNDEBUG for MSVC and -UNDEBUG for GCC/Clang. Applied to the optional libfreenect2 listener test as well.
- Rebuilt the local mirror in Release mode: all three portable targets compiled and CTest reported 3/3 passed (frame_pair_synchronizer_tests, faceshift_plane_converter_tests, faceshift_rgbd_planes_tests).
- Validation boundary: this run used local copies/mirrors of the adapter headers and test sources; it is not yet a clean checkout build of the exact GitHub branch, and it does not include the SDK-dependent listener target. No MSVC or Kinect test.


## 2026-11-29 — FUN_180510d40 confirms horizontal mirroring in legacy RGB and depth outputs

Source: coso.pseudo.part-047, SHA b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd; inspected FUN_180510d40 at address 0x180510d40, especially the depth loop and color loop in the frame-update branch.

Depth loop:
- Reads one uint16 sample from the source row, computes sample >> 3, and writes to output starting at x = width - 1 while decrementing the destination float pointer for each source x.
- Therefore each depth row is horizontally mirrored. The >>3 extraction belongs to the legacy MS Kinect source encoding; it must NOT be applied to libfreenect2 DepthF32 millimetre samples.

Color loop:
- Reads four bytes per source pixel and writes three output bytes.
- Destination x is computed as width - 1 - source_x, confirming horizontal mirroring for color as well.
- Channel assignment is output[0]=source[2], output[1]=source[1], output[2]=source[0], confirming first/third channel reversal for the legacy source format. For a libfreenect2 BGRX frame this produces RGB; for RGBX input the converter preserves RGB channel order.
- No vertical inversion is visible in these loops: the outer row index advances normally.

Implementation correction:
- Updated adapter/FaceShiftPlaneConverter.hpp to mirror both depth and color rows horizontally while retaining the existing depth invalid-value normalization and BGRX/RGBX channel normalization.
- Updated converter and pair tests to assert horizontal mirroring. The pair test continues to preserve independent depth/color dimensions and timestamps.
- Rebuilt the local CMake mirror in Release mode with GCC 14.2.0 / CMake 3.31.6; 3/3 portable tests passed after the orientation change.
- Validation limitation remains: the local build used adapter-compatible local copies and is not yet a clean checkout of the exact remote branch, MSVC/SDK build, or Kinect capture comparison. Overall estimate remains ~55%.


## 2026-11-29 — libfreenect2 public Frame constructor verified; SDK test link contract corrected

- Re-fetched the v0.2.0 public frame_listener.hpp. It defines Frame and FrameListener in that header; Frame's constructor and virtual destructor are exported out-of-line, and the four-argument constructor used by the listener test is valid.
- Because Frame construction/destruction require libfreenect2 symbols, an include-directory-only listener test cannot be linked as an executable. Updated adapter/CMakeLists.txt:
  - LIBFREENECT2_INCLUDE_DIR alone builds an OBJECT compile-check target, validating header/API compatibility without linking.
  - Supplying both LIBFREENECT2_INCLUDE_DIR and LIBFREENECT2_LIBRARY builds and registers the runnable listener CTest.
- Re-ran the portable local CMake mirror after the CMake adjustment: 3/3 portable tests passed. The SDK-specific target remains unrun because no installed libfreenect2 SDK/library is available in this environment.


## 2026-11-29 — Repository source availability check

- Checked the exact repository-root paths fs-1_MSKinectSensorPlugin.dll.c, fs-1_MSKinectSensorPlugin.dll, MSKinectSensorPlugin.dll, and README.md on the research branch; GitHub returned NOT_FOUND for these paths.
- The present reverse-engineering evidence is in the split coso.pseudo.part-NNN exports, especially part-047 and part-048, plus the tracked engineering logs and adapter sources. Do not claim direct access to the standalone fs-1_MSKinectSensorPlugin.dll.c or original PE binary from this repository state.


## 2026-11-29 — RGBDFrame plane construction and camera-parameter payloads traced

- Re-traced the complete frame-publication path in FUN_180510d40 and the helpers it calls.
- The function allocates a fresh fs::RGBDFrame (FUN_180509550), sets a 16-bit value through a virtual call at vtable offset 0xC0, sets a timestamp through +0xD8, and attaches two camera-parameter objects obtained from FUN_1805193f0 and FUN_1805198a0. It then constructs and attaches two image objects:
  - depth: fs::two_d::Image<float,1>, created by FUN_180509460 using the depth width/height fields at sensor-state offsets +0x98/+0x9C; storage allocation is width*height*sizeof(float), 16-byte aligned (FUN_18050f910).
  - color: fs::two_d::Image<unsigned_char,3>, created by FUN_180509370 using width/height fields at offsets +0x10/+0x14; storage allocation is width*height*3, 16-byte aligned (FUN_18050f760).
- The camera-parameter copy helper FUN_18050b320 copies 0x88 bytes of float/word fields into an fs::CameraParameters<float> object. FUN_1805193f0 reads a camera-parameter block at sensor-state +0x08; FUN_1805198a0 reads another at +0x90. Their exact semantic association and field interpretation still need corroboration; do not label them depth/color intrinsics prematurely.
- The frame setters are reached through helper wrappers FUN_180524140/FUN_1805259f0 for the camera-parameter objects and FUN_180524190/FUN_180525a80 for the image objects. The wrapper offsets differ; retain this as an observed call graph rather than guessing public accessor names.
- This establishes an important integration requirement: a compatible RGBDFrame likely needs both image planes AND the two camera-parameter payloads. Our current FaceShiftRgbdPlanes helper only packages image planes/timing; it is not yet a complete FaceShift frame object.
- No explicit depth-to-color resampling or Kinect mapping API appears in these traced functions. The current path copies each stream at its own dimensions and separately attaches camera-parameter objects. Registration is therefore not performed in FUN_180510d40 itself.
- The converter's horizontal mirroring remains grounded by the same function. The image allocation helpers confirm tight contiguous storage in FaceShift-owned Image objects (width*height*channels), not padded rows.
- Source: coso.pseudo.part-047, FUN_180510d40, FUN_180509460, FUN_180509370, FUN_18050f910, FUN_18050f760, FUN_18050b320, FUN_1805193f0, FUN_1805198a0; part-048 wrappers FUN_180524140/FUN_1805259f0/FUN_180524190/FUN_180525a80.
- No adapter source was changed in this step. Next: recover CameraParameters<float> field semantics and determine the correct source calibration for libfreenect2; then map those payloads into a FaceShift-compatible RGBDFrame only when field layout is proven.


### CameraParameters<float> raw layout refinement

- Additional constructors/copy helpers found: FUN_18050b000, FUN_180523ab0, FUN_18052c6c0, FUN_18050b320 and FUN_18050b320 all copy the same scalar block at byte offsets +0x08, +0x0C, ... +0x60 (23 consecutive 32-bit values) after the object's vptr.
- FUN_180523ab0 additionally initializes the interface subobject beginning at +0x68; FUN_1805246c0 restores the ICameraParameters base vftable at +0x68. This is consistent with a 0x68-byte concrete data prefix plus an interface-base subobject. Treat this as a raw layout observation only.
- FUN_180525aa0 returns the 64-bit field at +0x10, but one isolated getter is insufficient to name the full parameter vector.
- Do not infer focal lengths, principal point, distortion coefficients, transforms, units, or depth-vs-color assignment from the offsets/count alone. Recover those through named symbols, getter call sites, or comparison with known SDK calibration values before defining a typed adapter structure.


## 2026-11-29 — CameraParameters scaling semantics partially recovered

- Traced FUN_1805266c0 in part-048. It modifies a CameraParameters-like object using a scalar:
  - integer fields at +0x08 and +0x0C are multiplied by the scalar and rounded to nearest integer (using DAT_1805cbb30 as the half-unit adjustment);
  - float fields at +0x10 and +0x20 are multiplied directly;
  - float fields at +0x18 and +0x24 are first adjusted by DAT_1805cbb30, scaled, then have the same half-unit value subtracted.
- This pattern is strongly consistent with image dimensions plus focal lengths and principal-point coordinates under image resizing (the half-pixel correction is characteristic of pixel-center coordinate scaling). However, field names/order are not proven by symbols, so treat width/height, fx/fy, cx/cy as a working hypothesis only, not a finalized ABI schema.
- In FUN_18051a3a0 (part-047), the plugin copies camera parameter records from each stream's per-camera record at stride 0x210, then applies FUN_1805266c0 with stream-specific scale values obtained from FUN_180521bb0 at sensor offsets +0xD0, +0x90, and +0x110. It also separately copies the two camera records from record offsets +0x08 and +0x90 via FUN_1805193f0/FUN_1805198a0.
- FUN_1805193f0 copies a CameraParameters<float> object from per-camera record +0x08; FUN_1805198a0 copies from +0x90. These are two distinct 0x88-byte parameter records inside a 0x210-byte stream record. The frame-publication path's direct copy from +0x08 and +0x118 is a different set of fields/record view and must not be conflated with those two getters without reconstructing the enclosing structure offsets.
- Clarification to the previous raw-layout note: FUN_18050b000 copies 23 32-bit values at offsets +0x08..+0x60 (after the vptr); FUN_18050b320 copies a larger 32-value region through +0x84. These are distinct copy helpers/record shapes even though both set the CameraParameters<float> vftable. Keep the two shapes separate in future struct work.
- FUN_1805266c0 gives a useful route to semantic field identification, but still does not establish all remaining distortion/extrinsic fields. No typed calibration adapter or production code changed in this step.


## 2026-11-29 — CameraParameters projection and extrinsic matrix layout recovered

- A major semantic breakthrough came from FUN_180525dd0 (part-048): it transforms a 3D point using a 3x4 matrix at object offsets +0x34..+0x60, performs perspective normalization, then applies a 2x3 projection matrix stored at +0x10..+0x24 to produce two image coordinates.
- The exact projection equations in the decompilation are:
  - projected_u = Xc*(+0x14) + Yc*(+0x10) + Zc*(+0x18)
  - projected_v = Xc*(+0x20) + Yc*(+0x1C) + Zc*(+0x24)
  where Xc/Yc/Zc are the perspective-normalized coordinates derived from the 3x4 transform.
- FUN_1805266c0 scales +0x10 and +0x20 directly and applies half-pixel-corrected scaling to +0x18 and +0x24. This strongly identifies +0x10/+0x20 as focal-scale terms and +0x18/+0x24 as principal-point terms; +0x14/+0x1C are cross-axis projection coefficients (often zero for a conventional camera, but must not be assumed zero).
- The 3x4 block at +0x34..+0x60 is used as a full affine camera transform (three rows of four floats). FUN_180525ab0 initializes this block to identity, supporting that interpretation.
- The leading integer fields at +0x08/+0x0C are scaled as image extents in FUN_1805266c0, so width/height is a strong interpretation. The three floats at +0x28/+0x2C/+0x30 are not consumed by FUN_180525dd0 and remain unidentified; do not label them distortion coefficients without further evidence.
- This gives a partial semantic layout for the 23-scalar FUN_18050b000 camera record: width/height (probable), 2x3 projection matrix (confirmed by use), three auxiliary floats (unknown), and 3x4 transform (confirmed by use). It is substantially more than the prior raw-offset-only state, but is not yet a complete calibration schema.
- Important distinction: FUN_18050b320 copies 32 scalar words, while FUN_18050b000 copies the 23-scalar projection/transform object. Keep those layouts separate.
- No production adapter code changed; no calibration mapping was guessed or committed.


## 2026-11-29 — Full intrinsic distortion pipeline identified

- Traced the three helpers composed by FUN_180523c70 (part-048):
  1. FUN_180525d90 converts pixel coordinates to normalized camera coordinates: x_n=(u-cx)/fx and y_n=(v-cy)/fy, using fx at +0x10, fy at +0x20, cx at +0x18, cy at +0x24.
  2. FUN_180523ce0 applies a lens-distortion model using the additional coefficient block at +0x68..+0x84.
  3. FUN_180525d50 converts normalized coordinates back to pixels: u=fx*x/z+cx and v=fy*y/z+cy.
- FUN_180523ce0 is consistent with a rational Brown-Conrady model:
  - radial numerator polynomial uses coefficients at +0x68, +0x6C, +0x78;
  - radial denominator polynomial uses +0x7C, +0x80, +0x84;
  - tangential terms use +0x70 and +0x74, multiplied by a binary constant DAT_1805ce510 in the cross terms.
- More explicitly, with r2=x_n^2+y_n^2, radial = (1 + k1*r2 + k2*r2^2 + k3*r2^3)/(1 + k4*r2 + k5*r2^2 + k6*r2^3); x_d = x_n*radial + p2*(r2+x_n^2) + 2*p1*x_n*y_n; y_d = y_n*radial + p1*(r2+y_n^2) + 2*p2*x_n*y_n. Coefficient-to-field assignment above follows the exact expression structure; the value of DAT_1805ce510 has not yet been resolved, so retain it as the observed multiplier rather than hardcoding 2.
- FUN_180523c70 composes the pixel-to-normalized, distortion, and normalized-to-pixel helpers. FUN_180526df0 iterates over a 2D output grid and calls this composition for every pixel, creating a remap table. This is direct evidence that Faceshift's camera processing includes an explicit per-pixel distortion/remap stage.
- The 32-scalar FUN_18050b320 copy shape carries the 23-scalar base camera transform/projection record plus the additional distortion coefficient region at +0x68..+0x84 (with the +0x64 gap/padding). The 23-scalar FUN_18050b000 copy intentionally stops before the distortion block. This reconciles the two copy lengths at least structurally.
- The three values at +0x28..+0x30 in the base record remain unused by these projection/distortion helpers; do not assign semantics yet.
- This is a major step toward the correct calibration model, but we still need to establish which stream record supplies which camera, coordinate frame conventions, exact constants, and how the remap table is consumed downstream. No production adapter code changed.


## 2026-11-29 — Remap-table consumer format and bilinear weights decoded

- Traced the caller chain FUN_180526a80 -> FUN_180526df0 -> FUN_180526b40 (part-048).
- FUN_180526a80 creates a temporary float-coordinate grid, fills it using FUN_180526df0, then converts it into a compact per-pixel remap table with FUN_180526b40.
- FUN_180526b40 writes an 8-byte record per output pixel:
  - signed 16-bit source x coordinate;
  - signed 16-bit source y coordinate;
  - four 8-bit bilinear interpolation weights for the surrounding 2x2 source samples.
- The four weights are computed from fractional x/y offsets and corrected after quantization so their integer sum targets 0x80 (128). The exact floating scale constant DAT_1805ce9c0 remains unresolved; the observed correction target is 128.
- Source coordinates are clamped to [0,width-2] and [0,height-2], and fractions are clamped to [0,1]. This confirms a 2x2 bilinear sampling contract, including a one-pixel border clamp.
- The temporary coordinate grid is generated at the camera parameter's width/height, using the intrinsic/distortion mapping pipeline. This is a genuine per-pixel rectification/remap path, not just metadata.
- Practical implication for the Kinect adapter: do not implement an arbitrary depth/color resize. The Faceshift path uses calibrated per-pixel remap tables with bilinear weights. We must determine which stream each map belongs to and reproduce/consume the same mapping semantics after the calibration blocks are correctly populated.
- No production adapter code changed; no exact constant values or full stream association inferred.


## 2026-11-29 — External remap-table call sites located in FUN_18051b5b0

- The earlier search found the three external calls to FUN_180526a80, all inside FUN_18051b5b0 (part-048). This proves the remap builder is used in the camera-configuration preparation path, not merely exposed as an unused helper.
- FUN_18051b5b0 iterates over an array whose element stride is 0x210 bytes. For each element, the three possible map outputs are written at element offsets +0x1A0, +0x1C0, and +0x1E0.
- The corresponding camera-parameter sources are assembled from records beginning at element offsets +0x08, +0x90, and +0x118, respectively. The first path copies a CameraParameters-like block (including the distortion region) into a temporary object; the second and third paths use FUN_18050b320 to copy the extended parameter block.
- Each path obtains a separate 32-bit value from synchronized state holders at param_1+0x90, +0xD0, and +0x110 via FUN_180521bb0, then passes it as FUN_180526a80's third argument (forwarded to FUN_180526df0). Its meaning is not yet identified.
- Three independent enable bits from param_2 (bit 0, bit 1, bit 2) gate the three map-building paths. The surrounding conditionals and state holders indicate optional/configurable remap generation, but the semantic names of the three camera streams are not established.
- Important correction to the investigation: there are three remap tables per 0x210-byte record, but this alone does not prove they are color/depth/IR or establish source-vs-destination stream direction. Keep those labels unresolved until the 0x210 record's producer/consumer and stream metadata are traced.
- The 0x210-byte record's layout is now more constrained: camera parameter blocks at +0x08, +0x90, +0x118; remap-table destinations at +0x1A0, +0x1C0, +0x1E0. This coexists with the previously observed 0x210 stride and does not yet explain all gaps/overlaps or the exact table ownership/lifetime.
- No adapter code changed. No exact values for DAT_1805ce9c0 or DAT_1805ce510 were recovered.


## 2026-11-29 — Remap tables confirmed as owned per-camera vector objects

- Cross-checked FUN_180526a80/FUN_180526b40 against the 0x210-record copy/destructor helpers in part-047.
- FUN_18050bef0 destroys three independently allocated buffers at record offsets +0x1A8, +0x1C8, and +0x1E8. It also resets each associated three-field container (pointer plus size/capacity at +0x1A8..+0x1B8, +0x1C8..+0x1D8, and +0x1E8..+0x1F8). This confirms that FUN_18051b5b0's destinations +0x1A0/+0x1C0/+0x1E0 are the starts of three vector-like remap-table objects, not raw buffers.
- FUN_180526b40 initializes each destination object with grid width and height, allocates width*height entries via FUN_180526fb0, and writes one 8-byte record per grid pixel. Therefore each table is an owned width×height array of fixed 8-byte remap entries.
- Entry layout is now directly evidenced by writes: int16 source x at byte 0, int16 source y at byte 2, then four uint8 bilinear weights at bytes 4..7. The output vector's element stride is 8 bytes.
- The remap grid dimensions come from the temporary coordinate image built by FUN_180526df0; source-coordinate clamping uses the width/height passed from the CameraParameters object (the caller passes its +0x08/+0x0C extents to FUN_180526b40). This separates output-grid dimensions from source-image bounds in the helper's interface, even if callers currently initialize them from related camera records.
- The 0x210 record thus contains three camera-parameter blocks (+0x08, +0x90, +0x118) and three vector-like remap objects (+0x1A0, +0x1C0, +0x1E0). The vector data pointers live at +0x1A8, +0x1C8, +0x1E8.
- FUN_18050bb50 copies the three CameraParameters blocks and ref-counted metadata, while FUN_18050bef0 separately frees all three remap arrays. This strongly supports record ownership semantics, but the semantic identity of each camera path and the downstream consumer remain unresolved.
- No production adapter code changed.


## 2026-11-29 — Remap vector allocator behavior verified

- FUN_180526fb0 is the vector-resize helper used by FUN_180526b40. It computes current element count and capacity in units of 8 bytes, confirming the element stride independently of the writer.
- When growth is required, it reserves at least the requested element count and otherwise grows capacity by approximately 1.5×; it then default-constructs the new range via FUN_180526940. Shrinking adjusts the logical end pointer without shrinking allocation.
- The three record members therefore follow a standard contiguous vector-like layout: begin/data pointer, logical end pointer, allocation end pointer. This matches the destructor's pointer at +0x1A8/+0x1C8/+0x1E8 and associated size/capacity fields.
- Search across both available pseudo parts found no reader references to these member offsets; the only explicit uses of +0x1A8/+0x1C8/+0x1E8 are destructor cleanup. Consumer tracing remains open and may require the missing binary/pseudo sections or indirect access paths.


## 2026-11-29 — Three calibration paths compared field-by-field

- FUN_18050b320 (part-047) copies the complete CameraParameters<float> payload from source offsets +0x08..+0x84 into a destination object, preserving the base projection/extrinsics and the distortion coefficient region at +0x68..+0x84 (with the +0x64 gap).
- FUN_180523ab0 (part-048) copies only the first block through source +0x60 and explicitly zeros destination fields +0x68..+0x84. It therefore creates a CameraParameters object with distortion disabled/zeroed rather than preserving those coefficients.
- In FUN_18051b5b0, the first remap path may select either this zero-distortion copy or a full-parameter copy, depending on the state returned by FUN_180521c80(param_1+0x150). The second and third paths select between full-parameter copies and the same short-copy helper at source blocks +0x90 and +0x118.
- The remap generation flags are unambiguously partitioned from param_2: bit 0 enables the first path, bit 1 the second, and bit 2 the third. Each path also checks its own boolean state holder at param_1+0x150, +0x170, and +0x190 before selecting the parameter-copy mode.
- The three scalar values from FUN_180521bb0 at param_1+0x90, +0xD0, and +0x110 are passed as the third argument to each remap builder; their actual semantic meaning remains unresolved.
- These findings distinguish calibration behavior across the three paths, but do not yet map path 1/2/3 to RGB/depth/IR. The available pseudo text contains no direct readers of the remap buffers and no direct callsite of FUN_18051b5b0 outside its own function body; invocation may be indirect or lie in omitted sections.


### Follow-up: synchronized scalar settings are camera scale factors (part-047/048)
- `FUN_180521bb0` and `FUN_180521c80` are structurally parallel synchronized-value accessors: lock mutex at object `+0x08`, dereference the value pointer at `+0x18`, copy one 32-bit value (`undefined4`) or one byte (`undefined1`), then unlock. They are not timestamps or frame counters by their implementation.
- Crucial cross-reference in part-047: the values read from sensor state offsets `+0xD0`, `+0x90`, and `+0x110` are passed to `FUN_1805266c0(CameraParameters*, float)` in the order corresponding to three camera parameter objects. The decompiler models the accessor return as `undefined4`, while the callee consumes it as `float`.
- `FUN_1805266c0` confirms the semantic operation: scales focal terms `+0x10/+0x20`, principal-point terms `+0x18/+0x24` with half-pixel correction, and integer image extents `+0x08/+0x0C` with rounding. Thus these three synchronized 32-bit values are floating-point camera calibration scale factors, not timestamps or selector IDs. Exact UI setting names/defaults and which physical stream each factor belongs to remain unresolved.
- The same factors are also forwarded into `FUN_180514de0`, `FUN_180515030`, and `FUN_180515280` alongside corresponding boolean settings at `+0x150`, `+0x190` (400 decimal), and `+0x170`. This ties each boolean/scale pair to per-input processing paths, but does not yet prove RGB/depth/IR identities.
- `FUN_180521c80` reads a single byte from the synchronized value object; it is a boolean-like setting getter. The three distortion-copy mode checks at `+0x150/+0x170/+0x190` therefore retrieve synchronized boolean settings, not raw flags embedded in the camera record.
- This resolves the scalar semantic question at the API/dataflow level. It does not establish numeric defaults, allowed ranges, setting labels, or the downstream consumers of the generated remap tables.


## 2026-11-29 — Cross-branch synchronizer boundary reconciliation

- Repository audit found a real branch divergence: `work/2026-11-29-remap-sync` already used the strict FaceShift timestamp predicate `delta >= max_delta`, while `research/remap-grid-followup-2026-11-29` still used `delta > max_delta`.
- Updated `adapter/FramePairSynchronizer.hpp` on this research branch to reject equality, matching the recovered FaceShift condition that the timestamp delta must be strictly less than the threshold. Commit: `6ef2506c4254a630a75bbf81b8fddb3b3557318b`.
- Added a regression case to `adapter/tests/FramePairSynchronizerTests.cpp`: a pair at exactly the threshold is rejected; a replacement depth frame one tick closer is accepted. Commit: `e50f96252dcb11fefebecddb7dcb84b922787788`.
- This is a source-level correction and test addition only. The test has NOT been compiled or executed in this session; do not report it as passing.
- No FaceShift ABI, remap geometry, libfreenect2 runtime, or plugin-build milestone changed. No original DLL, source evidence, or Release V1.0 was modified.
- Next verification: clean-checkout the research branch, inspect the exact updated files, run the portable CMake/CTest suite with assertions enabled, then compare the adapter sources across the two research branches before consolidating work.


## 2026-11-29 — First clean CI build and regression corrections

- Added `.github/workflows/adapter-tests.yml` to build and run the portable adapter suite on pushes to the research branch and relevant pull requests. Workflow commit: `e70b3557b97e4ac1e5aa9323faf4d1e1ef249062`.
- First clean CI build exposed a literal escaped newline in `adapter/tests/FaceShiftRgbdPlanesTests.cpp:34`; corrected it to a real source newline. Commit: `dc4492158198851ab9a568376a6968812d3de870`.
- The next CI run compiled all three test executables, then correctly rejected an inconsistent extreme-timestamp assertion: the test expected acceptance when the delta equaled the maximum threshold, while the recovered strict contract requires `delta < max_delta`. Adjusted the fixture to test `UINT64_MAX - 1` against a `UINT64_MAX` threshold. Commit: `6bbe8f1565f54ffb9aa58c9e38795317bc607e6d`.
- Clean GitHub Actions run on commit `6bbe8f1565f54ffb9aa58c9e38795317bc607e6d`: GCC 15.2.0, CMake configure succeeded, all targets built with `-Wall -Wextra -Wpedantic -Werror`, and CTest passed **3/3** portable tests. This is verified host CI only; no Windows/MSVC, libfreenect2 SDK listener, FaceShift ABI, or Kinect runtime validation was performed.
- The workflow's first two failed runs are retained as useful defect evidence; the latest run is the passing one. No original DLL, Ghidra evidence, or Release V1.0 was modified.


## 2026-11-29 — Depth exceptional-value regression coverage

- Extended `adapter/tests/FaceShiftPlaneConverterTests.cpp` with a three-sample depth plane containing +Inf, -Inf, and negative zero. The regression asserts that each output is numerically zero and has no sign bit, matching the converter's normalization to positive 0.0f. Commit: `02a76a197357659522c5540845cda9505fd52ed8`.
- Clean GitHub Actions run `46265343247` on that commit: configure succeeded, all portable targets compiled, and CTest passed **3/3**. The existing RGB-D pair test also covers mismatched depth/color dimensions and transactional destination preservation on conversion failure.
- Updated CI path filters so ordinary documentation-only commits do not rebuild the adapter; adapter source/tests and the workflow itself still trigger the job. Workflow commit: `81bbbaf7bf6364746836eb23d276f12ad2b8fbb2`.
- Coverage remains host-only. No actual libfreenect2 SDK headers/library, MSVC toolchain, FaceShift binary ABI, or Kinect device was involved in this CI run.


## 2026-11-29 — Upstream libfreenect2 v0.2.0 API source audit

- Inspected the tagged upstream `include/libfreenect2/frame_listener.hpp` and `src/frame_listener_impl.cpp` directly from OpenKinect/libfreenect2 tag `v0.2.0`.
- Confirmed `FrameListener::onNewFrame` returns true only when the listener takes ownership; false means libfreenect2 retains responsibility to reuse/delete the frame. The adapter's synchronous-copy-and-return-false design matches this contract.
- Confirmed the v0.2.0 `Frame` metadata includes width, height, bytes_per_pixel, data, uint32 timestamp, sequence, status, and format; there is no row-stride member. The stock Frame constructor allocates `width * height * bytes_per_pixel + 64` bytes and aligns the data pointer, with no per-row pitch field. This supports a tightly packed row interpretation for the stock Frame storage contract, but target backend output still needs runtime validation.
- The tagged header documents Color as 1920x1080 BGRX/RGBX and Depth as 512x424 float millimeters; non-positive, NaN and infinity depth samples are invalid/missing. This corroborates the listener's expected formats and the converter's invalid-depth normalization. The timestamp unit is documented as roughly/exactly 0.1 ms.
- Inspected upstream `src/registration.cpp`: libfreenect2 Registration's standard path is fixed to 1920x1080 color and 512x424 depth/registered outputs and applies its own depth distortion and depth-to-color mapping. This is not evidence that its output matches FaceShift's recovered remap grid or legacy 640x480 camera-parameter contract; keep geometric registration separate until FaceShift's map consumer and calibration mapping are proven.
- Source audit only: the actual installed SDK was not present in this environment, so `Libfreenect2FrameListener.hpp` has still not been compiled against the user's binary/header installation and no Kinect runtime test was run.


## Timestamp unwrap regression — 2026-11-29
- Added `adapter/tests/TimestampUnwrapper32Tests.cpp` to exercise the shared 32-bit libfreenect2 timestamp clock across wraparound and interleaved callback ordering.
- The regression checks: initial epoch, forward wrap from `0xfffffff0` to `0x10`, a delayed pre-wrap sample arriving after wrap, subsequent forward progress, equal timestamps, reset, and a large unambiguous forward delta.
- Wired the test into `adapter/CMakeLists.txt` as `timestamp_unwrapper32_tests`; it is part of the portable adapter CI suite.
- Commits: test `03eb5e9d1eb5ecb3a8d11e2251be45b0019df23b`; CMake `80b529277dbf3c768eabad5975e55b8a9e6c2e2b`.
- This validates the timestamp arithmetic in isolation. It does not establish that the Kinect color/depth callbacks use the same hardware clock domain or that the chosen synchronization tolerance is correct; those require device measurements.


## Timestamp regression CI result and SDK header compile gate — 2026-11-29
- GitHub Actions run `46266414816` completed successfully on commit `80b529277dbf3c768eabad5975e55b8a9e6c2e2b`: all four portable CTest targets passed (frame pairing, timestamp unwrap, plane conversion, RGB-D plane validation). GCC 15.2; strict warnings treated as errors.
- Added a separate CI job on commit `771b392ab2928ee1c9b025ae9d5df46914ccd37b` that checks out the upstream `OpenKinect/libfreenect2` tag `v0.2.0` and compiles the listener test translation unit against that tag's exact public `frame_listener.hpp`. It stages only a minimal generated `config.h` export-macro shim because the public header includes the CMake-generated config header. This is a compile-only ABI/API check, not a linked SDK test or device test.
- Header-compile workflow run `46266516772` was queued when recorded; do not mark it passed until its job result is inspected.


## libfreenect2 v0.2.0 listener header compile result — 2026-11-29
- CI run `46266584011` completed successfully. Both `portable-tests` and `libfreenect2-header-compile` jobs passed.
- The compile job checked out upstream tag `OpenKinect/libfreenect2@v0.2.0`, staged its exact public `frame_listener.hpp`, supplied only the generated config/export macro shim, and successfully compiled `Libfreenect2FrameListenerTests.cpp` as an object target with strict warnings.
- An initial attempt (run `46266516772`) failed because the shell-generated config shim contained literal escape sequences; corrected the workflow to write the two-line header via heredoc. This was a CI harness issue, not a listener source/API mismatch.
- Scope: proves the adapter's callback signature, Frame fields/enums, and listener translation unit compile against the upstream v0.2.0 public header. It does **not** link the libfreenect2 library, execute the test, verify backend frame storage at runtime, or test Kinect hardware.
- Workflow fix commit: `8c421ba01f341d72957482e06e6d7b0c6927eac5`; successful run: `46266584011`.


## MSKinectSensorDriver object-layout recovery — 2026-11-29
Source: `coso.pseudo.part-047` (`FUN_180503a10`, `FUN_1804fee90`) and `coso.pseudo.part-048` (`FUN_18051c4c0`, `FUN_18051bf60`, `FUN_18051c7b0`). This is constructor/destructor pseudocode evidence, not a raw .rdata vtable dump.

Recovered construction sequence:
- `FUN_180503a10` first calls `FUN_18051c4c0(param_1, ...)`, then replaces the object's primary vptr with `fs::MSKinectSensorDriver::vftable`, and allocates an additional 8-byte state/handle slot at `param_1 + 0x18` (decompiler expresses this as `param_1[3]`).
- Base `FUN_18051c4c0` writes `fs::SensorDriver::vftable` at offset `+0x00`, allocates a `0x130)-byte configuration/state object into `+0x08`, and allocates a `0x68)-byte `SensorDriverThread` object into `+0x10`.
- `FUN_18051bf60` constructs the worker object: its embedded `fs::Thread` subobject starts at worker offset `+0x28`, then its vptr is replaced with `fs::SensorDriverThread::vftable`; the driver/context pointer is stored at worker `+0x38`, and a 32-bit mode/setting at `+0x40`. It also initializes a callback/queue-related member beginning at `+0x48` and further synchronization/signal state. Exact member types and virtual slot meanings remain unresolved.
- `FUN_18051c7b0` destroys the base `SensorDriver` members by releasing worker `+0x10` first and configuration `+0x08` second. The derived driver's extra `+0x18` allocation is handled by a different derived cleanup path and must be traced before modeling teardown.
- `FUN_1804fee90` allocates a shared control block for `MSKinectSensorDriver` (0x30 bytes) and constructs the driver object in the trailing storage; `FUN_1804ff8e0` obtains/caches this shared driver through the member state around `param_1 + 0x68`.

Implications for our adapter: keep the libfreenect2 device/listener worker lifetime separate from FaceShift's `SensorDriverThread` until its start/stop/join virtual calls are identified. Do not reuse the inferred `+0x18` driver member or the worker's `+0x48` onward fields as an ABI layout without raw references and call-site confirmation. This does not yet identify `fs::MSKinectSensor`'s vtable or the RGB-D frame consumer.


## SensorDriverThread signal wiring and teardown follow-up — 2026-11-29

Source: coso.pseudo.part-048, FUN_18051bf60, FUN_18051c1d0, FUN_18051cdb0, FUN_18051ce20, FUN_18051c600 and FUN_18051c7b0. Findings are based on constructor/destructor pseudocode; they are not raw vtable data.

- The 0x130-byte SensorDriver configuration/state allocation is more structured than a generic settings blob. Its constructor creates a blocking queue at +0x30, initializes a mutex at +0x40, stores 1000 at +0x48, and initializes Boost.Signals2 signal objects beginning at +0x50, +0x70, +0x90, +0xB0, +0xD0 and +0xF0. The signal at +0x110 carries a const std::string& argument rather than a void signature.
- SensorDriverThread construction calls FUN_18051cdb0 with the driver/config context and stores the resulting connection-like object at worker +0x48; it calls FUN_18051ce20 and stores a second connection-like object at worker +0x58. Those helpers resolve signals through config offsets +0x50 and +0xD0, respectively. This establishes two signal subscriptions, but their semantic names and emitted event meaning are not recovered.
- Worker teardown (FUN_18051c600) releases the two reference-counted connection objects at worker +0x60 and +0x50 (the decompiler's param_1[0xc] and [10]), then invokes fs::Thread::~Thread on the embedded subobject at worker +0x28. It also clears its small-string member. The base driver cleanup calls this worker cleanup before releasing the config object.
- FUN_18051cdb0 and FUN_18051ce20 both use the same signal-connect helper but target different config signal offsets. This gives a reliable object relationship: worker -> two signal connections -> driver config. It does not prove which connection requests start, stop, frame processing, or shutdown.
- No explicit join/stop call is visible in these constructor/destructor snippets. fs::Thread::~Thread is emitted as an unresolved thunk/jump-table wrapper, so its blocking/join behavior must not be assumed.
- Repository tree inspection confirms the current branch contains the split pseudocode exports and adapter/docs, but no raw Ghidra .rdata dump, PE image, or vtable pointer-array export. GitHub code search also did not expose the vtable arrays. Therefore exact virtual slots cannot be reconstructed from this repository snapshot alone.

Reverse-engineering consequence: next trace callers that emit config signals at +0x50 and +0xD0, and inspect the full fs::Thread implementation / vtable in Ghidra. Do not label these events as start/stop until a caller or emitted callable establishes that meaning. The +0x48/+0x58 worker fields are now supported as connection objects, not generic queue pointers.


## MS Kinect device enumeration path recovered — 2026-11-29

Source: coso.pseudo.part-047, FUN_180506250 (plus compiler-generated/closure-like related paths FUN_180506360 and FUN_18050636e). The pseudocode embeds the original source path MSKinectSensorDriver.cpp at line 0x52.

- FUN_180506250 locks the driver's configuration mutex at config +0x40, then calls Ordinal_5 to obtain a device count. A negative result produces the user-facing "No MS Kinect SDK compatible 3D sensor available" message.
- It iterates indices from zero to the returned count and calls Ordinal_6(index, device-holder-at-driver+0x18). When the call succeeds, it invokes two methods on the discovered object's vtable: slot offset +0xD0 (checked for a zero result) and, when nonzero, slot offset +0x10. The exact interface type and semantics of these two methods remain unknown.
- If the holder remains null after enumeration, the same no-compatible-sensor message is emitted. If a device is present, the code logs "Microsoft Kinect" / "MS Kinect device connected.", creates a sensor wrapper via FUN_18050f680, registers it through FUN_18051b490 into config +0x30, and updates an entry in the driver's sensor registry/list.
- This ties the derived driver's +0x18 member to a device-holder/handle used by the enumeration routine; it is no longer just an arbitrary extra allocation. Its exact pointer ownership type and the API behind Ordinal_5/Ordinal_6 still need import-table or disassembly evidence.
- The +0xD0 method is used as a boolean-like acceptance/availability check in this enumeration loop; +0x10 is called after that check. Do not rename these to IsConnected/Open/Start without recovering the vtable and SDK interface declaration.
- FUN_180506360 and FUN_18050636e contain structurally similar enumeration loops, but their decompiler output is closure/callback-shaped and does not independently establish a different API contract.

This is a concrete driver discovery path, but not the FaceShift plugin factory/loader vtable and not the Kinect v2/libfreenect2 path. It describes the legacy MS Kinect SDK implementation that we are replacing. Our native libfreenect2 plugin must reproduce the FaceShift-facing sensor registration contract, not the legacy SDK's device API.


## MSKinectSensor wrapper and legacy stream lifecycle — 2026-11-29

Sources: coso.pseudo.part-047, FUN_18050b770, FUN_18050b880, FUN_18050f000, FUN_18050fac0, FUN_18050fb20, FUN_180510d40, FUN_18050f680; coso.pseudo.part-048, FUN_18051b490.

- FUN_18050b770 constructs an fs::MSKinectSensor object and allocates a 0x68-byte nested acquisition-state object at sensor offset +0x2A0 (param_1[0x54]). The sensor object itself is allocated as 0x2A8 bytes by FUN_18050f680. Its destructor FUN_18050c4b0 frees the two buffers at nested-state offsets +0x30 and +0x38, then frees the nested state and invokes the remaining sensor cleanup.
- FUN_18050b880 initializes two resolution/mode fields at nested-state +0x28 and +0x2C. The default mode value observed is 2, mapped to 640x480. It allocates a 16-bit-per-pixel buffer at +0x30 (640*480*2 bytes for mode 2) and a 32-bit-per-pixel buffer at +0x38 (640*480*4 bytes for mode 2). Other mode values map to 80x60, 320x240 and 1280x960. The fields are mode-dependent; do not assume the defaults are universal for all configurations.
- FUN_18050f000 is the legacy device-start sequence. Under the sensor/config mutex it calls a device vtable method at byte offset +0x18 with argument 0x22, creates two Windows events, calls the device vtable method at +0x30 twice with stream-like selectors 4 and 1 and the configured mode values, then calls vtable +0x38 with a flag 0x20000. It clears per-stream timestamps/state, creates a callback/worker object and registers it through FUN_1805111d0. The exact SDK interface names remain unresolved.
- FUN_18050fac0 is the matching stop/cleanup path: it calls device vtable +0x20 and closes the two event handles stored at nested-state +0x18 and +0x20.
- FUN_180510d40 is a frame-processing/publishing path operating on the nested state. It converts 16-bit samples from the +0x30 buffer using value >> 3 into float depth samples, and converts the 4-byte-per-pixel +0x38 buffer into a 3-byte output plane by swapping the first and third source bytes while copying the middle byte. It then passes the constructed planes through FaceShift frame/parameter objects and reaches FUN_18051a3a0. This corroborates the old driver's depth/color staging but does not establish identical libfreenect2 formats or registration geometry.
- FUN_18051b490 stores a discovered device shared pointer/raw pointer into the MSKinectSensor object's device-related members while holding its mutex. This is the handoff from the driver enumeration path to the sensor wrapper; it is not itself the driver registry insertion.
- The legacy implementation therefore has a clear conceptual split: driver enumeration -> construct MSKinectSensor wrapper -> bind SDK device -> configure two streams -> callback/worker -> convert/publish FaceShift planes. Reproduce the FaceShift-facing stages with libfreenect2, not the legacy SDK calls or its 640x480 internal buffers by assumption.

No claim is made that the libfreenect2 adapter currently reproduces this lifecycle. The native plugin factory, FaceShift vtable, sensor ABI and frame object construction remain unresolved.


## FaceShift sensor frame-consumer path narrowed — 2026-11-29

Source: coso.pseudo.part-047, FUN_180510d40 and FUN_18051a3a0 (the latter contains the original source-path diagnostics from Sensor.cpp).

- FUN_180510d40 finishes conversion of the legacy sensor's depth and color buffers, then calls FUN_18051a3a0(param_1, &local_1a0, 3). The second argument is a shared sensor/frame-side object; the third argument is a flags/mask value of 3 for this call site.
- FUN_18051a3a0 calls virtual methods on the object behind param_2 at several byte offsets. The first calls at +0xC8, +0xA8, +0xE0 and +0xD8 participate in sensor identification and timestamp/global-clock synchronization. In particular, a timestamp-like value from +0xA8 is paired with a clock value from +0xE0 through fs::GlobalClockSynchronizer::add_time_sample; do not assign exact public method names without the vtable.
- It consults per-stream enable/configuration flags on the driver/sensor context and invokes additional virtual methods at +0x68, +0x28, +0x48, +0x08 and +0xF0. Depending on these flags it obtains sensor data through helpers and applies camera-parameter/configuration transforms. The concrete helper paths include FUN_180514de0, FUN_180515030 and FUN_180515280.
- It then calls FUN_1805256b0 on the sensor object, computes per-stream flags and calls FUN_180522f80 for a per-sensor frame/stream bookkeeping object. Finally, FUN_180519c60 retrieves the image queue at driver/config +0x28 and the queue's virtual +0x08 method is invoked with a shared object. The queue's counter is incremented and FUN_18051b190 is called when the configured batch threshold is reached.
- This is the strongest current evidence for the FaceShift-facing consumer: the native backend must ultimately provide the expected sensor virtual interface, participate in global-clock synchronization, populate the per-stream data/configuration paths, and enqueue the shared frame object into the image queue. It is not sufficient to implement only a FrameListener and a pair synchronizer.
- The exact RGBDFrame layout, ownership contract, and interface vtable slot map remain unresolved. The call path does not justify treating the adapter's current plane structs as the final FaceShift ABI.

This consumer path is the next ABI priority: recover the concrete sensor interface's raw vtable and identify the shared object passed to the image queue, then map the legacy depth/color helpers to the equivalent libfreenect2 planes.


## Sensor image-queue batching and cross-sensor frame matching — 2026-11-29

Sources: coso.pseudo.part-047, FUN_18051b190, FUN_180519c60 and FUN_18051a3a0; coso.pseudo.part-048, FUN_180522f80.

- FUN_180519c60 obtains a reference-counted shared pointer to the queue stored in the sensor/driver context. FUN_18051a3a0 calls that helper, then invokes the queue object's virtual method at byte offset +0x08 with a shared object. It increments a queue/batch counter and invokes FUN_18051b190 when the counter reaches its configured threshold.
- FUN_18051b190 creates a callable explicitly typed by the decompiler as a bind of fs::Sensor::(void), then passes it through FUN_18051b000. This is a scheduled sensor callback/notification path; the precise queue executor and threading semantics still need tracing.
- FUN_180522f80 is not a simple image copy. It locks a shared synchronization structure, checks the sensor object's stream-availability virtuals at +0x48, +0x08 and +0xF0, and groups/sorts candidate sensor frames using the timestamp-like virtual at +0xA8. It compares timestamp deltas against a configured floating-point tolerance at owner +0xC4 and examines queued frame candidates. This indicates a cross-sensor/per-stream frame matching layer above the individual sensor image queue.
- When stream availability differs between candidate sensors, FUN_180522f80 can transfer/copy stream data between their frame-side objects through helpers such as FUN_180524140, FUN_180525a70 and FUN_180525a80. Do not model this as a simple one-color/one-depth pair until all stream flags and ownership paths are understood.
- The current native adapter's FramePairSynchronizer addresses only Kinect v2 color/depth timestamp pairing. It does not implement this higher-level FaceShift multi-sensor grouping/cross-sensor matching behavior; these are separate layers and should remain separate in the replacement architecture.

Next focus: inspect FUN_18051b000 and the complete FUN_180522f80 body to determine when a sensor callback is scheduled and which stream combinations are expected. Keep the native plugin implementation deferred until the sensor vtable and queued frame ABI are recovered.


## FrameCombiner internals and sensor callback dispatch refined — 2026-11-29

Sources: coso.pseudo.part-048, FUN_180522570, FUN_180522e80 and FUN_180522f80; coso.pseudo.part-047, FUN_18051b000 and FUN_18051b190.

- The source path embedded in the out-of-order diagnostic identifies this component as FaceShift's FrameCombiner.cpp. Its constructor is FUN_180522570. It initializes four ring/deque-like containers at object offsets +0x00, +0x30, +0x60 and +0x90, sets an integer limit/count field at +0xC0 to 5, stores the caller-supplied float tolerance at +0xC4, and initializes its mutex at +0xC8.
- FUN_180522e80 inserts a frame into one of these timestamp-ordered queues only if its virtual timestamp at sensor/frame vtable byte offset +0xA8 is strictly greater than that queue's last timestamp. Otherwise it logs "frame out of order, ignoring" and rejects it. This is a per-queue monotonicity check, not a global ordering guarantee across all queues.
- FUN_180522f80 receives a bitmask in param_3. It derives three stream-presence bits from sensor virtual calls at +0x48, +0x08 and +0xF0 (bits 0, 1 and 2 respectively). If the frame already has every requested stream, it is inserted into the combined queue at combiner +0x90. Otherwise the routine searches/updates the relevant per-stream queues at +0x30 and +0x60, compares timestamps using the configured +0xC4 tolerance, and attempts to select matching candidate frames. It can copy missing stream payloads from a candidate frame into the current frame using distinct helper families for the +0x48 and +0xF0 stream-presence cases.
- The +0xC0 value of 5 is used as a queue-size pruning threshold: when a per-stream queue exceeds it, oldest entries are released/popped. It is not the timestamp tolerance; that is the float at +0xC4.
- FUN_18051b190 constructs a callable bound to fs::Sensor::(void) and sends it through FUN_18051b000. The dispatcher obtains a shared object through FUN_180519c60 from the context at param_1+8, then invokes that object's virtual method at byte offset +0x18 with the callable. This is evidence of callback dispatch to an executor-like interface; it does not by itself identify the execution thread or guarantee asynchronous behavior.
- The FaceShift combiner is therefore a three-stream mask-aware timestamp combiner with bounded per-stream history and a combined-frame queue. Our libfreenect2 color/depth pairer remains a lower-level device synchronization stage; a future FaceShift adapter must feed the combiner's expected sensor/frame interface and preserve its three stream bits rather than treating the combiner as a two-plane pairing API.

Caution: stream labels for the three bits are not yet recovered from the sensor vtable. The exact queued payload class and method names remain unresolved.


## Sensor stream-mask provenance and queue separation — 2026-11-29

Additional source: coso.pseudo.part-047, FUN_18051a3a0; coso.pseudo.part-048, FUN_180521c80 and FUN_180522dc0.

- The three-bit mask passed into FUN_180522f80 is constructed explicitly in FUN_18051a3a0 from three independently locked boolean settings: FUN_180521c80(param_1+0x30) contributes bit 0 (value 1), FUN_180521c80(param_1+0x50) contributes bit 1 (value 2), and FUN_180521c80(param_1+0x70) contributes bit 2 (value 4). FUN_180521c80 locks the setting mutex at setting+0x08, reads the bool at the pointed value +0x18, then unlocks. This proves the bit provenance, but the setting names/stream labels are not present in the pseudocode.
- The per-sensor FrameCombiner instance is selected from an array using sensor index iVar12 and stride 0x210, at owner base +0x200. This is not the same queue as the image queue stored under the sensor context at +0x28.
- After FUN_180522f80 updates the per-sensor combiner, FUN_18051a3a0 separately retrieves the image queue from context +0x28, creates/copies a shared payload, and calls that queue's virtual +0x08 method. Its counter at owner +0x88 is compared with the configured batch value at +0x8C; equality triggers FUN_18051b190, which dispatches the bound fs::Sensor callback through FUN_18051b000.
- Thus there are at least two distinct queues/stages: per-sensor stream combination (FrameCombiner array) and downstream image delivery (context +0x28). Do not collapse their ownership, buffering, or notification semantics into one queue in the native plugin design.
- The callback dispatch route retrieves a shared dispatcher object from context +0x18 and calls its virtual +0x18 method with the callable. The code proves an executor-style interface but not whether the callback runs on the caller thread or another thread.


## FrameCombiner construction and tolerance provenance — 2026-11-29

Sources: coso.pseudo.part-047, FUN_18050f000, FUN_180517a50 and FUN_180515830; coso.pseudo.part-048, FUN_180522520 and FUN_180522570.

- The legacy sensor-start path FUN_18050f000 initializes a local mode/flag value to 3 and calls FUN_180517a50(local_state, &local_flags, DAT_1805cbb80).
- FUN_180517a50 copies the first argument value (3) into its state header, initializes three adjacent stream/configuration subobjects, then calls FUN_180515830 to create a shared fs::FrameCombiner.
- FUN_180515830 allocates the shared-control block for fs::FrameCombiner and passes its supplied 32-bit value directly to FUN_180522520; the latter allocates the 0xD0-byte combiner and calls FUN_180522570.
- The constructor FUN_180522570 stores that 32-bit constructor argument at combiner byte offset +0xC4. FUN_180522f80 later reads this field as a float in timestamp comparisons. Therefore the combiner tolerance is supplied by the startup-time constant DAT_1805cbb80, through the per-sensor state constructor; it is not calculated from current frame timestamps.
- The numeric value and intended time unit of DAT_1805cbb80 are not yet recovered. Do not label it milliseconds, seconds, or frame intervals until its raw data representation and timestamp virtual's unit are verified.
- FUN_180522dc0 is confirmed to append a copied shared_ptr into circular/deque storage: it expands storage when needed, selects the tail slot, increments the control-block reference count, writes the pair through FUN_180524bf0, then increments the element count at queue +0x20. This establishes shared ownership on insertion; it does not by itself establish the exact pop/eviction policy.
- FUN_180522840 reads a queue element by logical index and copies its shared pointer into the output pair. FUN_180522890 grows the backing slot array geometrically. These are ring/deque mechanics, not the FaceShift image queue.
- FUN_18050f000 is the legacy Kinect acquisition path. Its construction evidence helps recover FaceShift's internal combiner contract, but none of these legacy SDK calls should be carried into the libfreenect2 backend.

Open: recover the numeric contents/type of DAT_1805cbb80; identify all constructors/callers of FUN_180517a50; trace FUN_180522c60 (combined-queue extraction) and queue-pop helpers to prove ownership/eviction semantics.


## Combined FrameCombiner queue drain semantics — 2026-11-29

Sources: coso.pseudo.part-048, FUN_180522c60, FUN_180522c20, FUN_180522d40 and FUN_180528a30; coso.pseudo.part-047, FUN_18051a3a0.

- FUN_18051a3a0 drains the per-sensor FrameCombiner output in a loop: it calls FUN_180522c60, stops when the returned shared object is empty, and otherwise forwards the returned shared pointer to the downstream image queue's virtual +0x08 enqueue method. The batch counter is incremented once per drained combined item; reaching the configured batch threshold triggers FUN_18051b190.
- FUN_180522c60 serializes access with the combiner mutex, checks whether the combined queue at +0x90 has an item, copies the queue's front shared pointer to its output using FUN_180528a30, and then calls FUN_180522d40 to remove that queue entry.
- FUN_180522d40 releases the queue slot's shared-pointer reference, decrements the element count, and advances the circular head index when entries remain; when the queue becomes empty it resets the head index. The returned output keeps its own shared reference, so the item remains alive while the downstream enqueue is performed.
- This confirms the combined queue is a consumable FIFO-like handoff, not merely a persistent history. The separate per-stream histories remain candidate stores for matching; the combined queue is drained into the downstream image queue.
- This does not yet reveal whether `FUN_180522f80` can emit multiple combined frames per incoming sensor frame in every path, nor the exact shared payload's concrete dynamic type/ABI.


## FrameCombiner candidate selection details — 2026-11-29

Further inspection of FUN_180522f80 in coso.pseudo.part-048 and its caller FUN_18051a3a0 in part-047:

- The caller passes a requested-stream bitmask derived from three settings: bit 0 from sensor setting +0x30, bit 1 from +0x50, bit 2 from +0x70. This is the per-sensor combiner request mask; semantic stream names remain unknown.
- FUN_180522f80 first asks the incoming frame for three stream-presence predicates at vtable byte offsets +0x48, +0x08, and +0xF0. If all requested bits are present, the incoming frame is placed directly into the combined queue at combiner +0x90.
- If streams are missing, the function selects the corresponding per-stream history queues at combiner +0x30, +0x60, and the remaining stream queue, then searches stored frames by the frame timestamp virtual at byte offset +0xA8.
- Candidate matching is nearest-timestamp selection: for each relevant history, it scans queued candidates, computes the difference against the current frame timestamp, and retains the candidate with the smallest nonnegative difference within the current comparison bound. The scan stops when the current frame timestamp exceeds the oldest candidate timestamp plus the tolerance at +0xC4. The chosen candidate's stream payload is copied/merged into the working frame through helper functions before the combined frame is queued.
- The candidate scan uses global constants DAT_1805cbbe0 and DAT_1805ce508 to initialize/represent a comparison bound. Their exact bit patterns and numeric interpretation have not yet been recovered; do not describe them as a known duration.
- The timestamp used by the combiner is a `double` returned by the frame's virtual method at byte offset +0xA8. Sensor.cpp also samples this value alongside another clock value returned by virtual +0xE0 and feeds the pair to GlobalClockSynchronizer::add_time_sample. Thus the adapter must preserve a coherent timestamp domain and must not compare raw libfreenect2 timestamps directly to FaceShift clock values without reproducing the clock mapping.
- Stream predicates remain anonymous pending raw vtable/RTTI evidence. No color/depth/IR assignment is justified yet.
