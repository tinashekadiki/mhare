"""College TEST storage safeguards. Author: Tinashe K"""
import json
import unittest
from pathlib import Path

from capacity_alerts import rules
from college_capacity import WORKERS, plan, readings


class CapacityTest(unittest.TestCase):
    def test_dashboards_distinguish_mounts_and_live_time(self):
        for path in Path(__file__).with_name("dashboards").glob("*.json"):
            board = json.loads(path.read_text())
            queries = " ".join(t["expr"] for p in board["panels"] for t in p["targets"])
            for value in ('mountpoint="/home"', 'mountpoint="/var"', 'mountpoint="/"',
                          'college_memory_available_bytes', 'college_filesystem_used_percent'):
                self.assertIn(value, queries)
            self.assertTrue(any("to=now" in link["url"] and not link["keepTime"] for link in board["links"]))

    def test_overview_shows_history_and_thresholds(self):
        board = json.loads(Path(__file__).with_name("dashboards").joinpath("overview.json").read_text())
        trends = [p for p in board["panels"] if p["type"] == "timeseries" and "college_filesystem" in p["targets"][0]["expr"]]
        self.assertEqual(2, len(trends))
        percent = next(p for p in trends if p["fieldConfig"]["defaults"]["unit"] == "percent")
        steps = percent["fieldConfig"]["defaults"]["thresholds"]["steps"]
        self.assertEqual([None, 60, 75, 85], [step["value"] for step in steps])
        for panel in trends:
            self.assertTrue(panel["targets"][0]["range"])
            self.assertFalse(panel["targets"][0]["instant"])

    def test_alerts_match_visible_panels(self):
        panels = json.loads(Path(__file__).with_name("dashboards").joinpath("overview.json").read_text())["panels"]
        alerts = list(rules("folder"))
        self.assertEqual(9, len({rule["uid"] for rule in alerts}))
        for rule in alerts:
            panel = next(p for p in panels if str(p["id"]) == rule["annotations"]["__panelId__"])
            self.assertEqual(panel["targets"][0]["expr"], rule["data"][0]["model"]["expr"])
            threshold = {"target": 60, "warning": 75, "critical": 85}[rule["labels"]["severity"]]
            self.assertEqual(f"$A >= {threshold}", rule["data"][1]["model"]["expression"])

    def test_reserved_blocks_excluded_like_df(self):
        class Disk:
            f_blocks, f_bfree, f_bavail, f_frsize = 110, 35, 25, 4096
        self.assertEqual(readings(Disk()), (102400, 75.0))

    def setUp(self):
        self.revisions = [str(i) * 40 for i in range(7)]
        self.active = self.revisions[0]
        self.success = [self.active, self.active, *self.revisions[2:]]
        self.images = {(revision, service): revision + service for revision in self.revisions for service in WORKERS}

    def test_preserve_newer_attempts_running_and_three_distinct_successes(self):
        referenced = {next(iter(self.images.values())), self.revisions[-1] + WORKERS[0]}
        keep, remove = plan(self.active, self.success, self.revisions, self.images, referenced)
        self.assertEqual(keep, [self.active, *self.revisions[2:5]])
        self.assertEqual(len(remove), 23)
        self.assertTrue(all(key[0] in self.revisions[-2:] and self.images[key] not in referenced for key in remove))

    def test_protect_unfinished_handoff_in_addition_to_successes(self):
        candidate = self.revisions[1]
        keep, remove = plan(candidate, self.success, self.revisions, self.images, set(), {candidate})
        self.assertEqual(keep, [candidate, self.active, *self.revisions[2:5]])
        self.assertEqual(len(remove), 24)
        self.assertFalse(any(key[0] in keep for key in remove))

    def test_failed_retry_of_old_tag_is_protected(self):
        older = self.revisions[-1]
        keep, remove = plan(self.active, self.success, [older, *self.revisions], self.images, set(), {older})
        self.assertFalse(any(key[0] == older for key in remove))

    def test_fail_closed_on_partial_inventory_or_unconfirmed_release(self):
        with self.assertRaises(ValueError):
            plan(self.active, self.success[:4], self.revisions, self.images, set())
        with self.assertRaises(ValueError):
            plan(self.revisions[1], self.success, self.revisions, self.images, set())
        self.images.pop((self.revisions[4], WORKERS[0]))
        with self.assertRaises(ValueError):
            plan(self.active, self.success, self.revisions, self.images, set())


if __name__ == "__main__":
    unittest.main()
