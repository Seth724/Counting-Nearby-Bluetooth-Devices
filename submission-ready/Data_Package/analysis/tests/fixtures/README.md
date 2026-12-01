# SYNTHETIC TEST FIXTURES - NOT REAL DATA

The two CSV files in this folder were typed by hand to test the analysis
software. They are **not measurements** and must never appear in the report.

- Every run ID starts with `SYNTH-`; `analyze.py` prints a warning if it sees one.
- The scanner model is `SYNTHETIC TEST DEVICE`.

What each synthetic run is designed to test:

| Run | Purpose | Expected outcome |
|-----|---------|------------------|
| SYNTH-01 | practice run | excluded ("practice run") |
| SYNTH-02 | B first heard at exactly 10 000 ms, A at 10 001 ms | counts 1 / 2 / 2 (10 s boundary is inclusive) |
| SYNTH-03 | interrupted at 20 s, has a partial reading | excluded, reason kept, its packet not used |
| SYNTH-04 | completed formal run with zero detections | included, counts 0 / 0 / 0, error 2, RSSI missing |
| SYNTH-05 | A heard 10 times (same token), B once at 45 s | counts 1 / 1 / 2 (repeats count once) |
| SYNTH-06 | second completed run for the same condition as SYNTH-05 | excluded as duplicate, earliest kept |
| SYNTH-07 | formal run but B not confirmed | excluded ("not both verified") |
| SYNTH-08 | A restarted (second A token at 40 s) + a packet at 60 001 ms | counts 2 / 2 / 3; late packet ignored |
