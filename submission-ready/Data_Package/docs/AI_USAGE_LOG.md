# AI use and source attribution

CS4473 Mobile Computing, Group 4, Option A

AI was used to help develop the prototype, analyze the collected exports, prepare documentation, and draft the report. Group members reviewed the outputs and are responsible for the submitted work.

## AI tools and use

| Date | Tool | Purpose and use |
|---|---|---|
| 2026-11-23 | Claude Code (Anthropic), Claude Opus 5.5 | Created the first Android app, analysis scripts and tests, experiment schedule, and project documentation from the proposal and assignment brief. |
| 2026-11-30 | Claude Code (Anthropic), Claude Opus 5.5 | Drafted the report text, tables, figures, report-build scripts, and an initial data-package helper using the group's exports and analysis. The report was reviewed against the results; the initial helper is not used to make the curated Moodle ZIP. |
| 2026-11-30–12-01 | Copilot in VS Code | Helped review and explain the two device-set results, prepare the conclusions and evaluation notes, organize device/data documentation, and assemble this submission package. Raw CSV measurements were not edited. |

## AI-generated code and material

The following project areas were AI-generated or AI-assisted. No source code was copied from another project.

| Files | Generated functionality or material |
|---|---|
| `app/src/main/**`, `app/src/test/**`, `app/build.gradle.kts`, `AndroidManifest.xml`, root Gradle configuration | Kotlin/Compose BLE advertiser and scanner, permissions, experiment/run logic, hashed-token counting, SQLite storage, CSV export, user interface, and JUnit tests. |
| `analysis/analyze.py`, `analysis/plots.py`, `analysis/make_schedule.py`, `analysis/tests/**` | CSV validation and filtering, checkpoint counts, RSSI and packet-gap summaries, plots, run schedule, and unit tests. Test fixtures prefixed `SYNTH-` are synthetic software-test inputs, not experiment data. |
| `report/report_template.html`, `report/build_report.py`, `report/build_docx.py`, `report/make_report_figures.py`, `report/fig1_block_diagram.svg` | Report draft, generated report figures/tables, and PDF/Word build tools. |
| `README.md`, `data/raw/README.md`, `docs/*.md`, `docs/formal_schedule.csv` | Setup, experiment, data-handling, interview-preparation, and attribution documentation. Some documentation was subsequently revised with human-provided device details and AI assistance. |
| `report/make_data_package.py` | An initial broad packaging helper. It is not used for the final ZIP; the Moodle package is curated to exclude build outputs, caches, and duplicate drafts. |

## Sources and data integrity

The implementation was informed by the Android Developers BLE, Bluetooth permissions, scanner/advertiser API, `MediaStore`, and `FileProvider` documentation; the Bluetooth Core Specification (Vol. 6, Part B); and pandas and matplotlib documentation. The assignment brief supplied project requirements. These sources informed implementation; their code was not copied.

The report's academic and platform references are listed in the report. All experimental measurements came from the group's device runs. AI did not generate or alter measurements; only clearly identified `SYNTH-` fixtures contain made-up test values. Analysis tables and plots are derived from the two separate raw exports.

## Verification recorded

- The Android project built and its unit tests passed using `.\gradlew.bat test assembleDebug`.
- The Python analysis test suite passed, and the analysis was run separately on both scanner exports.
- The report PDF was checked as a four-page A4 document; its generated copy contains the device versions and location details.
