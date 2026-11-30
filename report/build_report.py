"""Build the report PDF: figures + tables from the analysis results, then print with Chrome.

Usage (from the project folder, after `python analysis/analyze.py data/raw --out results`):

    .venv\\Scripts\\python report\\build_report.py

Edit the text in report/report_template.html. The two tables are filled in from results/*.csv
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


def _mean_sd(mean: float, sd: float) -> str:
    return f"{mean:.2f} ({sd:.2f})"


def counts_table() -> str:
    by_dist = pd.read_csv(RESULTS / "count_summary.csv")
    pooled = pd.read_csv(RESULTS / "count_summary_by_mode.csv")
    rows = []
    for mode in MODES:
        rows.append(f"<tr class=\"group\"><td colspan=\"6\">{MODE_LABELS[mode]} scanning</td></tr>")
        groups = [(f"{d} m", by_dist[(by_dist.scan_mode == mode) & (by_dist.distance_m == d)])
                  for d in sorted(by_dist.distance_m.unique())]
        groups.append(("all", pooled[pooled.scan_mode == mode]))
        for dist, g in groups:
            at = {int(r.checkpoint_s): r for r in g.itertuples()}
            c10, c30, c60 = at[10], at[30], at[60]
            per_run = str(c10.counts_per_run).split()
            if dist == "all":  # nine numbers do not fit: say how many runs were right instead
                runs_cell = f"{per_run.count('2')}/{len(per_run)} correct"
            else:
                runs_cell = " ".join(per_run)
            cls = ' class="pooled"' if dist == "all" else ""
            rows.append(
                f"<tr{cls}><td>{dist}</td>"
                f"<td>{_mean_sd(c10.mean_count, c10.sd_count)}</td>"
                f"<td class=\"runs\">{runs_cell}</td>"
                f"<td>{c10.mean_abs_error:.2f}</td>"
                f"<td>{_mean_sd(c30.mean_count, c30.sd_count)}</td>"
                f"<td>{_mean_sd(c60.mean_count, c60.sd_count)}</td></tr>"
            )
    head = ("<thead><tr><th rowspan=\"2\">Distance</th>"
            "<th colspan=\"3\">After 10 s</th><th>After 30 s</th><th>After 60 s</th></tr>"
            "<tr><th>mean (SD)</th><th>per run</th><th>MAE</th><th>mean (SD)</th><th>mean (SD)</th></tr></thead>")
    return f"<table class=\"data counts\">{head}<tbody>{''.join(rows)}</tbody></table>"


def _soft_breaks(html: str) -> str:
    """Let long API names (BluetoothLeScanner.startScan, ADVERTISE_MODE_LOW_POWER) break at . and _."""
    return re.sub(r'(<span class="api">)(.*?)(</span>)',
                  lambda m: m.group(1) + re.sub(r"([._])", r"\1<wbr>", m.group(2)) + m.group(3), html)


def detection_table() -> str:
    det = pd.read_csv(RESULTS / "detection_time_summary.csv").set_index("scan_mode")
    gaps = pd.read_csv(RESULTS / "packet_gap_summary.csv").set_index("scan_mode")
    per_adv = pd.read_csv(RESULTS / "rssi_per_run.csv")
    pk = per_adv.groupby("scan_mode")["n_packets"].agg(["mean", "std", "min", "max"])

    def row(name: str, fn) -> str:
        return f"<tr><td class=\"metric\">{name}</td>" + "".join(f"<td>{fn(m)}</td>" for m in MODES) + "</tr>"

    rows = [
        row("Packets per advertiser per run, mean (SD)",
            lambda m: f"{pk.loc[m, 'mean']:.1f} ({pk.loc[m, 'std']:.1f})"),
        row("&nbsp;&nbsp;range", lambda m: f"{pk.loc[m, 'min']:.0f}&ndash;{pk.loc[m, 'max']:.0f}"),
        row("First heard: median / slowest (s)",
            lambda m: f"{det.loc[m, 'median_first_heard_s']:.2f} / {det.loc[m, 'max_first_heard_s']:.2f}"),
        row("Not yet heard at 10 s / 30 s",
            lambda m: f"{det.loc[m, 'first_heard_after_10s']} / {det.loc[m, 'first_heard_after_30s']} "
                      f"of {det.loc[m, 'advertiser_runs']}"),
        row("Gap between packets: median / 90th pct. (s)",
            lambda m: f"{gaps.loc[m, 'median_gap_s']:.2f} / {gaps.loc[m, 'p90_gap_s']:.2f}"),
        row("Gaps shorter than 1.5 s", lambda m: f"{gaps.loc[m, 'share_gaps_under_1_5s'] * 100:.0f}%"),
    ]
    head = "<thead><tr><th></th>" + "".join(f"<th>{MODE_LABELS[m]}</th>" for m in MODES) + "</tr></thead>"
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
