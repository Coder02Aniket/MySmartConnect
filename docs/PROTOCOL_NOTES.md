# Protocol Notes — 2026 TVS Ronin Mid

> Status: **capture pending**. Everything here is provisional until `docs/RONIN_2026_PROTOCOL.md`
> is generated from a real Poco F7 Bluetooth capture of the 2026 Ronin Mid.

## What community projects report for other TVS SmartXonnect clusters

| Item | Value observed on Ntorq / Raider / Apache RTR |
| :--- | :--- |
| Primary GATT service UUID | `5456534d-5647-5341-5342-454e544f5251` (16-byte "TVSMVGSASBENTORQ" reversed) |
| Phone → cluster write characteristic | `00005352-0000-1000-8000-00805f9b34fb` (16-bit `0x5352`) |
| Cluster → phone notify characteristic | `00005354-0000-1000-8000-00805f9b34fb` (16-bit `0x5354`) |
| MTU | 65 bytes negotiated (20-byte application frames) |
| Frame size | 20 bytes |
| Frame layout | `[0x5A or 0x5B] [DataID] [17 payload bytes XOR 0xEB] [0xFF]` |
| Candidate headers | `5A 4E` (nav control), `5B 4F` (nav text), `5B 52` (rider name), `5B 4A` / `5A F1` (heartbeat) |
| Encryption | AES-CTR handshake implemented on some clusters, unused / absent on others |

## What must be verified on the 2026 TVS Ronin Mid

- Does the cluster advertise the service UUID, or must scanning be unfiltered by name (e.g. `TVSBT…`)?
- Exact service & characteristic UUIDs and whether `0x5352`/`0x5354` are used.
- Whether any handshake/challenge frame is required before writes are accepted.
- Actual inbound frame IDs, byte order (big-endian vs little-endian), and telemetry field offsets.
- Outbound navigation layout accepted by the cluster: lane/arrow byte, distance encoding, text row width and padding.
- Handlebar Voice Assist / Mode button event frame.
- Call / SMS alert frame formats.

## How to verify

1. Capture with Poco F7 (`Bluetooth HCI snoop log` ON) + official TVS Connect while exercising idle, navigation, call/SMS, and the handlebar button.
2. Pull the bug report via wireless ADB:

   ```powershell
   powershell -ExecutionPolicy Bypass -File tools\capture-via-adb.ps1 `
     -PairEndpoint "PHONE_IP:PAIR_PORT" -PairCode "123456" -ConnectEndpoint "PHONE_IP:CONNECT_PORT"
   ```

3. Review the generated `docs/RONIN_2026_PROTOCOL.md`, redact personal text, then implement `RoninDriver` in `protocol/` with byte-exact JVM unit tests.
