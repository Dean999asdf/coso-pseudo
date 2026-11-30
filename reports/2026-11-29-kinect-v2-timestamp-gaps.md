# Kinect v2 600-pair timestamp-gap report — 2026-11-29

## Environment and command

- Hardware: Microsoft Kinect v2
- Serial: 007406443747
- Backend: user's Windows build of libfreenect2 v0.2.0
- Target: adapter/tests/Libfreenect2DeviceProbe.cpp
- Requested paired frames: 600

The user pulled the latest work branch, rebuilt libfreenect2_device_probe successfully with MSBuild, and ran:

~~~powershell
& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_device_probe.exe" "007406443747" 600
~~~

## Capture summary

| Metric | Result |
|---|---:|
| Valid Color+Depth pairs | 600 |
| Pairs with nonzero status | 0 |
| Incomplete frame maps | 0 |
| Listener wait timeouts | 0 |
| Elapsed wall-clock seconds | 40.706 |
| Observed pair delivery rate | 14.74 pairs/s |
| Within-pair Color-vs-Depth delta min/mean/max | 179 / 179.67 / 180 ticks |

Input modes remained Depth 512x424 Float, 4 Bpp, and Color 1920x1080 BGRX, 4 Bpp.

## Consecutive device timestamp gaps

libfreenect2 v0.2.0 documents timestamps in approximately 0.1 ms ticks.

| Stream | Min gap | Mean gap | Max gap | Samples |
|---|---:|---:|---:|---:|
| Color | 533 | 534.22 | 1067 | 599 |
| Depth | 533 | 534.22 | 1067 | 599 |

Exact most-common gap histogram, identical for both streams:

| Gap (ticks) | Count | Approximate time |
|---:|---:|---:|
| 533 | 399 | 53.3 ms |
| 534 | 199 | 53.4 ms |
| 1067 | 1 | 106.7 ms |

Depth timestamps in the first and last displayed pairs were 1,389,508 and 1,709,508. Their difference is 320,000 ticks, approximately 32.0 seconds. This is about 8.706 seconds shorter than the 40.706-second wall-clock capture duration.

## Parser log

One startup warning appeared:

- [RgbPacketStreamParser] packetsize or sequence doesn't match!

No depth packet-loss warning appeared in this run. Parser silence does not prove lossless USB transport.

## Interpretation

- Both streams have identical listener-delivered timestamp-gap distributions, and their within-pair timestamp delta remains tightly clustered at 179–180 ticks. This is useful evidence of stable paired delivery by the listener.
- The common 533/534 tick interval is approximately 53.3–53.4 ms, or about 18.7 intervals per device-timestamp second. The host-observed pair delivery rate is 14.74 pairs/s. These rates differ.
- The difference between device timestamp span (~32.0 s) and wall-clock duration (40.706 s) is an observation, **not a measured 8.7-second queue latency**. The clocks have no established common origin and buffering/consumer effects have not been isolated.
- The single 1067-tick interval is approximately twice the common interval. It is consistent with one missing delivery interval, but does not identify whether or where a frame was dropped.
- These are statistics for frame maps received by this probe, not proof of the Kinect's native sensor cadence or exact hardware frame-loss count.

## Next diagnostic

Add host steady-clock arrival timestamps immediately after each successful waitForNewFrame. Report inter-arrival min/mean/max and total host-time span over the same 600 received pairs, while retaining the separate Color and Depth device timestamp histograms and within-pair skew. This will help distinguish slow consumer delivery from device timestamp cadence. Do not add artificial sleeps to the baseline run.

After this, continue comparing FaceShift's original geometry/calibration path (notably FUN_18050fb20) against libfreenect2 factory Registration. Registration output is not yet approved as a FaceShift replacement.

## Project status boundary

This test validates capture and timestamp telemetry only. It does not build/load a FaceShift Qt plugin, prove FaceShift calibration compatibility, or demonstrate facial tracking.
\n\n## Correction added after host-arrival correlation (2026-11-29)\n\nThe v0.2.0 header comment says approximately 0.1 ms/tick, but current upstream libfreenect2 documentation specifies 0.125 ms/tick and typical 533-tick increments at 15 Hz. The later host-arrival run measured 534.22 ticks per received pair on average and 66.78 ms mean host inter-arrival. At 0.125 ms/tick, 534.22 ticks = 66.7775 ms. Likewise, the earlier 320,000-tick first-to-last span is 40,000 ms, not 32,000 ms. This reconciles the apparent 8.7-second difference: it was caused by treating the imprecise 0.1-ms header comment as exact. It is not evidence of an 8.7-second listener backlog. Keep raw tick thresholds; use 0.125 ms/tick for human-readable interpretation with the above documentation caveat.\n