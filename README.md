# MySmartConnect

Offline, privacy-first Android companion app for the **2026 TVS Ronin Mid** (SmartXonnect round LCD cluster, model `U368`).

Works on any Android 8.0+ (API 26+) phone with Bluetooth LE. Verified on Android 16.

No TVS account, no TVS servers, no cloud uploads — the app requests **no `INTERNET` permission**.

---

## Features

- **Live telemetry dashboard** — speed, RPM, gear, throttle %, fuel level, odometer, Trip A/B, distance to empty, top speed, average mileage, engine/intake temperature, battery voltage and ride mode.
- **Cluster controls** — backlight brightness, custom LCD banner, caller alert, test navigation frames and session reset, all from the same verified frame set.
- **Google Maps turn-by-turn mirroring** — a local `NotificationListenerService` reads the Google Maps navigation notification and mirrors the maneuver, distance, ETA and short road/instruction text to the Ronin LCD. Frames are re-sent every 500 ms while navigating (same cadence as TVS Connect) so the current direction stays on screen until the next change. Keeps running while the app is backgrounded via a foreground service.
- **Trip recorder, Ride Coach & GPX export** — automatic ride recording with raw-sample storage, stop/link-drop segmentation, offline analysis (distance, speed/time, temperatures, battery, fuel gauge steps, gear/RPM/throttle histograms), offline Compose Canvas timelines, deterministic **Ride Coach** feedback with Copy/Share, and optional offline GPS route recording with GPX 1.1 export. See [`docs/TRIPS.md`](docs/TRIPS.md).
- **Bike Care (Fuel & Maintenance)** — full-tank-to-full-tank fuel mileage log and odometer/time maintenance reminders (chain lube, engine oil, periodic service) with local service history.
- **Calls, SMS & WhatsApp alerts + Handlebar mapping** — opt-in notification bridge with VIP contact filtering and experimental handlebar switch-byte (`5A 10[11]`) action mapping (voice assistant, media controls, turn/alert readback).
- **Dynamic vehicle hero** — automatically shows the last connected TVS model image (or generic motorcycle fallback) using bundled offline images, with a manual vehicle picker in Setup. See [`docs/VEHICLE_IMAGES.md`](docs/VEHICLE_IMAGES.md).
- **Last parked location** — optional offline GPS pin saved when the link drops while parked or manually, with good/approximate badges, history, and Open in Maps / Copy / Share actions. Off by default and never requested at launch.
- **Hex Log** — raw BLE frames with timestamps, UUIDs, hex, checksum and provisional XOR `0xEB` decoding, plus a raw frame sender for diagnostics.
- **Setup checklist** — device setup tips for Bluetooth, notification access, battery optimisation and autostart so the link survives in your pocket.
- **Protocol library** — pure-JVM `:protocol` module with the hardware-verified driver, packet builders, Maps parser and unit tests.
- **Cloud CI** — GitHub Actions runs protocol/unit tests and builds the signed `MySmartConnect-release-apk` artifact (no local Android SDK needed).

---

## Requirements

- Android 8.0+ (API 26+) phone with Bluetooth LE
- **2026 TVS Ronin Mid** (`U368`) cluster
- Google Maps app on the phone (for navigation mirroring)
- Optional for sideloading/capturing: Android platform-tools (`adb` on `PATH`) and Node.js 18+ for the parser tools

Only the 2026 Ronin Mid (`U368`) cluster is verified. Other TVS models or model years are not guaranteed to work.

---

## Build & Install (GitHub Actions)

1. Push this repository to GitHub (public or private).
2. Open **GitHub → Actions → "Build & Test Android App"** → wait for the run to finish (or run the workflow manually via **Run workflow**).
3. Download **`MySmartConnect-release-apk`** from the run's Artifacts section and extract `app-release.apk`.
4. Install it on your phone, either by copying the APK to the device and opening it, or over USB/Wireless debugging:
   ```powershell
   adb install -r app-release.apk
   ```
   Release builds are non-debuggable, R8-optimised and signed with the repository's committed app signing key, so future builds install in place and keep your saved bike and permissions.
5. On first launch, grant the requested Bluetooth/Nearby devices permissions. For navigation mirroring, open **Maps Nav → Grant Notification Access** and enable MySmartConnect. On HyperOS/MIUI and similar OEM skins, you may also need **App Info → ⋮ → Allow restricted settings** and unrestricted battery/autostart for reliable background operation.

Push, pull request and manual runs trigger the workflow. Tests run on JDK 17.

---

## Capturing the BLE Protocol (Optional / Research)

The verified wire specification lives in [`docs/RONIN_2026_PROTOCOL.md`](docs/RONIN_2026_PROTOCOL.md). To capture your own trace on any Android phone:

### 1. Record a Bluetooth HCI snoop log
1. Enable **Developer options** (usually **Settings → About phone → tap Build number 7 times**; on some OEM skins the build/OS version entry differs).
2. Enable **Bluetooth HCI snoop log** in Developer options.
3. Toggle **Bluetooth OFF → ON** to start a fresh log.
4. Connect the official **TVS Connect** app to the bike and exercise the features you want to capture (idle telemetry, navigation route, incoming call, notifications, handlebar buttons).
5. Export a bug report: **Developer options → Take bug report → Interactive report**. On some phones this is under **Settings → About phone → Detailed info and specs** or a similar menu.
6. Turn **Bluetooth HCI snoop log** back **OFF** once the report is exported.

