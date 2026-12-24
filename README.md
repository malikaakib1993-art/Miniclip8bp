# 8 Ball Pool AI

Android app (Kotlin) for practising pool offline, with an experimental screen overlay.

## Offline practice
- Pool table with collisions, cushions, friction and pockets.
- Spin: follow, draw, left and right. Drag the dot on the white ball.
- Aim and ball path preview that uses the same simulation as the real shot.
- Practice bot with three levels.
- Shot finder for straight, bank, double bank, kick, cushion and trick shots: on the current table, or on a ready-made example.
- 2 Players: solids and stripes, turns, fouls with ball in hand, and win or loss on the 8-ball. Pockets are not called.

## Overlay (experimental)
Outlines the table and balls it finds on screen. A floating 8-ball icon hides or shows the outlines, opens the practice shots, or stops everything. It asks for Android's screen capture permission, and it does not predict shots.
It does not read or change any other app's memory. Using an overlay in an online game can break that game's rules and get an account banned.

## Build
Every push to `main` builds an APK in GitHub Actions. To build it yourself, use JDK 17 and Android SDK 35:

    ./gradlew testDebugUnitTest assembleDebug

To let new APKs install over old ones, set the repository secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` (key alias `eightballai`).
