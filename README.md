# BLE Count: Counting Nearby Bluetooth Devices

CS4473 Mobile Computing, Group 4 (Option A)

**Research question.** How do scan mode (low power vs. low latency), distance (1, 3, 5 m) and
listening time (10, 30, 60 s) affect how accurately an Android device counts two known
Bluetooth Low Energy (BLE) advertisers?

This folder contains:

| Folder / file | What it is |
|---|---|
| `app/` | The Android app (Kotlin). One app, installed on all three devices. |
| `app/build/outputs/apk/debug/app-debug.apk` | The ready-to-install app file (created by the build). |
| `analysis/analyze.py` | Python script that turns the exported CSV files into tables and figures. |
| `analysis/plots.py` | The figure code used by `analyze.py`. |
| `analysis/make_schedule.py` | Creates the shuffled order of the 18 formal runs. |
| `analysis/tests/` | Automated tests for the analysis, with **synthetic** (made-up) test data. |
| `data/raw/` | Put your exported `runs.csv` and `observations.csv` here. |
| `results/` | Created by the analysis: tables, figures and `summary.md`. |
| `report/` | The report. Edit the text in `report_template.html`, then run `.venv\Scripts\python report\build_report.py` to rebuild the figures, tables and `Group4_BLE_Count_Report.pdf` (needs Chrome or Edge). |
| `report/build_docx.py` | Makes the Word version, `Group4_BLE_Count_Report.docx`, with the same text, tables and figures. It also opens in Google Docs: upload it to Google Drive, then Open with > Google Docs. |
| `report/make_data_package.py` | Builds the data package for Moodle, `dist\Group4_Data_Package.zip`: raw data, analysis, `results/`, app source, report, README and AI log. Run it last. |
| `docs/HOW_IT_WORKS.md` | Plain-English walk-through for the interview. |
| `docs/AI_USAGE_LOG.md` | AI-usage and source-attribution log (fill in your own parts). |
| `docs/formal_schedule.csv` | The 18-run schedule as a spreadsheet. |

---

## 1. Devices, roles and Android versions

The app needs **Android 8.0 (API level 26) or newer**. All three devices are newer than that.

| Device | Proposed role | Notes |
|---|---|---|
| Samsung Galaxy Tab S6 Lite | **Scanner** | Same as in the proposal. |
| Samsung Galaxy A03 Core | Advertiser A or B | Budget phone: run the advertising test first (Section 4). |
| ZTE Blade A54 | Advertiser A or B | Budget phone: run the advertising test first (Section 4). |

**Check the Android version.** Open Settings > About phone (About tablet) > Software information >
Android version. The app's **Check this device** screen also shows the model and version. Copy
these into your report, which must state each phone's model and Android version.

**Every BLE device can scan, but not every device can advertise.** Many budget phones
lack BLE "peripheral mode". If a phone fails the advertising test, swap roles: the Tab S6 Lite
becomes an advertiser and that phone becomes the scanner. You need **two devices that pass**
the advertising test.

> **Changes from the proposal you must report.** The proposal named a Galaxy Tab S7 FE and a
> Galaxy Tab S9 FE as advertisers. You are now using a Galaxy A03 Core and a ZTE Blade A54.
> Tell the lecturer about this hardware change, since the demo is assessed against the
> proposal. Also mention it in the report's method section.

---

## 2. Set up the laptop (once)

The Android SDK is already installed at `%LOCALAPPDATA%\Android\Sdk`, and the project already
builds from the command line. To edit the code or install with one click, add Android Studio:

1. Download **Android Studio** from <https://developer.android.com/studio> and install it with
   the default options.
2. Start Android Studio and choose **Open**. Select this folder:
   `C:\Projects\Counting-Nearby-Bluetooth-Devices`.
3. Wait for **Gradle sync** to finish (progress bar at the bottom; the first time takes a few minutes).
4. If Android Studio offers to "upgrade the Android Gradle Plugin", click **Don't ask again for
   this project**. The versions are pinned to ones that were tested together.

**Building without Android Studio.** Open PowerShell in this folder and run:

```powershell
.\gradlew.bat assembleDebug
```

The app file is written to `app\build\outputs\apk\debug\app-debug.apk`.

