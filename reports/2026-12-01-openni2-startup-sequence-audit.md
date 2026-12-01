# OpenNI2 / FaceShift startup sequence — second source audit

Date: 2026-12-01
Branch: `work/2026-11-29-remap-sync`
Scope: read-only audit of OpenNI2 driver lifecycle, OpenNI2 core open path, and native FaceShift sensor startup. No code, DLL, build output, or installation was changed.

## Executive update

This pass found a more direct startup/lifecycle defect than timestamp mismatch:

**The driver's `tryDevice()` fallback can open the Kinect and then lose the object without closing the underlying libfreenect2 device.** This is a confirmed defect in that fallback path. It is conditional: OpenNI2 core calls `tryDevice(uri)` only when the requested URI is not already present in its registered-device list. This driver registers its URI during `initialize()`, so a normal open using the exact enumerated URI should bypass `tryDevice()`. We cannot yet claim FaceShift took the fallback path.

Two additional confirmed lifecycle defects are unconditional in the implementation:
- `deviceClose()` erases the DeviceImpl pointer from the map but never deletes the DeviceImpl object.
- `DeviceImpl::~DeviceImpl()` deletes stream objects before calling `close()`, while `close()` is what stops/joins an active worker. Destruction during capture can therefore race with deleted stream objects.

The native FaceShift Kinect code also confirms that its legacy initialization explicitly configures two independent streams only (stream-kind constants 4 and 1) with separate events. It does not show a third IR stream being opened in this path. This narrows, but does not completely eliminate, the unsupported-IR hypothesis for the OpenNI2 route.

## Evidence and exact source references

### Experimental OpenNI2 driver

`openni2-experiment/src/openni2/DeviceDriver.cpp`, blob `0c4611cd84c64cc571ca94d34679fa48a201abec`:
- Lines 181–192: `DeviceImpl::~DeviceImpl()` calls `destroyStream()`, `deallocStream()`, and only then `close()`.
- Lines 205–213: `DeviceImpl::start()` sets `device_used=true` only when capture starts; it creates the worker and calls `dev->start()`.
- Lines 224–231: `DeviceImpl::close()` calls `dev->close()` only when both `dev` is non-null and `device_used` is true; it then clears `this->dev`.
- Lines 508–552: `Driver::deviceOpen()` opens with `freenect2.openDevice(id)` and passes the result to `setFreenect2Device()` without checking for null.
- Lines 560–579: `Driver::deviceClose()` calls `stop()` and `close()`, erases the map entry, but does not `delete device`.
- Lines 581–589: `Driver::tryDevice()` performs `deviceOpen(uri)`, then `deviceClose(device)`, then re-registers the URI.
- Lines 195–200: `setFreenect2Device()` immediately dereferences the passed device to register listeners; there is no null check.

### OpenNI2 core URI decision

OpenNI2 upstream source:
- `Source/Core/OniContext.cpp`, commit `153c7c6e73fa2f2f6b1f400c99bed06d1eaf2dd8`, lines 408–437: core first searches its already-registered devices for an exact URI match. Only when no match is found does it iterate drivers and call `tryDevice(uri)`.
- `Source/Core/OniDeviceDriver.cpp`, commit `e531d07902b85bd32120172e0a9524bb0afe7be8`, lines 106–115: `DeviceDriver::tryDevice()` also checks registered device URIs before delegating to the driver's `tryDevice()`.
- This experimental driver calls `deviceConnected(&info)` while registering its URI during `Driver::initialize()` (DeviceDriver.cpp lines 441–454 and 470–505).

Conclusion: if FaceShift opens the exact URI emitted by this driver's `initialize()`, OpenNI2 should find the registered device and not call the driver's `tryDevice()`. The leak in `tryDevice()` remains real, but is not automatically the explanation for FaceShift's normal enumerated-device open.

### Native FaceShift Kinect startup

`coso.pseudo.part-047`, blob `b9b56c6a7ff537f66b4c2f5aac1b5f4095361bfd`:
- `FUN_18050f000` creates two independent event handles, then configures stream kind 4 with the first selector and stream kind 1 with the second selector.
- It then calls the device interface's start/configuration method with flag `0x20000`, clears two timestamp fields, and marks the one-shot calibration flag.
- `FUN_18050f2e0` and `FUN_18050f3e0` wait on the two separate event handles and copy into distinct staging buffers.
- The observed native path configures two streams; the numeric stream-kind meanings remain raw observations pending SDK interface identification. No third IR stream-open call appears in this recovered initialization function.

