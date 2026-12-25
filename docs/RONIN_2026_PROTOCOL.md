# 2026 TVS Ronin Mid — Hardware-Verified BLE Protocol Specification

> **Status:** Hardware-verified on a real **2026 TVS Ronin Mid** (`U368`, vehicle ID `25`) using a Poco F7 (Android 16) Bluetooth HCI snoop capture (`btsnoop_hci_261225_092634.log`, 625 ATT frames). Personal rider name, street/locality text, and exact bike MAC have been redacted below.

## 1. GATT Layer (Verified)

| Item | Value | Notes |
| :--- | :--- | :--- |
| Primary GATT Service UUID | `5456534d-5647-5341-5342-454e544f5251` | ASCII `"TVSMVGSASBENTORQ"` |
| Cluster → Phone Notify Characteristic | `00005354-0000-1000-8000-00805f9b34fb` | Handle `0x001e`, CCCD `0x001f` (`01 00`) |
| Phone → Cluster Write Characteristic | `00005352-0000-1000-8000-00805f9b34fb` | Handle `0x0022`, **`WRITE_TYPE_DEFAULT`** (ATT Write Request, with response) |
| Authentication / Challenge | **None** | No AES-CTR handshake; cluster accepts frames immediately after CCCD enable |
| MTU | Default (23 bytes) | Fixed 20-byte frames; official `U368HelperService` does not call `requestMtu()` |
| Connection Priority | High (`CONNECTION_PRIORITY_HIGH`) | Requested immediately after service discovery |

## 2. Framing, Obfuscation & Checksum (100% Verified)

Every application packet is **20 bytes**:

```text
[0]      Start byte: 0x5A ('Z') or 0x5B ('[')
[1]      Data ID (DID)
[2..18]  17 payload bytes (XOR 0xEB on the wire)
[19]     Footer: 0xFF
```

- **XOR Obfuscation**: Bytes `[2..18]` are XORed with **`0xEB`** in **both directions** (TX and RX).
  - Exceptions (sent plain, un-XORed): `5B 42` (cluster MAC announcement on connect) and `00 00 … 00` (initial zero frames).
- **Checksum** (placed at byte `[18]` **before** XOR `0xEB`):
  ```text
  checksum = (255 - (sum(plain[0..17]) & 0xFF)) & 0xFF
  ```
- **Which frames carry the checksum?**
  - **WITH checksum** (verified 100% across all captured frames):
    - All inbound telemetry frames: `5A 10` (90/90), `5A 11` (81/81), `5A 12` (90/90), `5A 18` (96/96), `5A 19` (76/76)
    - Outbound navigation frames: `5A 4E` (34/34), `5B 4F` (34/34 — max **16** ASCII chars in `[2..17]`, checksum at `[18]`)
  - **WITHOUT checksum** (no checksum byte; XOR `0xEB` only):
    - `5B 52` (rider name, up to 17 chars in `[2..18]`)
    - `5B 4A` (2-second status/clock heartbeat, `[18] = 0x00`)
    - `5B 5C` (current location text)
    - `5B 43` (caller name/number)
    - `5B 4C` (custom LCD banner / toast)
    - `5A F1` (cluster settings / brightness control)

## 3. Connect & Heartbeat Sequence (Observed)

1. Connect GATT (`TRANSPORT_LE`), discover services, request `CONNECTION_PRIORITY_HIGH`.
2. Call `setCharacteristicNotification(0x5354, true)` and write CCCD `01 00`.
   - Cluster emits unencrypted `5B 42 00 00 00 00 00 00 <6-byte MAC> 00 00 00 00 00 FF`.
3. Send **Rider Name (`5B 52`)** 3× spaced **400 ms** apart.
4. Start **Status Heartbeat (`5B 4A`)** every **2000 ms** (first sent ~400 ms after rider name).
5. Optionally send **Location (`5B 5C`)** ~700 ms after first heartbeat.

## 4. Outbound Frames (Phone → Cluster, Decoded Before XOR `0xEB`)

### `5B 52` — Rider Name (no checksum)
```text
5B 52 <up to 17 ASCII chars, zero-padded> FF
```

### `5B 4A` — Status & Clock Heartbeat (every 2 s, no checksum)
Observed sample (decoded):
`5b 4a 33 50 00 00 09 1d 11 10 00 00 19 0c 1a 00 00 00 00 ff`

