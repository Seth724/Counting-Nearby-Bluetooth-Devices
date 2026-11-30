#!/usr/bin/env python3
"""Analyse the BLE counting experiment (CS4473, Group 4).

One command regenerates every table and figure from the two CSV files that the
app exports:

    python analysis/analyze.py data/raw            # folder with runs.csv + observations.csv
    python analysis/analyze.py data/raw --out results

What it does, step by step
  1. Reads runs.csv (one row per attempt) and observations.csv (one row per
     received advertisement). The analysis STARTS FROM runs.csv, so a run in
     which nothing was heard still counts (as 0 devices).
  2. Decides which attempts belong in the results. Kept: formal + completed +
     both advertisers verified + full 60 s + part of the 2x3x3 design. If one
     condition has two such runs, the earliest is kept and the other flagged.
     Everything else is listed in excluded_attempts.csv with the reason.
  3. For each kept run, counts distinct hashed tokens first heard at or before
     10, 30 and 60 s, and the absolute error |count - 2|.
     The three checkpoints come from the SAME scan, so they are related
     measurements, not independent repetitions. Spreads (SD) are always across
     the repetitions (runs), never across checkpoints.
  4. Summarises RSSI per advertiser WITHIN each run first (mean of that run's
     packets), then compares runs. An advertiser that was never heard has
     missing RSSI (left empty, never replaced by a number).
  5. Writes CSV tables, PNG figures and a summary.md for the report.

Synthetic test fixtures (run IDs starting with "SYNTH-") exist only for the
software tests; a loud warning is printed if they are ever analysed.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import numpy as np
import pandas as pd

TRUE_COUNT = 2
CHECKPOINTS_S = (10, 30, 60)
MODES = ("LOW_POWER", "LOW_LATENCY")
MODE_LABELS = {"LOW_POWER": "Low power", "LOW_LATENCY": "Low latency"}
DISTANCES_M = (1, 3, 5)
REPETITIONS = (1, 2, 3)
LABELS = ("A", "B")
RUN_DURATION_MS = 60_000
SYNTHETIC_PREFIX = "SYNTH-"

REQUIRED_RUN_COLUMNS = [
    "run_id", "attempt_no", "run_type", "status", "end_reason", "scan_mode", "distance_m",
    "repetition", "adv_a_confirmed", "adv_b_confirmed", "actual_duration_ms",
    "count_10s", "count_30s", "count_60s",
]
REQUIRED_OBS_COLUMNS = ["run_id", "elapsed_ms", "label", "hashed_token", "rssi_dbm"]


# --------------------------------------------------------------------------- loading

def _to_bool(series: pd.Series) -> pd.Series:
    return series.astype(str).str.strip().str.lower().isin(["true", "1", "yes"])


def load_data(data_dir: Path) -> tuple[pd.DataFrame, pd.DataFrame, list[str]]:
    """Read and clean both CSV files. Returns (runs, observations, warnings)."""
    warnings: list[str] = []
    runs_path, obs_path = data_dir / "runs.csv", data_dir / "observations.csv"
    for path in (runs_path, obs_path):
        if not path.exists():
            raise SystemExit(
                f"Missing {path}.\nExport from the app (Export data > Save CSVs) and copy BOTH "
                f"runs.csv and observations.csv into {data_dir}."
            )

    # Only empty cells count as missing (so text such as "NA" is never misread).
    read = dict(encoding="utf-8-sig", keep_default_na=False, na_values=[""])
    runs = pd.read_csv(runs_path, dtype={"run_id": str, "end_reason": str, "notes": str}, **read)
    obs = pd.read_csv(obs_path, dtype={"run_id": str, "hashed_token": str, "label": str}, **read)

    for name, df, required in (("runs.csv", runs, REQUIRED_RUN_COLUMNS), ("observations.csv", obs, REQUIRED_OBS_COLUMNS)):
        missing = [c for c in required if c not in df.columns]
        if missing:
            raise SystemExit(f"{name} is missing columns {missing}. Is it really an export from the BLE Count app?")

    for col in ("end_reason", "run_type", "status", "scan_mode"):
        runs[col] = runs[col].fillna("").astype(str).str.strip()
    for col in ("attempt_no", "distance_m", "repetition", "actual_duration_ms", "count_10s", "count_30s", "count_60s"):
        runs[col] = pd.to_numeric(runs[col], errors="coerce")
    runs["adv_a_confirmed"] = _to_bool(runs["adv_a_confirmed"])
    runs["adv_b_confirmed"] = _to_bool(runs["adv_b_confirmed"])

    obs["elapsed_ms"] = pd.to_numeric(obs["elapsed_ms"], errors="coerce")
    obs["rssi_dbm"] = pd.to_numeric(obs["rssi_dbm"], errors="coerce")
    obs["label"] = obs["label"].fillna("").astype(str).str.strip()

    dup_ids = runs["run_id"][runs["run_id"].duplicated()].unique()
    if len(dup_ids):
        warnings.append(
            f"runs.csv lists {len(dup_ids)} run ID(s) more than once (e.g. {dup_ids[0]}). Only the first copy is used. "
            "Did you combine two exports? Each export already contains every run, so use only the latest one."
        )
        runs = runs.drop_duplicates("run_id", keep="first")
        obs = obs.drop_duplicates()

    orphans = ~obs["run_id"].isin(runs["run_id"])
    if orphans.any():
        warnings.append(f"{int(orphans.sum())} observation(s) belong to no run in runs.csv and were ignored.")
        obs = obs[~orphans]

    if runs["run_id"].str.startswith(SYNTHETIC_PREFIX).any():
        warnings.append(
            "SYNTHETIC TEST FIXTURE DATA DETECTED (run IDs starting with 'SYNTH-'). "
            "These are made-up numbers for software tests - NEVER use them in the report."
        )
    return runs, obs, warnings


# --------------------------------------------------------------------------- selection

def select_runs(runs: pd.DataFrame) -> tuple[pd.DataFrame, pd.DataFrame]:
    """Split attempts into (included, excluded); excluded rows carry 'exclusion_reason'."""
    runs = runs.sort_values("attempt_no", kind="stable").copy()

    def reason(r: pd.Series) -> str:
        if r["run_type"] != "formal":
            return "practice run"
        if r["status"] != "completed":
            return f"{r['status']}: {r['end_reason']}" if r["end_reason"] else str(r["status"])
        if not (r["adv_a_confirmed"] and r["adv_b_confirmed"]):
            return "advertisers A and B were not both verified before the run"
        if not (r["actual_duration_ms"] >= RUN_DURATION_MS):
            return "scan shorter than 60 s"
        if r["scan_mode"] not in MODES or r["distance_m"] not in DISTANCES_M or r["repetition"] not in REPETITIONS:
            return "condition is not part of the 2 x 3 x 3 design"
        return ""

    runs["exclusion_reason"] = runs.apply(reason, axis=1) if len(runs) else pd.Series(dtype=str)

    # Duplicates: keep the EARLIEST valid run per condition (decided before looking at results).
    key = ["scan_mode", "distance_m", "repetition"]
    valid = runs[runs["exclusion_reason"] == ""]
    first_attempt = valid.groupby(key)["attempt_no"].transform("min")
    for idx in valid.index[valid["attempt_no"] != first_attempt]:
        runs.loc[idx, "exclusion_reason"] = (
            f"duplicate: attempt {int(first_attempt[idx])} already covers this mode/distance/repetition "
            "(the earliest completed run is kept)"
        )

    included = runs[runs["exclusion_reason"] == ""].drop(columns="exclusion_reason").copy()
    for col in ("distance_m", "repetition", "attempt_no"):
        included[col] = included[col].astype(int)
    excluded = runs[runs["exclusion_reason"] != ""].copy()
    return included, excluded


def design_check(included: pd.DataFrame, excluded: pd.DataFrame) -> tuple[list[tuple], pd.DataFrame]:
    """Missing (mode, distance, repetition) combinations, and the flagged duplicates."""
    have = set(zip(included["scan_mode"], included["distance_m"], included["repetition"]))
    missing = [(m, d, r) for m in MODES for d in DISTANCES_M for r in REPETITIONS if (m, d, r) not in have]
    duplicates = excluded[excluded["exclusion_reason"].str.startswith("duplicate")]
    return missing, duplicates


# --------------------------------------------------------------------------- counts

def checkpoint_counts(included: pd.DataFrame, obs: pd.DataFrame) -> pd.DataFrame:
    """One row per (included run, checkpoint): distinct devices heard so far and |error|."""
    window = obs[obs["run_id"].isin(included["run_id"]) & (obs["elapsed_ms"] <= RUN_DURATION_MS)]
    # When was each token heard FIRST in each run? Repeated packets collapse into one row here.
    first_seen = window.groupby(["run_id", "hashed_token"], as_index=False).agg(
        first_ms=("elapsed_ms", "min"), label=("label", "first")
    )
    rows = []
    for _, run in included.iterrows():
        tokens = first_seen[first_seen["run_id"] == run["run_id"]]
        for cp in CHECKPOINTS_S:
            heard = tokens[tokens["first_ms"] <= cp * 1000]
            count = int(heard["hashed_token"].nunique())
            labels = set(heard["label"])
            rows.append({
                "run_id": run["run_id"],
                "attempt_no": run["attempt_no"],
                "scan_mode": run["scan_mode"],
                "distance_m": run["distance_m"],
                "repetition": run["repetition"],
                "checkpoint_s": cp,
                "count": count,
                "abs_error": abs(count - TRUE_COUNT),
                "a_heard": "A" in labels,
                "b_heard": "B" in labels,
                "app_count": run.get(f"count_{cp}s", np.nan),
            })
    columns = ["run_id", "attempt_no", "scan_mode", "distance_m", "repetition", "checkpoint_s",
               "count", "abs_error", "a_heard", "b_heard", "app_count"]
    return pd.DataFrame(rows, columns=columns)


def summarise_counts(per_run: pd.DataFrame, by: list[str]) -> pd.DataFrame:
    """Mean and sample SD (n-1) across repetitions. SD is empty when only one run exists."""
    if per_run.empty:
        return pd.DataFrame(columns=[*by, "n_runs", "mean_count", "sd_count", "mean_abs_error", "sd_abs_error",
                                     "runs_hearing_a", "runs_hearing_b", "counts_per_run"])
    ordered = per_run.sort_values(["repetition", "attempt_no"])
    grouped = ordered.groupby(by, sort=False)
    summary = grouped.agg(
        n_runs=("run_id", "nunique"),
        mean_count=("count", "mean"),
        sd_count=("count", "std"),
        mean_abs_error=("abs_error", "mean"),
        sd_abs_error=("abs_error", "std"),
        runs_hearing_a=("a_heard", "sum"),
        runs_hearing_b=("b_heard", "sum"),
    ).reset_index()
    counts = grouped["count"].apply(lambda s: " ".join(str(int(v)) for v in s)).rename("counts_per_run").reset_index()
    summary = summary.merge(counts, on=by)
    return _sort(summary, by)


def cross_check(per_run: pd.DataFrame) -> pd.DataFrame:
    """Rows where the count recomputed here differs from the count the app exported."""
    has_app = per_run["app_count"].notna()
    return per_run[has_app & (per_run["app_count"] != per_run["count"])]


# --------------------------------------------------------------------------- RSSI

def rssi_per_run(included: pd.DataFrame, obs: pd.DataFrame) -> pd.DataFrame:
    """One row per (included run, advertiser label). Unheard -> 0 packets and missing RSSI."""
    window = obs[obs["run_id"].isin(included["run_id"]) & (obs["elapsed_ms"] <= RUN_DURATION_MS)]
    stats = window.groupby(["run_id", "label"]).agg(
        n_packets=("rssi_dbm", "size"),
        n_tokens=("hashed_token", "nunique"),
        first_heard_ms=("elapsed_ms", "min"),
        mean_rssi_dbm=("rssi_dbm", "mean"),
        median_rssi_dbm=("rssi_dbm", "median"),
        sd_rssi_dbm=("rssi_dbm", "std"),
        min_rssi_dbm=("rssi_dbm", "min"),
        max_rssi_dbm=("rssi_dbm", "max"),
    ).reset_index()
    base = included[["run_id", "attempt_no", "scan_mode", "distance_m", "repetition"]]
    grid = base.merge(pd.DataFrame({"label": list(LABELS)}), how="cross")
    out = grid.merge(stats, on=["run_id", "label"], how="left")
    out["n_packets"] = out["n_packets"].fillna(0).astype(int)
    out["n_tokens"] = out["n_tokens"].fillna(0).astype(int)
    return out.sort_values(["scan_mode", "distance_m", "label", "repetition"]).reset_index(drop=True)


def summarise_rssi(per_run_rssi: pd.DataFrame) -> pd.DataFrame:
    """Compare runs using each run's own mean RSSI. Missing values are skipped, not filled."""
    by = ["scan_mode", "distance_m", "label"]
    summary = per_run_rssi.groupby(by, sort=False).agg(
        n_runs=("run_id", "nunique"),
        n_runs_heard=("mean_rssi_dbm", "count"),
        mean_rssi_dbm=("mean_rssi_dbm", "mean"),
        sd_rssi_dbm=("mean_rssi_dbm", "std"),
        mean_packets=("n_packets", "mean"),
        sd_packets=("n_packets", "std"),
        mean_first_heard_ms=("first_heard_ms", "mean"),
    ).reset_index()
    return _sort(summary, by)


