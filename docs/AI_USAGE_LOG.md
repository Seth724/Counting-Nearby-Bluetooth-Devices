# AI use and source attribution

CS4473 Mobile Computing, Group 4, Option A

This log records AI tools, project sessions, AI-generated or AI-assisted files, human-provided inputs, and verification. The file inventory describes the project repository; the Moodle ZIP contains the app and analysis source, datasets, results, README, and this log. The report PDF is submitted separately.

## 1. AI tools and session log

| Date | Tool | Request / purpose | Output and how it was used |
|---|---|---|---|
| Date not recorded | Copilot in VS Code | Guidance on Android SDK/JDK setup, installing and running the APK, using an emulator, and preparing device experiments and CSV exports. | Instructions only; used to set up the local development and experiment workflow. No measurements or code were produced in this guidance. |
| 2026-11-23 | Claude Code (Anthropic), Claude Opus 5.5 | Create the first version of the Android prototype, analysis and plotting scripts, tests, experiment schedule, and project documentation from the proposal and assignment brief. | Generated the initial project implementation listed in Section 2. The group built and tested the app and reviewed the analysis. |
| 2026-11-24 | Claude Code (Anthropic), Claude Opus 5.5 | Extend the analysis to help explain the collected experiment results. | Added detection-time and packet-gap analysis (`detection_summary`, `packet_gaps`, and `summarise_gaps` in `analysis/analyze.py`) and corresponding output/figures. These summarize the group's exports; they do not add or alter observations. |
| 2026-11-30 | Claude Code (Anthropic), Claude Opus 5.5 | Draft the report and its build tools from the proposal, assignment brief, raw exports, and analysis results. | Produced report text, tables, figures, and HTML/PDF/Word build tools. The group reviewed the report against the measured results. Claude also produced an initial broad ZIP helper; it was not used for the final curated package. |
| 2026-11-30 to 2026-12-01 | Copilot in VS Code | Explain and organize the two scanner datasets, prepare conclusions and evaluation notes, revise data/device documentation, shorten this log, and assemble the Moodle package. | Updated supporting documentation and created the curated submission folder. The two raw CSV exports were copied unchanged and kept separate. |

## 2. AI-generated or AI-assisted files

Paths are relative to the project root. The listed classes/functions describe the main implementation in each file; they are not a claim that AI collected the data or made the group's research decisions.

### 2.1 Android application

