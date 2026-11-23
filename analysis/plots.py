"""Figures for the BLE counting experiment (called by analyze.py).

Design choices (kept simple and consistent across all figures):
  * One colour per scan mode, the same in every figure:
      Low power = blue (#2a78d6), Low latency = orange (#eb6834).
    This pair was checked for colour-blind separation.
  * One panel per distance (or per advertiser) instead of crowding one plot.
  * Every individual run is drawn as a small dot, the mean as a line with markers,
    so readers can see the spread of the 3 repetitions directly.
"""

from __future__ import annotations

from pathlib import Path

import matplotlib

matplotlib.use("Agg")  # write files, never open windows
import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402

MODES = ("LOW_POWER", "LOW_LATENCY")
MODE_LABELS = {"LOW_POWER": "Low power", "LOW_LATENCY": "Low latency"}
MODE_COLORS = {"LOW_POWER": "#2a78d6", "LOW_LATENCY": "#eb6834"}
DISTANCES_M = (1, 3, 5)
CHECKPOINTS_S = (10, 30, 60)
TRUE_COUNT = 2

SURFACE = "#fcfcfb"
INK = "#0b0b0b"
INK_SECONDARY = "#52514e"
GRID = "#e6e5e1"
AXIS = "#bdbcb6"
REFERENCE = "#8a8984"

plt.rcParams.update({
    "figure.facecolor": SURFACE,
    "axes.facecolor": SURFACE,
    "savefig.facecolor": SURFACE,
    "axes.edgecolor": AXIS,
    "axes.linewidth": 0.8,
    "axes.labelcolor": INK,
    "axes.titlecolor": INK,
    "axes.titlesize": 11,
    "axes.labelsize": 10,
    "axes.spines.top": False,
    "axes.spines.right": False,
    "axes.grid": True,
    "axes.grid.axis": "y",
    "grid.color": GRID,
    "grid.linewidth": 0.6,
    "grid.linestyle": "-",
    "xtick.color": INK_SECONDARY,
    "ytick.color": INK_SECONDARY,
    "xtick.labelsize": 9,
    "ytick.labelsize": 9,
    "font.size": 10,
    "legend.frameon": False,
    "legend.fontsize": 9,
})

_rng = np.random.default_rng(4473)  # fixed jitter so figures are identical on every run


def _jitter(n: int, width: float) -> np.ndarray:
    return _rng.uniform(-width, width, size=n) if n else np.array([])


def _legend(fig) -> None:
    handles = [plt.Line2D([], [], color=MODE_COLORS[m], lw=2, marker="o", ms=6, label=MODE_LABELS[m]) for m in MODES]
    handles.append(plt.Line2D([], [], color=INK_SECONDARY, lw=0, marker="o", ms=4, alpha=0.5, label="single run"))
    fig.legend(handles=handles, loc="upper center", ncol=len(handles), bbox_to_anchor=(0.5, 1.0))


def _checkpoint_figure(per_run: pd.DataFrame, summary: pd.DataFrame, value: str, mean_col: str,
                       ylabel: str, title: str, path: Path, reference: float | None) -> None:
    fig, axes = plt.subplots(1, len(DISTANCES_M), figsize=(10, 3.8), sharey=True)
    ymax = max(3, int(np.nanmax(per_run[value])) if len(per_run) else 3)
    for ax, dist in zip(axes, DISTANCES_M):
        for i, mode in enumerate(MODES):
            offset = (-1.2, 1.2)[i]  # seconds; keeps the two modes from overlapping
            color = MODE_COLORS[mode]
            runs = per_run[(per_run["scan_mode"] == mode) & (per_run["distance_m"] == dist)]
            if len(runs):
                ax.scatter(runs["checkpoint_s"] + offset + _jitter(len(runs), 0.6),
                           runs[value] + _jitter(len(runs), 0.04),
                           s=16, color=color, alpha=0.45, linewidths=0, zorder=2)
            means = summary[(summary["scan_mode"] == mode) & (summary["distance_m"] == dist)].sort_values("checkpoint_s")
            if len(means):
                ax.plot(means["checkpoint_s"] + offset, means[mean_col], color=color, lw=2, marker="o", ms=6,
                        markeredgecolor=SURFACE, markeredgewidth=1.5, zorder=3)
        if reference is not None:
            ax.axhline(reference, color=REFERENCE, lw=0.9, zorder=1)
        ax.set_title(f"{dist} m")
        ax.set_xticks(CHECKPOINTS_S, [f"{c} s" for c in CHECKPOINTS_S])
        ax.set_xlim(2, 68)
        ax.set_ylim(-0.25, ymax + 0.35)
        ax.set_yticks(range(0, ymax + 1))
        ax.set_xlabel("time since scan start")
    axes[0].set_ylabel(ylabel)
    if reference is not None:
        axes[-1].annotate(f"true count = {TRUE_COUNT}", xy=(67, reference), xytext=(0, 4), textcoords="offset points",
                          ha="right", va="bottom", fontsize=8, color=INK_SECONDARY)
    _legend(fig)
    fig.suptitle(title, y=1.08, fontsize=12, color=INK)
    fig.tight_layout()
    fig.savefig(path, dpi=200, bbox_inches="tight")
    plt.close(fig)


