# Renault 19 Smart Cockpit — v1.0.0-reference-design source

Android landscape cockpit app for the OP60 device. This repository contains one standalone Android app module (`app`). It does **not** require installing a companion/Bridge app on the Samsung Galaxy A27.

## Current source features

- Landscape, immersive cockpit screen.
- GPS-based speed display.
- Device-sensor compass.
- Current weather from Open-Meteo.
- OpenStreetMap map display, Turkish place/address search via Nominatim, and route drawing via OSRM.
- YouTube Music media-session controls (previous, play/pause, next) after granting Android Notification Access.
- Bluetooth audio-output detection and Turkish spoken welcome after a stable connection.
- Renault 19 launcher icon and vehicle artwork.

## Build on GitHub

1. Create a GitHub repository.
2. Extract this ZIP and upload **the contents of this folder** to the repository root (the `.github` folder must remain at the root).
3. Commit to the `main` branch.
4. Open the repository's **Actions** tab. The `Android APK Build` workflow will run automatically. It can also be started with **Run workflow**.
5. Open the completed workflow run and download the `Renault19-Smart-Cockpit-1.0.0-reference-design-debug` artifact. Extract the downloaded artifact ZIP to get `app-debug.apk`.

The workflow uses Java 17, Android SDK 35 and Gradle 8.9. A local Gradle wrapper is not included; GitHub Actions installs the matching Gradle version for the build.

## Android Studio build

Open this project folder in Android Studio. Allow Gradle sync, using Gradle 8.9 and JDK 17. If Android Studio asks for an SDK, install Android SDK Platform 35 and Build Tools 35.0.0. Then run **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

## First-run permissions and setup

- Grant precise or approximate location permission and enable device location for GPS speed, weather and routing.
- Grant **Notification Access** from the app's `MÜZİK İZNİ VER` control to read YouTube Music media-session information and control playback.
- Pair the phone with the tablet over Bluetooth and use Bluetooth audio output for connection detection and the welcome feature.
- Compass accuracy depends on the device's sensors and calibration.

## Network services and limitations

This personal-use build uses public community services:
- OpenStreetMap standard map tiles.
- Nominatim for place/address search.
- OSRM public demo server for route calculation.
- Open-Meteo for weather.

These endpoints are best-effort and have no commercial uptime guarantee. Respect their usage policies; do not bulk-download tiles or send rapid repeated searches.

The route feature draws a calculated route and displays distance, ETA and a first maneuver. It is **not** full live turn-by-turn navigation: live traffic, automatic rerouting, lane guidance and continuous spoken maneuver guidance are not included.

## Important project status

This ZIP is the existing v1.0.0-reference-design source baseline. The newly approved black/amber dashboard concept (sporty speed digits with speed-based color transitions, angular music buttons, animated vertical equalizer bars and the refined final layout) has **not yet been implemented in this source**. It is intentionally not presented as completed functionality. The compass redesign and several automatic ignition/power behaviors also remain future work and require device-level testing.

## Signing and security

GitHub Actions currently creates a **debug APK** for testing. A distributable release APK needs a private signing key. Never commit a keystore, signing password, API secret or personal credential to this repository.


## 1.0.0 Reference cockpit layout

The main cockpit screen has been rearranged to follow the user-approved reference image: centered Renault speedometer, compass at upper-left, weather at upper-right, music artwork and animated vertical equalizer at lower-left, Bluetooth status at lower-right, and the greeting panel centered along the lower edge. GPS, music-session, compass, weather, and greeting logic are retained from the supplied project.
