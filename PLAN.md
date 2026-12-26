# MySmartConnect — Companion App Architecture & Project Plan

**Target Motorcycle:** 2026 TVS Ronin Mid (SmartXonnect round LCD cluster · U368) & TVS SmartXonnect series  
**Target Phone:** Android phone (Android 8.0+; verified on Android 16 / HyperOS)  
**Approach:** Clean native Android build (Kotlin + Jetpack Compose, 100% offline, local storage, zero cloud telemetry/TVS account dependency)  
**UI Design & Copy:** Vehicle-generic UI copy across the app with dynamic vehicle hero detection, keeping verified U368 cluster protocol support intact.  

---

## 1. Goal & Core Concept

MySmartConnect is a fast, privacy-first, 100% offline companion app for TVS SmartXonnect motorcycles, tailored for the **2026 TVS Ronin Mid (U368)** and compatible TVS clusters.

### Turn-by-Turn (TBT) Navigation Mirroring
The Ronin LCD uses segmented directional arrows, distance readouts, and short text strips rather than full raster map rendering.
- Reads navigation notifications from **Google Maps** (or Waze, OsmAnd, Organic Maps) via `NotificationListenerService`.
- Classifies maneuver icons, distance countdowns, and street names into native TVS BLE protocol frames in real time.
- Displays live navigation turn-by-turn guidance on the cluster without needing official OEM cloud apps or active cellular data.

---

## 2. Implemented Feature Set

### A. Phone → Cluster Display (TBT & Alerts)
- **Turn-by-Turn Navigation Mirroring:** Real-time Google Maps turn arrows, distance countdown, street names, and auto HUD clearance upon arrival or route cancellation.
- **Clock, Battery & Signal Sync:** Automatic clock synchronization and phone battery/signal bar telemetry sent on connect.
- **Call & Filtered Message Alert Bridge:** Inbound call notification with caller ID display, per-app whitelist (WhatsApp, SMS, etc.), and VIP contact filtering.

### B. Cluster → Phone (Telemetry & Controls)
- **Live Telemetry & Diagnostics:** Speed, RPM, gear position, fuel level / DTE, odometer, trips, engine temperature, battery voltage, side-stand state, ABS mode, and service indicator parsing.
- **Experimental Handlebar Button Mapping (`5A 10` switch byte):** Intercepts cluster switch bytes to trigger Google Assistant / Gemini, media playback, or voice readback *(handlebar switch byte semantics remain experimental pending live-ride capture verification)*.

### C. Phone-Side Riding Suite (100% Local & Offline)
- **Pocket Auto-Connect:** Background Bluetooth reconnection by saved MAC address in ~1–2 seconds upon ignition on.
- **Trip Recorder & Offline Analytics (v1.1.x):** Automatic trip start/stop on BLE connect/disconnect, recording route stats, distance, duration, speed/RPM telemetry, and optional offline GPX track export.
- **Last Parked Location:** Saves GPS coordinates on disconnect with map pin launch.
- **Bike Care & Fuel Log:** Odometer-based maintenance schedules (chain lube, oil change, periodic service) and local fuel economy calculator.
- **Ride Coach (v1.3.0):** Offline ride summary analysis with one-tap Copy/Share of ride statistics.
- **Dynamic Last-Connected Vehicle Hero (v1.2.x → v1.3.0):** Auto-detects connected vehicle model from Bluetooth device name (Ronin, Apache, Raider, NTORQ, Jupiter, Radeon) or fallback generic motorcycle image, supported by manual vehicle picker in Setup.

---

## 3. Implementation Status & Phase Roadmap

### Completed Phases

#### Phase 0 / 1 / 2 — Core Engine & Protocol Support
- **Status:** **Complete**
- Protocol HCI snoop capture and verification (`docs/RONIN_2026_PROTOCOL.md`).
- Core BLE engine with auto-reconnect watchdog and serialized GATT queue.
- Real-time Google Maps TBT navigation mirroring and hex diagnostics.

#### Phase 3 — Trip Recorder, Offline Analytics & Last Parked Location (v1.1.x)
- **Status:** **Complete**
- Room DB persistence for trip logs, speed/RPM history, and disconnect GPS coordinates.
- Offline trip analytics dashboard.

#### Phase 4 — Ride UI Redesign & Dynamic Vehicle Hero (v1.2.x → v1.3.0)
- **Status:** **Complete**
- High-contrast Midnight / Daylight UI redesign using Manrope typography.
- Dynamic vehicle hero auto-detection from Bluetooth device name (`VehicleCatalog.fromDeviceName`) with manual vehicle picker fallback (`docs/VEHICLE_IMAGES.md`).

#### Phase 5 — Feature Suite & Refinements (v1.3.0)
- **Status:** **Implemented**
- **Ride Coach:** Offline post-ride review and formatted text copy/share.
- **Call/SMS/WhatsApp Alert Bridge:** Granular app whitelist and VIP contact filtering.
- **Bike Care:** Maintenance tracker & fuel economy logging.
- **Optional Offline GPX Track Export:** Export recorded trips to standard `.gpx` files.
- **Experimental Handlebar Button Mapping:** Parsed `5A 10` switch byte mapping *(semantics remain experimental pending live-ride capture verification)*.

---

## 4. Technical Architecture & Directory Structure

```text
MySmartConnect/
├── PLAN.md                        # Project plan and implementation status
├── captures/                      # Bluetooth HCI snoop captures (btsnoop_hci.log / bugreport)
├── docs/
│   ├── RONIN_2026_PROTOCOL.md     # Verified GATT UUIDs, frame IDs, XOR obfuscation & telemetry spec
│   └── VEHICLE_IMAGES.md          # Offline vehicle hero image catalog & license disclosures
├── tools/
│   ├── parse-btsnoop.mjs          # Node.js Bluetooth HCI frame decoder script
│   └── mock-ronin.mjs             # Mock cluster BLE simulator for testing
└── app/                           # Native Android project (Kotlin DSL + Compose)
    └── src/main/
        ├── assets/licenses/       # Archived Open Creative Commons licenses (CC-BY-4.0, CC-BY-SA-4.0)
        ├── res/drawable-nodpi/    # 100% offline bundled vehicle hero drawables
        └── java/com/mysmartconnect/app/
            ├── protocol/          # Pure Kotlin frame codec, checksums & telemetry models
            ├── ble/               # BLE connection manager, GATT write queue & autoconnect
            ├── bridge/            # Navigation listener, arrow classifier & notification filters
            ├── vehicle/           # Vehicle catalog & device-name resolution engine
            ├── data/              # Room DB (trips, maintenance, parked location) & DataStore
            └── ui/                # Compose screens (Home, Trips, Ride Coach, Bike Care, Setup, Hex Log)
```
