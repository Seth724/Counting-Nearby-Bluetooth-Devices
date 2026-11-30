"""Column-width figures for the report (two-column A4 paper).

Reads the outputs of analysis/analyze.py (results/) and the raw packets (data/raw/), so run
`python analysis/analyze.py data/raw --out results` first. Writes SVG files to report/figures/.

Same colours as analysis/plots.py: Low power = blue, Low latency = orange.
"""

from __future__ import annotations

from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
RESULTS = ROOT / "results"
RAW = ROOT / "data" / "raw"
OUT = Path(__file__).resolve().parent / "figures"

MODES = ("LOW_POWER", "LOW_LATENCY")
MODE_LABELS = {"LOW_POWER": "Low power", "LOW_LATENCY": "Low latency"}
MODE_COLORS = {"LOW_POWER": "#2a78d6", "LOW_LATENCY": "#eb6834"}
ADVERTISER_NAMES = {"A": "A (ZTE Blade A54)", "B": "B (Galaxy A03 Core)"}
DISTANCES_M = (1, 3, 5)

INK = "#0b0b0b"
INK_SECONDARY = "#52514e"
GRID = "#e6e5e1"
AXIS = "#9c9b96"
REFERENCE = "#8a8984"

COLUMN_IN = 3.3  # width of one column of the report, in inches

plt.rcParams.update({
    "font.family": "Arial",
    "font.size": 7.5,
    "axes.titlesize": 7.5,
    "axes.labelsize": 7.5,
    "xtick.labelsize": 7,
    "ytick.labelsize": 7,
    "legend.fontsize": 7,
    "legend.frameon": False,
    "axes.edgecolor": AXIS,
    "axes.linewidth": 0.6,
    "axes.labelcolor": INK,
    "axes.titlecolor": INK,
    "axes.spines.top": False,
    "axes.spines.right": False,
    "axes.grid": True,
    "axes.grid.axis": "y",
    "grid.color": GRID,
    "grid.linewidth": 0.5,
    "xtick.color": INK_SECONDARY,
    "ytick.color": INK_SECONDARY,
    "xtick.major.width": 0.6,
    "ytick.major.width": 0.6,
    "xtick.major.size": 2.5,
    "ytick.major.size": 2.5,
    "figure.facecolor": "white",
    "axes.facecolor": "white",
    "savefig.facecolor": "white",
    "svg.fonttype": "path",  # text as outlines: looks identical in every PDF viewer
})

_rng = np.random.default_rng(4473)  # fixed jitter so the figures never change between builds


def _save(fig, path: Path) -> None:
    """SVG for the PDF report (sharp at any zoom), PNG at 300 dpi for the DOCX (Google Docs cannot show SVG)."""
    fig.savefig(path)
    fig.savefig(path.with_suffix(".png"), dpi=300)
    plt.close(fig)


def _mode_legend(ax_or_fig, **kwargs) -> None:
    handles = [plt.Line2D([], [], color=MODE_COLORS[m], lw=1.5, marker="o", ms=4, label=MODE_LABELS[m])
               for m in MODES]
    ax_or_fig.legend(handles=handles, **kwargs)