---

## 3. Install the app on all three devices

### Option A: USB cable (recommended)

On each device:

1. Settings > About phone > Software information > tap **Build number** 7 times. This turns on "Developer options".
2. Settings > Developer options > turn on **USB debugging**.
3. Connect it to the laptop with a USB cable and tap **Allow** on the "Allow USB debugging?" prompt.

Then on the laptop, in PowerShell in this folder:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

`devices` should list one device. Repeat for each device. In Android Studio you can instead pick
the device in the toolbar and press the green **Run** button.

### Option B: copy the APK file

Copy `app-debug.apk` to the device (USB file transfer, Google Drive or Quick Share). Open it in
the Files app and allow **Install unknown apps** when asked.

> Installing a newer APK over the old one **keeps** your recorded data. **Uninstalling deletes
> it**, so always export before uninstalling.

---

## 4. Check every device (5 minutes)

On **each** device: open **BLE Count G4** > **Check this device**.

1. If asked, tap **Allow permission** and **Turn on Bluetooth**.
2. Tap **TEST ADVERTISING (2 seconds)**.
   - Green "Android confirmed advertising": this device **can** be A or B.
   - Red "Error 5 (feature unsupported)" or "no BLE advertiser": this device can **only** be the scanner.
3. Copy the "Details" table (model, Android version, hardware features) into the device table
   in `docs/AI_USAGE_LOG.md`, Section 4.

---

## 5. How the three devices agree (no pairing, no network)

The devices never connect to each other. **Advertisers only broadcast. The scanner only
listens and decides when a run starts and stops.**

**The packet.** Both sides use the same file, `core/PacketFormat.kt`, so they always agree.
Every advertisement carries "service data" under our own project UUID
`4473b1e0-0004-4c0d-9e5a-2f6b8d3c1a74`, followed by 7 bytes:

| Byte | Meaning | Example |
|---|---|---|
| 0 | format version | `01` |
| 1 | label: `A` or `B` (`T` = device-check test, never counted) | `41` (= "A") |
| 2 | advertiser settings (mode, TX power) | `02` = Low power + Medium |
| 3–6 | **token**: 4 random bytes | `9f 3c 71 0a` |

No device name and no phone identifier is sent. The whole advertisement is 25 bytes (limit 31).

**The token.** Pressing **START** on an advertiser creates a new random token. It stays the
same until **STOP**. The scanner counts **distinct tokens**, so hearing A 50 times still counts
as one device. Bluetooth addresses change by themselves for privacy ("address randomisation"),
but the app never looks at addresses, so this cannot inflate the count.

> **Rule:** start A and B once at the beginning of the session and **do not stop them until
> all runs are finished**. A restart creates a new token, and the scanner would count that
> advertiser twice.

**The check code.** Each advertiser shows a 4-character code (for example `3F9C`). The
scanner shows the same code next to the advertiser it hears, so you can confirm that the "A" it
hears really is your A.

**The run.** Only the scanner knows about runs. Each press of START creates a new run ID (for
example `R20261123-143205-7f3a`) and starts the count at zero. A retry is a new press, so it gets
a new ID.

**Ground truth.** Before each formal run, look at the A and B screens and tick "A's screen says
ADVERTISING" and "B's screen says ADVERTISING" on the scanner. Formal runs cannot start
without both ticks. The ticks are saved as `adv_a_confirmed`, `adv_b_confirmed` and
`true_count`, separately from what the scanner detects.

---

## 6. First practice run: one advertiser

This is the first acceptance check: repeated readings arrive, but the count stays at 1.

**Device A** (for example the ZTE):
1. Open the app > **ADVERTISE**.
2. Tap **Advertiser A**. Leave the settings at **Low power ~1/s** and **Medium**.
3. Tap **START advertising as A**.
4. Wait for the green **ADVERTISING - A** card. Note the **check code**. Lay the phone flat and leave it.

**Device B:** not used yet. Leave the app closed.

**Scanner** (Tab S6 Lite), about 1 m from A:
1. Open the app > **SCAN**. Allow the permission if asked. On Android 11 or older, also turn Location on.
2. Run type **Practice**, Scan mode **Low latency**, Distance **1 m**, Repetition **1**.
3. Tick **A's screen says ADVERTISING**. Leave B unticked. The true count shows 1.
4. Tap **START 60-SECOND SCAN**.