| Byte | Meaning | Observed Value |
| ---: | :--- | :--- |
| `2` | `(signalLevel 0..4 << 4) \| (batteryLevel 0..4)` | `0x23` → `0x33` (signal 2→3, batt 3) |
| `3` | Overspeed limit km/h (`0x78` = 120 off; `0x50` = 80) | `0x50` (80 km/h) / `0x00` on event updates |
| `4` | Reserved | `0x00` |
| `5` | Auto-reply SMS sent flag (`0`/`1`) | `0x00` |
| `6` | Hour (24h or 12h) | `0x09` (09h) |
| `7` | Minute | `0x1b`..`0x1d` (27..29) |
| `8` | Second | `0x00`..`0x3b` |
| `9` | Clock mode / AM-PM (`0x10` = 24h AM, `0x11` = 24h PM; `0x00`/`0x01` = 12h) | `0x10` |
| `10` | Missed calls count | `0x00` → `0x01` after missed test call |
| `11` | Reserved | `0x00` |
| `12` | Day of month (1..31) | `0x19` (25) |
| `13` | Month (1..12) | `0x0c` (12) |
| `14` | Year % 100 | `0x1a` (26 → 2026) |
| `15` | Missed SMS count | `0x00` |
| `16` | Voice assist status (`0x20` = listening, `0x00` = default) | `0x00` / `0x20` |
| `17` | Crash alert flag | `0x00` |
| `18` | Padding | `0x00` |
| `19` | Footer | `0xFF` |

### `5A 4E` + `5B 4F` — Turn-by-Turn Navigation (WITH checksum)
Sent as a pair (`5A 4E`, then **~300–400 ms** later `5B 4F`), repeated periodically while navigating.

Observed `5A 4E` (decoded):
`5a 4e 00 32 00 d8 02 cb 38 00 01 01 00 00 00 00 00 00 46 ff`

| Byte | Meaning | Observed Value |
| ---: | :--- | :--- |
| `2..3` | Distance to next turn (meters, uint16 BE, rounded to 50 m) | `0x0032` = 50 m |
| `4..5` | ETA remaining (minutes, uint16 BE) | `0x00D8` = 216 min |
| `6..8` | Total remaining distance (meters, uint24 BE) | `0x02CB38` = 183,096 m |
| `9` | Maneuver / pictogram code (`0`=Left, `1`=Sharp Left, `2`=Keep Left, `3`=Right, `4`=Sharp Right, `5`=Keep Right, `7`=Straight, `8`=Destination, `15`=Slight Left, `16`=Slight Right, `41`=U-Turn, `65..71`=Roundabout exits) | `0x00` (Turn Left) |
| `10` | Text line count (`1` or `2`) | `0x01` |
| `11` | Navigation active (`1` = active, `0` = off) | `0x01` |
| `12..13` | Zero | `0x00 0x00` |
| `14` | Stage (`0`=default/reroute, `1`=turn ahead, `3`=left close, `4`=right close, `5`=straight/>1km, `8`=arrived) | `0x00` |
| `15..17` | Zero | `0x00 0x00 0x00` |
| `18` | Checksum (`255 - sum(0..17) mod 256`) | `0x46` |
| `19` | Footer | `0xFF` |

Observed `5B 4F` (decoded):
`5b 4f 54 75 72 6e 20 4c 65 66 74 00 00 00 00 00 00 00 01 ff` (`"Turn Left"`, checksum `0x01`)

| Byte | Meaning |
| ---: | :--- |
| `2..17` | Up to **16** ASCII characters, zero-padded |
| `18` | Checksum (`255 - sum(0..17) mod 256`) |
| `19` | Footer (`0xFF`) |

### `5B 43` — Incoming Call Alert (no checksum)
Repeated every **400 ms** while ringing:
`5b 43 <caller name/number, up to 17 ASCII chars, zero-padded> ff`
Observed: `"Home"` sent 11× over 4 s.

### `5B 4C` — Custom LCD Banner / Toast (no checksum)
Repeated 3× (~100–400 ms apart):
`5b 4c <text up to 17 ASCII chars, zero-padded> ff`
Observed: `"BRIGHTNESS 60%"` (3×) and all-zeros `00..00` to clear/trigger voice assist display.

### `5A F1` — Cluster Illumination / Settings Control (no checksum)
Observed (decoded):
`5a f1 06 00 00 00 00 00 00 00 00 00 00 01 00 00 00 00 00 ff`
- Byte `2`: Illumination / backlight level (`0x06` = 60%; verified cluster responded by changing `5A 11[17]` from `0x51` → `0x61` within 1 s!).
- Byte `13`: `0x01` (commit flag).

### `5B 5C` — Current Locality (no checksum)
`5b 5c <place name up to 17 ASCII chars, zero-padded> ff`

