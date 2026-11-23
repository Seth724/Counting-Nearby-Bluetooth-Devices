# How it works: from one Bluetooth message to a device count

Plain-English notes for the interview. The file and function names point to the code that
does each step.

## The short version

1. Advertiser A shouts a tiny message about once per second: *"I am project 4473, label A, token 9f3c710a."*
2. The scanner's Bluetooth chip hears it. Android checks that it is our project's message and
   hands it to our app, with the **time** it arrived and its **signal strength (RSSI)**.
3. The app throws away anything that is not ours, replaces the token with a scrambled
   (hashed) version, and remembers *"this token was first heard at 1 234 ms"*.
4. Every second, the received messages are saved in a small database on the tablet: one
   database row per message.
5. **Export** turns the database into `observations.csv` (one row per message) and `runs.csv`
   (one row per run).
6. **Count** = how many *different* tokens were heard. A token heard 50 times is still one
   device. The count "by 30 s" = how many different tokens were first heard at or before 30 000 ms.

## Step by step, with the code

### 1. The advertiser builds and sends the message
`AdvertiseController.start()` creates a random 4-byte **token** (a `SecureRandom`). It stays
the same until Stop. `PacketFormat.encode()` builds 7 bytes:

```
01        format version
41        'A'  (label)
02        settings: low-power advertising (0), medium TX power (2)
9f3c710a  token
```

`BleAdvertiser.start()` puts these bytes into `AdvertiseData.addServiceData(projectUuid, bytes)`
and calls `BluetoothLeAdvertiser.startAdvertising()` with `AdvertiseSettings` (Low power mode
= about 1 message per second, Medium TX power, not connectable, no timeout). Android answers
later in `AdvertiseCallback`. The screen shows "ADVERTISING" only after `onStartSuccess`.
The radio then repeats the message on the three BLE advertising channels (37, 38 and 39).

### 2. The scanner receives it
`RunController.start()` saves "time zero" from `SystemClock.elapsedRealtimeNanos()`, a
**monotonic clock**: it never jumps, even if someone changes the tablet's clock. It then calls
`BleScanner.start()`, which runs `BluetoothLeScanner.startScan(filters, settings, callback)` with:

- `ScanSettings`: `SCAN_MODE_LOW_POWER` (listens about 10 % of the time) or `SCAN_MODE_LOW_LATENCY`
  (listens all the time), `CALLBACK_TYPE_ALL_MATCHES` (report every message, not just the
  first) and report delay 0 (no batching).
- `ScanFilter`: only messages with our project UUID whose first data byte is version 1.

For every matching message, Android calls `ScanCallback.onScanResult(result)`. We copy only
three things: `result.timestampNanos` (when Android's Bluetooth stack handled it, on the same
monotonic clock, a few ms after the radio heard it),
`result.rssi`, and our service-data bytes. We never read `result.device` (the address or name).

### 3. The app checks, hashes and counts it
`RunController.onAdvertisement()`:

1. `PacketFormat.decode()` returns null for anything that is not a valid A/B packet. Those are
   ignored and only counted as "ignored packets".
2. `elapsed_ms = (timestampNanos - startNanos) / 1 000 000`, for example 1 234 ms.
3. `TokenHasher.hash(token, salt)` makes the **hashed token** (for example `a71c09e2b4d35f10`).
   The salt is a secret random value stored only on the scanner. Without it, someone could try
   all 4 billion tokens and reverse the hash.
4. `RunAccumulator.add(elapsed, hashedToken, label, rssi)` updates that token's statistics.
   If the token is new, it is added with `firstSeenMs = 1234`. If it is old, only the packet
   count and RSSI change, so **the count does not go up**.
5. An `ObservationRecord` (run ID, elapsed ms, label, hashed token, RSSI, scan mode, distance,
   advertiser settings) is put in a waiting list.

### 4. Saving (so nothing is lost if the app closes)
- At Start, `RunStore.insertRunAsync()` saves the run with status `running`.
- Every second, `RunStore.appendObservationsAsync()` saves the waiting list in one database
  transaction, and records how far the scan has got.
- At 60 s (or Stop, or a failure), `finish()` stops the scan, saves the last messages and
  marks the run `completed`, `interrupted` or `failed` with a reason.
- All database writes run in order on one background thread, so a run's messages are always
  saved before the run is marked completed.
- If the app is killed in the middle, the run is still `running` the next time the app opens.
  `markUnfinishedRunsInterrupted()` then changes it to `interrupted` and keeps its readings.

### 5. Export: database rows become CSV rows
`CsvExporter.writeExport()` goes through every run:

- every saved observation becomes **one line of `observations.csv`**:
  `R20261123-143205-7f3a,1234,1238,A,a71c09e2b4d35f10,-67,LOW_LATENCY,3,LOW_POWER,MEDIUM`
- `RunSummary.from(observations)` recounts the run **with the same `RunAccumulator` code
  the live screen used**, and writes **one line of `runs.csv`** with the counts at 10/30/60 s,
  packets, first-heard time and mean RSSI per advertiser. A run with no messages still gets a
  line with counts 0 and empty RSSI.

### 6. Rows become a count
For one run, take its rows in `observations.csv`, group them by `hashed_token`, and find each
token's **earliest** `elapsed_ms`:

| hashed_token | label | first heard |
|---|---|---|
| a71c… | A | 1 234 ms |
| 5be0… | B | 12 870 ms |

- Count by 10 s = tokens first heard ≤ 10 000 ms = **1**, so the error is |1 − 2| = **1**.
- Count by 30 s = **2**, error **0**. Count by 60 s = **2**, error **0**.

(These numbers are only an example, not measurements.)

`analysis/analyze.py` does exactly this in Python (`checkpoint_counts()`), independently of the
app. It then checks that its numbers match the app's `count_10s/30s/60s`.

## Questions you may be asked

**Why not count Bluetooth addresses?** Phones change their address regularly for privacy (address
randomisation), so one phone could look like several. Our own token stays stable for the whole
session, and the app never reads addresses at all.

**What if an advertiser restarts in the middle of a run?** It gets a new token, so it counts as a
new device and the count becomes 3. The scanner shows a warning, and the analysis reports it.
That is why we never stop the advertisers during the session.

**Why the 15-second gap?** Android silently blocks apps that start about 5 scans within 30 seconds.
With 60-second runs and a 15-second minimum gap, we stay far below that limit.

**Low power vs. low latency?** Low power listens in short windows (often 0.5 s every 5 s), which
saves battery but can miss a 1-per-second advertiser for several seconds. Low latency listens
continuously. That is why we compare 10, 30 and 60 s.

**Why are the three checkpoints not independent?** They come from one scan: the 60 s count
includes everything that was in the 30 s count. Spreads are therefore calculated across the
three repetitions, not across checkpoints.

**What is RSSI?** Received Signal Strength Indicator, in dBm. −50 is strong, −90 is weak. It
usually drops with distance, but reflections in a corridor make it noisy. We average it within
each run first, then compare runs.

**Which permissions, and why?** Android 12 and newer: "Nearby devices" (BLUETOOTH_SCAN with
`neverForLocation`, BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT for the "turn on Bluetooth" dialog).
Android 8–11: location permission plus the Location switch for scanning, because BLE scans could
reveal location.

**Why the monotonic clock?** The wall clock can jump (network time, time zones). `elapsedRealtime`
only moves forward and is the same clock Android uses for `ScanResult.timestampNanos`.

**What happens if the scanner app goes to the background?** `MainActivity.onStop()` ends the
run as interrupted. A run is only valid if the screen stayed on with the app open, which is one
of our controls.
