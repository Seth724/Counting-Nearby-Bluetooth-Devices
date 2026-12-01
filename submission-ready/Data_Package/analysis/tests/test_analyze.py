"""Software tests for analyze.py, using the SYNTHETIC fixtures in tests/fixtures/.

Run from the project folder:
    .venv\\Scripts\\python -m unittest discover -s analysis/tests -v
"""

from __future__ import annotations

import math
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))

import analyze  # noqa: E402

FIXTURES = HERE / "fixtures"


class AnalysisOnSyntheticFixtures(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.runs, cls.obs, cls.warnings = analyze.load_data(FIXTURES)
        cls.included, cls.excluded = analyze.select_runs(cls.runs)
        cls.per_run = analyze.checkpoint_counts(cls.included, cls.obs)
        cls.summary = analyze.summarise_counts(cls.per_run, ["scan_mode", "distance_m", "checkpoint_s"])
        cls.rssi_runs = analyze.rssi_per_run(cls.included, cls.obs)
        cls.rssi_summary = analyze.summarise_rssi(cls.rssi_runs)

    def counts(self, run_id):
        rows = self.per_run[self.per_run["run_id"] == run_id].sort_values("checkpoint_s")
        return list(rows["count"])

    def reason(self, run_id):
        return self.excluded.set_index("run_id").loc[run_id, "exclusion_reason"]

    # --- the fixtures must announce themselves as fake --------------------------------
    def test_synthetic_data_triggers_warning(self):
        self.assertTrue(any("SYNTHETIC" in w for w in self.warnings))

    # --- selection ---------------------------------------------------------------------
    def test_included_runs(self):
        self.assertEqual(sorted(self.included["run_id"]), ["SYNTH-02", "SYNTH-04", "SYNTH-05", "SYNTH-08"])

    def test_practice_data_excluded(self):
        self.assertEqual(self.reason("SYNTH-01"), "practice run")

    def test_interrupted_run_excluded_with_reason(self):
        self.assertIn("interrupted", self.reason("SYNTH-03"))
        self.assertIn("Stopped by operator", self.reason("SYNTH-03"))
        self.assertNotIn("SYNTH-03", set(self.per_run["run_id"]))
        self.assertNotIn("SYNTH-03", set(self.rssi_runs["run_id"]))

    def test_unverified_run_excluded(self):
        self.assertIn("not both verified", self.reason("SYNTH-07"))

    def test_duplicate_flagged_and_earliest_kept(self):
        self.assertIn("duplicate", self.reason("SYNTH-06"))
        self.assertIn("attempt 5", self.reason("SYNTH-06"))
        missing, duplicates = analyze.design_check(self.included, self.excluded)
        self.assertEqual(list(duplicates["run_id"]), ["SYNTH-06"])

    def test_missing_repetitions_reported(self):
        missing, _ = analyze.design_check(self.included, self.excluded)
        self.assertEqual(len(missing), 14)  # 18 planned - 4 included
        self.assertIn(("LOW_LATENCY", 5, 3), missing)
        self.assertNotIn(("LOW_POWER", 3, 2), missing)

    # --- counting ----------------------------------------------------------------------
    def test_repeated_tokens_count_once(self):
        self.assertEqual(self.counts("SYNTH-05"), [1, 1, 2])
        a = self.rssi_runs[(self.rssi_runs.run_id == "SYNTH-05") & (self.rssi_runs.label == "A")].iloc[0]
        self.assertEqual(a["n_packets"], 10)
        self.assertEqual(a["n_tokens"], 1)

    def test_two_distinct_senders(self):
        self.assertEqual(self.counts("SYNTH-02")[-1], 2)

    def test_checkpoint_boundary_is_inclusive(self):
        # B at exactly 10 000 ms counts by 10 s; A at 10 001 ms only by 30 s.
        self.assertEqual(self.counts("SYNTH-02"), [1, 2, 2])

    def test_zero_detection_run_is_included(self):
        self.assertEqual(self.counts("SYNTH-04"), [0, 0, 0])
        errors = self.per_run[self.per_run.run_id == "SYNTH-04"]["abs_error"]
        self.assertEqual(list(errors), [2, 2, 2])
        rows = self.rssi_runs[self.rssi_runs.run_id == "SYNTH-04"]
        self.assertEqual(list(rows["n_packets"]), [0, 0])
        self.assertTrue(rows["mean_rssi_dbm"].isna().all(), "missing RSSI must stay missing")

    def test_restarted_advertiser_inflates_count_and_late_packet_ignored(self):
        self.assertEqual(self.counts("SYNTH-08"), [2, 2, 3])
        b = self.rssi_runs[(self.rssi_runs.run_id == "SYNTH-08") & (self.rssi_runs.label == "B")].iloc[0]
        self.assertEqual(b["n_packets"], 1)  # the packet at 60 001 ms is outside the window

    # --- statistics --------------------------------------------------------------------
    def test_summary_uses_sample_sd_across_repetitions(self):
        row = self.summary[(self.summary.scan_mode == "LOW_POWER") & (self.summary.distance_m == 3)
                           & (self.summary.checkpoint_s == 60)].iloc[0]
        self.assertEqual(row["n_runs"], 3)
        self.assertAlmostEqual(row["mean_count"], 4 / 3)
        self.assertAlmostEqual(row["sd_count"], math.sqrt(4 / 3), places=6)  # counts 2, 0, 2
        self.assertAlmostEqual(row["mean_abs_error"], 2 / 3)
        self.assertEqual(row["counts_per_run"], "2 0 2")

    def test_single_run_has_missing_sd(self):
        row = self.summary[(self.summary.scan_mode == "LOW_LATENCY") & (self.summary.checkpoint_s == 60)].iloc[0]
        self.assertEqual(row["n_runs"], 1)
        self.assertTrue(math.isnan(row["sd_count"]))

    def test_rssi_summarised_per_run_first(self):
        row = self.rssi_summary[(self.rssi_summary.scan_mode == "LOW_POWER") & (self.rssi_summary.distance_m == 3)
                                & (self.rssi_summary.label == "A")].iloc[0]
        self.assertEqual(row["n_runs"], 3)
        self.assertEqual(row["n_runs_heard"], 2)  # SYNTH-04 heard nothing
        self.assertAlmostEqual(row["mean_rssi_dbm"], (-71 + -64.5) / 2)  # mean of run means, not of packets

    def test_detection_summary(self):
        d = analyze.detection_summary(self.rssi_runs).set_index("scan_mode")
        low_power = d.loc["LOW_POWER"]  # SYNTH-02, -04, -05: 3 runs x 2 advertisers
        self.assertEqual(low_power["advertiser_runs"], 6)
        self.assertEqual(low_power["heard_within_60s"], 4)  # SYNTH-04 heard nothing
        self.assertEqual(low_power["first_heard_after_10s"], 2)  # 10.001 s and 45 s (10.000 s is not "after")
        self.assertEqual(low_power["first_heard_after_30s"], 1)
        self.assertAlmostEqual(low_power["max_first_heard_s"], 45.0)

    def test_packet_gaps(self):
        gaps = analyze.packet_gaps(self.included, self.obs)
        low_power = gaps[gaps.scan_mode == "LOW_POWER"]["gap_ms"]
        # SYNTH-05: A every 1000 ms (9 gaps); SYNTH-02: A at 10 001 and 20 000 ms (1 gap)
        self.assertEqual(sorted(low_power), [1000] * 9 + [9999])
        self.assertTrue(gaps[gaps.run_id == "SYNTH-08"].empty)  # single packets, late packet ignored

    def test_near_duplicate_packets_count_as_one_event(self):
        import pandas as pd
        included = pd.DataFrame({"run_id": ["R"], "scan_mode": ["LOW_LATENCY"], "distance_m": [1]})
        obs = pd.DataFrame({"run_id": ["R"] * 3, "hashed_token": ["t"] * 3, "label": ["A"] * 3,
                            "elapsed_ms": [1000, 1002, 2001]})
        self.assertEqual(list(analyze.packet_gaps(included, obs)["gap_ms"]), [999])

    def test_cross_check_matches_app_counts(self):
        self.assertTrue(analyze.cross_check(self.per_run).empty)

    def test_cross_check_detects_mismatch(self):
        changed = self.per_run.copy()
        changed.loc[changed.index[0], "app_count"] = 99
        self.assertEqual(len(analyze.cross_check(changed)), 1)

    # --- end to end --------------------------------------------------------------------
    def test_end_to_end_writes_tables_and_figures(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            self.assertEqual(analyze.main([str(FIXTURES), "--out", str(out)]), 0)
            for name in ("summary.md", "count_summary.csv", "rssi_summary.csv", "excluded_attempts.csv",
                         "missing_runs.csv", "run_checkpoint_counts.csv", "fig1_count_by_checkpoint.png",
                         "fig3_rssi_by_distance.png", "detection_time_summary.csv", "packet_gap_summary.csv",
                         "fig5_first_heard_by_distance.png", "fig6_packet_timeline.png"):
                self.assertTrue((out / name).exists(), name)
            text = (out / "summary.md").read_text(encoding="utf-8")
            self.assertIn("SYNTHETIC", text)


if __name__ == "__main__":
    unittest.main()