## 5. Inbound Telemetry Frames (Cluster → Phone, Decoded Before XOR `0xEB`)

All five periodic frames (`5A 10/11/12/18/19`) end with checksum at `[18]` and `0xFF` at `[19]`.

### `5A 10` — Speed, Odometer, Fuel, Top Speed, Mileage, RPM
Observed: `5a 10 00 00 10 18 06 00 2e 5e 00 00 00 2e 00 00 00 00 ad ff`

| Byte | Field | Observed Decoded Value |
| ---: | :--- | :--- |
| `2` | Speed (km/h, uint8) | `0` km/h |
| `3..5` | Odometer (uint24 BE, **0.1 km** units) | `0x001018` = `4120` → **412.0 km** |
| `6` | Fuel level | `6` (`0x06`) |
| `7` | Average speed (km/h) | `0` |
| `8` | Mileage | `46` (`0x2E`) |
| `9` | Top speed (km/h) | `94` (`0x5E`) |
| `10` | Throttle (`raw / 2` %) | `0` |
| `11` | Switch / Call / Voice-assist byte | `0x00` (idle) |
| `12` | 0–60 time (`raw / 10` s) | `0` |
| `13` | Average mileage (km/L) | `46` (`0x2E`) |
| `16..17` | RPM (uint16 BE) | `0` |
| `18` | Checksum | `0xAD` (valid) |

### `5A 11` — Gear, Firmware, Model, Brightness & Ride Mode
Observed:
- Before brightness command: `5a 11 00 40 00 00 01 18 00 c4 20 00 00 11 03 10 00 51 e2 ff`
- After `5A F1 06`: `5a 11 00 40 00 00 01 18 00 c4 20 00 00 11 03 10 00 61 d2 ff`

| Byte | Field | Observed Decoded Value |
| ---: | :--- | :--- |
| `5` | Gear (low nibble: `0` = Neutral, `1..5` = Gear) | `0` (Neutral) |
| `7` | Cluster firmware version | `0x18` (24) |
| `9` | Vehicle model code | `0xC4` |
| `17` (high nibble) | **Cluster backlight brightness** (`1..10` → 10%–100%) | `5` (50%) → `6` (60%) verified! |
| `17` (low nibble) | **Ride / ABS mode** (`0..3`) | `1` |
| `18` | Checksum | `0xE2` / `0xD2` (valid) |

### `5A 18` — Engine Temp, Intake Temp & Battery Voltage
Observed: `5a 18 00 00 00 00 00 45 4d 03 80 7f 00 00 00 00 00 00 f9 ff`

| Byte | Field | Observed Decoded Value |
| ---: | :--- | :--- |
| `7` | Intake air temperature (`raw - 40` °C) | `69 - 40` = **29 °C** |
| `8` | Engine temperature (`raw - 40` °C) | `77 - 40` = **37 °C** |
| `11` | Battery voltage (`raw / 10.0` V) | `125..128` → **12.5–12.8 V** |
| `18` | Checksum | Valid |

### `5A 19` — Trip A, Trip B & Distance to Empty
Observed: `5a 19 00 00 00 10 19 00 10 21 00 01 23 23 23 00 00 00 c8 ff`

| Byte | Field | Observed Decoded Value |
| ---: | :--- | :--- |
| `5..6` | Trip A (uint16 BE, **0.1 km** units) | `0x1019` = `4121` → **412.1 km** |
| `8..9` | Trip B (uint16 BE, **0.1 km** units) | `0x1021` = `4129` → **412.9 km** |
| `11..12` | Distance to Empty / Range (uint16 BE, km) | `0x0123` = **291 km** |
| `18` | Checksum | `0xC8` (valid) |

### `5A 12` — Lean Angle / Extras
Observed stationary: `5a 12 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 93 ff` (checksum `0x93`, valid).

### `5B 42` — Cluster MAC Announcement (Plain / Un-XORed)
Sent immediately on connect: `5b 42 00 00 00 00 00 00 <MAC[0..5]> 00 00 00 00 00 ff`.

## 6. Remaining Items to Verify on a Live Ride
- Exact `5A 10[11]` bit values during handlebar button presses (Voice Assist vs Call Accept/Reject) and `5A 11[10]`/`[13]` bit toggles.
- `5A 10[6]` fuel scaling (bars `0..9` vs percentage `0..100` — observed `6` on capture).
- `5A 11[17]` low-nibble mapping (`Urban` vs `Rain` mode values).
- Navigation pictogram visual check for right turns, roundabouts, and U-turns on the Ronin LCD.
