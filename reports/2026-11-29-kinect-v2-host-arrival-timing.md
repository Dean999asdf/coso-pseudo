# Kinect v2 host-arrival timing probe — 2026-11-29

## Purpose

The previous 600-pair capture completed in 40.706 seconds (14.74 pairs/s), while the received Color and Depth timestamps advanced by approximately 533–534 ticks per pair (about 53.3–53.4 ms using the libfreenect2 header's approximate 0.1 ms tick). This left a difference between the device timestamp span and host wall-clock duration.

## Instrumentation added

`adapter/tests/Libfreenect2DeviceProbe.cpp` now records `std::chrono::steady_clock::now()` immediately after each successful `SyncMultiFrameListener::waitForNewFrame` return. It reports:

- Host pair-arrival span from first to last successful wait.
- Minimum, mean, and maximum host inter-arrival interval.
- Existing independent Color and Depth device timestamp gap statistics.
- Existing within-pair timestamp delta and total wall-clock elapsed time.

The host timestamp is taken before frame lookup, validation, console output, or listener release.

## Measurement limits

This is the time at which the paired listener map becomes available to this consumer. It is not a measurement of USB packet arrival, sensor exposure time, or internal queue depth. It cannot alone establish the exact sensor cadence or count dropped frames.

## Status

- Source change committed to `work/2026-11-29-remap-sync`.
- **Not yet compiled or runtime-tested on the user's Windows machine.**
- Next: rebuild `libfreenect2_device_probe`, run 600 pairs with serial `007406443747`, and save the complete output.

## Commands

~~~powershell
cmake --build .\adapter\build-libfreenect2-sdk --config Release --target libfreenect2_device_probe

& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_device_probe.exe" "007406443747" 600
~~~

## Next engineering stage

After the host timing measurement, compare the original FaceShift geometry setup (`FUN_18050fb20`) with libfreenect2 factory Registration. Keep confirmed dimensions, intrinsics/extrinsics, projection conventions, depth units, mirroring/rotation, and output-plane expectations separate from assumptions. Do not feed registered planes into FaceShift until the calibration and pixel contract are reconciled.
\n\n## Results and interpretation (user run, 2026-11-29)\n\n- 600 valid pairs; 0 bad-status pairs; 0 incomplete maps; 0 timeouts. Total elapsed 40.681 s.\n- Host pair-arrival span: 40,000.20 ms. Host inter-arrival min/mean/max: 64.10 / 66.78 / 133.43 ms (599 intervals).\n- Color and Depth timestamp gap distributions: min/mean/max 533 / 534.22 / 1067 ticks, 599 samples each; the displayed most-common gaps in the preceding run were 533 and 534 ticks. Within-pair delta remains 179–180 ticks.\n- **Clock-scale correction:** the installed v0.2.0 header comment says roughly/exactly 0.1 ms, but current upstream documentation specifies 0.125 ms/tick. The user's independent measurements corroborate 0.125 ms: 534.22 × 0.125 = 66.7775 ms, matching the host inter-arrival mean; the earlier 320,000-tick span × 0.125 = 40,000 ms, matching the 40,000.20 ms host span.\n- Therefore the apparent 8.7-second difference was a unit-conversion mistake, not a measured queue backlog. Both clocks indicate roughly 15 pairs/s. The host-arrival instrumentation is complete; no further timing run is currently required.\n- Measurement boundary remains: host arrival is when the paired listener returns to this consumer, not USB packet arrival or sensor exposure time. This result does not establish exact sensor cadence or dropped-frame count.\n- Next priority: FaceShift geometry/calibration comparison with libfreenect2 factory Registration.\n