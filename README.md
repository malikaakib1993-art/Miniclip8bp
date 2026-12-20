# 8 Ball Pool Pro (Android)

An offline Android training simulator for 8-ball pool. This is an independent practice app, not a modification or automation tool for MiniClip/8 Ball Pool.

## Features
- Interactive 2D table with cue ball and object balls
- Aim guide with cue direction, ghost-ball target, and predicted object-ball path
- Straight, bank, double-bank, and combination-shot training presets
- Simplified collision and cushion physics with predicted post-shot positions
- Offline practice opponent with Easy, Medium, and Hard shot selection
- Power control, shot execution, reset, and local-only operation

## Build
1. Open this folder in Android Studio (Giraffe or newer).
2. Let Gradle sync.
3. Run the `app` configuration on an Android device or emulator (min SDK 24).

The app uses Jetpack Compose and has no network permission or backend dependency.

## Physics note
The simulator uses a simplified 2D equal-mass collision model, friction, and cushion restitution. It is designed for learning and practice; it does not claim pixel-perfect parity with the commercial game.
