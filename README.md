# 8 Ball Pool AI (Android starter)

A GitHub-ready Kotlin Android companion project for visual pool-shot analysis and offline practice.

## Current implementation
- Android app shell and overlay permission flow.
- Floating transparent aim-guide overlay with a sample table/trajectory.
- Starter color-based board candidate detector (`BoardDetector`).
- Geometry helpers for straight, bank, kick and spin-offset guides.
- Offline practice screen with example calculations.

## Important implementation boundary
This project does **not** read, dump, inject into, or modify MiniClip/8 Ball Pool process memory, nor bypass game protections. It is designed as a screen-analysis companion. Live screen capture requires an explicit Android MediaProjection consent flow; the current build deliberately ships a sample overlay and detector API rather than silently capturing the screen.

## Build
1. Install Android Studio (or use GitHub Codespaces/another Gradle environment).
2. Open this repository as a Gradle project.
3. Use JDK 17 and Android SDK 35.
4. Build with `./gradlew assembleDebug` (add the Gradle wrapper from Android Studio if absent).
5. Install `app/build/outputs/apk/debug/app-debug.apk`.

## Next engineering steps
1. Add a foreground MediaProjection service and ImageReader frame pipeline after the Android consent dialog.
2. Replace the heuristic detector with table-region segmentation + circularity checks and temporal tracking.
3. Add manual correction handles for cue/object ball identity, because visual-only detection is uncertain on animations, shadows and overlapping balls.
4. Add collision simulation with ball radius, friction, restitution, spin transfer and pocket geometry.
5. Calibrate table bounds and screen scaling for each device orientation/resolution.

## Permissions
- `SYSTEM_ALERT_WINDOW`: user-approved floating overlay.
- Screen capture: not currently requested; must be granted explicitly by the user through Android's system dialog when implemented.

## License
MIT
