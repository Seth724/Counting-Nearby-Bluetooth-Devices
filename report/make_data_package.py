"""Build the data package ZIP that the brief asks for (Section 3.2, item 3).

The brief: "Data package (ZIP or repository link): raw data, the spreadsheet or script that produces
your tables and figures, the prototype source code, and a short README."

The ZIP contains every project file that git does not ignore: the raw data (data/raw), the analysis
scripts (analysis/), their outputs (results/), the app source (app/), the report (report/), the
README and docs/ (AI-usage log). Build folders, .venv and caches are left out by .gitignore.

Usage (from the project folder, after the analysis and the report are up to date):

    .venv\\Scripts\\python report\\make_data_package.py

Output: dist/Group4_Data_Package.zip
"""

from __future__ import annotations

import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "dist" / "Group4_Data_Package.zip"
TOP = "Group4_Data_Package"  # folder name inside the ZIP


def package_files() -> list[str]:
    result = subprocess.run(["git", "ls-files", "--cached", "--others", "--exclude-standard"],
                            cwd=ROOT, capture_output=True, text=True, check=True)
    return sorted(p for p in result.stdout.splitlines() if p and (ROOT / p).is_file())


def warnings() -> list[str]:
    found = []
    template = ROOT / "report" / "report_template.html"
    if 'class="ph"' in template.read_text(encoding="utf-8"):
        found.append("The report still has placeholders (Android versions / contributions).")
    newest_raw = max(p.stat().st_mtime for p in (ROOT / "data" / "raw").glob("*.csv"))
    summary = ROOT / "results" / "summary.md"
    if not summary.exists() or summary.stat().st_mtime < newest_raw:
        found.append("results/ is older than data/raw/: re-run analysis/analyze.py first.")
    pdf = ROOT / "report" / "Group4_BLE_Count_Report.pdf"
    if not pdf.exists() or pdf.stat().st_mtime < template.stat().st_mtime:
        found.append("The report PDF is older than report_template.html: re-run report/build_report.py first.")
    return found


def main() -> None:
    files = package_files()
    for required in ("data/raw/runs.csv", "data/raw/observations.csv", "analysis/analyze.py",
                     "results/summary.md", "README.md", "docs/AI_USAGE_LOG.md"):
        if required not in files:
            sys.exit(f"Missing {required}: not packaging an incomplete data package.")

    OUT.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(OUT, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for rel in files:
            zf.write(ROOT / rel, f"{TOP}/{rel}")
    size_mb = OUT.stat().st_size / 1e6
    print(f"Wrote {OUT} ({len(files)} files, {size_mb:.1f} MB)")

    for w in warnings():
        print("WARNING:", w)


if __name__ == "__main__":
    main()
