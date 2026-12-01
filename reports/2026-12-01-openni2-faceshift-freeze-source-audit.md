# OpenNI2 / FaceShift startup freeze — source audit

Date: 2026-12-01
Branch: `work/2026-11-29-remap-sync`
Audited source snapshot: commit `f401bcbd12fcde09f008f4ac0c41ab3eea8f08` (branch head reported by the user)
Scope: read-only source inspection. No code, DLL, build output, or installation was changed.

## Executive finding

The native FaceShift Kinect path and the experimental OpenNI2 path do not implement the same frame-pair contract. The strongest concrete discrepancy is synchronization:

- The native FaceShift path (`FUN_180510990`) waits on independent depth and color events, tracks each stream's timestamp separately, and accepts a pair only when both ready flags are set and the absolute timestamp delta is strictly below a threshold.
- The OpenNI2 path subscribes to both libfreenect2 frame types and waits until both type bits are present, but it does not compare the actual depth and color timestamps. `DeviceImpl::run()` overwrites both timestamps with a synthetic sequence value.

This is a confirmed behavioral difference, not yet proof that it caused the FaceShift startup freeze. A second high-priority compatibility discrepancy is that OpenNI2 advertises an IR stream even though the listener and worker never deliver IR frames. There are also confirmed thread-lifecycle/data-race defects and a depth mirroring off-by-one defect.

## Evidence inspected

- `openni2-experiment/src/openni2/DeviceDriver.cpp`, blob `0c4611cd84c64cc571ca94d34679fa48a201abec`
- `openni2-experiment/src/frame_listener_impl.cpp`, blob `09b0c48e8d88f8d4914a9c41adb4eb74fe621d69`
- `openni2-experiment/include/libfreenect2/frame_listener_impl.h`, blob `7b4a23ff554385cb1c4335e0157b813a2ec2ab37`
- `openni2-experiment/src/openni2/VideoStream.cpp`, blob `02f270abc45070d00e7a4fd43ed0a3a25ea384b4`
- `openni2-experiment/src/openni2/DepthStream.cpp`, blob `a0ee9422967c08340addbece5d90e52b2719a024`
- `openni2-experiment/src/openni2/ColorStream.cpp`, blob `8279e06e1ecc3a0452dfdbd41ee9284135be9095`
- `TECHNICAL_LOG.md`: recovered native behavior for `FUN_180510990`, `FUN_18050f2e0`, `FUN_18050f3e0`, `FUN_18050f000`, and `FUN_180510d40`.

## Confirmed source-level findings

### 1. Native synchronization is timestamp-aware; OpenNI2 synchronization is arrival-bit-aware

Native FaceShift:
- Keeps depth and color ready flags independently at helper offsets `+0x40` and `+0x41`.
- Keeps separate stream timestamps at `+0x50` and `+0x58`.
- Waits on the older stream first (33 ms timeout), then tries the other stream (17 ms timeout).
- Repeats until both streams are ready and the absolute timestamp delta is strictly less than `DAT_1805cbb70`. The numeric threshold is not yet recovered.
- Copies each acquired stream into FaceShift-owned buffers and releases the temporary device frame/accessor.

OpenNI2:
- Constructs `SyncMultiFrameListener(Frame::Depth | Frame::Color)`.
- `hasNewFrame()` is exactly `ready_frame_types_ == subscribed_frame_types_`.
- `waitForNewFrameOrStop()` returns after both subscribed frame types have arrived; there is no timestamp-skew comparison in this listener.
- In `DeviceImpl::run()`, timestamps are replaced by `seqNum * 33369`. Because the loop visits Depth before Color, the counter increments on Depth and both members of a returned pair normally receive the same synthetic timestamp.

Implication:
- The OpenNI2 path can pair frames that arrived as a complete set without proving that their sensor timestamps are acceptably close.
- FaceShift's native path explicitly enforces a timestamp relationship. If the FaceShift processing or downstream synchronizer relies on meaningful timestamps, the synthetic equal timestamps hide the actual pair skew.
- This may cause bad frame pairing or downstream stalls, but does not by itself explain a startup freeze before the first frame. Runtime trace is needed to establish where the freeze occurs.

### 2. IR is advertised but never delivered

- `DeviceImpl::getSensorInfoList()` returns three sensors: Depth, Color, and IR.
- The listener subscribes only to Depth and Color.
- `DeviceImpl::run()` iterates only Depth and Color.
- `IrStream` is allocated and returned by `createStream(ONI_SENSOR_IR)`, but no IR frame can be published by this worker.
- The native FaceShift Kinect initialization evidence records only the depth and color stream opens (selectors 4 and 1); it does not establish an IR stream open in this path.

Implication:
- Advertising IR creates an API promise that the implementation does not fulfill. If FaceShift probes/starts IR or waits for its first frame, this can produce a hang or timeout.
- This is a high-priority compatibility candidate. It is not proven that FaceShift requests IR during this failing initialization.

