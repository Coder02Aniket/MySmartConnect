# Protocol Notes — 2026 TVS Ronin Mid

> Status: **Hardware-verified on 2026 TVS Ronin Mid (`U368`)**!  
> See [`docs/RONIN_2026_PROTOCOL.md`](RONIN_2026_PROTOCOL.md) for the full redacted wire specification derived from a Bluetooth HCI snoop capture on Android 16.

## Summary of Verified Facts

| Item | Verified 2026 TVS Ronin Mid Value |
| :--- | :--- |
| Primary GATT service UUID | `5456534d-5647-5341-5342-454e544f5251` (`TVSMVGSASBENTORQ`) |
| Phone → cluster write characteristic | `00005352-0000-1000-8000-00805f9b34fb` (`WRITE_TYPE_DEFAULT`, with response) |
| Cluster → phone notify characteristic | `00005354-0000-1000-8000-00805f9b34fb` (CCCD `01 00`) |
| Auth / handshake | None (no AES-CTR challenge); cluster emits plain `5B 42` MAC frame on connect |
| MTU | Default 23 bytes (fixed 20-byte frames) |
| Obfuscation | Bytes `[2..18]` XORed with **`0xEB`** in **both** TX and RX (except plain `5B 42`) |
| Checksum | `byte[18] = (255 - sum(plain[0..17]) mod 256) & 0xFF` before XOR, used on RX `5A 10/11/12/18/19` and TX nav `5A 4E` / `5B 4F` |
| Connect sequence | `5B 52` rider name 3× (400 ms apart) → `5B 4A` heartbeat every 2 s → optional `5B 5C` location |
| Verified controls | Turn-by-turn (`5A 4E` + `5B 4F`), incoming call (`5B 43`), custom LCD banner (`5B 4C`), backlight brightness (`5A F1`) |
| Verified telemetry | Speed, RPM, Gear, Odometer (0.1 km), Trip A/B (0.1 km), Range (DTE), Fuel, Top Speed, Avg Mileage, Engine & Intake Temp, Battery Voltage, Backlight %, Ride Mode |