| File | Main classes / functions | Purpose |
|---|---|---|
| `app/src/main/AndroidManifest.xml` | Application and BLE permissions/components | Declares app permissions and Android components. |
| `app/src/main/java/com/group4/blecount/BleCountApp.kt` | `BleCountApp` | Creates app-level storage, BLE support, and experiment controllers. |
| `app/src/main/java/com/group4/blecount/MainActivity.kt` | `MainActivity`, `AppNavigation` | Starts the Compose UI and handles navigation and activity lifecycle. |
| `app/src/main/java/com/group4/blecount/ble/BleSupport.kt` | `BleSupport`, `DeviceInfo`, `BleErrors`; permission/capability checks | Checks BLE availability, Bluetooth/location switches and permissions; formats capability reports and platform errors. |
| `app/src/main/java/com/group4/blecount/ble/BleAdvertiser.kt` | `BleAdvertiser.start`, `stop` | Starts and stops BLE advertising and reports platform callbacks. |
| `app/src/main/java/com/group4/blecount/ble/BleScanner.kt` | `RawAdvertisement`, `BleScanner.start`, `stop`, `projectFilter` | Scans for the project service data and converts scan callbacks into app observations. |
| `app/src/main/java/com/group4/blecount/core/Models.kt` | `Role`, `ScanModeOption`, `AdvMode`, `TxPower`, `RunType`, `RunStatus`, `RunRecord`, `ObservationRecord` | Shared experiment and record types, including CSV conversions. |
| `app/src/main/java/com/group4/blecount/core/PacketFormat.kt` | `PacketFormat.encode`, `decode`, `DecodedPacket` | Encodes and validates the app's advertiser payload. |
| `app/src/main/java/com/group4/blecount/core/TokenHasher.kt` | `TokenHasher.hash`, `checkCode` | Hashes session tokens and derives the short on-screen verification code. |
| `app/src/main/java/com/group4/blecount/core/RunAccumulator.kt` | `RunAccumulator.add`, `countAt`, `checkpointCounts`, `roleSummary`; `RunSummary.from` | Counts distinct hashed tokens at checkpoints and summarizes packet/RSSI observations. |
| `app/src/main/java/com/group4/blecount/core/ExperimentRules.kt` | `remainingGapMs`, `startBlocker` | Holds run duration/checkpoint rules, scan spacing, and formal-run start requirements. |
| `app/src/main/java/com/group4/blecount/core/FormalSchedule.kt` | `FormalSchedule.slotFor`, `nextSlot` | Maps experiment conditions to the 18-slot formal schedule. |
| `app/src/main/java/com/group4/blecount/core/RunIds.kt` | `RunIds.newRunId`, `localTimestamp` | Creates run identifiers and local timestamps. |
| `app/src/main/java/com/group4/blecount/core/CsvFormat.kt` | `runValues`, `observationValues`, `line`, `escape`, `decimal` | Defines CSV row values, escaping and number formatting. |
| `app/src/main/java/com/group4/blecount/experiment/RunController.kt` | `RunController.start`, `applyNextScheduledSlot`, stop/interruption handlers, `newRun`, `saveNotes` | Coordinates run setup, scanning, checkpoints, interruption, results and notes. |
| `app/src/main/java/com/group4/blecount/experiment/AdvertiseController.kt` | `AdvertiseController.start`, `stop`, `runAdvertisingTest` | Controls advertiser state and the device capability test. |
| `app/src/main/java/com/group4/blecount/data/RunStore.kt` | `RunStore` insert/update/query methods; database create/upgrade | Persists runs and observations in SQLite and reads records for summaries/exports. |
| `app/src/main/java/com/group4/blecount/data/CsvExporter.kt` | `writeExport`, `saveToDownloads`, `shareIntent` | Exports run and observation CSVs to Downloads or a share intent. |
| `app/src/main/java/com/group4/blecount/ui/HomeScreen.kt` | `Screen`, `HomeScreen` | Presents the app's role and screen navigation. |
| `app/src/main/java/com/group4/blecount/ui/AdvertiseScreen.kt` | `AdvertiseScreen` | Advertiser controls and live status. |
| `app/src/main/java/com/group4/blecount/ui/ScanScreen.kt` | `ScanScreen`, setup/running/result content, checkpoint and advertiser rows | Scanner setup, run controls, live counts and result display. |
| `app/src/main/java/com/group4/blecount/ui/DeviceCheckScreen.kt` | `DeviceCheckScreen` | Displays device capability information and advertising test controls. |
| `app/src/main/java/com/group4/blecount/ui/ExportScreen.kt` | `ExportScreen` | Offers CSV export and sharing. |
| `app/src/main/java/com/group4/blecount/ui/Components.kt` | Theme, buttons, status/readiness panels, reusable rows | Shared Compose components and BLE readiness presentation. |
| `app/src/test/java/com/group4/blecount/core/RunAccumulatorTest.kt` | `RunAccumulatorTest` | Tests distinct-token counting, checkpoints and role summaries. |
| `app/src/test/java/com/group4/blecount/core/PacketFormatTest.kt` | `PacketFormatTest` | Tests valid payload encoding/decoding and invalid payload handling. |
| `app/src/test/java/com/group4/blecount/core/ExperimentRulesTest.kt` | `ExperimentRulesTest` | Tests checkpoint, run-start and scan-spacing rules. |
| `app/src/test/java/com/group4/blecount/core/CsvFormatTest.kt` | `CsvFormatTest` | Tests CSV field formatting and escaping. |
| `app/build.gradle.kts` | Android/Kotlin plugin and dependencies | Configures app compilation and tests. The Gradle wrapper scripts/JAR themselves were generated by Gradle, not authored by AI. |

### 2.2 Analysis, plots and tests

| File | Main functions / classes | Purpose |
|---|---|---|
| `analysis/analyze.py` | `load_data`, `select_runs`, `design_check`, `checkpoint_counts`, `summarise_counts`, `cross_check`, `rssi_per_run`, `summarise_rssi`, `detection_summary`, `packet_gaps`, `summarise_gaps`, `quality_notes`, `write_summary`, `run_analysis`, `main` | Validates exports; selects eligible formal runs; computes count, RSSI, detection-time and packet-gap results; cross-checks app counts; writes result tables and summary. |
| `analysis/plots.py` | `_checkpoint_figure`, `_distance_figure`, `_timeline_figure`, `make_all_figures` | Generates checkpoint, distance/RSSI, packet and timeline plots. |
| `analysis/make_schedule.py` | `make_schedule`, `main` | Creates the shuffled 18-condition schedule using the configured seed. |
| `analysis/tests/test_analyze.py` | `AnalysisOnSyntheticFixtures` (21 tests) | Tests filtering, duplicate/missing conditions, token/checkpoint counts, RSSI, detection/gaps, app-count cross-checks and end-to-end output. |
| `analysis/tests/fixtures/runs.csv`, `observations.csv`, `README.md` | Run IDs prefixed `SYNTH-` | Synthetic inputs for software tests only; they are not experimental measurements and must not be used in the report. |
| `analysis/requirements.txt` | pandas, NumPy and plotting dependencies | Declares Python analysis dependencies. |

### 2.3 Report, packaging and documentation

