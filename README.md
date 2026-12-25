# MySmartConnect

Custom, offline, privacy-first Android companion app for the **2026 TVS Ronin Mid** (SmartXonnect round LCD cluster), built for **Poco F7 / HyperOS**.

No TVS account, no TVS servers, no cloud uploads — the app requests **no `INTERNET` permission**.

---

## Current Status

- **Plan:** [`PLAN.md`](PLAN.md)
- **Phase 0 tooling:** zero-dependency Node.js BTSnoop / Android bugreport parser (`tools/parse-btsnoop.mjs`) with self-test
- **Phase 1 app scaffold:** Kotlin + Jetpack Compose Android app with:
  - Unfiltered BLE scan (TVS clusters may not advertise a service UUID)
  - Saved-MAC reconnect + auto-connect
  - GATT service discovery, MTU 65 negotiation, automatic CCCD notification enabling
  - Serialized GATT write queue for diagnostics
  - Live **Hex Log** screen with timestamps, UUID, raw hex, and provisional XOR `0xEB` decoding
  - Raw hex frame sender
  - Poco F7 / HyperOS setup checklist screen
- **Cloud CI:** GitHub Actions workflow runs protocol/unit tests and builds the signed **`MySmartConnect-release-apk`** in the cloud (no local Android SDK needed)
- **Live features (verified on Poco F7 + 2026 Ronin Mid):** BLE telemetry dashboard, cluster controls (brightness, banner, caller alert, test nav), and live Google Maps turn-by-turn mirroring with a 500 ms keep-alive relay matching TVS Connect
- **Next:** filtered Call/WhatsApp alerts, handlebar button remapping, trip logging

---

## Build via GitHub Actions (Cloud Build)

1. Create a new GitHub repository (private is fine).
2. Push this workspace:

   ```powershell
   git init
   git add .
   git commit -m "Initial MySmartConnect scaffold"
   git branch -M main
   git remote add origin https://github.com/<YOUR_USER>/<YOUR_REPO>.git
   git push -u origin main
   ```

3. Open **GitHub → Actions → "Build & Test Android App"**.
4. Wait ~2–3 minutes for the run to finish, then download **`MySmartConnect-release-apk`** from the run's Artifacts section.
5. Install `app-release.apk` on your Poco F7 (copy to phone or use `adb install -r`). Release builds are non-debuggable, R8-optimized and signed with the committed app signing key, so updates install in place.
6. On Poco F7: **App Info → ⋮ → Allow restricted settings** if prompted so Bluetooth/Notification permissions can be granted.

`captures/` is gitignored so personal Bluetooth logs never get pushed.

---

## Phase 0 — Capture the 2026 Ronin Mid BLE Protocol

### On your Poco F7 (before riding / near the bike)
1. Enable Developer options: **Settings → About phone → tap `OS version` 7 times**.
2. **Settings → Additional settings → Developer options → Enable Bluetooth HCI snoop log → Enabled**.
3. Toggle **Bluetooth OFF → ON** to start a fresh log.
4. Connect the official **TVS Connect** app to your Ronin and run a ~2-minute checklist:
   - Idle ~15 s after connect (handshake, clock/battery sync, keepalive, telemetry)
   - Short navigation route with 1–2 turns
   - 1 incoming call and 1 SMS/WhatsApp notification (if convenient)
   - Press the handlebar **Voice Assist / Mode** button 2–3 times
5. Export a bug report: **Developer options → Take bug report → Interactive report → Report** (or `Settings → About phone → Detailed info and specs → tap CPU 5 times` on HyperOS).
6. Turn **Bluetooth HCI snoop log** back **OFF** once exported.

### Pull and decode via Wireless ADB
1. On Poco F7: **Developer options → Wireless debugging → Pair device with pairing code**.
   Note the pairing `IP:port`, 6-digit code, and the main Wireless debugging `IP:port`.
2. Connect your phone to the same Wi-Fi as this PC, then run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\capture-via-adb.ps1 `
     -PairEndpoint "PHONE_IP:PAIR_PORT" -PairCode "123456" -ConnectEndpoint "PHONE_IP:CONNECT_PORT"
   ```

   This pairs ADB wirelessly, pulls an interactive bug report to `captures\ronin_capture.zip`, and generates `docs\RONIN_2026_PROTOCOL.md`.

   Or parse an existing capture manually:

   ```powershell
   node tools/parse-btsnoop.mjs captures\ronin_capture.zip --out docs\RONIN_2026_PROTOCOL.md
   ```

### Parser self-test
```powershell
node tools\test-parse-btsnoop.mjs
```

---

## Project Layout

```text
.github/workflows/android-ci.yml   Cloud build + tests + release APK artifact
protocol/                          Pure Kotlin protocol library (no Android deps)
  src/main/.../FrameCodec.kt       XOR 0xEB frame helper, header descriptions
  src/main/.../Telemetry.kt        Telemetry model + ProtocolDriver placeholder
  src/test/...                     Byte-exact JVM unit tests
app/                               Android app (Kotlin, Compose Material 3)
  src/main/.../ble/                BleManager, BleViewModel, permissions, state models
  src/main/.../ui/                 Home, Hex Log diagnostics, Poco Setup screens
  src/test/...                     Hex utility unit tests
tools/
  parse-btsnoop.mjs                BTSnoop / bugreport ZIP analyzer → Markdown report
  test-parse-btsnoop.mjs           Self-test with synthetic TVS capture
  capture-via-adb.ps1              Wireless ADB pair/connect + bugreport + parse helper
docs/PROTOCOL_NOTES.md             Provisional protocol facts + what to verify
captures/                          Gitignored drop folder for your phone logs
```

---

## Notes
- **The Ronin cluster likely supports only turn-by-turn arrow + distance + short text** on its LCD (not full graphical maps). Phase 2 will mirror Google Maps / Waze notifications into those TBT frames.
- ADB is installed at `%LOCALAPPDATA%\Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe` (restart terminal for `adb` on PATH).
