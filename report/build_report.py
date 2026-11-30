"""Build the report PDF: figures + tables from the analysis results, then print with Chrome.

Usage (from the project folder, after `python analysis/analyze.py data/raw --out results`):

    .venv\\Scripts\\python report\\build_report.py

Edit the text in report/report_template.html. The two tables are filled in from results/*.csv (set 1) and
results/seth-honor-eln2-l29-android16/*.csv (set 2)
at the <!--TABLE:...--> markers, so their numbers always match the analysis. The output is
report/report.html (generated, do not edit) and report/Group4_BLE_Count_Report.pdf.
"""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import pandas as pd

HERE = Path(__file__).resolve().parent
RESULTS = HERE.parent / "results"
TEMPLATE = HERE / "report_template.html"
HTML_OUT = HERE / "report.html"
PDF_OUT = HERE / "Group4_BLE_Count_Report.pdf"

MODES = ("LOW_POWER", "LOW_LATENCY")
MODE_LABELS = {"LOW_POWER": "Low power", "LOW_LATENCY": "Low latency"}


RESULTS2 = RESULTS / "seth-honor-eln2-l29-android16"  # device set 2 (HONOR scanner)
SET_DIRS = {1: RESULTS, 2: RESULTS2}
SET_NAMES = {1: "Set 1: Tab S6 Lite", 2: "Set 2: HONOR"}
SHORT = {"LOW_POWER": "LP", "LOW_LATENCY": "LL"}


def _mean_sd(mean: float, sd: float) -> str:
    return f"{mean:.2f} ({sd:.2f})"


def _count_row(label: str, g: pd.DataFrame, pooled: bool) -> str:
    at = {int(r.checkpoint_s): r for r in g.itertuples()}
    c10, c30, c60 = at[10], at[30], at[60]
    per_run = str(c10.counts_per_run).split()
    # nine numbers do not fit: say how many runs were right instead
    runs_cell = f"{per_run.count('2')}/{len(per_run)} correct" if pooled else " ".join(per_run)
    cls = ' class="pooled"' if pooled else ""
    return (f"<tr{cls}><td>{label}</td>"
            f"<td>{_mean_sd(c10.mean_count, c10.sd_count)}</td>"
            f"<td class=\"runs\">{runs_cell}</td>"
            f"<td>{c10.mean_abs_error:.2f}</td>"
            f"<td>{_mean_sd(c30.mean_count, c30.sd_count)}</td>"
            f"<td>{_mean_sd(c60.mean_count, c60.sd_count)}</td></tr>")


def counts_table() -> str:
    """Set 1 per distance (where the errors are); set 2 pooled per mode (every run counted 2)."""
    by_dist = pd.read_csv(RESULTS / "count_summary.csv")
    pooled = pd.read_csv(RESULTS / "count_summary_by_mode.csv")
    pooled2 = pd.read_csv(RESULTS2 / "count_summary_by_mode.csv")
    rows = []
    for mode in MODES:
        rows.append(f"<tr class=\"group\"><td colspan=\"6\">Set 1 (Tab S6 Lite), {MODE_LABELS[mode].lower()} "
                    f"scanning</td></tr>")
        for d in sorted(by_dist.distance_m.unique()):
            rows.append(_count_row(f"{d} m", by_dist[(by_dist.scan_mode == mode) & (by_dist.distance_m == d)], False))
        rows.append(_count_row("all", pooled[pooled.scan_mode == mode], True))
    rows.append("<tr class=\"group\"><td colspan=\"6\">Set 2 (HONOR ELN2-L29), all distances</td></tr>")
    for mode in MODES:
        rows.append(_count_row(f"{SHORT[mode]} all", pooled2[pooled2.scan_mode == mode], True))
    head = ("<thead><tr><th rowspan=\"2\">Distance</th>"
            "<th colspan=\"3\">After 10 s</th><th>After 30 s</th><th>After 60 s</th></tr>"
            "<tr><th>mean (SD)</th><th>per run</th><th>MAE</th><th>mean (SD)</th><th>mean (SD)</th></tr></thead>")
    return f"<table class=\"data counts\">{head}<tbody>{''.join(rows)}</tbody></table>"


def _soft_breaks(html: str) -> str:
    """Let long API names (BluetoothLeScanner.startScan, ADVERTISE_MODE_LOW_POWER) break at . and _."""
    return re.sub(r'(<span class="api">)(.*?)(</span>)',
                  lambda m: m.group(1) + re.sub(r"([._])", r"\1<wbr>", m.group(2)) + m.group(3), html)


