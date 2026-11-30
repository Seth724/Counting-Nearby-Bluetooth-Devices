# Preliminary interpretation - Seth dataset

## Dataset

- Scanner: HONOR ELN2-L29, Android 16 (API 36).
- Advertiser A: Samsung SM-S938B, Android 17 (API 37).
- Advertiser B: Samsung SM-E055F, Android 16 (API 36).
- The export contains 25 attempts: 6 practice runs and 19 formal attempts. The analysis keeps
  18 formal runs covering every scheduled condition and excludes one duplicate attempt for slot 1.
- Advertising settings were consistently LOW_POWER / MEDIUM in the included runs.

## Findings

- In all 18 included formal runs, the scanner counted **2 devices by 10 seconds**. The counts
  remained 2 at 30 and 60 seconds.
- This was true for both scan modes (LOW_POWER and LOW_LATENCY) and all tested distances
  (1 m, 3 m, and 5 m). The mean count was 2.00 and mean absolute error was 0 at each
  mode-distance-checkpoint combination (3 repetitions per combination).
- In this dataset, extending the scan from 10 to 30 or 60 seconds did not change the count.
  The results also show no observed count-accuracy difference between the two scan modes or
  among the three distances under these specific test conditions.
- Low-latency mode collected more packets per 60-second run on average (about 36 per advertiser)
  than low-power mode (about 26). This packet difference did not improve the device count
  because both advertisers were already detected by 10 seconds in all included runs.
- Advertiser A (SM-S938B) had a stronger average RSSI than advertiser B (SM-E055F) in every
  mode-distance group. For example, at 3 m the means were about -73 to -74 dBm for A versus
  -79 dBm (low power) and -86 dBm (low latency) for B. This is an observed difference between
  these two phones in this setup, not proof that the model alone caused it.
- RSSI and packet summaries are in `rssi_summary.csv` and `rssi_per_run.csv`; the plots are
  descriptive. RSSI should not be treated as a precise distance measurement.

## Limits and reporting cautions

- The measured count reached the expected value of 2 in every included condition. This ceiling
  effect means these data cannot show whether one scan mode is more accurate than another when
  detection is difficult. Do not claim the modes are generally equivalent or that 5 m is a
  reliable BLE range from this experiment alone.
- There are only three included repetitions per condition, and the tested hardware is one
  particular scanner/advertiser set. Results should not be generalized to all Android devices.
- The scanner export records the scanner model, but not advertiser model or model-to-label
  mapping. The mapping above is from the experimenter's later confirmation, not from the CSV.
- Treat these as your device-set results only. Keep the other group member's export and analysis
  in a separate named folder, then compare the two datasets explicitly in the report.

## Generated outputs

See `summary.md` for the detailed tables and exclusions, `count_summary.csv` and
`rssi_summary.csv` for report tables, and `fig1_*.png` through `fig4_*.png` for the plots.