def detection_figure(per_adv: pd.DataFrame, path: Path) -> None:
    """Share of advertiser-runs heard at least once, as a function of time since scan start."""
    fig, ax = plt.subplots(figsize=(COLUMN_IN, 1.85))
    t_grid = np.linspace(0, 60, 6001)
    for mode in MODES:
        times = np.sort(per_adv.loc[per_adv["scan_mode"] == mode, "first_heard_ms"].to_numpy() / 1000)
        n = len(times)
        share = np.searchsorted(times, t_grid, side="right") / n
        ax.step(t_grid, share * 100, where="post", color=MODE_COLORS[mode], lw=1.5,
                label=MODE_LABELS[mode], zorder=3)
    for t in (10, 30):
        ax.axvline(t, color=REFERENCE, lw=0.6, ls=(0, (3, 2)), zorder=1)
        ax.text(t + 0.6, 4, f"{t} s", color=INK_SECONDARY, fontsize=6.5, va="bottom")

    lp = np.sort(per_adv.loc[per_adv["scan_mode"] == "LOW_POWER", "first_heard_ms"].to_numpy() / 1000)
    ll = np.sort(per_adv.loc[per_adv["scan_mode"] == "LOW_LATENCY", "first_heard_ms"].to_numpy() / 1000)
    at10 = (lp <= 10).mean() * 100
    ax.plot([10], [at10], marker="o", ms=4, color=MODE_COLORS["LOW_POWER"], mec="white", mew=0.8, zorder=4)
    ax.annotate(f"{(lp <= 10).sum()} of {len(lp)} by 10 s", xy=(10, at10), xytext=(13, at10 - 16),
                fontsize=6.5, color=INK, arrowprops=dict(arrowstyle="-", color=INK_SECONDARY, lw=0.5))
    # Labels just above the 100 % line, each starting where its curve reaches 100 %.
    ax.text(ll.max() + 0.8, 102.5, f"low latency: all {len(ll)} by {ll.max():.1f} s", fontsize=6.5, color=INK)
    ax.text(lp.max() + 0.8, 102.5, f"low power: all {len(lp)} by {lp.max():.1f} s", fontsize=6.5, color=INK)

    ax.set_xlim(0, 60)
    ax.set_ylim(0, 112)
    ax.set_xticks([0, 10, 20, 30, 40, 50, 60])
    ax.set_yticks([0, 25, 50, 75, 100])
    ax.set_xlabel("time since scan start (s)")
    ax.set_ylabel("advertisers heard (%)")
    _mode_legend(ax, loc="lower right", bbox_to_anchor=(1.0, 0.04))
    fig.tight_layout(pad=0.3)
    _save(fig, path)


def timeline_figure(obs: pd.DataFrame, runs: pd.DataFrame, path: Path) -> None:
    """Every received packet of the 18 formal runs. One row per run: A above, B below."""
    fig, axes = plt.subplots(2, 1, figsize=(COLUMN_IN, 3.25), sharex=True)
    for ax, mode in zip(axes, MODES):
        sub = runs[runs["scan_mode"] == mode].sort_values(["distance_m", "repetition"])
        labels = []
        for row, (_, run) in enumerate(sub.iterrows()):
            base = len(sub) - 1 - row  # first run at the top
            labels.append((base, f"{run['distance_m']} m, rep {run['repetition']}"))
            pk = obs[obs["run_id"] == run["run_id"]]
            for label, offset in (("A", 0.2), ("B", -0.2)):
                t = pk.loc[pk["label"] == label, "elapsed_ms"].to_numpy() / 1000
                ax.vlines(t, base + offset - 0.15, base + offset + 0.15, color=MODE_COLORS[mode], lw=0.7)
        for t in (10, 30):
            ax.axvline(t, color=REFERENCE, lw=0.6, ls=(0, (3, 2)), zorder=0)
        for y in (2.5, 5.5):  # separate the distances
            ax.axhline(y, color=GRID, lw=0.6, zorder=0)
        ax.set_yticks([b for b, _ in labels], [t for _, t in labels])
        ax.tick_params(axis="y", length=0, pad=2, labelsize=6.3)
        ax.set_ylim(-0.6, len(sub) - 0.4)
        ax.grid(False)
        ax.spines["left"].set_visible(False)
        ax.set_title(MODE_LABELS[mode], loc="left", fontsize=7.5, fontweight="bold", color=INK, pad=3)
    axes[-1].set_xlim(0, 60)
    axes[-1].set_xticks([0, 10, 20, 30, 40, 50, 60])
    axes[-1].set_xlabel("time since scan start (s)")
    fig.tight_layout(pad=0.3, h_pad=0.6)
    _save(fig, path)


