# Kinect v2 sustained live capture — 2026-11-29

## Test
Command:
```powershell
& ".\adapter\build-libfreenect2-sdk\Release\libfreenect2_device_probe.exe" "007406443747" 600
```

Device: Kinect v2, serial `007406443747`; Windows x64; libfreenect2 0.2.0.

## Observed result
- Device enumerated, opened, started, stopped, and closed successfully.
- 600 valid Color+Depth frame maps received.
- Depth: 512x424, Float, 4 Bpp, status 0.
- Color: 1920x1080, BGRX, 4 Bpp, status 0.
- Nonzero-status pairs: 0.
- Incomplete maps: 0.
- Listener wait timeouts: 0.
- Elapsed: 40.616 s.
- Probe's consumed valid-pair rate: 14.77 pairs/s.
- Absolute Color/Depth timestamp delta: min 179, mean 179.67, max 180 ticks (~17.9–18.0 ms using the v0.2.0 header's ~0.1 ms tick documentation).

## Packet warnings
At startup the log reported one RGB parser packet-size/sequence mismatch and two depth parser packet-loss notices (each reported one packet). No further parser warnings appeared in the captured output after the initial section. These did not cause invalid frame status, incomplete maps, or listener timeouts in this run. Keep them documented; do not claim a completely error-free USB transport.

## Cadence caveat
The displayed pair timestamps advance by approximately 533–534 ticks (~53.3–53.4 ms) between sampled output lines. This implies a timestamp cadence around 18.7 pairs/s for those displayed samples, which differs from the probe's wall-clock consumed rate of 14.77 pairs/s. The current probe does not report timestamp-gap distributions or count skipped sensor frames, so these figures must not be conflated. Extend diagnostics to track consecutive depth/color timestamps, gap histograms, and sequence/cadence separately before choosing production queueing policy.

## Milestone
Confirmed: sustained live device open/start/capture/stop/close for 600 complete paired maps with valid frame status and no listener timeouts. This is a strong acquisition milestone, not proof of lossless USB transport, calibrated registration, FaceShift compatibility, plugin loading, or tracking.

## Next
1. Improve probe telemetry: report timestamp deltas between consecutive depth frames and consecutive color frames, min/mean/max and gap histogram; report wall-clock rate independently; optionally count apparent skipped periods against an explicitly measured nominal cadence.
2. Add a separate registration diagnostic using libfreenect2 `Registration` and device factory camera parameters. Preserve raw input planes and report registered output dimensions/formats; do not use arbitrary resize.
3. Validate registration geometry visually / with known targets, then compare against FaceShift's recovered calibration and coordinate contract. Do not label libfreenect2 registration as FaceShift-compatible without that comparison.