### OpenNI2 per-stream start and shared device lifecycle

`openni2-experiment/src/openni2/VideoStream.cpp`, blob `02f270abc45070d00e7a4fd43ed0a3a25ea384b4`:
- Lines 115–118: `buildFrame()` returns immediately when `running == false`.
- Lines 159–163: `VideoStream::start()` calls `driver_dev->start()` first and only then writes `running = true`.
- Lines 165–169: stopping any individual stream calls the shared `driver_dev->stop()` before setting that stream's `running = false`.

`openni2-experiment/src/openni2/DeviceDriver.cpp`:
- Lines 83–110: the worker waits for a complete Depth + Color map and then attempts to build each stream.
- The listener is constructed with `Frame::Depth | Frame::Color` (line 177); it does not wait for only the currently running OpenNI stream.
- Thus a frame can be discarded during the start race, and stopping one OpenNI stream stops the shared device worker even if another stream remains marked running.
- These are confirmed behavior differences from an ideal independent OpenNI stream lifecycle. They are plausible causes of missing frames/stalls, but we do not yet know whether FaceShift exercises these paths during its frozen startup.

## Ranked findings after this pass

1. **Stream start/stop ownership mismatch** — high priority. `VideoStream::start()` starts the shared device before marking the stream running; `VideoStream::stop()` stops the shared device regardless of whether another stream remains active. This can create lost first frames and a state where one stream remains logically running while capture has stopped.
2. **Destructor order / use-after-free risk** — high priority for shutdown or failed-start cleanup. Stream objects are deleted before the capture worker is stopped and joined.
3. **Conditional `tryDevice()` open/close leak** — severe when the fallback is called, but whether FaceShift invokes it is unknown. The exact enumerated URI path should bypass it.
4. **Depth + Color hardwired pair wait** — medium/high. If either physical callback fails or is delayed indefinitely, neither stream gets published by the worker. Normal Kinect v2 capture has both streams, so this requires a startup trace to connect it to the observed freeze.
5. **IR advertised without a corresponding listener subscription or worker delivery** — remains a contract violation if FaceShift requests IR. Native MSKinect startup evidence shows only two stream configurations, so we should not assume IR is required by the native plugin.
6. **Timestamp replacement** — confirmed compatibility difference, likely relevant to frame timing after startup, but weaker as an explanation for a freeze before first delivery.

## What is still unknown

We still do not have the exact FaceShift OpenNI call sequence or the last driver log line before the freeze. In particular, we do not know:
- whether FaceShift opens the exact URI registered by `initialize()` or enters the `tryDevice()` fallback;
- whether it creates/starts depth and color, and in what order;
- whether it requests or starts IR;
- whether the freeze occurs in `deviceOpen()`, `createStream()`, `start()`, or while waiting for the first frame.

## Next falsifiable diagnostic

Do not replace DLLs yet. First collect the existing driver's messages for one controlled FaceShift startup, especially these already-present messages:
- `Driver: register new uri`
- `deiveOpen` / `Opening device`
- `Device: createStream(depth/color/ir)`
- `Freenect2Driver::Device: start()`
- `DEPTH FRAME` / `COLOR FRAME`
- `Freenect2Driver::Device: stop()` / `close()`

The order and final visible message will distinguish open-path failure, stream-start failure, and first-frame wait. If no existing log capture is available, the next patch should add low-volume file logging only at those lifecycle boundaries, plus a null check on `freenect2.openDevice()`; no per-frame logging.

The `WriteMessage()` macro in `openni2-experiment/src/openni2/Utility.hpp` maps to `DriverServices->log(XN_LOG_INFO, ...)`; `LogError()` maps to `XN_LOG_ERROR`. Therefore these lifecycle messages use the OpenNI2 driver logging service, not a private file logger. Separately, the explicit `OutputDebugStringA()` calls in stream frame code go to the Windows debugger output channel. Whether FaceShift/OpenNI logging is configured to expose INFO messages in the user's current installation is not established.

## Safety

- This pass only read repository source and OpenNI2 upstream source.
- No code or binaries were modified.
- No build or runtime test was performed.
- The report does not claim a confirmed root cause for the FaceShift freeze.