**What you should see:** within a few seconds, "A - heard (code XXXX)" with the **same code** as
on device A. The **packets** number keeps rising while **Devices counted** stays at **1**. After
60 s the result screen says **COMPLETED**.

Then wait 15 s, tap **NEXT RUN**, and repeat with Scan mode **Low power**. Expect far fewer
packets. A may even be missing at 10 s.

**Check the scan filter once.** Some Bluetooth chips filter packets in hardware and can get
this wrong. Do one more Low latency practice run with **"Use Android ScanFilter" unticked**. A
should be heard about as often as with the box ticked. If A is heard **only** with the box
unticked, keep it unticked for all formal runs and mention it in the report. Otherwise keep it
ticked.

---

## 7. Second practice run: two advertisers

1. Start **B** on the other phone the same way (tap **Advertiser B**, keep the same settings).
2. On the scanner: Practice, any mode, tick **both** boxes, START.
3. Expect **Devices counted: 2**, with A and B each showing their own code.

If the scanner shows "Warning: 2 different A tokens", both phones are set to A, or A was restarted.

---

## 8. The formal experiment (18 runs)

### 8.1 Corridor setup (keep identical for every run)

```
  scanner (Tab S6 Lite)                       A  B   (30 cm apart, side by side)
  [=====]  ----------- 1 m / 3 m / 5 m -----> [] []
  on a box, 1 m high                          on boxes, 1 m high
```

Keep these **fixed** for all 18 runs, and write them down for the report:

- **Location:** same corridor, same scanner spot, clear line of sight. Mark 1, 3 and 5 m on the
  floor with tape, measured to the midpoint between A and B.
- **Height:** every device on a non-metal stand (a cardboard box or wooden chair) at the same
  height, for example 1 m.
- **Orientation:** devices lying flat, screen up, top edge pointing the same way every time.
  Take a photo of the setup for the report.
- **Advertising settings:** the same on A and B for every run (default: Low power + Medium).
  The scanner logs the settings from every packet, and the analysis warns if they ever change.
- **Advertisers keep running:** never press STOP on A or B during the session. Keep their screens on and the app open.
- **Scanner screen:** on, app open, tablet not touched during the 60 s. The app keeps the
  screen awake and **interrupts the run if you leave the app or press the power button**.
- **People:** nobody stands between the devices. The operator stands behind the scanner.
- **Other Bluetooth:** switch off other Bluetooth gadgets you own nearby (earbuds, watches).
  Other people's devices are ignored by the app anyway.
- **Gap:** at least 15 s between scans. The app enforces this, because Android blocks apps that
  start about 5 scans in 30 s.

### 8.2 Why these advertising settings

With **Low power** advertising (about 1 packet per second), the difference between scan modes
becomes visible. Low-power scanning listens only about 10 % of the time (Android typically uses
a 0.5 s window every 5 s), so it can miss a device in the first 10 s. Low-latency scanning
listens all the time. Faster advertising would make both scan modes find both devices almost
instantly, and every result would be "2" (a ceiling effect).

**Medium** transmit power should still reach 5 m indoors. Decide during practice and then
**never change it**. If every practice run at 5 m is perfect, you may choose **Low** power
*before* the first formal run, but say so in the report.

### 8.3 Checklist for each formal run

1. Move A and B to the distance in the schedule. Check the height and orientation.
2. Look at A and B: both say **ADVERTISING** in green, and both check codes are unchanged.
3. Scanner: **SCAN** > Run type **Formal** > tap **Fill in slot N from the schedule**. This sets
   the mode, distance and repetition for you. Check them against the table below.
4. Tick both advertiser boxes. Step back. Tap **START 60-SECOND SCAN**. Do not touch anything for 60 s.
5. On the result screen, type a note if anything unusual happened (someone walked past) and
   tap **Save note**. Then tap **NEXT RUN**.

