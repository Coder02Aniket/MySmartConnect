# MySmartConnect — Custom Companion App Plan (2026 TVS Ronin Mid)

**Target Motorcycle:** 2026 TVS Ronin Mid (SmartXonnect round LCD cluster)  
**Target Phone:** Poco F7 (Xiaomi HyperOS / Android 15)  
**Approach:** Clean native Android build (Kotlin + Jetpack Compose, 100% local, no TVS account or cloud telemetry)  
**Workspace:** `D:\CDING\MySmartConnect`

---

## 1. Goal & Core Concept

Replace the official TVS Connect app with a fast, reliable, privacy-first Android companion app tailored for the **2026 TVS Ronin Mid**.

### Important Note on the Ronin LCD & Navigation
The Ronin's round digital LCD cannot render graphical map images. Instead, SmartXonnect displays **Turn-by-Turn (TBT)** navigation using built-in directional arrow icons, a distance readout, and a short alphanumeric text strip.

Our app uses **Turn-by-Turn Mirroring**:
- You navigate normally in **Google Maps**, **Waze**, or **Organic Maps** on your Poco F7.
- Our `NotificationListenerService` reads the active navigation notification (maneuver arrow/text, distance, street name, ETA) and translates it into native Ronin BLE frames in real time.
- You get Google Maps' routing and live traffic directly on the Ronin LCD without using TVS Connect's built-in maps.

---

## 2. Feature Scope & Possibilities

### A. Phone → Ronin LCD (Cluster Display)
- **Universal Turn-by-Turn Navigation:** Mirrors Google Maps / Waze / OsmAnd turn arrows, distance countdown, and abbreviated street names to the Ronin LCD, with automatic HUD clear on arrival/cancel.
- **Auto Clock, Battery & Signal Sync:** Keeps the cluster clock accurate and updates phone battery/signal bars automatically on connect.
- **Smart Call Alerts:** Displays incoming caller name/number on the cluster, with optional spam filtering and call-reject auto-reply SMS.
- **Filtered Message Alerts (WhatsApp / SMS / Apps):** Lets you whitelist specific apps or VIP contacts so the cluster isn't spammed by group chats.
- **Custom Rider Greeting / Text Row** *(verified during Phase 0)*: Set a custom greeting name and test whether the text strip can optionally show Now Playing media info when navigation is inactive.

### B. Ronin → Phone (Cluster Telemetry & Controls)
*(Exact supported frames will be verified from your 2026 Ronin Mid capture in Phase 0)*
- **Live Telemetry:** Speed, RPM, Gear position, Fuel level / Distance-to-Empty (DTE), Odometer / Trips, Engine temperature, Battery voltage, Side-stand state, ABS mode (Urban/Rain), Service-due indicator.
- **Handlebar Button Remapping (Voice Assist / Mode Button):** Intercept the cluster button packet and map it to:
  - Launch **Google Assistant / Gemini** (works with helmet intercom/earbuds)
  - **Media control** (play/pause/next track)
  - **Voice readback** (read latest message or next navigation turn aloud)

### C. Phone-Side Features (100% Offline, Local Storage)
- **Pocket Auto-Connect:** Silently reconnects by saved MAC address in ~1–2 seconds when ignition turns on — no manual scanning or app opening required.
- **Automatic Trip Logging:** Starts/stops trip recording on BLE connect/disconnect, saving route (GPX export), distance, duration, and speed/RPM stats in local Room DB.
- **Last-Parked GPS Pin:** Automatically saves your bike's GPS coordinates on BLE disconnect.
- **Ronin Bike Care & Fuel Log:** Odometer-based service reminders (chain lube, oil change, periodic maintenance) and local mileage tracking.
- **Live Hex Diagnostics Console:** Built-in raw BLE frame inspector + redacted log export so any unknown 2026 Ronin packet can be debugged easily.

### Hardware / Firmware Limits (Not Possible Over BLE)
- Rendering full graphical maps or custom pixel art on the segmented LCD.
- Changing ECU tuning, switching ABS modes from the phone, or flashing cluster firmware.

