# OpenNI2 experiment — Kinect v2 / libfreenect2

This folder contains an experimental working copy of libfreenect2 OpenNI2
driver sources, kept separate from the native FaceShift Kinect plugin work.

Upstream project: https://github.com/OpenKinect/libfreenect2
Original working directory: C:\KinectDev\libfreenect2-openni2-test

## Current investigation

Goal: investigate FaceShift 2015 freezing during Kinect v2 initialization
when using the experimental libfreenect2 OpenNI2 driver.

## Confirmed observations (2026-12-01)

- The experimental DLL pair opens NiViewer and captures successfully.
- NiViewer was closed normally five times using the window close control.
- The same experimental DLL pair caused FaceShift to freeze during startup.
- Restoring the original FaceShift DLLs made FaceShift open normally again.
- The experimental DLL pair has not been reinstalled in FaceShift since then.

## Source changes to review

- SyncMultiFrameListener wait interruption and reset methods.
- DeviceDriver stop/start and frame handling.
- DepthStream buffer-size guards.
- ColorStream and VideoStream property reporting/setter changes.

## Scope

This folder is a source snapshot for analysis. Build directories, generated
binaries, local backups, and nested Git metadata are intentionally excluded.
