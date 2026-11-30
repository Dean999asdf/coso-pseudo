# libfreenect2 live Kinect v2 capture — 2026-11-29

## Environment
- Repository: `Dean999asdf/coso-pseudo`
- Branch: `work/2026-11-29-remap-sync`
- Host build: Windows x64, MSVC 19.51 / Visual Studio 18 2026
- SDK: libfreenect2 0.2.0
- Device serial: `007406443747`

## Verified result
The user built and ran `adapter/tests/Libfreenect2DeviceProbe.cpp` against the actual installed library and connected Kinect v2.

- USB enumeration: 1 valid Kinect v2 found.
- `openDevice(serial)`: succeeded.
- `start()`: succeeded.
- 120 valid Color+Depth frame maps received.
- Depth: 512x424, `Frame::Float`, 4 bytes/pixel, status 0.
- Color: 1920x1080, `Frame::BGRX`, 4 bytes/pixel, status 0.
- Nonzero-status pairs: 0.
- Incomplete frame maps: 0.
- Wait timeouts: 0.
- Elapsed capture loop: 8.580 s.
- Probe-reported valid pair rate: 13.99 pairs/s.
- Absolute Color/Depth timestamp delta: min 179, mean 181.56, max 446 ticks. libfreenect2 v0.2.0 header documents ticks of approximately 0.1 ms; these correspond to about 17.9 ms, 18.16 ms, and 44.6 ms.
- Sample timestamps advanced by about 533 ticks between adjacent displayed pairs (about 53.3 ms).

## Warnings / interpretation
The runtime log included:
- `RgbPacketStreamParser: packetsize or sequence doesn't match!`
- `DepthPacketStreamParser: 1 packets were lost`
- `DepthPacketStreamParser: 3 packets were lost`

These warnings indicate packet/sequence irregularities or packet loss in the USB stream and warrant a longer repeat test. They did not prevent this run from receiving 120 frame maps with status 0, no incomplete maps, and no listener timeouts. Do not call the transport fully stable yet.

The 13.99 pairs/s probe rate and the approximately 53.3 ms timestamp step in sampled pairs are not identical measures. The probe's elapsed interval includes its capture-loop startup/wait behavior; a longer run is needed to characterize sustained cadence and losses. Do not infer the original FaceShift timestamp tolerance from this single run.

## Milestone status
- Confirmed: Windows build/link of the live probe against the installed SDK.
- Confirmed: physical Kinect v2 enumeration, open, start, paired Color+Depth capture, stop, and close.
- Not confirmed: calibrated depth-to-color registration, compatibility with FaceShift's calibration/coordinate contract, legacy depth conversion equivalence, FaceShift plugin ABI/load, sensor enumeration in FaceShift, or facial tracking.

## Next test
Repeat the probe for 600 pairs, with no other Kinect application (including Protonect) running concurrently:

```powershell
& ".\\adapter\\build-libfreenect2-sdk\\Release\\libfreenect2_device_probe.exe" "007406443747" 600
```

Compare packet-loss warnings, status errors, incomplete maps, timeouts, elapsed duration, pair rate, and timestamp deltas. If packet warnings persist, investigate USB 3 controller/port/cable/power and competing device access before treating the stream as production-stable.

After transport stability is characterized, proceed to a separate registration/calibration diagnostic using libfreenect2's factory camera parameters and Registration API. Do not resize the native planes arbitrarily. Keep registration output distinct from proof of FaceShift calibration compatibility.