def detection_table() -> str:
    """Detection and packet statistics: device set x scan mode."""
    cols = [(k, m) for k in SET_DIRS for m in MODES]
    det, gaps, pk, ok10 = {}, {}, {}, {}
    for k, d in SET_DIRS.items():
        det[k] = pd.read_csv(d / "detection_time_summary.csv").set_index("scan_mode")
        gaps[k] = pd.read_csv(d / "packet_gap_summary.csv").set_index("scan_mode")
        per_adv = pd.read_csv(d / "rssi_per_run.csv")
        pk[k] = per_adv.groupby("scan_mode")["n_packets"].agg(["mean", "std", "min", "max"])
        c = pd.read_csv(d / "count_summary_by_mode.csv")
        ok10[k] = {r.scan_mode: str(r.counts_per_run).split() for r in c[c.checkpoint_s == 10].itertuples()}

    def row(name: str, fn) -> str:
        return f"<tr><td class=\"metric\">{name}</td>" + "".join(f"<td>{fn(k, m)}</td>" for k, m in cols) + "</tr>"

    rows = [
        row("Runs counting 2 at 10 s", lambda k, m: f"{ok10[k][m].count('2')}/{len(ok10[k][m])}"),
        row("Packets per adv.-run, mean (SD)",
            lambda k, m: f"{pk[k].loc[m, 'mean']:.1f} ({pk[k].loc[m, 'std']:.1f})"),
        row("&nbsp;&nbsp;range", lambda k, m: f"{pk[k].loc[m, 'min']:.0f}&ndash;{pk[k].loc[m, 'max']:.0f}"),
        row("First heard, median (s)", lambda k, m: f"{det[k].loc[m, 'median_first_heard_s']:.2f}"),
        row("First heard, slowest (s)", lambda k, m: f"{det[k].loc[m, 'max_first_heard_s']:.2f}"),
        row("Not heard by 10 s (of 18)", lambda k, m: f"{det[k].loc[m, 'first_heard_after_10s']}"),
        row("Gap, median (s)", lambda k, m: f"{gaps[k].loc[m, 'median_gap_s']:.2f}"),
        row("Gap, 90th percentile (s)", lambda k, m: f"{gaps[k].loc[m, 'p90_gap_s']:.2f}"),
        row("Gaps shorter than 1.5 s", lambda k, m: f"{gaps[k].loc[m, 'share_gaps_under_1_5s'] * 100:.0f}%"),
    ]
    head = ("<thead><tr><th rowspan=\"2\"></th>"
            + "".join(f"<th colspan=\"2\">{SET_NAMES[k]}</th>" for k in SET_DIRS) + "</tr><tr>"
            + "".join(f"<th>{SHORT[m]}</th>" for _, m in cols) + "</tr></thead>")
    return f"<table class=\"data detect\">{head}<tbody>{''.join(rows)}</tbody></table>"


def find_chrome() -> str:
    candidates = [
        shutil.which("chrome"), shutil.which("google-chrome"), shutil.which("msedge"),
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        os.path.expandvars(r"%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe"),
    ]
    for c in candidates:
        if c and Path(c).exists():
            return c
    sys.exit("Chrome or Edge not found: open report/report.html in a browser and print it to PDF instead.")


def main() -> None:
    sys.path.insert(0, str(HERE))
    import make_report_figures
    make_report_figures.main()

    html = TEMPLATE.read_text(encoding="utf-8")
    html = html.replace("<!--TABLE:counts-->", counts_table())
    html = html.replace("<!--TABLE:detection-->", detection_table())
    html = _soft_breaks(html)
    HTML_OUT.write_text(html, encoding="utf-8")

    with tempfile.TemporaryDirectory() as profile:
        subprocess.run([
            find_chrome(), "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
            "--print-to-pdf-no-header", f"--user-data-dir={profile}",
            f"--print-to-pdf={PDF_OUT}", HTML_OUT.as_uri(),
        ], check=True, capture_output=True, timeout=120)
    print(f"Report written to {PDF_OUT}")

    placeholders = re.findall(r'class="ph">(.*?)</span>', html, flags=re.S)
    if placeholders:
        print(f"WARNING: {len(placeholders)} placeholder(s) still to fill in before submitting:")
        for p in placeholders:
            print("  -", " ".join(re.sub(r"<[^>]+>", "", p).split()))


if __name__ == "__main__":
    main()