### 3. Cross-thread state is not synchronized

- `DeviceImpl::run()` reads plain `bool device_stop` in its worker loop.
- `DeviceImpl::stop()` writes `device_stop = true` from the caller thread before interrupting the listener and joining the worker.
- `VideoStream::buildFrame()` reads plain `bool running` on the worker thread.
- `VideoStream::start()/stop()` write `running` on the caller thread.

These are unsynchronized cross-thread accesses. Under the C++ memory model, they are data races (undefined behavior), unless external synchronization not visible in these files establishes a happens-before relation. The listener mutex protects its own interruption/frame-map state, but it does not protect these booleans.

Implication:
- This is a confirmed correctness defect and a plausible source of nondeterministic hangs or lifecycle failures. It needs a controlled fix and stress test, but should not be changed in this audit commit.

### 4. Device destruction stops the worker too late

The `DeviceImpl` destructor calls `deallocStream()` before `close()`; `close()` is where `stop()` joins the worker thread. If destruction occurs while capture is active, the worker can still call `getStream()` / `buildFrame()` while the stream objects are being deleted.

Implication:
- Potential use-after-free during active-device destruction. Correct order is to stop/join first, then destroy stream objects and registration/device resources. This is source-level risk; no runtime reproduction has been made.

### 5. Depth mirroring has an off-by-one write

In `VideoStream::copyFrame(float*, ... uint16_t*, ...)`, the mirrored branch does:
- `dst += width`
- then writes `width` samples using `*dst--`.

The first write is at index `width`, one element past the row. It then writes indices `width-1` through `1`, leaving index `0` untouched. The final row writes beyond the destination buffer. Default mirroring is false, so this defect is activated only if the mirroring property is enabled.

The ColorStream mirror implementation is separate and must not be assumed to share this exact defect.

### 6. Resolution modes are not resampling modes

- Native FaceShift defaults both Kinect v1 selectors to mode 2 = 640x480.
- OpenNI2 DepthStream advertises both 512x424 and 640x480.
- OpenNI2 ColorStream advertises 1920x1080 and 512x424.
- `VideoStream::buildFrame()` sets frame metadata to the requested mode, then copies only `min(source, destination)` width/height. It does not resize.
- DepthStream zeroes the destination if the source is smaller, then copies the top-left overlap. Thus a 640x480 request backed by a 512x424 Kinect v2 frame is a 640x480 buffer containing a 512x424 image plus zero-filled remainder, not a true 640x480 resample.
- The registered color path creates a 512x424 registration frame; unregistered color is 1920x1080 BGRX/RGBX converted to RGB888.

Implication:
- A FaceShift request for 640x480 would not receive the same geometry as the native plugin's 640x480 Kinect v1 stream. Whether FaceShift requests that mode through OpenNI2 remains unknown.

## Ranked hypotheses for the freeze

1. **Unsupported/misrepresented IR stream** — high priority to falsify. The API advertises IR but the worker never publishes it. If FaceShift starts or waits for IR, this is a direct contract violation.
2. **Stream-start / lifecycle mismatch plus unsynchronized state** — high priority. Worker state and per-stream running state are data-racy; stopping either stream stops the shared device worker even if the other stream remains active.
3. **Timestamp contract mismatch** — confirmed difference, medium priority for startup freeze and high priority for stable frame processing. The OpenNI2 path discards device timestamps and native FaceShift does timestamp-aware pairing.
4. **Resolution contract mismatch** — medium priority. The advertised 640x480 mode is not a true conversion from 512x424 and may expose partly zero-filled frames.
5. **Depth mirror off-by-one** — confirmed bug if mirroring is enabled; more likely to corrupt frames than to freeze initialization.

## Next investigation steps (read-only first)

1. Recover the exact FaceShift/OpenNI startup call sequence from available logs/source evidence: which sensor types are enumerated, which streams are created, and in what order are `start()` and first-frame waits called?
2. Check whether FaceShift requests IR. If it does, this is the first direct explanation to test. If it does not, de-prioritize IR.
3. Add diagnostic-only trace points (or inspect existing logs) around Driver initialize, deviceOpen, createStream, VideoStream::start, DeviceImpl::start, first depth/color callback, first OpenNI raiseNewFrame, stop, and close. Avoid per-frame verbose logging.
4. Record the real Color and Depth timestamps at the OpenNI boundary before they are overwritten. Measure pair skew and compare with native timestamp policy; do not assume a numeric native threshold until `DAT_1805cbb70` is recovered.
5. Only after the call sequence is known, make a separate experimental patch for one confirmed defect at a time. Preserve the current snapshot and original binaries.

## Safety / scope

- No source code was changed in this audit.
- No build, DLL replacement, FaceShift runtime test, or NiViewer test was performed.
- This report identifies source-level defects and compatibility hypotheses; it does not claim a confirmed root cause for the FaceShift freeze.
