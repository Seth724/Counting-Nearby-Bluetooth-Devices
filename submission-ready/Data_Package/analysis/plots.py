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
                     note_missing: bool, references: tuple[tuple[float, str], ...] = (),
                     y_from_zero: bool = False) -> None:
    labels = ("A", "B")
    fig, axes = plt.subplots(1, len(labels), figsize=(9, 3.8), sharey=True)
    values = rssi_runs[value].dropna()
    if y_from_zero and len(values):
        top = max(float(values.max()), max((r for r, _ in references), default=0.0))
        axes[0].set_ylim(0, top * 1.1 + 1)
    elif note_missing and len(values):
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
                        at_top = y_from_zero  # when values start at 0, the bottom strip is full of dots
                        ax.annotate(f"{MODE_LABELS[mode]}:\n{n_missing} not heard", xy=(dist + offset, 1 if at_top else 0),
                                    xycoords=("data", "axes fraction"), xytext=(0, -3 if at_top else 3),
                                    textcoords="offset points", ha="center", va="top" if at_top else "bottom",
                                    fontsize=7, color=INK_SECONDARY)
        for ref_value, ref_text in references:
            ax.axhline(ref_value, color=REFERENCE, lw=0.9, zorder=1)
            ax.annotate(ref_text, xy=(0.35, ref_value), xytext=(0, 3), textcoords="offset points",
                        ha="left", va="bottom", fontsize=8, color=INK_SECONDARY)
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


def _timeline_figure(included: pd.DataFrame, obs: pd.DataFrame, path: Path) -> None:
    """Every received packet as a tick: shows when the scanner was actually listening."""
    fig, axes = plt.subplots(1, len(MODES), figsize=(11, 6.2))
    for ax, mode in zip(axes, MODES):
        runs = included[included["scan_mode"] == mode].sort_values(["distance_m", "repetition"])
        color = MODE_COLORS[mode]
        ticks, tick_labels = [], []
        previous_distance = None
        for i, run in enumerate(runs.itertuples()):
            y = len(runs) - 1 - i  # first run at the top
            packets = obs[(obs["run_id"] == run.run_id) & (obs["elapsed_ms"] <= 60_000)]
            for label, dy in (("A", 0.64), ("B", 0.30)):
                t = packets.loc[packets["label"] == label, "elapsed_ms"] / 1000
                ax.vlines(t, y + dy - 0.12, y + dy + 0.12, color=color, lw=1.1)
            if previous_distance is not None and run.distance_m != previous_distance:
                ax.axhline(y + 1, color=GRID, lw=0.8)  # separator between distances
            previous_distance = run.distance_m
            ticks.append(y + 0.47)
            tick_labels.append(f"{run.distance_m} m, rep {run.repetition}")
        for cp in (10, 30):
            ax.axvline(cp, color=REFERENCE, lw=0.8, zorder=0)
            ax.annotate(f"{cp} s", xy=(cp, len(runs)), xytext=(2, -2), textcoords="offset points",
                        va="top", fontsize=8, color=INK_SECONDARY)
        ax.grid(False)
        ax.set_yticks(ticks, tick_labels)
        ax.tick_params(axis="y", length=0)
        ax.set_ylim(0, max(len(runs), 1))
        ax.set_xlim(0, 60)
        ax.set_xticks(range(0, 61, 10))
        ax.set_xlabel("time since scan start (s)")
        ax.set_title(MODE_LABELS[mode])
    fig.suptitle("Every received packet in the 18 formal runs (in each row: upper ticks = A, lower ticks = B)",
                 fontsize=12, color=INK)
    fig.tight_layout()
    fig.savefig(path, dpi=200, bbox_inches="tight")
    plt.close(fig)


def make_all_figures(per_run: pd.DataFrame, count_summary: pd.DataFrame, rssi_runs: pd.DataFrame,
                     included: pd.DataFrame, obs: pd.DataFrame, out: Path) -> list[str]:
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

    path = out / "fig5_first_heard_by_distance.png"
    first = rssi_runs.assign(first_heard_s=rssi_runs["first_heard_ms"] / 1000)
    _distance_figure(first, "first_heard_s", "first heard after (s)",
                     "Time until each advertiser was first heard (each dot = one run)", path,
                     note_missing=True, references=((10, "10 s checkpoint"), (30, "30 s checkpoint")),
                     y_from_zero=True)
    files.append(path.name)

    path = out / "fig6_packet_timeline.png"
    _timeline_figure(included, obs, path)
    files.append(path.name)
    return files