| File(s) | Main content / functions | Purpose and status |
|---|---|---|
| `report/report_template.html` | Report sections and two-column layout | First AI-assisted report draft/template. |
| `report/build_report.py` | `counts_table`, `detection_table`, `find_chrome`, `main` | Builds report tables and prints the HTML report to PDF. |
| `report/make_report_figures.py` | `detection_figure`, `timeline_figure`, `rssi_figure`, `main` | Builds report-specific figures from analysis outputs. |
| `report/build_docx.py` | `TreeBuilder`, `Inline`, `add_table`, `add_body`, `setup_document`, `main` | Converts report HTML content and figures to a Word document. |
| `report/fig1_block_diagram.svg` | BLE prototype diagram | Report illustration. |
| `report/make_data_package.py` | `package_files`, `warnings`, `main` | Initial broad packaging helper; not used for the final ZIP. The final package is curated and excludes build outputs, caches and duplicate drafts. |
| `README.md`, `docs/HOW_IT_WORKS.md`, `data/raw/README.md` | Setup, protocol, data handling and code explanations | Project documentation generated or revised with AI assistance. |
| `docs/formal_schedule.csv` | 18-run condition schedule | Human-readable schedule output. |
| `results/seth-honor-eln2-l29-android16/conclusions.md`, `evaluation-prep.md` | Result interpretation and likely evaluation questions | Copilot-assisted explanatory notes based on the analysis outputs; not additional measurements. |
| `submission-ready/Data_Package/README.md`, `data/raw/device-details.md`, `data/raw/seth-honor-eln2-l29-android16/device-details.md` | Package instructions and device-set notes | Copilot-assisted submission documentation; device identities/mappings were supplied by the experimenter or transcribed from the report. |
| `docs/AI_USAGE_LOG.md` | This log | Revised to make tool sessions, file contributions, sources and checks explicit. |

The report PDF/Word files are generated outputs, not source measurements. The final PDF is included separately from the data-package ZIP; report-build source files remain in the project repository and are not needed to run the analysis.

## 3. Human-provided requirements, data and review

- The project proposal and assignment brief supplied the research scope and requirements. The experiment protocol used two scan modes, three distances (1, 3 and 5 m), three repetitions, 60-second scans and 10/30/60-second checkpoints.
- Group members performed the device setup and collected both real scanner exports. Set 1 used a Samsung Galaxy Tab S6 Lite (SM-P625); Set 2 used an HONOR ELN2-L29. The separate device notes identify advertisers and Android versions.
- The experimenter supplied the Set 2 label mapping: A = Samsung SM-S938B; B = Samsung SM-E055F. The report and notes retain this mapping.
- Group members reviewed the report and analysis and are responsible for the submitted conclusions. No measurements were generated or edited by AI. Results are derived from the two raw exports; synthetic values occur only in the clearly named test fixtures.
- The other group's AI log was consulted only as a layout example for this document. No code, data, or project-specific facts were copied from it.
- The available records do not reliably attribute individual manual code edits to a particular member. This log therefore does not invent a per-member code-change history; use the report's contribution section for the members' project contributions.

## 4. Verification

- Android build and unit tests passed with `.\gradlew.bat test assembleDebug`.
- The Python analysis suite passed: 21 tests. The analysis was run separately on both scanner exports; the report records no app-versus-recomputed checkpoint-count mismatches.
- The final report PDF was checked as four A4 pages in a two-column layout, with device versions and location details present and no unresolved placeholders.
- The final ZIP was checked for archive integrity and required files. SHA-256 checks confirmed that both `runs.csv` and `observations.csv` for each scanner were copied unchanged into the package.

## 5. Non-AI sources

| Source | Use |
|---|---|
| CS4473 Mobile Computing, Group Research Project assignment brief and group proposal | Project requirements, research scope and experiment design. |
| Android Developers, [Bluetooth Low Energy overview](https://developer.android.com/develop/connectivity/bluetooth/ble/ble-overview) and [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions) | BLE platform behavior and Android permission requirements. |
| Android Developers, [Bluetooth LE API reference](https://developer.android.com/reference/android/bluetooth/le/package-summary) | Scanner, filter, advertiser, settings and callback APIs. |
| Android Developers, [SystemClock](https://developer.android.com/reference/android/os/SystemClock), [shared media storage](https://developer.android.com/training/data-storage/shared/media), and [FileProvider](https://developer.android.com/reference/androidx/core/content/FileProvider) | Monotonic timestamps, CSV export and file sharing. |
| Bluetooth SIG, *Bluetooth Core Specification*, Vol. 6, Part B: Link Layer | Advertising packet and BLE link-layer details cited in the report. |
| pandas and matplotlib documentation | Data-frame analysis and plotting APIs. |
| J. Weppner and P. Lukowicz, “Bluetooth based collaborative crowd density estimation with mobile phones,” PerCom 2013 | Background reference cited in the report. |
