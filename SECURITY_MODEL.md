# Safe Assistant Security Model

This app is a local, user-controlled visual shot assistant for billiards practice and gameplay.

## Deliberate security boundaries

- No game memory reading, process injection, hooking, or game APK modification.
- No automated aiming input, tapping, or shot execution. The app displays analysis for the user to act on.
- No account login, passwords, cookies, or credential collection.
- No Internet permission; frame analysis is performed on-device.
- Screen capture starts only after Android's MediaProjection consent dialog.
- Floating overlay is available only after the user grants Android's overlay permission.
- No Accessibility Service, Device Admin, VPN, SMS, contacts, location, microphone, or camera permission.
- Android app backup is disabled and cleartext network traffic is disabled.

## Permissions retained

- `SYSTEM_ALERT_WINDOW`: user-enabled floating aim guide.
- `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PROJECTION`: visible screen-capture service.
- `POST_NOTIFICATIONS`: show the required capture-service notification on supported Android versions.

The notification is an operating-system disclosure for the foreground capture service; it is not used for advertising or remote messaging.

## User controls

The user can stop screen capture and stop the overlay from the app. Android's system capture indicator and consent flow remain in effect.
