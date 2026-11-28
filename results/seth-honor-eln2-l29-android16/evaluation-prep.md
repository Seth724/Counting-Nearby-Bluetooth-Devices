# Evaluation preparation: Seth's BLE counting experiment

## One-minute summary

Our question was whether scan mode (LOW_POWER or LOW_LATENCY), scan distance (1, 3, or 5 m),
and observation time (10, 30, or 60 s) affected how accurately the scanner counted two known
BLE advertisers.

The scanner was an HONOR ELN2-L29 running Android 16 (API 36). Advertiser A was a Samsung
SM-S938B running Android 17 (API 37); advertiser B was a Samsung SM-E055F running Android 16
(API 36). Both advertisers used LOW_POWER advertising with MEDIUM transmit power.

The formal design had 2 scan modes x 3 distances x 3 repetitions = 18 runs. In every included
run, both advertisers had been confirmed as active, and the scanner counted both by 10 seconds.
The count remained 2 at 30 and 60 seconds. Thus this setup produced perfect observed counts,
but also a ceiling effect: it cannot show which mode is better when detection is difficult.

## What was analyzed and how

1. `runs.csv` contains one row per attempt; `observations.csv` contains individual received
   BLE packets. The export held 25 attempts: 6 practice runs and 19 formal attempts.
2. The analysis kept only formal, completed, full 60-second runs with both advertisers verified
   and a condition in the scheduled 2 x 3 x 3 design.
3. There were 18 valid conditions. Slot 1 had a repeat: attempt 6 was the earlier valid run,
   so the analyzer retained it and excluded later attempt 8 as a duplicate, regardless of which
   result looked better. Attempt 8 counted 0 at 10 seconds and 2 at 30/60 seconds; attempt 6
   counted 2 at each checkpoint.
4. For each included run, the analyzer grouped observations by run ID and hashed token, found
   each token's first-heard time, then counted distinct tokens first heard by 10, 30, and 60 s.
   Repeated packets from the same advertiser do not increase the device count.
5. Absolute error was calculated as `|observed count - true count|`, where the verified true
   count was 2. The mean and sample SD were calculated across the three repetitions per
   mode-distance-checkpoint cell.
6. The analysis recomputed checkpoint counts from observations and compared them with the
   app's saved counts. There were 0 mismatching checkpoint rows.
7. RSSI was averaged within each run for each advertiser, then the run means were summarized
   across the three repetitions. Missing measurements were not replaced with invented values.

The final analysis included 1,122 packet observations from its 18 runs. It retained the original
export separately, including practice and duplicate attempts.

## How to read the four plots

### Figure 1: devices counted at 10, 30, and 60 seconds

Each panel is one distance. Blue is LOW_POWER scanning; orange is LOW_LATENCY scanning. The
solid points/lines are means, and the pale dots show individual runs. The lines overlap at 2 in
every panel and checkpoint: all three repetitions in every condition counted both advertisers.
The checkpoints are cumulative readings from the same 60-second run, not three separate runs.

### Figure 2: absolute count error

The error is `|count - 2|`. It is 0 for every included run and checkpoint, so the plotted means
are all zero. This demonstrates perfect accuracy for this tested setup, not guaranteed accuracy
for other phones or environments.

### Figure 3: RSSI by distance

Each pale dot is one run's average signal strength; the solid line joins the three-run means.
RSSI is in dBm: values closer to zero are stronger, so -60 dBm is stronger than -80 dBm.

Label A (SM-S938B) had a stronger mean RSSI than label B (SM-E055F) in every mode-distance
group. At 3 m, for example, A averaged about -73 to -74 dBm; B averaged about -79 dBm in
LOW_POWER and -86 dBm in LOW_LATENCY. These are observations for these two phones in this
setup, not proof that their model names caused the difference.

RSSI does not fall smoothly with distance in these data. For example, the mean for A in
LOW_POWER was about -73.4 dBm at 3 m but -69.1 dBm at 5 m. Indoor reflections, orientation,
antenna differences, and small-sample variation can affect RSSI. It is not a precise measuring
tape.

### Figure 4: packets received in 60 seconds

LOW_LATENCY collected more packets per advertiser on average across distances: about 35.9 for
A and 37.2 for B, compared with about 25.9 for A and 25.7 for B in LOW_POWER. This matches the
scan modes' different listening behavior. More packets did not increase the count because
repeated packets from an already-counted token remain one device.