### 2. Pull and decode
Android's **Wireless debugging** (or a USB cable) lets you pull the report:

1. Pair the phone with your computer (**Developer options → Wireless debugging → Pair device with pairing code**) and note the pairing endpoint, 6-digit code and the main Wireless debugging `IP:port`.
2. Run:
   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\capture-via-adb.ps1 `
     -PairEndpoint "PHONE_IP:PAIR_PORT" -PairCode "123456" -ConnectEndpoint "PHONE_IP:CONNECT_PORT"
   ```
   The script finds `adb` on `PATH` (or common install locations), pulls an interactive bug report to `captures\ronin_capture.zip`, and regenerates `docs\RONIN_2026_PROTOCOL.md`.

   Or parse an existing capture manually:
   ```powershell
   node tools\parse-btsnoop.mjs captures\ronin_capture.zip --out docs\RONIN_2026_PROTOCOL.md
   ```

### 3. Parser self-test
```powershell
node tools\test-parse-btsnoop.mjs
```

`captures/` is gitignored so personal Bluetooth logs never get pushed.

---

## Project Layout

```text
.github/workflows/android-ci.yml   Cloud tests + release APK artifact
protocol/                          Pure Kotlin protocol library (no Android deps)
  src/main/.../FrameCodec.kt       XOR 0xEB frame helper, checksum, header descriptions
  src/main/.../Telemetry.kt        Telemetry data model
  src/main/.../Ronin2026Driver.kt  Hardware-verified U368 decoder, packet builders, maneuvers
  src/main/.../MapsNavParser.kt    Pure-JVM Google Maps notification → Ronin guidance parser
  src/main/.../TvsConstants.kt     UUIDs, frame prefixes, data IDs
  src/test/...                     Byte-exact JVM unit tests
app/                               Android app (Kotlin, Compose Material 3)
  src/main/.../ble/                BleManager, BleViewModel, models, permissions
  src/main/.../nav/                Maps listener service, notification reader, LiveNavBridge
  src/main/.../data/               AppPrefs, SQLite trip DB and single-writer repository
  src/main/.../trips/              Trip recorder, model, codec, segmenter and analyzer
  src/main/.../parking/            Offline location source, state machine and tracker
  src/main/.../alerts/             Call/SMS/WhatsApp alert parser, AlertBridge, HandlebarBridge
  src/main/.../care/               Pure-JVM fuel economy math & maintenance due calculator
  src/main/.../coach/              Offline deterministic Ride Coach heuristics & share text
  src/main/.../vehicle/            Offline vehicle catalog & BLE-name matching
  src/main/.../ui/                 Home, Trips (+ Coach/GPX), Care, Nav, Hex Log, Setup
  src/main/.../ClusterLinkService.kt  Foreground service keeping BLE + nav bridge alive
  src/main/.../MainActivity.kt     Tabs, permissions, notification-access lifecycle
  src/test/...                     Pure-JVM tests for trips, parking, coach, care, alerts, GPX, vehicles
tools/
  parse-btsnoop.mjs                BTSnoop / bugreport ZIP analyzer → Markdown report
  test-parse-btsnoop.mjs           Self-test with synthetic TVS capture
  capture-via-adb.ps1              Wireless ADB pair/connect + bugreport + parse helper
  create-github-repo.ps1           Optional helper to create and push a GitHub repo
docs/
  RONIN_2026_PROTOCOL.md           Verified wire specification
  PROTOCOL_NOTES.md                Provisional protocol facts
  TRIPS.md                         Trip recorder, analysis and parked-location design
  VEHICLE_IMAGES.md                Bundled offline vehicle images & license attribution
captures/                          Gitignored drop folder for phone logs
app/signing/mysmartconnect-signing.jks  Committed non-secret app signing key (builds only)
```

---

## Notes

- The Ronin cluster supports **turn-by-turn arrow + distance + short ASCII text** on its LCD (not full maps). MySmartConnect mirrors Google Maps guidance into those frames; the cluster's own display capabilities set the limits.
- MySmartConnect itself has **no `INTERNET` permission**; opening Google Maps from the app hands off to the installed Maps app.
- Protocol documentation is derived from a redacted Bluetooth HCI capture. Personal identifiers (rider name, exact bike MAC, street/locality text) are not included.
- Trips and parked spots are stored only in the app-private SQLite database on the phone; Android cloud backup is disabled for the app. Fuel usage is reported as raw gauge steps and cluster average mileage only — the cluster does not expose litres, so the app never invents a km/L figure. See [`docs/TRIPS.md`](docs/TRIPS.md) for all thresholds, schema and limitations.
- Fonts (Manrope, SIL Open Font License) are bundled in the APK for fully offline rendering; the licence is in `app/src/main/assets/fonts/`.