def detection_summary(per_run_rssi: pd.DataFrame) -> pd.DataFrame:
    """How quickly each advertiser was first heard, per scan mode (all distances together).

    One value per (run, advertiser). 'after 10 s' means the 10 s checkpoint missed it.
    """
    rows = []
    for mode in MODES:
        sub = per_run_rssi[per_run_rssi["scan_mode"] == mode]
        heard_s = sub["first_heard_ms"].dropna() / 1000
        rows.append({
            "scan_mode": mode,
            "advertiser_runs": len(sub),
            "heard_within_60s": len(heard_s),
            "median_first_heard_s": heard_s.median(),
            "max_first_heard_s": heard_s.max(),
            "first_heard_after_10s": int((heard_s > 10).sum()),
            "first_heard_after_30s": int((heard_s > 30).sum()),
        })
    return pd.DataFrame(rows)


# Packets from one advertiser closer together than this are copies of ONE advertising event
# (the scanner sometimes reports the same event twice, a few ms apart).
EVENT_MERGE_MS = 100


def packet_gaps(included: pd.DataFrame, obs: pd.DataFrame) -> pd.DataFrame:
    """Time between consecutive advertising events heard from the same advertiser in a run.

    With ~1 s advertising, gaps of ~1 s mean the scanner heard every event; longer gaps show
    when the scanner was not listening (low-power scan windows) or packets were lost.
    """
    window = obs[obs["run_id"].isin(included["run_id"]) & (obs["elapsed_ms"] <= RUN_DURATION_MS)]
    rows = []
    for (run_id, _token), group in window.groupby(["run_id", "hashed_token"]):
        times = np.sort(group["elapsed_ms"].to_numpy())
        gaps = np.diff(times)
        for gap in gaps[gaps >= EVENT_MERGE_MS]:
            rows.append({"run_id": run_id, "label": group["label"].iloc[0], "gap_ms": int(gap)})
    gaps_df = pd.DataFrame(rows, columns=["run_id", "label", "gap_ms"])
    return gaps_df.merge(included[["run_id", "scan_mode", "distance_m"]], on="run_id", how="left")