One visible low-packet run is LOW_POWER at 3 m, repetition 1: A produced 11 packets and B
produced 9. Both were still heard by 10 seconds (A first at about 9.0 s; B at about 1.6 s), so
the count was still 2 at every checkpoint.

## Likely evaluation questions and answers

### What was your research question?

We tested how scan mode and scanner-to-advertiser distance affected the number of known BLE
advertisers counted, and whether the cumulative count differed at 10, 30, and 60 seconds.

### What were the independent and dependent variables?

The scan mode (LOW_POWER or LOW_LATENCY) and distance (1, 3, or 5 m) were the experimental
conditions. The main outcome was the number of distinct advertisers counted at 10, 30, and
60 seconds. RSSI and packet count were additional descriptive measurements.

### What was the ground truth?

Two cooperating advertisers, A and B, were active and confirmed on the scanner before each
formal run. Therefore, the expected count was 2.

### Why count tokens instead of Bluetooth addresses?

Phones can randomize Bluetooth addresses. The app counts distinct project tokens that remain
stable during an advertiser session, and stores salted hashes rather than device addresses or
names. Repeated advertisements from one token count as one device.

### Why are 10, 30, and 60 seconds not independent samples?

They are cumulative checkpoints from the same continuous 60-second scan. A device first heard
by 10 seconds is included again at 30 and 60 seconds. The independent repetitions are the three
separate runs for each mode-distance condition.

### What does mean count = 2 and SD = 0 mean?

At that condition and checkpoint, all three repetitions counted exactly 2. Their average was 2
and there was no variation among those three counts. It does not mean there would be zero
variation on other devices or in other environments.

### Why did LOW_LATENCY receive more packets if both modes counted two devices?

LOW_LATENCY listens more continuously, so it received more repeated advertisements. LOW_POWER
received fewer packets, but still heard both unique tokens by 10 seconds in these runs. After a
token has been counted, extra packets improve the packet total, not the distinct-device count.

### Did LOW_LATENCY outperform LOW_POWER?

Not on the measured count accuracy: both modes counted 2 at every checkpoint and distance, so
both had zero observed count error. LOW_LATENCY did collect more packets. Because every result
was already correct, this experiment cannot determine whether LOW_LATENCY is more accurate in
harder detection conditions. We did not measure battery consumption.

### Did distance affect detection accuracy?

No count difference was observed from 1 to 5 m in this setup: all included runs counted both
advertisers by 10 seconds. That is not proof of a universal 5 m range; the sample used one
scanner, two advertiser phones, and three repetitions per condition.

### Why is the RSSI sometimes stronger at 5 m than at 3 m?

RSSI is affected by indoor reflections, multipath, device antenna placement, orientation, and
other local conditions, not just straight-line distance. The 3 m and 5 m averages were not
monotonic, so we report the observed values and avoid claiming RSSI measured distance precisely.

### Why is advertiser B's RSSI lower than advertiser A's?

In this dataset B (SM-E055F) had more negative RSSI means than A (SM-S938B), especially at 3
and 5 m. That is an observed difference between this specific pair of phones. The experiment
did not isolate phone model, antenna design, orientation, and other possible causes, so we
cannot attribute the difference to the model alone.

### Why are there 25 attempts but only 18 analyzed formal runs?

The export contains 6 practice runs and 19 formal attempts. The analysis excludes practice and
keeps one valid run per scheduled condition. Slot 1 was repeated; it keeps the earlier valid run
(attempt 6) and marks attempt 8 as a duplicate. This selection rule is based on attempt order,
not on choosing the more favorable count.

### How did you check that the analysis was correct?

The script recounts distinct tokens from the observation rows and cross-checks its checkpoint
counts against the app's saved counts. For this export, there were 0 mismatching checkpoint
rows, and all 18 planned formal conditions were present.

### What are the main limitations?

There are only three repetitions per condition; only one scanner and two advertisers were used;
all conditions reached the expected count, creating a ceiling effect; and RSSI varied
non-monotonically with distance. These results describe this device set and setup, not all BLE
devices, crowded environments, or battery usage.

### What would you improve in a follow-up?

Repeat with more device models and more repetitions, add carefully controlled conditions where
packets are harder to receive, and measure battery use separately if it is part of the research
question. Keep device placement, orientation, and environment controlled and documented.