**If a run is interrupted or fails** (Stop pressed, app left, Bluetooth off, scan error): it is
saved with its reason and partial readings. Simply do the **same slot again**. The retry gets a
new run ID and the analysis uses the completed one. **Never delete** an interrupted run.

### 8.4 Schedule (shuffled, seed 4473)

Made by `python analysis/make_schedule.py`. Repetition numbers count up within each condition.

| Slot | Scan mode | Distance | Repetition |
|---:|---|---:|---:|
| 1 | Low power | 3 m | 1 |
| 2 | Low latency | 5 m | 1 |
| 3 | Low latency | 1 m | 1 |
| 4 | Low latency | 5 m | 2 |
| 5 | Low power | 3 m | 2 |
| 6 | Low latency | 5 m | 3 |
| 7 | Low latency | 3 m | 1 |
| 8 | Low power | 3 m | 3 |
| 9 | Low power | 1 m | 1 |
| 10 | Low latency | 3 m | 2 |
| 11 | Low power | 5 m | 1 |
| 12 | Low power | 5 m | 2 |
| 13 | Low power | 1 m | 2 |
| 14 | Low latency | 1 m | 2 |
| 15 | Low latency | 3 m | 3 |
| 16 | Low power | 1 m | 3 |
| 17 | Low latency | 1 m | 3 |
| 18 | Low power | 5 m | 3 |

The 18 runs take about 40–60 minutes including moving the phones.

---

## 9. Export the data

On the **scanner**: home > **Export data (CSV)**.

- **SAVE CSVs TO DOWNLOADS** writes `runs.csv` and `observations.csv` to
  `Download/BLECount/export_<date>_<time>/`. Connect the tablet by USB and copy that folder to
  the laptop.
- **Share CSVs** sends both files to Google Drive, Gmail, Quick Share and similar apps.