---

## 3. Technical Architecture

### Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (High-Contrast Day + True-Black AMOLED Night themes)
- **BLE Layer:** Native Android `BluetoothGatt` + Coroutines/Flow + Android 15 `connectedDevice` Foreground Service (`CompanionDeviceManager` support)
- **Persistence:** Room DB (trips, fuel/service logs, parked pins) + Jetpack DataStore (preferences, saved bike MAC)
- **Protocol Tooling (`tools/`):** Zero-dependency **Node.js** scripts (using the Node.js already installed on this PC) to unpack and decode Android Bluetooth HCI captures (`btsnoop_hci.log`)

### Planned Directory Structure
```text
D:\CDING\MySmartConnect\
├── PLAN.md                        # This plan
├── captures\                      # Drop Poco F7 bugreport .zip / btsnoop_hci.log here (gitignored)
├── docs\
│   └── RONIN_2026_PROTOCOL.md     # Verified GATT UUIDs, frame IDs, checksum/XOR/handshake spec
├── tools\
│   ├── parse-btsnoop.mjs          # Extracts & decodes SmartXonnect BLE frames from bugreport zip/log
│   └── mock-ronin.mjs             # Local simulator/fixture generator for testing without the bike
└── app\                           # Native Android Gradle (Kotlin DSL) project
    └── src\
        ├── main\java\com\mysmartconnect\
        │   ├── protocol\          # Pure Kotlin (no Android deps): frame codec, checksum, handshake, telemetry, nav encoder
        │   ├── ble\               # RoninBleService, serialized write queue, auto-reconnect watchdog
        │   ├── bridge\            # MapsNotificationListener, arrow bitmap classifier, Call/WhatsApp filter, handlebar actions
        │   ├── data\              # Room DB (trips, maintenance, parked location) & DataStore settings
        │   └── ui\                # Dashboard, Navigation Preview, Trips, Diagnostics/Hex Log, HyperOS Setup Helper, Settings
        └── test\                  # Pure-JVM unit tests verifying every packet byte-for-byte against captured frames
```

---

## 4. Development & APK Build Options (PC Environment)

Detected tools already installed on this Windows PC:
- **JDK 21** (Amazon Corretto) — ready for Gradle 8.x / Kotlin builds
- **Node.js** — ready for `btsnoop` log parsing scripts
- **Git** & **winget** — ready for version control and CLI installs
- *Not installed yet:* Android SDK / ADB (heavy Android Studio is **not** required)

### Selected APK Build Workflow
- **Option B — GitHub Actions Cloud Builds (Selected):**
  - Push code to your GitHub repository.
  - `.github/workflows/android-ci.yml` runs pure-Kotlin protocol tests (`:protocol:test`), Android unit tests (`:app:testDebugUnitTest`), and compiles `MySmartConnect-debug.apk` in the cloud (~2–3 min), uploading it as a downloadable artifact for your Poco F7.
  - Zero Android SDK install required on this Windows PC.

*(Option A — local CLI Android SDK with JDK 21 — remains available anytime if you ever want instant offline builds.)*

---

## 5. Phased Implementation Roadmap

### Phase 0 — 2026 Ronin Mid Protocol Capture & Verification *(First Priority)*
Because 2025/2026 TVS clusters can vary in GATT UUIDs, frame IDs, XOR obfuscation (`0xEB`), byte order, text width, or AES-CTR handshake enforcement, we verify the exact wire protocol from your bike first.

#### Poco F7 (HyperOS / Android 15) Capture Checklist (No ADB Needed)
1. Enable **Developer Options** *(if not already)*:
   - `Settings → About phone → tap OS version 7 times`
2. Enable **Bluetooth HCI snoop log**:
   - `Settings → Additional settings → Developer options → Enable Bluetooth HCI snoop log → Enabled`
   - Toggle **Bluetooth OFF → ON** to start a clean capture.
