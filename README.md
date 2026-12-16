# Renault 19 Smart Cockpit 0.4.0

Android landscape cockpit app for OPPO A60 (Android 16).

## Included in 0.4.0
- New Renault 19 Smart Cockpit adaptive launcher icon.
- Removed the nonessential “SANA SORAYIM” voice-question button and its speech-recognition flow.
- Enlarged previous, play/pause and next music controls for easier touch use.
- Added a live circular compass using the device rotation-vector sensor (with orientation-sensor fallback). The compass dial rotates as the phone heading changes.
- Retains OpenStreetMap map, Turkish place/address search, OSRM route display, GPS speed, weather and YouTube Music media-session controls.

## Map services and limitations
This personal-use build uses public OpenStreetMap ecosystem endpoints:
- Map tiles: OpenStreetMap standard tile service.
- Search/geocoding: Nominatim public endpoint (use sparingly; no autocomplete or rapid repeated searches).
- Routing: OSRM public demo endpoint.

These public community endpoints are best-effort and do not provide a commercial uptime guarantee. Attribution to OpenStreetMap contributors is shown on the map. Do not bulk-download tiles or repeatedly query search.

The route feature draws the calculated driving route and shows distance, ETA and the first maneuver. It is not a full live turn-by-turn navigation engine: no live traffic, automatic rerouting, lane guidance or continuous spoken maneuver sequence is included.

## Build
The GitHub Actions workflow builds a debug APK at `app/build/outputs/apk/debug/app-debug.apk`. A release variant is also defined, but it must be signed with a private signing key before distribution. Never commit a private keystore or its password to the repository.

## Music permission
The app needs Android's special Notification Access permission to read the active YouTube Music media session. Grant it from the app's `MÜZİK İZNİ VER` control. YouTube Music must be installed and have an active playback session.

## Location
Grant precise or approximate location permission and enable device location. Search can work without location, but a route requires a current starting location.

## Compass
The compass uses the phone's magnetic/orientation sensors. Accuracy depends on the device sensors and calibration; keep the phone away from strong magnets and recalibrate if the heading drifts.
