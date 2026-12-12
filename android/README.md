# FleetTrack for Android

FleetTrack is an original Android companion app for the Traccar fleet-management server in this repository. It uses Kotlin, Jetpack Compose, Material 3, MapLibre, and the Traccar REST/WebSocket API. It does not require a Google Maps API key.

## Features

- **Home**: vehicle counts by Running, Idle, Stopped and Offline (tap to filter), distance and alerts for today, document renewal reminders, latest alerts, and a card per vehicle with Live map, History, Fuel, Navigate and Call driver
- **Live map**: full-screen map with search, state filter chips, markers coloured by state with heading arrows, a swipeable row of vehicle cards, and Follow mode that keeps a vehicle centred
- **Vehicle detail**: today's distance, top speed, engine-on time and fuel; History, Fuel, Navigate, Share, Command, Call driver, Stop engine / Start engine (with confirmation); Parking mode switch
- **Parking mode (anti-theft)**: per vehicle; alerts when the vehicle starts moving, the ignition turns on, or the device reports movement, tow or vibration
- **History**: speed-coloured route (green under 40, amber 40–70, red over 70 km/h), start/end and numbered stop markers, playback at 1x/4x/10x, trip and stop timeline, alerts on the route, and a date picker
- **Alerts**: alert feed grouped by day with filters (overspeed, ignition, trips, stops, geofence, alarms, fuel, offline) and simple on/off alert settings with editable limits (overspeed km/h, long stop, long idling, GPS offline minutes), plus power cut / tampering, SOS / accident, geofence and fuel theft alerts
- **Geofences**: map of all zones with vehicles-inside counts; create or edit a circle zone by moving the map and choosing a radius; zones are linked to all vehicles
- **Fuel**: current fuel level, fuel graph for today, yesterday or the last 7 days, refills and sudden drops (possible theft) found from parked readings, fuel used and mileage. Needs a fuel sensor reporting the Traccar `fuel` (liters) or `fuelLevel` (percent) attribute
- **Documents**: insurance, PUC, fitness, permit, road tax and RC numbers and expiry dates per vehicle (stored as device attributes such as `docInsuranceExpiry`), with expired / expiring-in-30-days status
- **Reports**: daily distance, summary, trips, stops, overspeed, ignition, fuel refills/drops, geofence, all alerts and route points, as cards for any period and any vehicles, with Excel (CSV) export; scheduled email reports
- **Share live location**: link valid for 1 hour, 8 hours, 24 hours or 7 days, with QR code and WhatsApp
- **Settings**: in-app language, theme, map style, units, notifications, server and sign out
- **Languages**: English, Hindi, Kannada, Telugu, Tamil and Marathi on every screen and in phone notifications (`res/values-hi`, `values-kn`, `values-te`, `values-ta`, `values-mr`). Settings → Language switches inside the app
- Tasks, expenses (₹), chat, drivers with phone numbers, maintenance, groups, users and server administration
- Local notifications for live alerts while the app is running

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

Without those environment variables, `assembleRelease` produces an unsigned APK.

## Download

The latest signed release is published at http://54.169.50.254/download/FleetTrack.apk (also as `FleetTrack-2.0.0.apk`).

Version 2.0.0 is signed with a new release key, so phones with 1.0.0 installed must uninstall it before installing 2.0.0. Later versions signed with the same key install as normal updates. Keep the release keystore and its password outside this repository.

## Notes

- Cleartext HTTP is enabled because the provided server currently uses HTTP. Use HTTPS in production.
- Live updates and notifications run while the app process is active. Android may pause the WebSocket in the background; reopen the app to reconnect immediately.
- The map uses OpenFreeMap styles, so an internet connection is required for map tiles.
- Camera playback is not part of the Android app; compatible JT808 streams are available in the web interface.