def _distance_figure(rssi_runs: pd.DataFrame, value: str, ylabel: str, title: str, path: Path,
                     note_missing: bool) -> None:
    labels = ("A", "B")
    fig, axes = plt.subplots(1, len(labels), figsize=(9, 3.8), sharey=True)
    values = rssi_runs[value].dropna()
    if note_missing and len(values):
        # Leave an empty strip at the bottom of each panel for the "not heard" notes.
        lo, hi = float(values.min()), float(values.max())
        span = max(hi - lo, 5.0)
        axes[0].set_ylim(lo - 0.25 * span, hi + 0.08 * span)
    for ax, label in zip(axes, labels):
        sub = rssi_runs[rssi_runs["label"] == label]
        for i, mode in enumerate(MODES):
            offset = (-0.18, 0.18)[i]
            color = MODE_COLORS[mode]
            runs = sub[sub["scan_mode"] == mode]
            heard = runs.dropna(subset=[value])
            if len(heard):
                ax.scatter(heard["distance_m"] + offset + _jitter(len(heard), 0.06), heard[value],
                           s=16, color=color, alpha=0.45, linewidths=0, zorder=2)
            means = heard.groupby("distance_m")[value].mean().reindex(DISTANCES_M)
            ax.plot(np.array(DISTANCES_M) + offset, means.values, color=color, lw=2, marker="o", ms=6,
                    markeredgecolor=SURFACE, markeredgewidth=1.5, zorder=3)
            if note_missing:
                for dist in DISTANCES_M:
                    n_total = int((runs["distance_m"] == dist).sum())
                    n_missing = n_total - int((heard["distance_m"] == dist).sum())
                    if n_missing:
                        ax.annotate(f"{MODE_LABELS[mode]}:\n{n_missing} not heard", xy=(dist + offset, 0),
                                    xycoords=("data", "axes fraction"), xytext=(0, 3), textcoords="offset points",
                                    ha="center", va="bottom", fontsize=7, color=INK_SECONDARY)
        ax.set_title(f"Advertiser {label}")
        ax.set_xticks(DISTANCES_M, [f"{d} m" for d in DISTANCES_M])
        ax.set_xlim(0.3, 5.7)
        ax.set_xlabel("distance from scanner")
    axes[0].set_ylabel(ylabel)
    _legend(fig)
    fig.suptitle(title, y=1.08, fontsize=12, color=INK)
    fig.tight_layout()
    fig.savefig(path, dpi=200, bbox_inches="tight")
    plt.close(fig)


def make_all_figures(per_run: pd.DataFrame, count_summary: pd.DataFrame, rssi_runs: pd.DataFrame,
                     out: Path) -> list[str]:
    files = []
    path = out / "fig1_count_by_checkpoint.png"
    _checkpoint_figure(per_run, count_summary, "count", "mean_count", "distinct devices counted",
                       "Devices counted after 10, 30 and 60 s of the same scan", path, reference=TRUE_COUNT)
    files.append(path.name)

    path = out / "fig2_abs_error_by_checkpoint.png"
    _checkpoint_figure(per_run, count_summary, "abs_error", "mean_abs_error", "absolute count error",
                       "Absolute count error |count - 2|", path, reference=None)
    files.append(path.name)

    path = out / "fig3_rssi_by_distance.png"
    _distance_figure(rssi_runs, "mean_rssi_dbm", "mean RSSI per run (dBm)",
                     "Signal strength by distance (each dot = one run's mean)", path, note_missing=True)
    files.append(path.name)

    path = out / "fig4_packets_by_distance.png"
    _distance_figure(rssi_runs, "n_packets", "packets received in 60 s",
                     "Packets received per run by distance", path, note_missing=False)
    files.append(path.name)
    return files
