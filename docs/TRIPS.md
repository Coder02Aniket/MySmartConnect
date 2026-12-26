# Trips, Analysis & Parked Locations

MySmartConnect records rides and optional parked locations entirely on the phone. There is no
network code, no geocoding service and no cloud backup.

## Storage

SQLite database `smartconnect_trips.db` (WAL, foreign keys enabled, app-private, backup disabled).
Schema version `1`; migrations are additive only.

| Table | Purpose | Key columns |
| --- | --- | --- |
| `trips` | One row per ride | `status`, `started_at_ms`, `last_moving_at_ms`, `ended_at_ms`, `closed_at_ms`, `start_utc_offset_min`, start/end odometer (tenths of km), `bike_address`, `cluster_mac`, `end_reason`, cached list metrics, `quality_flags`, `summary_version` |
| `trip_samples` | Raw telemetry (~1 Hz) | `(trip_id, seq)` PK, `wall_ms`, `mono_ms`, `data` BLOB (`ON DELETE CASCADE`) |
| `parked_spots` | Saved parking pins | `saved_at_ms`, `lat`, `lon`, `accuracy_m`, `fix_wall_ms`, `fix_age_ms`, `provider`, `trigger`, `quality`, odometer, `trip_id` (`ON DELETE SET NULL`), `road_name`, `is_latest` |

Enums are persisted as integer codes so R8 renaming cannot corrupt existing rows. A sample is
encoded by `SampleCodec` v1: version byte, flags byte (bit 0 = pre-roll), a 19-bit presence mask
and fixed-width big-endian fields. Decoding rejects wrong versions, truncation or trailing bytes
and returns `null`; one corrupt row never breaks a trip view.

Samples are never rewritten when analysis changes. The analyzer recomputes every metric from raw
samples; list columns on `trips` are only a cache.

## Recording rules

The recorder is application-scoped (`SmartConnectApp` → `AppGraph` → `TripRecorder`) so it keeps
working while Google Maps is in the foreground. It records only while the bike link is
`Connected` and GATT notifications are enabled, and only when a genuinely fresh telemetry frame
is available.

- **Sampling**: coalesced to 1 Hz. A 120 s pre-roll ring of stationary, plausibly running samples
  (RPM > 0, speed > 0, or battery ≥ 13.0 V) is prepended when a trip starts so warm-up analysis
  can include it.
- **Start**: speed > 0, or odometer advances ≥ 0.1 km from the parked anchor while speed reads 0.
  If the trip starts with no pre-roll and the bike is already moving, it is flagged `PARTIAL_START`.
- **End / stop timeout**: after 120 s stopped (fresh zero-speed sample), the trip closes at the
  last moving timestamp with `STOP_TIMEOUT` (not merge-eligible).
- **Link loss / telemetry loss**: link loss closes immediately at the last moving timestamp
  (`DISCONNECT_STATIONARY` when the last sample is ≤ 10 s old and speed 0, otherwise
  `DISCONNECT_UNKNOWN`; merge-eligible). If telemetry stalls for > 3 s the trip enters a stalled
  state; after 30 s it closes with `TELEMETRY_LOST` (merge-eligible). A new sample before that
  resumes the trip.
- **Merge window**: when movement resumes within 120 s and the previous trip closed for a
  merge-eligible reason on the same bike, the trip is reopened atomically and flagged
  `MERGED_GAP` instead of creating a duplicate.
- **Short trips**: a trip fails when duration < 30 s **or** distance < 0.3 km. Non-merge-eligible
  short trips are deleted immediately; merge-eligible short trips stay `PENDING_SHORT` for the
  120 s merge window and are discarded afterwards.
- **Recording switch**: turning off *Record trips automatically* closes an active trip with
  `RECORDING_DISABLED` (not merge-eligible). Default is on.
- **Process restart**: any `ACTIVE` row left by a killed process is closed at its last sample with
  `PROCESS_RESTART` on the next launch and never resumed.
- **Retention**: closed trips are kept if they are within 24 months **or** among the newest 500,
  whichever keeps more. Active trips and in-window pending trips are never pruned.

## Analysis (analyzer version 1)

`TripAnalyzer` is deterministic and pure JVM code. Core metrics use non-pre-roll samples inside the
trip window; warm-up may include pre-roll samples.

- **Time attribution**: each interval is attributed to the later sample. `speed > 0` is moving,
  `speed == 0` is stopped (idle when RPM > 0), missing speed is unknown. Intervals > 3 s are
  counted as telemetry gaps and excluded from integration. A monotonic clock delta is preferred;
  wall-clock fallback sets `CLOCK_FALLBACK`.
