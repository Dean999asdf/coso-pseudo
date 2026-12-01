# FaceShiftOpenNITest — OpenNI2 logging investigation

Date: 2026-12-01
Branch: `work/2026-11-29-remap-sync`
Scope: interpretation of the six historical logs supplied by the user from `%TEMP%\FaceShiftOpenNITest\Log`. No source, DLL, build output, or installed FaceShift file was changed.

## Context

The user inspected the OpenNI configuration files and found the active configuration beside FaceShift's sensor plugin:

`C:\Program Files\faceshift\fsStudio\PlugIns\sensors\OpenNI.ini`

Observed contents:

```ini
[Log]
Verbosity=0
LogToConsole=0
LogToFile=1
[Device]
;Override=""
[Drivers]
;Repository=OpenNI2/Drivers
```

The loaded OpenNI core module was identified as:

`C:\Program Files\faceshift\fsStudio\Plugins\sensors\OpenNI2.dll`

The log files inspected were:

- `2026_11_26__23_12_03_3012.log` (4154 bytes)
- `2026_11_26__23_15_22_1512.log` (5499 bytes)
- `2026_11_26__23_23_00_10644.log` (5502 bytes)
- `2026_11_26__23_27_36_8484.log` (5502 bytes)
- `2026_11_26__23_45_58_3196.log` (5499 bytes)
- `2026_11_26__23_46_52_8260.log` (5499 bytes)

These logs identify OpenNI 2.2.0 (Build 32)-Win32 and an isolated driver repository at:

`C:\Users\DANIEL~1\AppData\Local\Temp\FaceShiftOpenNITest\OpenNI2\Drivers`

Kinect serial reported: `007406443747`.

## Confirmed observations

### First session — 2026-11-26 23:12

The log reports registration of three device URIs:

- `freenect2://0?serial=007406443747`
- a URI variant with `depth-size=640x480`
- a URI variant with `depth-size=512x424`

It then reports:

1. `Trying to open device by URI '(NULL)'`
2. `deiveOpen: freenect2://0`
3. `Opening device freenect2://0`
4. `Device: createStream(depth)`
5. `Freenect2Driver::Device: start()`
6. `Device: createStream(color)`
7. `Freenect2Driver::Device: start()`
8. `Device: createStream(ir)`
9. `Freenect2Driver::Device: start()`

The file ends immediately after the final `start()`. It contains no subsequent stop, close, frame-delivery, or explicit error message.

The log also contains warnings that OpenNI cannot find `oniDriverCreate` in auxiliary DLLs such as `freenect2.dll`, `libusb-1.0.dll`, and `turbojpeg.dll` while scanning the driver directory. These warnings alone do not establish a functional failure; those files are dependencies, not necessarily OpenNI driver plugins.

### Five later sessions

The logs at 23:15, 23:23, 23:27, 23:45 and 23:46 show a URI-specific open attempt, followed by device close, `Device::stop()` and `Device::close()`. They do not show the same Depth/Color/IR stream creation sequence seen in the first log.

## Interpretation and limits

- The evidence proves that the isolated executable/test named `FaceShiftOpenNITest` requested Depth, Color and IR in the first logged session and reached a `Device::start()` call after each stream creation.
- It does **not** prove that the FaceShift Studio application itself requested IR. The test executable and `fsStudio.exe` must not be conflated.
- The truncated final log does **not** prove that execution froze inside `start()`. Other possibilities include process termination, forced closure, logger interruption, or a hang after the last recorded message.
- The five later logs show open/close activity but do not establish why that test path did not create streams.
- No current process state can be inferred from a later `Get-Process` query; the logs are historical.
- The OpenNI core configuration beside the FaceShift plugin has file logging enabled and verbosity 0. This is a configuration observation, not proof that the six logs came from fsStudio; their path explicitly identifies the isolated `FaceShiftOpenNITest` directory.

## Relationship to source audits

The source audit `2026-12-01-openni2-faceshift-freeze-source-audit.md` found that the experimental driver advertises IR but its listener/worker only delivers Depth and Color. The log above shows the isolated test requested IR, making that contract gap relevant to the test executable. It still does not establish that IR caused the truncated log or that fsStudio requests IR.

The startup/lifecycle audit `2026-12-01-openni2-startup-sequence-audit.md` documents additional source-level lifecycle defects and conditional paths. None is confirmed as the runtime root cause by these historical logs.

## Next diagnostic — minimal and controlled

Do not replace installed DLLs or alter the FaceShift installation based on this log alone.

If the OpenNI test is resumed, capture one controlled run with low-volume file logging at these boundaries only:

- driver initialize / URI registration
- device open (including whether exact URI or fallback `tryDevice()` is used)
- createStream for each sensor type
- each stream start return
- first Depth callback and first Color callback
- first OpenNI frame publication
- stop and close

Avoid per-frame logging. Record the process exit code and whether the test was closed manually. This will distinguish failure to open, failure to start, and waiting for first frames without requiring a broad new source audit.

## Scope and safety

This was a read-only interpretation of user-provided historical logs and previously inspected configuration output. No source code, DLL, build, or installation was modified. No root cause is claimed.