def summarise_gaps(gaps: pd.DataFrame) -> pd.DataFrame:
    rows = []
    for mode in MODES:
        g = gaps.loc[gaps["scan_mode"] == mode, "gap_ms"] / 1000
        rows.append({
            "scan_mode": mode,
            "n_gaps": len(g),
            "median_gap_s": g.median(),
            "p90_gap_s": g.quantile(0.9) if len(g) else np.nan,
            "max_gap_s": g.max(),
            "share_gaps_under_1_5s": (g < 1.5).mean() if len(g) else np.nan,
        })
    return pd.DataFrame(rows)


def _sort(df: pd.DataFrame, by: list[str]) -> pd.DataFrame:
    df = df.copy()
    if "scan_mode" in df:
        df["_mode_order"] = df["scan_mode"].map({m: i for i, m in enumerate(MODES)})
        by = ["_mode_order"] + [c for c in by if c != "scan_mode"]
    return df.sort_values(by).drop(columns=["_mode_order"], errors="ignore").reset_index(drop=True)


def quality_notes(included: pd.DataFrame, runs: pd.DataFrame, obs: pd.DataFrame) -> list[str]:
    """Things that could make results unreliable and should be mentioned in the report."""
    notes = []
    window = obs[obs["run_id"].isin(included["run_id"])]
    if {"adv_mode", "adv_tx_power"} <= set(window.columns) and len(window):
        combos = window.groupby(["label", "adv_mode", "adv_tx_power"], dropna=False).size()
        if combos.reset_index()[["adv_mode", "adv_tx_power"]].drop_duplicates().shape[0] > 1:
            notes.append("Advertising settings were NOT constant across included runs: " +
                         "; ".join(f"{l} {m}/{t}: {n} packets" for (l, m, t), n in combos.items()))
        else:
            (l, m, t) = combos.index[0]
            notes.append(f"Advertising settings constant in all included runs: mode {m}, TX power {t}.")
    if "os_scan_filter" in included.columns and not _to_bool(included["os_scan_filter"]).all():
        notes.append("Some included runs used the troubleshooting setting (Android ScanFilter OFF).")
    if "scanner_model" in included.columns:
        models = sorted(set(included["scanner_model"].dropna().astype(str)))
        android = sorted(set(included.get("scanner_android", pd.Series(dtype=str)).dropna().astype(str)))
        if models:
            notes.append(f"Scanner device(s): {', '.join(models)}; Android {', '.join(android)}.")
    tokens_per_label = window.groupby(["run_id", "label"])["hashed_token"].nunique()
    if (tokens_per_label > 1).any():
        notes.append(f"{int((tokens_per_label > 1).sum())} run/label pair(s) contain more than one token (an "
                     "advertiser was restarted or two devices used the same label); each extra token adds 1 to "
                     "the count.")
    return notes


