# eFootball Game Booster

An Android companion app focused on diagnosing network stability and device conditions while playing eFootball Mobile.

## Current MVP
- Dark gaming dashboard.
- Network transport and link-speed information.
- TCP connection-latency probe (diagnostic estimate, not the game's server ping).
- RAM and battery-temperature monitoring.
- Performance-mode guidance and refresh-rate information where Android exposes it.

## Important limitations
Android does not allow an ordinary third-party app to force another game's FPS, change GPU clocks, prioritize the game's packets, or guarantee lower internet ping. This app reports measurable conditions and offers safe device-side guidance; it does not modify eFootball or bypass its protections.

## Build
Open with Android Studio or run `./gradlew assembleDebug`. GitHub Actions builds a debug APK on each push.
