# Renault 19 Smart Cockpit 0.3.0

Android landscape cockpit app for OPPO A60 (Android 16).

## Included in 0.3.0
- Real OpenStreetMap map rendered inside the app with osmdroid.
- Search for Turkish business names and addresses through Nominatim.
- Driving route line, distance, estimated duration and first maneuver through OSRM.
- Current location and compact weather/temperature using Android location + Open-Meteo.
- YouTube Music media-session controls: previous, play/pause, next.
- No phone UI, dialer action, YouTube Music WebView, in-app music search or album artwork.
- No Google Maps SDK, API key or Google Cloud billing account.

## Map services and limitations
This personal-use build uses public OpenStreetMap ecosystem endpoints:
- Map tiles: OpenStreetMap standard tile service.
- Search/geocoding: Nominatim public endpoint (use sparingly; do not implement autocomplete or rapid repeated searches).
- Routing: OSRM public demo endpoint.

These public community endpoints are best-effort and have usage policies; they do not provide a commercial uptime guarantee. Do not bulk-download tiles or repeatedly query search. Attribution to OpenStreetMap contributors is shown on the map. A stable production deployment may require a dedicated tile/geocoding/routing provider or self-hosting.

The current route feature draws the calculated driving route and shows distance, ETA and the first maneuver. It is not a full live turn-by-turn navigation engine: no live traffic, automatic rerouting, lane guidance or continuous spoken maneuver sequence is included yet.

## Build
GitHub Actions workflow: `.github/workflows/main.yml` builds `app/build/outputs/apk/debug/app-debug.apk` and uploads it as `Renault19-Smart-Cockpit-APK`.

## Music permission
The app needs Android's special Notification Access permission to read the active YouTube Music media session. Grant it from the app's `MÜZİK İZNİ` button. YouTube Music must be installed and have an active playback session.

## Location
Grant precise or approximate location permission and enable device location. Search can work without location, but a route requires a current starting location.
