# Vehicle Hero Images

This document describes how MySmartConnect handles vehicle hero images on the Home screen and details the bundled offline vehicle assets.

---

## Overview & Architecture

MySmartConnect displays a dynamic hero image on the Home dashboard representing the active vehicle.

Key design principles:
- **100% Offline & Private:** No vehicle images are ever fetched over the network at runtime. All assets are statically bundled inside `app/src/main/res/drawable-nodpi/`.
- **Clean Transparent Studio Cutouts:** Every vehicle image is a normalized 960×480 (2:1) transparent WebP studio product cutout sourced directly from `tvsmotor.com`, with zero background clutter, framed consistently across light and dark themes.
- **Automatic Detection:** When a Bluetooth device connects, `VehicleCatalog.fromDeviceName` inspects the advertised device name for model keywords (`Ronin`, `Apache`, `Raider`, `NTORQ`, `Jupiter`, `Radeon`) to automatically select the matching vehicle profile.
- **Manual Vehicle Override:** In **Setup → Vehicle image**, riders can manually lock a specific vehicle profile or leave it on **Auto** to follow the last connected bike.
- **Generic Fallback:** Non-TVS or unrecognized motorcycles fall back to the generic motorcycle profile (`KEY_GENERIC` / `vehicle_generic.webp`).

---

## Bundled Vehicle Image Catalog

| Asset Path | Catalog Key (`VehicleCatalog`) | Profile Display Name | Source |
|---|---|---|---|
| `app/src/main/res/drawable-nodpi/vehicle_tvs_ronin.webp` | `tvs_ronin` & `tvs_smartxonnect` | TVS Ronin / TVS SmartXonnect | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_apache.webp` | `tvs_apache` | TVS Apache | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_raider.webp` | `tvs_raider` | TVS Raider | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_ntorq.webp` | `tvs_ntorq` | TVS NTORQ | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_jupiter.webp` | `tvs_jupiter` | TVS Jupiter | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_tvs_radeon.webp` | `tvs_radeon` | TVS Radeon | Official TVS Motor product studio cutout (`tvsmotor.com`) |
| `app/src/main/res/drawable-nodpi/vehicle_generic.webp` | `generic` | Motorcycle (Fallback) | Official TVS Motor studio cutout (`tvsmotor.com`) |

All product images remain the trademark and visual property of TVS Motor Company and are bundled solely for personal offline companion display on the rider's own device.