# --------------------------------------------------------------------------- output

def _fmt(v) -> str:
    if isinstance(v, (bool, np.bool_)):
        return "yes" if v else "no"
    if v is None or (isinstance(v, float) and np.isnan(v)):
        return "n/a"
    if isinstance(v, (float, np.floating)):
        return f"{v:.2f}"
    return str(v)


def to_markdown(df: pd.DataFrame) -> str:
    if df.empty:
        return "_(none)_\n"
    header = "| " + " | ".join(df.columns) + " |"
    sep = "|" + "|".join("---" for _ in df.columns) + "|"
    body = ["| " + " | ".join(_fmt(v) for v in row) + " |" for row in df.itertuples(index=False)]
    return "\n".join([header, sep, *body]) + "\n"


def write_summary(out: Path, ctx: dict) -> None:
    lines = ["# BLE counting experiment - results", ""]
    lines += ["Generated by `python analysis/analyze.py`. Do not edit by hand; re-run the script instead.", ""]
    if ctx["warnings"]:
        lines += ["## Warnings", ""] + [f"- {w}" for w in ctx["warnings"]] + [""]
    lines += [
        "## Data used", "",
        f"- Attempts in runs.csv: {ctx['n_attempts']}",
        f"- Included formal runs: {ctx['n_included']} of 18 planned",
        f"- Excluded attempts: {ctx['n_excluded']} (listed below and in excluded_attempts.csv)",
        f"- Observations (packets) in included runs: {ctx['n_obs_included']}",
        "",
        "Each run gives three checkpoint counts (10, 30, 60 s) from ONE continuous scan. They are related "
        "measurements, not independent repetitions; SDs are across the repetitions of a condition.", "",
    ]
    missing = ctx["missing"]
    lines += ["## Design completeness", ""]
    if missing:
        lines += [f"Missing {len(missing)} of 18 formal runs:", ""]
        lines += [f"- {MODE_LABELS[m]}, {d} m, repetition {r}" for m, d, r in missing] + [""]
    else:
        lines += ["All 18 formal runs (2 modes x 3 distances x 3 repetitions) are present.", ""]
    if not ctx["duplicates"].empty:
        lines += ["Duplicate formal runs (excluded, earliest kept):", ""]
        lines += [f"- attempt {int(r.attempt_no)} ({r.run_id})" for r in ctx["duplicates"].itertuples()] + [""]

    lines += ["## Count and absolute error by mode, distance and checkpoint", "",
              f"True count = {TRUE_COUNT}. Error = |count - {TRUE_COUNT}|.", "",
              to_markdown(ctx["count_summary"]), "",
              "## Pooled over distances (by mode and checkpoint)", "",
              to_markdown(ctx["pooled_summary"]), "",
              "## RSSI and packets per advertiser (run means first, then across runs)", "",
              "n_runs_heard < n_runs means the advertiser was not heard in some runs; their RSSI is missing.", "",
              to_markdown(ctx["rssi_summary"]), "",
              "## How fast each advertiser was first heard (per run and advertiser, all distances)", "",
              to_markdown(ctx["detection_summary"]), "",
              f"## Time between packets from the same advertiser (events < {EVENT_MERGE_MS} ms apart merged)", "",
              "Advertisers send about one event per second, so a gap near 1 s means nothing was missed.", "",
              to_markdown(ctx["gap_summary"]), ""]
    lines += ["## Data-quality notes", ""] + [f"- {n}" for n in ctx["quality"]] + [""]
    if not ctx["mismatches"].empty:
        lines += ["## Count mismatches between app export and this script", "",
                  to_markdown(ctx["mismatches"][["run_id", "checkpoint_s", "count", "app_count"]]), ""]
    lines += ["## Excluded attempts", "",
              to_markdown(ctx["excluded"][["attempt_no", "run_id", "run_type", "status", "scan_mode", "distance_m",
                                           "repetition", "exclusion_reason"]]), ""]
    lines += ["## Figures", ""] + [f"- `{f}`" for f in ctx["figures"]] + [""]
    (out / "summary.md").write_text("\n".join(lines), encoding="utf-8")