def rssi_figure(per_adv: pd.DataFrame, path: Path) -> None:
    """Mean RSSI of each run (dots) and the mean over the 3 runs (line), per advertiser."""
    fig, axes = plt.subplots(1, 2, figsize=(COLUMN_IN, 1.85), sharey=True)
    offsets = {"LOW_POWER": -0.22, "LOW_LATENCY": 0.22}
    for ax, label in zip(axes, ("A", "B")):
        for mode in MODES:
            sub = per_adv[(per_adv["label"] == label) & (per_adv["scan_mode"] == mode)]
            means = []
            for d in DISTANCES_M:
                vals = sub.loc[sub["distance_m"] == d, "mean_rssi_dbm"].dropna().to_numpy()
                x = d + offsets[mode] + _rng.uniform(-0.07, 0.07, size=len(vals))
                ax.scatter(x, vals, s=9, color=MODE_COLORS[mode], alpha=0.45, lw=0, zorder=2)
                means.append(vals.mean() if len(vals) else np.nan)
            ax.plot(np.array(DISTANCES_M) + offsets[mode], means, color=MODE_COLORS[mode], lw=1.5,
                    marker="o", ms=4, mec="white", mew=0.8, zorder=3)
        ax.set_title(f"Advertiser {ADVERTISER_NAMES[label]}", fontsize=7, pad=3)
        ax.set_xticks(DISTANCES_M, [f"{d} m" for d in DISTANCES_M])
        ax.set_xlim(0.3, 5.7)
        ax.set_xlabel("distance")
    axes[0].set_ylabel("mean RSSI per run (dBm)")
    axes[0].set_ylim(-80, -45)
    _mode_legend(fig, loc="upper center", ncol=2, bbox_to_anchor=(0.55, 1.0))
    fig.tight_layout(pad=0.3, rect=(0, 0, 1, 0.9))
    _save(fig, path)


def distance_figure(per_adv: pd.DataFrame, path: Path) -> None:
    """Packets and first-heard time per advertiser-run, by distance (report version of results fig4 + fig5)."""
    fig, axes = plt.subplots(1, 2, figsize=(COLUMN_IN, 1.85))
    offsets = {"LOW_POWER": -0.22, "LOW_LATENCY": 0.22}
    panels = (
        (axes[0], "n_packets", 1, "mean", "packets per run"),
        (axes[1], "first_heard_ms", 1000, "median", "first heard after (s)"),
    )
    # The panel titles name the measure; the y labels stay off so titles and tick labels never collide.
    for ax, col, scale, stat, title in panels:
        for mode in MODES:
            sub = per_adv[per_adv["scan_mode"] == mode]
            centre = []
            for d in DISTANCES_M:
                vals = sub.loc[sub["distance_m"] == d, col].dropna().to_numpy() / scale
                x = d + offsets[mode] + _rng.uniform(-0.08, 0.08, size=len(vals))
                ax.scatter(x, vals, s=8, color=MODE_COLORS[mode], alpha=0.45, lw=0, zorder=2)
                centre.append(getattr(np, stat)(vals) if len(vals) else np.nan)
            ax.plot(np.array(DISTANCES_M) + offsets[mode], centre, color=MODE_COLORS[mode], lw=1.5,
                    marker="o", ms=4, mec="white", mew=0.8, zorder=3)
        ax.set_title(title, fontsize=7, pad=6)
        ax.set_xticks(DISTANCES_M, [f"{d} m" for d in DISTANCES_M])
        ax.set_xlim(0.3, 5.7)
        ax.set_xlabel("distance")
    axes[0].set_yscale("log")
    axes[0].set_ylim(2, 110)
    axes[0].set_yticks([3, 10, 30, 100], ["3", "10", "30", "100"])
    axes[0].minorticks_off()
    axes[1].set_ylim(0, 31)
    axes[1].set_yticks([0, 10, 20, 30])
    axes[1].axhline(10, color=REFERENCE, lw=0.6, ls=(0, (3, 2)), zorder=1)
    axes[1].text(5.65, 10.6, "10 s", fontsize=6.3, color=INK_SECONDARY, ha="right")
    _mode_legend(fig, loc="upper center", ncol=2, bbox_to_anchor=(0.55, 1.0))
    fig.tight_layout(pad=0.3, rect=(0, 0, 1, 0.9), w_pad=1.2)
    _save(fig, path)


def main() -> None:
    per_adv = pd.read_csv(RESULTS / "rssi_per_run.csv")
    counts = pd.read_csv(RESULTS / "run_checkpoint_counts.csv")
    obs = pd.read_csv(RAW / "observations.csv")
    runs = counts.drop_duplicates("run_id")[["run_id", "scan_mode", "distance_m", "repetition"]]
    obs = obs[obs["run_id"].isin(runs["run_id"]) & (obs["elapsed_ms"] <= 60_000)]
    OUT.mkdir(parents=True, exist_ok=True)
    detection_figure(per_adv, OUT / "fig2_detection.svg")
    timeline_figure(obs, runs, OUT / "fig3_timeline.svg")
    rssi_figure(per_adv, OUT / "fig4_rssi.svg")
    distance_figure(per_adv, OUT / "fig5_distance.svg")
    print(f"Figures written to {OUT}")


if __name__ == "__main__":
    main()