- **Distance**: prefers odometer delta when ≥ 0.1 km and plausible; otherwise speed integration
  and the `DISTANCE_SPEED_FALLBACK` flag.
- **Speed**: average while moving, overall average, sample max speed and the cluster's own top
  speed value are reported separately.
- **Stops**: stops ≥ 3 s are counted; the longest stop is reported.
- **Warm-up**: time from the first sample until engine coolant reaches 60 °C (or null if never).
- **Temperature / battery**: start, end, min and max for engine coolant and intake air; start,
  end, min, max and time below 12.0 V for battery voltage.
- **Fuel**: raw gauge steps only (`fuelStartRaw`, `fuelEndRaw`, drop in gauge steps, km per gauge
  step) plus the cluster's average mileage as a reference. The cluster does not expose litres, so
  the app never fabricates an L or km/L consumption figure. A missing drop/equal reading sets
  `FUEL_NO_DROP`.
- **Gear**: time per gear index (0 = N, 1..5) and neutral share. The gear timeline chart
  labels every gear (N, 1..5) on its axis, and the gear usage bars always list all six gears,
  including gears with zero recorded time.
- **RPM**: 500 RPM bins (20 bins + 10000+ overflow), peak RPM, time ≥ 5000 RPM.
- **Throttle**: 10 % bins, average and time ≥ 80 %.
- **Quality flags**: partial start, speed-estimated distance, clock fallback, merged gap, unknown
  speed, telemetry gaps, fuel no-drop, missing engine temperature, missing battery.
- **Charts**: `buildChartPanels` downsamples to at most 400 points per series, always preserving
  first/last samples, bucket extremes and null markers so lines break across gaps instead of
  interpolating. Gear uses a step line. Charts are drawn with Compose Canvas and expose a text
  summary through accessibility semantics.

## Parked locations (off by default)

*Save parked location* starts off and no location permission is requested at launch. Turning it on
(or tapping a save action) asks for precise location. Nothing is stored while the switch is off
or permission is missing. Android's platform `LocationManager` is used directly — no Play
Services, no network geocoding.

- **Stationary episode**: begins on a fresh connected sample with speed 0. A one-shot location
  request is issued immediately and retried every 10 s for up to 60 s until a fix ≤ 30 m is
  captured. Fixes are accepted only while stationary, valid, age ≤ 15 min, accuracy ≤ 200 m and
  captured no earlier than 2 s before the episode started. Moving or unknown speed ends the
  episode.
- **Auto-save on link loss**: only when enabled, permission granted, a fresh zero-speed sample
  ≤ 10 s old exists and the episode has an acceptable best fix. Quality `GOOD` requires accuracy
  ≤ 50 m and fix age ≤ 60 s (`AUTO_DISCONNECT`); otherwise `APPROXIMATE` (`AUTO_APPROX`).
- **Manual save**: requests a fresh fix (15 s timeout) accepting it when ≤ 30 s old and
  ≤ 200 m. If no fresh fix arrives, a last-known fix is used only when ≤ 10 min old and ≤ 500 m,
  and the spot is clearly labelled `MANUAL_FALLBACK` + `APPROXIMATE`. Old or inaccurate fixes
  are refused rather than silently saving a wrong pin.
- **Road name hint**: taken from the offline Maps navigation bridge only while navigation is
  active, then sanitized to reject placeholders and turn instructions.
- **Trip link**: linked to the active trip, or a trip closed within the last 10 minutes.
- **Latest flag & pruning**: saving a spot clears the previous `is_latest` flag, inserts the new
  latest and prunes to 50 spots in one transaction. Home's *Clear* deletes only the current
  `is_latest = 1` row; history rows are not promoted.
- **Foreground service**: while the bike link is active the `ClusterLinkService` stays alive.
  When parking saving is on **and** fine location is granted it also declares the `location`
  foreground service type; if Android rejects that combination it falls back to
  `connectedDevice` only.
- **Intents**: *Open in Maps* uses a `geo:` URI, *Copy* writes to the clipboard, *Share* opens the
  system share sheet. These only run on explicit taps; the app itself has no `INTERNET`
  permission.

## Known limitations

- Telemetry comes only from the cluster over BLE; trips stop recording when the bike link drops
  (they may merge within 120 s if movement resumes).
- GPS accuracy depends on sky view and phone battery settings. Approximate spots are labelled and
  may be tens to hundreds of metres off.
- Road names are only attached when Google Maps navigation is active at capture time; otherwise
  the spot is labelled "Parked location".
- Fuel is reported in raw gauge steps and the cluster's average mileage only, never as litres.
- Clearing app data or uninstalling the app deletes all trips and parked spots.
