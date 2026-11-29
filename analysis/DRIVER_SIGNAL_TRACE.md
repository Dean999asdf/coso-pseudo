# MSKinectSensorDriver worker and signal trace — 2026-11-29

## Confirmed construction path

- FUN_1804fee90 is the shared-pointer factory for fs::MSKinectSensorDriver.
- It constructs the derived object with FUN_180503a10.
- FUN_180503a10 calls FUN_18051c4c0 (base fs::SensorDriver constructor), installs fs::MSKinectSensorDriver::vftable, and allocates one additional pointer-sized member at full-object offset +0x18.
- FUN_180504d60 is the derived deleting-destructor path: it frees that extra member and calls FUN_18051c7b0 for base cleanup.

## Legacy Kinect SDK discovery path

FUN_180506250 is tied by its log source metadata to:

.../MSKinectSensorPlugin/src/MSKinectSensorDriver.cpp:0x52

It performs the following visible operations:

1. Calls imported SDK ordinals Ordinal_5 and Ordinal_6 to enumerate/check a Kinect SDK object. The exact ordinal signatures/names are not recovered.
2. Makes virtual calls at offsets +0xD0 and +0x10 on the enumerated SDK object.
3. On success, logs “MS Kinect device connected.”
4. Constructs the legacy fs::MSKinectSensor via FUN_18050f680.
5. Registers the sensor with FUN_18051b490.
6. Invokes FUN_1805049e0 with the implementation pointer at driver-state +0x60.

## Signal mapping

The state constructor FUN_18051c1d0 gives a reliable mapping between each signal’s vptr and its implementation holder:

| State signal | Type | Implementation holder | Evidence |
|---|---|---|---|
| +0x50 | void() | +0x60 | Worker subscribes here; FUN_180506250 invokes holder +0x60 after sensor registration |
| +0x70 | void() | +0x80 | Constructor only; emitter not mapped |
| +0x90 | void() | +0xA0 | Both worker-loop candidates invoke holder +0xA0 during their periodic path |
| +0xB0 | void() | +0xC0 | Constructor only; emitter not mapped |
| +0xD0 | void() | +0xE0 | Second worker subscription; emitter not mapped |
| +0xF0 | void() | +0x100 | Constructor only; emitter not mapped |
| +0x110 | void(const std::string&) | +0x120 | Constructor only; emitter not mapped |

FUN_18051d7e0 and FUN_18051d990 both call FUN_1805049e0 with driver-state +0xA0, which maps to the third signal (+0x90). This is distinct from the first signal (+0x50) subscribed by the worker and emitted on the device-discovery path.

The first subscription (+0x50) is structurally associated with device discovery/registry update. Do not name it “device connected” or “refresh” as a proven API semantic until the thunk’s member-function pointer is recovered. The second subscription (+0xD0) still has no identified emitter.

## Implications for the libfreenect2 replacement

- The old driver has a distinct Kinect SDK enumeration stage. A native libfreenect2 replacement must supply device discovery/open/close itself rather than assuming the old SDK-facing discovery code can be reused.
- Keep the generic FaceShift SensorDriver/registry/signal contract separate from the Kinect-specific acquisition backend.
- Do not copy the legacy Kinect SDK COM vtable offsets (+0xD0/+0x10) into a new adapter; they belong to the enumerated SDK object, not the FaceShift sensor interface.
- No thread start/stop/join behavior is resolved. Do not implement teardown based on destructor order alone.

## Still unresolved

1. Raw bytes/disassembly and actual bound member pointers for LAB_18051d9f0 and LAB_18051da00.
2. Emitter call sites for state signal +0xD0 (implementation +0xE0).
3. QWORD contents and RTTI/COL metadata for fs::MSKinectSensorDriver, fs::SensorDriverThread, and fs::Thread vtables.
4. Explicit thread start/run path and safe stop/wakeup/join semantics.
5. Actual adapter/plugin implementation, Windows x64/MSVC build, FaceShift load and hardware integration.

Progress remains approximately 55%. This trace adds reverse-engineering evidence only; no native implementation, build, or runtime test was performed. Original binary and Release V1.0 remain untouched.


## Additional confirmed signal role — 2026-11-29

FUN_180506250 calls FUN_180504760 with driver-state +0x120 and a string on both the SDK-enumeration-failure and no-compatible-device branches. The state constructor maps +0x120 to the implementation holder for signal<void(const std::string&)> at state +0x110. This confirms +0x110 is used for user-facing status/error messages.

The two void() dispatch paths remain distinct:
- state +0x50 (implementation +0x60): invoked after successful legacy sensor discovery/registration.
- state +0x90 (implementation +0xA0): invoked by the periodic worker loops.

The worker's second subscription at +0xD0 (implementation +0xE0) still has no mapped emitter. No member-function pointer from either callback thunk has been decoded.


## Additional confirmed signal role — 2026-11-29

FUN_180506250 calls FUN_180504760 with driver-state +0x120 and a string on both the SDK-enumeration-failure and no-compatible-device branches. The state constructor maps +0x120 to the implementation holder for signal<void(const std::string&)> at state +0x110. This confirms +0x110 is used for user-facing status/error messages.

The two void() dispatch paths remain distinct:
- state +0x50 (implementation +0x60): invoked after successful legacy sensor discovery/registration.
- state +0x90 (implementation +0xA0): invoked by the periodic worker loops.

The worker’s second subscription at +0xD0 (implementation +0xE0) still has no mapped emitter. No member-function pointer from either callback thunk has been decoded.


## Derived SDK interface cleanup candidate

FUN_180506be0 locks driver-state +0x40, checks the MSKinectSensorDriver pointer-holder at full-object +0x18, calls the stored SDK interface's virtual slot +0x10 if non-null, and clears the pointer. This is consistent with releasing the legacy SDK interface reference. The common COM interpretation of vtable slot +0x10 as Release is only a hypothesis until the interface type/ABI is identified.

The Ghidra worker exporter was extended (commit 76be620) to include this function, the derived driver factory/constructor/discovery/destructor, and the two signal-dispatch helpers. It remains unexecuted; no exported machine-code evidence has been produced yet.
