# Vehicle Hero Images & Licensing

This document describes how MySmartConnect handles vehicle hero images on the Home screen and details the bundled image assets and open-source licensing.

---

## Overview & Architecture

MySmartConnect displays a dynamic hero image on the Home dashboard representing the active vehicle.

Key design principles:
- **100% Offline & Private:** No vehicle images are ever fetched over the network at runtime. All assets are statically bundled inside `app/src/main/res/drawable-nodpi/`.
- **Automatic Detection:** When a Bluetooth device connects, `VehicleCatalog.fromDeviceName` inspects the advertised device name for model keywords (e.g., `Ronin`, `Apache`, `Raider`, `NTORQ`, `Jupiter`, `Radeon`) to automatically select the matching vehicle profile.
- **Manual Vehicle Override:** In Setup / Settings, riders can manually select a specific vehicle profile to override auto-detection.
- **Generic Fallback:** Non-TVS or unrecognized motorcycles fall back to a generic motorcycle profile (`KEY_GENERIC` / `vehicle_generic.jpg`).

---

## Bundled Vehicle Image Catalog

| Asset Path | Catalog Key (`VehicleCatalog`) | Profile Display Name | Asset Type / License |
|---|---|---|---|
| `app/src/main/res/drawable-nodpi/ronin_hero.png` | `tvs_ronin` & `tvs_smartxonnect` | TVS Ronin / TVS SmartXonnect | Custom transparent illustration created for the repository |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_apache.jpg` | `tvs_apache` | TVS Apache | Open Creative Commons photo |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_raider.jpg` | `tvs_raider` | TVS Raider | Open Creative Commons photo |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_ntorq.jpg` | `tvs_ntorq` | TVS NTORQ | Open Creative Commons photo |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_jupiter.jpg` | `tvs_jupiter` | TVS Jupiter | Open Creative Commons photo |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_radeon.jpg` | `tvs_radeon` | TVS Radeon | Open Creative Commons photo |
| `app/src/main/res/drawable-nodpi/vehicle_generic.jpg` | `generic` | Motorcycle (Fallback) | Open Creative Commons photo |

---

## Licensing Information

- `ronin_hero.png`: Custom original vector illustration created specifically for MySmartConnect.
- Bundled motorcycle photography assets: Sourced under open Creative Commons licenses. Full text for these licenses is archived inside the application assets at:
  - `app/src/main/assets/licenses/LICENSE-CC-BY-4.0.txt` (Creative Commons Attribution 4.0 International)
  - `app/src/main/assets/licenses/LICENSE-CC-BY-SA-4.0.txt` (Creative Commons Attribution-ShareAlike 4.0 International)
