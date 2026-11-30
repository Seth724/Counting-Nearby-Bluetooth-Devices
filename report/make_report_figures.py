"""Column-width figures for the report (two-column A4 paper).

Reads the outputs of analysis/analyze.py and the raw packets of both device sets, so run
`python analysis/analyze.py data/raw --out results` and
`python analysis/analyze.py data/raw/seth-honor-eln2-l29-android16 --out results/seth-honor-eln2-l29-android16`
first. Writes SVG files to report/figures/.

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
# Two device sets, one per group member, each with its own scanner export and analysis folder.
SETS = {
    1: {"results": RESULTS, "raw": RAW, "name": "Set 1: Galaxy Tab S6 Lite",
        "adv": {"A": "A: ZTE Blade A54", "B": "B: Galaxy A03 Core"}},
    2: {"results": RESULTS / "seth-honor-eln2-l29-android16", "raw": RAW / "seth-honor-eln2-l29-android16",
        "name": "Set 2: HONOR ELN2-L29", "adv": {"A": "A: Samsung SM-S938B", "B": "B: Samsung SM-E055F"}},
}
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


def detection_figure(per_adv: dict, path: Path) -> None:
    """Share of advertiser-runs heard at least once against time since scan start, one panel per device set."""
    fig, axes = plt.subplots(1, 2, figsize=(COLUMN_IN, 1.9), sharey=True)
    t_grid = np.linspace(0, 60, 6001)
    for ax, (k, cfg) in zip(axes, SETS.items()):
        pa = per_adv[k]
        last = {}
        for mode in MODES:
            times = np.sort(pa.loc[pa["scan_mode"] == mode, "first_heard_ms"].to_numpy() / 1000)
            share = np.searchsorted(times, t_grid, side="right") / len(times)
            ax.step(t_grid, share * 100, where="post", color=MODE_COLORS[mode], lw=1.5, zorder=3)
            last[mode] = times.max()
            at10 = (times <= 10).mean() * 100
            if at10 < 100:
                ax.plot([10], [at10], marker="o", ms=4, color=MODE_COLORS[mode], mec="white", mew=0.8, zorder=4)
                ax.annotate(f"{(times <= 10).sum()} of {len(times)}\nby 10 s", xy=(10, at10),
                            xytext=(15, at10 - 30), fontsize=6.3, color=INK,
                            arrowprops=dict(arrowstyle="-", color=INK_SECONDARY, lw=0.5))
        for t in (10, 30):
            ax.axvline(t, color=REFERENCE, lw=0.6, ls=(0, (3, 2)), zorder=1)
        ax.text(58, 6, f"all heard by\nLP {last['LOW_POWER']:.1f} s\nLL {last['LOW_LATENCY']:.1f} s",
                fontsize=6.3, color=INK, ha="right", va="bottom", linespacing=1.15)
        ax.set_title(cfg["name"], fontsize=7, pad=3)
        ax.set_xlim(0, 60)
        ax.set_xticks([0, 10, 30, 60])
        ax.set_xlabel("time since scan start (s)")
    axes[0].set_ylim(0, 105)
    axes[0].set_yticks([0, 25, 50, 75, 100])
    axes[0].set_ylabel("advertisers heard (%)")
    _mode_legend(fig, loc="upper center", ncol=2, bbox_to_anchor=(0.55, 1.0))
    fig.tight_layout(pad=0.3, rect=(0, 0, 1, 0.9), w_pad=0.8)
    _save(fig, path)


def timeline_figure(obs: dict, runs: dict, path: Path) -> None:
    """Every packet of the 9 low-power formal runs of each device set. One row per run: A above, B below."""
    mode = "LOW_POWER"
    fig, axes = plt.subplots(2, 1, figsize=(COLUMN_IN, 2.75), sharex=True)
    for ax, (k, cfg) in zip(axes, SETS.items()):
        sub = runs[k][runs[k]["scan_mode"] == mode].sort_values(["distance_m", "repetition"])
        labels = []
        for row, (_, run) in enumerate(sub.iterrows()):
            base = len(sub) - 1 - row  # first run at the top
            labels.append((base, f"{run['distance_m']} m, rep {run['repetition']}"))
            pk = obs[k][obs[k]["run_id"] == run["run_id"]]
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
        ax.set_title(f"{cfg['name']}, low-power scanning", loc="left", fontsize=7.5, fontweight="bold",
                     color=INK, pad=3)
    axes[-1].set_xlim(0, 60)
    axes[-1].set_xticks([0, 10, 20, 30, 40, 50, 60])
    axes[-1].set_xlabel("time since scan start (s)")
    fig.tight_layout(pad=0.3, h_pad=0.6)
    _save(fig, path)


def rssi_figure(per_adv: dict, path: Path) -> None:
    """Mean RSSI of each run (dots) and the mean over the 3 runs (line): rows = device set, columns = advertiser."""
    fig, axes = plt.subplots(2, 2, figsize=(COLUMN_IN, 2.6), sharey=True, sharex=True)
    offsets = {"LOW_POWER": -0.22, "LOW_LATENCY": 0.22}
    for row, (k, cfg) in enumerate(SETS.items()):
        for ax, label in zip(axes[row], ("A", "B")):
            for mode in MODES:
                sub = per_adv[k][(per_adv[k]["label"] == label) & (per_adv[k]["scan_mode"] == mode)]
                means = []
                for d in DISTANCES_M:
                    vals = sub.loc[sub["distance_m"] == d, "mean_rssi_dbm"].dropna().to_numpy()
                    x = d + offsets[mode] + _rng.uniform(-0.07, 0.07, size=len(vals))
                    ax.scatter(x, vals, s=9, color=MODE_COLORS[mode], alpha=0.45, lw=0, zorder=2)
                    means.append(vals.mean() if len(vals) else np.nan)
                ax.plot(np.array(DISTANCES_M) + offsets[mode], means, color=MODE_COLORS[mode], lw=1.5,
                        marker="o", ms=4, mec="white", mew=0.8, zorder=3)
            ax.set_title(f"Set {k}, {cfg['adv'][label]}", fontsize=6.6, pad=3)
            ax.set_xticks(DISTANCES_M, [f"{d} m" for d in DISTANCES_M])
            ax.set_xlim(0.3, 5.7)

    for ax in axes[1]:
        ax.set_xlabel("distance")
    fig.supylabel("mean RSSI per run (dBm)", fontsize=7.5, x=0.01)
    axes[0][0].set_ylim(-93, -45)
    axes[0][0].set_yticks([-90, -80, -70, -60, -50])
    _mode_legend(fig, loc="upper center", ncol=2, bbox_to_anchor=(0.55, 1.0))
    fig.tight_layout(pad=0.3, rect=(0, 0, 1, 0.94), h_pad=0.6)
    _save(fig, path)


def main() -> None:
    per_adv, obs, runs = {}, {}, {}
    for k, cfg in SETS.items():
        per_adv[k] = pd.read_csv(cfg["results"] / "rssi_per_run.csv")
        counts = pd.read_csv(cfg["results"] / "run_checkpoint_counts.csv")
        runs[k] = counts.drop_duplicates("run_id")[["run_id", "scan_mode", "distance_m", "repetition"]]
        o = pd.read_csv(cfg["raw"] / "observations.csv")
        obs[k] = o[o["run_id"].isin(runs[k]["run_id"]) & (o["elapsed_ms"] <= 60_000)]
    OUT.mkdir(parents=True, exist_ok=True)
    detection_figure(per_adv, OUT / "fig2_detection.svg")
    timeline_figure(obs, runs, OUT / "fig3_timeline.svg")
    rssi_figure(per_adv, OUT / "fig4_rssi.svg")
    for old in ("fig5_distance.svg", "fig5_distance.png"):  # dropped from the report to keep it to 4 pages
        (OUT / old).unlink(missing_ok=True)
    print(f"Figures written to {OUT}")


if __name__ == "__main__":
    main()
