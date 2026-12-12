# FleetTrack for Android

FleetTrack is an original Android companion app for the Traccar fleet-management server in this repository. It uses Kotlin, Jetpack Compose, Material 3, MapLibre, and the Traccar REST/WebSocket API. It does not require a Google Maps API key.

## Features

- Owner home dashboard (first tab): fleet counts by state (Running, Idle, Stopped, Offline) that filter the list, distance and alert totals for today, the latest alerts, and a card per vehicle with speed, today's distance, fuel, address and one-tap History, Fuel, Navigate and Call driver actions
- Fuel screen: current fuel level, fuel graph for today, yesterday or the last 7 days, refills and sudden drops (possible theft) found from parked readings, fuel used and mileage. Needs a fuel sensor reporting the Traccar `fuel` (liters) or `fuelLevel` (percent) attribute
- Vehicle detail: today's distance, top speed, engine-on time and fuel, Navigate to vehicle, Call driver, and Stop engine / Start engine with a confirmation (uses the `engineStop` and `engineResume` commands; the device must support them, and read-only users don't see these buttons)
- Driver phone numbers (stored as the driver's `phone` attribute) power the Call driver button
- Hindi translation (`res/values-hi`) for the bottom tabs, More menu, Home, Fuel and Vehicle detail screens. The app follows the phone's language. Other screens are still English
- Persistent Traccar session with configurable server URL
- Live map with vehicle markers, speed labels, connection status, map styles, and fit-all
- Vehicle list with search and online/offline/moving filters
- Vehicle detail with speed, ignition, battery, address, sensors, and last update
- History playback with route, stops, events, speed controls, and period presets
- Alert rules with enable/disable switches and live/historical event feeds
- Reports: summary, trips, stops, overspeed, ignition, events, geofence, and route reports
- CSV export through the Android share sheet and server-side scheduled report management
- Send device commands and saved commands
- Share vehicles with a link and QR code
- Tasks, expenses, and chat backed by the server APIs added in this repository
- Geofence, driver, maintenance, group, user, and server administration
- Local notifications for live events while the app is running
- Light, dark, and system themes

## Default server

The app defaults to `http://54.169.50.254`, but the server URL can be changed on the sign-in screen or in Settings. Sign in with a Traccar account from that server.

The Tasks, Expenses, and Chat APIs are provided by the backend changes in this repository. Other features use standard Traccar 6.x APIs.

## Build

Requirements:

- JDK 21
- Android SDK with platform 35 and build-tools 35.0.0

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-21
./gradlew assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

For a signed release build, create a keystore and set:

```bash
export FLEETTRACK_KEYSTORE=/path/to/keystore.jks
export FLEETTRACK_KEYSTORE_PASSWORD=...
export FLEETTRACK_KEY_ALIAS=...
export FLEETTRACK_KEY_PASSWORD=...
./gradlew assembleRelease
```

Without those environment variables, `assembleRelease` produces an unsigned APK. The prebuilt APKs for this workspace are in `dist/android/`:

- `FleetTrack-1.0.0.apk` — signed release
- `FleetTrack-debug.apk` — debug build

## Notes

- Cleartext HTTP is enabled because the provided server currently uses HTTP. Use HTTPS in production.
- Live updates and notifications run while the app process is active. Android may pause the WebSocket in the background; reopen the app to reconnect immediately.
- The map uses OpenFreeMap styles, so an internet connection is required for map tiles.
- Camera playback is not part of the Android app; compatible JT808 streams are available in the web interface.