# Group 4 BLE-counting data package

This package contains the two independent scanner exports, their analysis outputs, the analysis scripts and tests, the Android prototype source, and the AI-use log. The four-page report PDF is submitted separately in the sibling `Report` folder.

## Contents

- `data/raw/` — Set 1: Samsung Galaxy Tab S6 Lite (SM-P625), Android 16 (API 36). Its `device-details.md` records advertiser models and run context transcribed from the report.
- `data/raw/seth-honor-eln2-l29-android16/` — Set 2: HONOR ELN2-L29, Android 16 (API 36), with advertiser details and supporting device-check screenshots.
- `results/` and `results/seth-honor-eln2-l29-android16/` — analysis tables, plots, and summaries for Set 1 and Set 2 respectively.
- `analysis/` — Python analysis, plotting and schedule scripts, requirements, tests, and synthetic test fixtures.
- `app/` and the root Gradle files — Android/Kotlin prototype source and tests.
- `docs/AI_USAGE_LOG.md` — AI-use and source attribution.

The two exports are kept separate. The CSVs are copied without edits; do not combine them or use practice/duplicate attempts as additional formal runs.

## Reproduce the analysis

From this package's root directory, install the analysis dependencies and analyze each export separately:

```powershell
python -m pip install -r analysis\requirements.txt
python analysis\analyze.py data\raw --out results
python analysis\analyze.py data\raw\seth-honor-eln2-l29-android16 --out results\seth-honor-eln2-l29-android16
```

Run the analysis tests with:

```powershell
python -m unittest discover -s analysis\tests
```

To run the Android unit tests and build a debug APK on a machine with the Android SDK installed:

```powershell
.\gradlew.bat test assembleDebug
```