3. Run a **2-minute session** with the official **TVS Connect** app connected to your 2026 Ronin Mid:
   - Sit idle ~15 seconds after connect *(captures service discovery, handshake, clock/battery sync, keepalive, live telemetry)*
   - Start a short navigation route and trigger 1–2 turns *(captures maneuver codes, distance encoding, street text length)*
   - Trigger 1 incoming call and 1 SMS/WhatsApp notification *(if convenient)*
   - Press the handlebar **Voice Assist / Mode** button 2–3 times
4. Export the log directly on the Poco F7:
   - `Developer options → Take bug report → Interactive report → Report` *(or `Settings → About phone → Detailed info and specs → tap CPU 5 times` on HyperOS)*
   - Copy the generated `.zip` from `Internal Storage/MIUI/debug_log/` (or share it) into `D:\CDING\MySmartConnect\captures\`.
   - Turn **Bluetooth HCI snoop log** back **OFF** afterward.
5. Run `node tools/parse-btsnoop.mjs captures/<your-file>.zip` to generate `docs/RONIN_2026_PROTOCOL.md`.

### Phase 1 — Core BLE Engine & Diagnostics App
- Scaffold the clean Gradle/Kotlin/Compose project in `D:\CDING\MySmartConnect`.
- Implement `protocol/` with full JVM unit tests matching every frame observed in Phase 0.
- Implement `RoninBleService`:
  - Saved-MAC auto-reconnect (unfiltered scan fallback for first pairing)
  - Serialized GATT write queue + write timeout watchdog
  - Heartbeat / clock / phone battery / signal sync
  - Inbound telemetry decoding
- Build the **Home (Connection + Live Telemetry)** and **Diagnostics (Live Hex Log + Redacted Export)** screens.
- **Hardware Milestone 1:** Install APK on Poco F7, connect to 2026 Ronin Mid, confirm stable link, clock sync, and accurate live telemetry.

### Phase 2 — Navigation Mirroring, Smart Alerts & Handlebar Controls
- Implement `MapsNotificationListener`:
  - Parse Google Maps / Waze / Organic Maps turn-by-turn notifications
  - Add 32×32 large-icon bitmap arrow classifier fallback (for when Google Maps shows only street name + arrow icon)
  - Smart road-word abbreviation & truncation tailored to the Ronin LCD character width
  - Automatic navigation watchdog/clear when route ends
- Implement **Call / SMS / WhatsApp** notification bridge with per-app and VIP contact filtering.
- Implement **Handlebar Button Action Mapper** (Gemini / Google Assistant, Media Play/Pause/Next, Voice Readback).
- **Hardware Milestone 2:** Real test ride verifying turn arrows, distance countdown, street text, caller ID, and handlebar trigger.

### Phase 3 — Riding Dashboard, Trip Logging & HyperOS Polish
- Build **Poco F7 / HyperOS Setup Helper** screen with direct deep-links for:
  - `Allow restricted settings` (required on Android 15 sideloaded APKs to enable Notification Access)
  - `Battery → No restrictions`
  - `Background autostart → ON`
  - `Bluetooth / Nearby Devices` & `Notification Access` live status indicators
- Add **Auto Trip Logger** (Room DB, route stats, GPX export) + **Last-Parked GPS Pin**.
- Add **Ronin Maintenance & Fuel Tracker**.
- Polish High-Contrast Daylight & AMOLED Night themes, back-button exit guard ("Keep running in background" vs "Stop & exit"), and battery usage tuning.

---

## 6. Decisions to Confirm Before Starting Code

1. **v1 Feature Set:** Confirm if you want the full pack (Auto-connect + Google Maps TBT + Filtered Calls/WhatsApp + Handlebar remapping + Telemetry/Trip log + Parked pin + Hex Diagnostics) or a slimmer v1 first.
2. **APK Build Workflow:** **Option A** (Lightweight local CLI Android SDK on this PC) or **Option B** (GitHub Actions cloud builds).
3. **First Concrete Task:** Build `tools/parse-btsnoop.mjs` first so it's ready for your Poco F7 capture, and optionally scaffold the Android project right alongside it.
