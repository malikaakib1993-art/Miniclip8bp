# 8 Ball Pool AI

Android app (Kotlin) for practising pool offline, with an experimental screen overlay.

## Offline practice
- Pool table with collisions, cushions, friction and pockets.
- Spin: follow, draw, left and right. Drag the dot on the white ball.
- Aim and ball path preview that uses the same simulation as the real shot.
- Practice bot with three levels.
- Shot finder for straight, bank, double bank, kick, cushion and trick shots. It only reads the app's own practice table.
- Two saved positions to practise from.
- 2 Players: solids and stripes, turns, fouls with ball in hand, and win or loss on the 8-ball. Pockets are not called.

## Overlay (experimental)
Finds the table and balls on the screen, outlines them and suggests shots. It asks for Android's overlay and screen capture permissions.

The overlay and the capture are locked while the phone has an internet connection, because helping in an online match is unfair to the other player and can get an account banned. "Stop Floating Aim Guide" on the main screen turns the overlay off.

The app does not read or change any other app's memory.

## Build
Every push to `main` builds an APK in GitHub Actions. To build it yourself, use JDK 17 and Android SDK 35:

    ./gradlew testDebugUnitTest assembleDebug

To let new APKs install over old ones, set the repository secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` (key alias `eightballai`).

## License
MIT