Each export contains **every** attempt recorded on that scanner, including practice, interrupted
and failed runs. Keep each participant/scanner export separate: create a descriptive folder under
`data\raw\` (for example `data\raw\seth-honor-eln2-l29-android16\`) and put that scanner's
latest `runs.csv` and `observations.csv` there unchanged. Add a `device-details.md` file with
the scanner model and Android version, advertiser models and their A/B mapping (if known), and
hardware-check results. Never overwrite another participant's folder.

---

## 10. Run the analysis (one command)

First time only (PowerShell, in this folder):

```powershell
python -m venv .venv
.venv\Scripts\python -m pip install -r analysis\requirements.txt
```

Every time:

```powershell
.venv\Scripts\python analysis\analyze.py data\raw\seth-honor-eln2-l29-android16 --out results\seth-honor-eln2-l29-android16
```

Replace the dataset folder and matching output folder for each participant. Open that output
folder's `summary.md` first. It contains:

| File | Contents |
|---|---|
| `summary.md` | All tables in one readable file, plus warnings, missing runs and excluded attempts |
| `count_summary.csv` | Mean count, mean absolute error and sample SDs per mode × distance × checkpoint |
| `count_summary_by_mode.csv` | The same, pooled over distances |
| `run_checkpoint_counts.csv` | Every included run's count at 10, 30 and 60 s |
| `rssi_per_run.csv` | RSSI and packet statistics per run and advertiser (missing if not heard) |
| `rssi_summary.csv` | Mean of the per-run RSSI means, per mode × distance × advertiser |
| `excluded_attempts.csv` | Every attempt that was left out, with the reason |
| `missing_runs.csv` | Formal conditions that still need a completed run |
| `fig1_count_by_checkpoint.png` | Counts at 10/30/60 s, by mode, one panel per distance |
| `fig2_abs_error_by_checkpoint.png` | Absolute error at 10/30/60 s |
| `fig3_rssi_by_distance.png` | Mean RSSI per run by distance, per advertiser |
| `fig4_packets_by_distance.png` | Packets received per run by distance |
| `detection_time_summary.csv` | How fast each advertiser was first heard, per scan mode |
| `packet_gaps.csv`, `packet_gap_summary.csv` | Time between packets from the same advertiser (shows the scan duty cycle) |
| `fig5_first_heard_by_distance.png` | Time until A and B were first heard, with the 10 s and 30 s checkpoints |
| `fig6_packet_timeline.png` | Every received packet of the 18 formal runs as a tick (shows when the scanner listened) |

**Rules the script applies.** It starts from `runs.csv`, so a run in which nothing was heard
counts as 0. It keeps only runs that are formal, completed, have both advertisers verified, ran
the full 60 s, and are part of the 2 × 3 × 3 design. If one condition has two such runs, it keeps
the earliest and flags the other. RSSI is averaged within each run first, then across runs. A
missing RSSI stays missing. The three checkpoints come from the same scan, so SDs are always
across repetitions, never across checkpoints.

---

## 11. Automated tests

```powershell
.\gradlew.bat testDebugUnitTest                                  # 27 Kotlin tests (counting, packets, CSV, schedule)
.venv\Scripts\python -m unittest discover -s analysis\tests -v   # 18 Python tests (analysis)
```

The tests cover repeated tokens, two distinct senders, zero detections, checkpoint boundaries
(a packet at exactly 10 000 ms counts at 10 s), interrupted runs, practice exclusion,
duplicates, missing repetitions, and missing RSSI. The Python tests use the **synthetic**
fixtures in `analysis/tests/fixtures/`: run IDs `SYNTH-...`, clearly marked as not real data.

---

## 12. What has and has not been verified

| Check | Status |
|---|---|
| App compiles; debug APK built | Done on the laptop |
| 27 Kotlin unit tests | Passed on the laptop (JVM, no phone) |
| Android Lint | 0 errors (only "newer library version available" style warnings) |
| 18 Python analysis tests + figures from synthetic data | Passed on the laptop |
| App runs on Tab S6 Lite / A03 Core / Blade A54 | **Not yet verified - needs your hardware** |
| A03 Core and Blade A54 can advertise | **Unknown - use Check this device** |
| Real scanning, counting, export on hardware | **Not yet verified - do Sections 6, 7 and 9** |

Record the results of your hardware checks in `docs/AI_USAGE_LOG.md`, Section 4.

---

## 13. Troubleshooting

| What you see | What to do |
|---|---|
| "Permission needed" and the button does nothing | Tap "Open app settings" > Permissions > allow **Nearby devices** (or **Location** on Android 11 and older). |
| "Location is off" (scanner, Android 11 and older) | Turn Location on in quick settings. Android only delivers BLE scan results with Location on in these versions. |
| Advertiser: "Error 5 (feature unsupported)" | This device cannot advertise. Use it as the scanner instead. |
| Advertiser: "Error 2 (too many advertisers)" | Close other Bluetooth apps, turn Bluetooth off and on, try again. |
| Scanner hears nothing at 1 m with Low latency | Check that A's screen says ADVERTISING. Turn Bluetooth off and on on both. As a last resort, untick "Use Android ScanFilter" (troubleshooting only, and note it; it is saved in `os_scan_filter`). |
| "Scan error 6 (scanning too frequently)" or error 2 | Wait 30 s. The 15 s gap normally prevents this. |
| "Wait N s before the next scan" | This is the 15 s gap. Just wait. |
| "2 different A tokens" | Both phones are set to A, or A was restarted. Fix it, then repeat the run. |
| Run marked INTERRUPTED: "App left the screen" | The power button was pressed, or another app opened. Repeat the slot. |
| Export: nothing in Downloads | Use **Share CSVs** instead and send the files to yourself. |

---

## 14. CSV column reference

**runs.csv** (one row per attempt, including zero-detection, interrupted and failed attempts)

| Column | Meaning |
|---|---|
| `run_id`, `attempt_no` | Unique ID, and order of attempts on this scanner |
| `run_type` | `practice` or `formal` |
| `status`, `end_reason` | `completed`, `interrupted` or `failed`, and why (empty when completed) |
| `scan_mode`, `distance_m`, `repetition`, `schedule_slot` | Experiment condition |
| `adv_a_confirmed`, `adv_b_confirmed`, `true_count` | Ground truth ticked by the operator |
| `started_at_local` | Wall-clock start (for your notebook only) |
| `planned_duration_ms`, `actual_duration_ms` | 60000, and how long the scan really ran (monotonic clock) |
| `count_10s`, `count_30s`, `count_60s` | Distinct devices heard so far. Empty if the run never reached that time. |
| `distinct_tokens_total` | Distinct tokens in the whole run |
| `a_packets`, `a_first_heard_ms`, `a_mean_rssi_dbm` (and `b_...`) | Per-advertiser summary. RSSI is empty if not heard. |
| `observation_count`, `os_scan_filter` | Packets saved, and whether Android's ScanFilter was used |
| `scanner_model`, `scanner_android`, `app_version`, `notes` | Device info and your note |

**observations.csv** (one row per received project advertisement, repeats included)

| Column | Meaning |
|---|---|
| `run_id` | Which attempt |
| `elapsed_ms` | When Android's Bluetooth stack handled the packet, ms after scan start (monotonic `elapsedRealtimeNanos`) |
| `received_elapsed_ms` | When the app's callback ran (usually a few ms later) |
| `label` | `A` or `B` |
| `hashed_token` | Salted SHA-256 of the token (16 hex characters). The raw token is never stored. |
| `rssi_dbm` | Received signal strength in dBm (closer to 0 = stronger) |
| `scan_mode`, `distance_m` | Run condition |
| `adv_mode`, `adv_tx_power` | Advertiser settings read from the packet |

---

## 15. Limitations to discuss in the report

- Only three devices: one scanner and two budget advertisers with unknown antenna quality. The
  results may not transfer to other phones.
- One corridor, one time of day. Reflections and people walking past change RSSI.
- Three repetitions per condition is a small sample. SDs from n = 3 are rough.
- The 10/30/60 s counts come from the same scan, so they are not independent.
- The scanner is a tablet, but the brief asks about phones.
- Android's low-power scan timing is chosen by the manufacturer and is not documented exactly.
- Time zero is taken just before `startScan()`. Android needs some milliseconds to start the
  radio, so the real listening time is slightly under 60 s. First-heard times include that
  start-up delay. It is the same in every run.
- `elapsed_ms` is the time Android's Bluetooth stack handled the packet. That is a few ms after
  the radio heard it, not the exact air time.
- On Android 8–11, a run is interrupted automatically if Location is switched off, because
  Android then silently stops delivering scan results.
- Advertisers stay foreground with their screens on. Background behaviour is not studied.
- The study counts known, cooperating advertisers. It says nothing direct about crowd size or battery use.

## 16. Privacy

Only your own devices take part. The app reads only packets that carry the project UUID. It
never reads or stores Bluetooth addresses or device names. Tokens are random, temporary and
stored only as salted hashes. Data stays on the device until you export it, and cloud backup is
disabled.

## 17. Where the code is

```
app/src/main/java/com/group4/blecount/
  core/                  plain Kotlin, unit-tested (no Android)
    PacketFormat.kt      7-byte packet: encode (advertiser) / decode (scanner)
    TokenHasher.kt       salted hash for CSV, 4-character check code for screens
    RunAccumulator.kt    distinct-device counting, checkpoints, per-advertiser RSSI
    CsvFormat.kt         CSV columns and formatting (missing = empty cell)
    ExperimentRules.kt   60 s run, 10/30/60 s checkpoints, 15 s gap, formal-run rules
    FormalSchedule.kt    the 18-slot shuffled schedule
    Models.kt, RunIds.kt data types, run IDs
  ble/
    BleSupport.kt        permissions, Bluetooth/Location checks, device report, error messages
    BleAdvertiser.kt     BluetoothLeAdvertiser + AdvertiseSettings/AdvertiseData/AdvertiseCallback
    BleScanner.kt        BluetoothLeScanner + ScanSettings/ScanFilter/ScanCallback
  experiment/
    RunController.kt     one 60-second run: start, count, save, finish/interrupt
    AdvertiseController.kt  advertiser start/stop, token, device-check test
  data/
    RunStore.kt          SQLite database (runs + observations tables)
    CsvExporter.kt       builds runs.csv / observations.csv, saves to Downloads or shares
  ui/                    Jetpack Compose screens (Home, Advertise, Scan, Export, Device check)
  MainActivity.kt        keeps the screen on, interrupts a run if the app leaves the screen
  BleCountApp.kt         creates the objects above once, listens for Bluetooth being switched off
```
