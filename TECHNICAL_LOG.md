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
