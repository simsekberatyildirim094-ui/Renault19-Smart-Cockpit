# Renault 19 Smart Cockpit 1.0.3 – 72 Reference Layout

This is the consolidated Android Studio project based on the supplied v0.4.0 source tree.

## UI changes in this package
- Large central Renault speedometer with amber segmented arc and live GPS speed.
- Left compass and right weather zones.
- Central road perspective with amber ambient glow and upper/lower converging light rails.
- Music metadata/album-art area and animated amber equalizer.
- Angular cut-corner music controls.
- Bluetooth status panel and centered spoken greeting area.
- Existing location, weather, compass sensor, media-session and text-to-speech logic retained in the source.

## Build
Open this folder in Android Studio or push its contents to the root of a GitHub repository with the included GitHub Actions workflow. The workflow builds `assembleDebug` and uploads the debug APK.

## Important
This package has not been compiled or tested on the OP60 tablet in this environment. The visual layout is an implementation pass toward the supplied 72 km/h reference; device-side comparison and tuning may still be needed.