def run_analysis(data_dir: Path, out: Path, make_figures: bool = True) -> dict:
    runs, obs, warnings = load_data(data_dir)
    included, excluded = select_runs(runs)
    missing, duplicates = design_check(included, excluded)
    per_run = checkpoint_counts(included, obs)
    count_summary = summarise_counts(per_run, ["scan_mode", "distance_m", "checkpoint_s"])
    pooled_summary = summarise_counts(per_run, ["scan_mode", "checkpoint_s"])
    rssi_runs = rssi_per_run(included, obs)
    rssi_summary = summarise_rssi(rssi_runs)
    detections = detection_summary(rssi_runs)
    gaps = packet_gaps(included, obs)
    gap_summary = summarise_gaps(gaps)
    mismatches = cross_check(per_run)
    if not mismatches.empty:
        warnings.append(f"{len(mismatches)} checkpoint count(s) differ between the app export and this script "
                        "(see 'Count mismatches').")

    out.mkdir(parents=True, exist_ok=True)
    per_run.drop(columns=["app_count"]).to_csv(out / "run_checkpoint_counts.csv", index=False)
    count_summary.to_csv(out / "count_summary.csv", index=False)
    pooled_summary.to_csv(out / "count_summary_by_mode.csv", index=False)
    rssi_runs.to_csv(out / "rssi_per_run.csv", index=False)
    rssi_summary.to_csv(out / "rssi_summary.csv", index=False)
    detections.to_csv(out / "detection_time_summary.csv", index=False)
    gaps.to_csv(out / "packet_gaps.csv", index=False)
    gap_summary.to_csv(out / "packet_gap_summary.csv", index=False)
    excluded.to_csv(out / "excluded_attempts.csv", index=False)
    pd.DataFrame(missing, columns=["scan_mode", "distance_m", "repetition"]).to_csv(out / "missing_runs.csv", index=False)

    figures: list[str] = []
    if make_figures and not per_run.empty:
        from plots import make_all_figures  # imported here so the tests can run without matplotlib
        figures = make_all_figures(per_run, count_summary, rssi_runs, included, obs, out)

    ctx = dict(
        warnings=warnings, n_attempts=len(runs), n_included=len(included), n_excluded=len(excluded),
        n_obs_included=int(obs["run_id"].isin(included["run_id"]).sum()), missing=missing, duplicates=duplicates,
        count_summary=count_summary, pooled_summary=pooled_summary, rssi_summary=rssi_summary,
        detection_summary=detections, gap_summary=gap_summary, gaps=gaps,
        quality=quality_notes(included, runs, obs), mismatches=mismatches, excluded=excluded, figures=figures,
        per_run=per_run, rssi_runs=rssi_runs, included=included,
    )
    write_summary(out, ctx)
    return ctx


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Analyse BLE Count exports (runs.csv + observations.csv).")
    parser.add_argument("data_dir", nargs="?", default="data/raw", help="folder containing runs.csv and observations.csv")
    parser.add_argument("--out", default="results", help="output folder (default: results)")
    parser.add_argument("--no-figures", action="store_true", help="skip the PNG figures")
    args = parser.parse_args(argv)

    ctx = run_analysis(Path(args.data_dir), Path(args.out), make_figures=not args.no_figures)
    for w in ctx["warnings"]:
        print(f"WARNING: {w}")
    print(f"Attempts: {ctx['n_attempts']}  included formal runs: {ctx['n_included']}/18  excluded: {ctx['n_excluded']}")
    if ctx["missing"]:
        print(f"Missing formal runs: {len(ctx['missing'])} (see {args.out}/missing_runs.csv)")
    print(f"Results written to {Path(args.out).resolve()}  (open summary.md first)")
    return 0


if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    sys.exit(main())
