# Device and dataset notes

- Dataset owner: Seth (use the preferred report name in the submitted report).
- Scanner: HONOR ELN2-L29, Android 16 (API 36). This is also recorded in `runs.csv`.
- Advertiser A: Samsung SM-S938B, Android 17 (API 37).
- Advertiser B: Samsung SM-E055F, Android 16 (API 36).
- The A/B-to-model mapping was confirmed by the experimenter after the export.
- The screenshots show Bluetooth LE hardware and Android's multi-advertising capability.
  They do not clearly document a successful app `TEST ADVERTISING` result for each phone;
  record those test outcomes from your hardware checks rather than inferring them.
- `device-check-unidentified.jpeg` is an additional capability screenshot whose device model
  is not visible; identify it or leave it unattributed in the report.

## Export contents

- `runs.csv` and `observations.csv` are the unmodified latest export from the scanner.
- The export contains 25 attempts: 6 practice runs and 19 completed formal attempts.
- Analysis includes 18 formal conditions; one repeat of slot 1 is excluded as a duplicate
  (the earlier valid run is retained).
- The scanner export contains scanner model/software metadata, but not advertiser model or
  A/B-to-model mapping; the advertiser mapping above was supplied by the experimenter. Keep
  this note with the export.

## Supporting device screenshots

- `device-check-honor-eln2-l29.jpeg`
- `device-check-samsung-sm-e055f.jpeg`
- `device-check-samsung-sm-s938b.jpeg`
- `device-check-unidentified.jpeg`

Screenshots are supporting hardware notes, not experimental measurements.
