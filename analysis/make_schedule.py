"""Generate the shuffled order of the 18 formal runs.

Design: 2 scan modes x 3 distances x 3 repetitions = 18 runs.

How the order is made (so it is reproducible and explainable):
  1. List the 6 conditions (mode, distance) three times each -> 18 slots.
  2. Shuffle the 18 slots with a fixed random seed (4473 = module code).
  3. Number the repetitions in the order they appear, so repetition 1 of a
     condition always happens before repetition 2, and 2 before 3.

The same table is hard-coded in the app (FormalSchedule.kt) and printed in
README.md. If you change the seed, update both.

Usage:
    python analysis/make_schedule.py                 # prints the table
    python analysis/make_schedule.py --csv docs/formal_schedule.csv
"""

from __future__ import annotations

import argparse
import csv
import random
from collections import Counter

MODES = ("LOW_POWER", "LOW_LATENCY")
DISTANCES_M = (1, 3, 5)
REPETITIONS = 3
DEFAULT_SEED = 4473


def make_schedule(seed: int = DEFAULT_SEED) -> list[dict]:
    """Return 18 dicts with keys slot, scan_mode, distance_m, repetition."""
    conditions = [(mode, dist) for mode in MODES for dist in DISTANCES_M] * REPETITIONS
    random.Random(seed).shuffle(conditions)
    seen: Counter = Counter()
    rows = []
    for slot, (mode, dist) in enumerate(conditions, start=1):
        seen[(mode, dist)] += 1
        rows.append(
            {"slot": slot, "scan_mode": mode, "distance_m": dist, "repetition": seen[(mode, dist)]}
        )
    return rows


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--seed", type=int, default=DEFAULT_SEED)
    parser.add_argument("--csv", help="optional path to write the schedule as CSV")
    parser.add_argument("--kotlin", action="store_true", help="print Kotlin list entries for FormalSchedule.kt")
    args = parser.parse_args()

    rows = make_schedule(args.seed)

    print(f"Formal run order (seed {args.seed})\n")
    print("| Slot | Scan mode | Distance | Repetition |")
    print("|-----:|-----------|---------:|-----------:|")
    for r in rows:
        print(f"| {r['slot']} | {r['scan_mode']} | {r['distance_m']} m | {r['repetition']} |")

    if args.kotlin:
        print()
        for r in rows:
            mode = "ScanModeOption." + r["scan_mode"]
            print(f"        ScheduleSlot({r['slot']}, {mode}, {r['distance_m']}, {r['repetition']}),")

    if args.csv:
        with open(args.csv, "w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=["slot", "scan_mode", "distance_m", "repetition"])
            writer.writeheader()
            writer.writerows(rows)
        print(f"\nWrote {args.csv}")


if __name__ == "__main__":
    main()
