# Renault 19 Smart Cockpit 1.0.2

Android landscape cockpit app for the OP60 tablet. This package combines the reference-layout update with the amber lighting and futuristic media-control refinements.

## 1.0.2 visual updates
- Central, enlarged Renault speedometer with amber segmented arc.
- Compass panel on the upper left and weather panel on the upper right.
- Perspective road layer beneath the speedometer.
- Amber angular light rails above and below the dashboard, with a brighter center flare and subtle corner light streaks.
- Futuristic cut-corner media buttons; the play/pause button is larger and brighter.
- Album artwork, track title and artist in the lower-left music panel.
- Bluetooth status panel at lower right and greeting strip along the bottom.
- Existing GPS speed, compass sensor, weather refresh, Bluetooth audio detection, media-session controls and Turkish spoken greeting code retained.

## Build
GitHub Actions builds a debug APK at `app/build/outputs/apk/debug/app-debug.apk` after a push to `main` or a manual workflow run. The uploaded artifact is named `Renault19-Smart-Cockpit-APK`.

## Permissions and services
- Location permission and device location are required for GPS speed and weather.
- Notification Access is required for YouTube Music track information and media controls.
- Bluetooth Connect permission is requested on Android 12 and newer.
- Public OpenStreetMap/Nominatim/OSRM services are best-effort; route display is not full turn-by-turn navigation.

## Notes
This is a source package, not a prebuilt APK. Build and test it on GitHub Actions and then install the resulting APK on the OP60. The Compose UI changes have been source-checked, but an Android SDK build and device test have not been run in this environment.
