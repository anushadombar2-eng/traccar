# Traccar Fleet Management

A complete, editable GPS tracking platform built from the official [Traccar server](https://github.com/traccar/traccar) and [Traccar web](https://github.com/traccar/traccar-web) sources. It adds a GPSWox-style fleet dashboard and keeps the full management functionality of the Traccar platform.

## Included management UI

- Home page (`/home`, the default page after login): vehicle counts by Running, Idle, Stopped and Offline, distance and alerts for today, and a card per vehicle with Map, History, Fuel, Navigate and Call driver actions
- Fuel page (`/fuel`): fuel level chart, refills, sudden drops (possible theft), fuel used and mileage. It needs a fuel sensor that reports the `fuel` or `fuelLevel` attribute
- Hindi translation for the menu, Home and Fuel pages. Choose the language under Account → Preferences. Text that has no translation falls back to English
- Fleet dashboard with online, offline, unknown, moving, stopped, and alert totals
- GPSWox-inspired map-first console with collapsible navigation, object list, and admin section
- Alerts, send command, cameras, sharing, tasks, expenses, chat, routes, POI, and overview pages
- Searchable live object table with status, speed, last update, location, map, report, and edit actions
- Real-time map, object details, commands, events, and history replay
- Object, group, geofence, point, driver, calendar, and maintenance management
- Notification rules, saved commands, computed attributes, and accumulators
- Trip, stop, summary, event, geofence, route, chart, combined, and scheduled reports
- User, role, sharing, connection, server, audit, log, and protocol administration
- Production web bundle, Java server package, Docker image, and Docker Compose deployment

The interface is an original implementation inspired by common fleet-management workflows; it does not include GPSWox proprietary source code or branding.

## Repository layout

```text
backend/           Complete Java 21 / Gradle Traccar server source
frontend/          Complete React 19 / Vite management UI source
android/           Native Kotlin / Jetpack Compose Android app
config/            Runtime server configuration used by builds
Dockerfile         Multi-stage frontend, backend, and runtime image
docker-compose.yml Traccar with a persistent MySQL database
build-all.sh       Builds frontend and backend into a runnable dist/ directory
dist/              Generated runnable distribution (created by build-all.sh)
```

## Option 1: Run with Docker Compose

Docker is the simplest option because it supplies Java 21 and Node.js.

```sh
docker compose up --build -d
```

Open **http://localhost:8082** and register the first account. The first registered account becomes the server administrator.

For a non-default database password:

```sh
MYSQL_PASSWORD='replace-with-a-strong-password' docker compose up --build -d
```

The Compose file maps TCP ports `5000-5500` for GPS protocols. Add other port mappings if your device protocol uses a port outside that range.

## Option 2: Build the complete source

Requirements:

- Java 21 (the backend build enforces Java 21)
- Node.js 22 or newer
- npm

Run:

```sh
./build-all.sh
```

The generated `dist/` directory contains:

```text
dist/
├── tracker-server.jar
├── lib/                 Runtime Java dependencies
├── schema/              Liquibase database migrations
├── templates/           Notification and export templates
├── web/                 Compiled management UI
├── conf/traccar.xml
├── start.sh
└── start.bat
```

Start it on Linux/macOS:

```sh
cd dist
./start.sh
```

Start it on Windows:

```bat
cd dist
start.bat
```

Open **http://localhost:8082**. Local data is stored in `dist/data`, logs in `dist/logs`, and media in `dist/media`.

## Development

Run the backend from the generated distribution, then start the frontend development server:

```sh
cd frontend
npm ci
npm start
```

The Vite development server runs at **http://localhost:3000** and proxies API and WebSocket requests to `http://localhost:8082`.

## Production notes

- The default `config/traccar.xml` uses embedded H2 for a quick installation.
- `docker-compose.yml` configures MySQL and persistent volumes for a more production-oriented setup.
- Change database credentials before exposing the service to the internet.
- Put Traccar behind an HTTPS reverse proxy for public deployments.
- Configure email/SMS providers, map keys, geocoding, and notification services in **Settings → Server** as required.
- Back up the database and the media/data volumes regularly.

## Android app

The `android/` directory contains a native Kotlin and Jetpack Compose companion app with a live MapLibre map, vehicle management, history playback, alerts, reports, tasks, expenses, chat, sharing, and administration screens.

Build it with:

```sh
cd android
./gradlew assembleDebug
```

See `android/README.md` for SDK requirements, release signing, and feature details. Prebuilt APKs are generated in `dist/android/`.

## Feature notes

- Tasks and Expenses are stored in the Traccar database and available through the server API.
- Chat stores dispatch messages on the server; delivery to a device depends on protocol support.
- Camera playback supports compatible JT808 devices through Traccar's stream API.
- GPS device activation, objects, sharing, maintenance, drivers, reports, and admin pages use live Traccar data.

## Source and license

This project combines and customizes the Apache-2.0 licensed Traccar server and web application. See `backend/LICENSE.txt` and `frontend/LICENSE.txt` for the upstream licenses.