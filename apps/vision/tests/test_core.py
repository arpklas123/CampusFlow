import json
from pathlib import Path
import sqlite3
import tempfile
import unittest

import cv2
import numpy as np

from campusvision.association import assignment, stereo_match
from campusvision.calibration import door_from_corners
from campusvision.crossing import CrossingCounter
from campusvision.evaluation import evaluate
from campusvision.geometry import Camera, Rig
from campusvision.models import LocalTracker, PoseDetector
from campusvision.pairing import Pairer
from campusvision.pipeline import Pipeline
from campusvision.storage import Store
from campusvision.synthetic import body, door, rig, pairs, generate, read_detection_pairs
from campusvision.types import Detection, Frame, Pair, Settings, write_json


class GeometryTest(unittest.TestCase):
    def test_round_trip_distorted_cameras(self):
        r = rig()
        r.a.distortion = np.array([.03, -.01, .001, .002, 0])
        r.b.distortion = np.array([-.02, .01, 0, -.001, 0])
        points = np.concatenate([body(-.3, -.7), body(.4, .8)])
        actual, errors, angles = r.triangulate(r.a.project(points), r.b.project(points))
        np.testing.assert_allclose(actual, points, atol=1e-6)
        self.assertLess(max(errors), .001)
        self.assertGreater(min(angles), 1)

    def test_same_center_rejected(self):
        r = rig()
        with self.assertRaises(ValueError):
            Rig(r.a, r.a)

    def test_door_registration_units_and_normal(self):
        r = rig()
        corners = np.array([[-.9, 0, 0], [.9, 0, 0], [.9, 0, 2.4], [-.9, 0, 2.4]])
        d = door_from_corners(r, r.a.project(corners), r.b.project(corners))
        self.assertAlmostEqual(d.width, 1.8, places=5)
        self.assertAlmostEqual(d.height, 2.4, places=5)
        self.assertLess(d.signed(r.a.center), 0)
        self.assertGreater(d.signed([0, 1, 1]), 0)
        self.assertTrue(d.contains([0, 0, 1]))

    def test_past_camera_depth_rejected(self):
        r = rig()
        with self.assertRaises(ValueError):
            r.triangulate([[1, 1]], [[1200, 700]])

    def test_camera_schema_and_rotation(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "rig.json"
            value = rig().to_dict()
            value["unit"] = "cm"
            write_json(path, value)
            with self.assertRaises(ValueError):
                Rig.load(path)
        r = rig()
        with self.assertRaises(ValueError):
            Camera(r.a.K, [], np.zeros((3, 3)), np.zeros(3), (1280, 720))


class PairingTest(unittest.TestCase):
    def test_closer_buffered_frame_is_preferred(self):
        p = Pairer(.02, 3)
        p.push(Frame("a", 0, 0))
        p.push(Frame("a", 1, .01))
        result = p.push(Frame("b", 0, .015))
        self.assertEqual(result[0].a.sequence, 1)
        self.assertEqual(p.drops[-1][2], "closer_buffered_frame")

    def test_no_reuse_and_explicit_drops(self):
        p = Pairer(.02, 2)
        self.assertEqual(p.push(Frame("a", 0, 0)), [])
        result = p.push(Frame("b", 0, .005))
        self.assertEqual(len(result), 1)
        p.push(Frame("a", 0, .1))
        self.assertEqual(p.drops[-1][2], "duplicate_or_out_of_order")
        p.push(Frame("a", 1, .2))
        p.push(Frame("b", 1, .3))
        self.assertEqual(p.drops[-1][2], "time_delta")
        p.flush()
        self.assertTrue(all(not q for q in p.queues.values()))

    def test_capacity(self):
        p = Pairer(.02, 2)
        for i in range(4):
            p.push(Frame("a", i, i / 10))
        self.assertEqual(len(p.queues["a"]), 2)
        self.assertEqual(len(p.drops), 2)


class CrossingTest(unittest.TestCase):
    def run_path(self, ys, xs=None, initial=None):
        c = CrossingCounter(door(), Settings(), "test")
        events = []
        for i, y in enumerate(ys):
            events += c.observe(1, i / 10, [xs[i] if xs else 0, y, .9])
        return c, events

    def test_in_and_true_crossing_time(self):
        c, events = self.run_path([-.6, -.5, -.4, -.3, -.2, -.1, .1, .2, .3, .4])
        self.assertEqual([e["direction"] for e in events], ["IN"])
        self.assertAlmostEqual(events[0]["crossed_at"], .55)
        self.assertGreater(events[0]["confirmed_at"], events[0]["crossed_at"])

    def test_exit(self):
        _, events = self.run_path([.6, .5, .4, .3, .2, .1, -.1, -.2, -.3, -.4])
        self.assertEqual([e["direction"] for e in events], ["OUT"])

    def test_turn_and_noise_no_event(self):
        _, events = self.run_path([-.6, -.5, -.4, -.3, -.1, .05, -.05, .03, -.2, -.4])
        self.assertEqual(events, [])

    def test_reentry_is_two_distinct_events(self):
        ys = list(np.linspace(-.8, .8, 30)) + list(np.linspace(.75, -.8, 30))
        _, events = self.run_path(ys)
        self.assertEqual([e["direction"] for e in events], ["IN", "OUT"])
        self.assertNotEqual(events[0]["event_id"], events[1]["event_id"])

    def test_infinite_plane_outside_door_not_counted(self):
        c, events = self.run_path(np.linspace(-.8, .8, 30), [1.4] * 30)
        self.assertEqual(events, [])

    def test_missing_near_gate_does_not_infer_crossing(self):
        c = CrossingCounter(door(), Settings(), "test")
        for i, y in enumerate([-.6, -.5, -.4, -.3, -.1]):
            c.observe(1, i / 10, [0, y, .9])
        c.missing(1, .8)
        events = []
        for i in range(5):
            events += c.observe(1, 1 + i / 10, [0, .3 + .1 * i, .9])
        self.assertEqual(events, [])
        self.assertTrue(c.degraded)

    def test_big_timestamp_gap(self):
        c = CrossingCounter(door(), Settings(), "test")
        for i in range(4):
            c.observe(1, i / 10, [0, -.4, .9])
        self.assertEqual(c.observe(1, 1.0, [0, .4, .9]), [])
        self.assertTrue(c.degraded)

    def test_duplicate_time_and_nan_rejected(self):
        c = CrossingCounter(door(), Settings(), "test")
        c.observe(1, 0, [0, -.5, .9])
        with self.assertRaises(ValueError):
            c.observe(1, 0, [0, -.3, .9])
        with self.assertRaises(ValueError):
            c.observe(1, .1, [0, np.nan, .9])


class StorageTest(unittest.TestCase):
    def event(self, direction="IN"):
        return {"event_id": "x:door:1:1", "door_id": "door", "direction": direction,
                "crossed_at": 1, "confirmed_at": 1.2}

    def test_restart_idempotence_and_unknown_initial(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "m.db"
            for _ in range(2):
                with Store(path, "x", {"model": "same"}) as store:
                    store.save([self.event()], 1.2, {"state": "inside"})
                    self.assertEqual(store.summary()["in_count"], 1)
                    self.assertIsNone(store.summary()["occupancy"])
                    self.assertEqual(store.db.execute("SELECT COUNT(*) FROM outbox").fetchone()[0], 1)
            with self.assertRaises(ValueError):
                Store(path, "x", {"model": "different"})

    def test_transaction_rollback(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory) / "m.db", "x", {}, 4) as store:
                store.db.execute("CREATE TRIGGER fail_outbox BEFORE INSERT ON outbox BEGIN SELECT RAISE(ABORT,'disk failure'); END")
                with self.assertRaises(sqlite3.IntegrityError):
                    store.save([self.event()], 1.2, {"state": "inside"})
                self.assertEqual(store.summary()["in_count"], 0)
                self.assertEqual(store.events(), [])
                self.assertIsNone(store.summary()["last_time"])

    def test_degradation_is_sticky_and_negative_not_clamped(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory) / "m.db", "x", {}, 0) as store:
                store.save([self.event("OUT")], 1, {}, True, ["gap"])
                store.save([], 2, {}, False)
                self.assertEqual(store.summary()["occupancy"], -1)
                self.assertEqual(store.summary()["occupancy_quality"], "degraded")

    def test_conflicting_duplicate_is_not_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory) / "m.db", "x", {}) as store:
                store.save([self.event()], 1, {})
                with self.assertRaises(ValueError):
                    store.save([self.event("OUT")], 2, {})


class AdapterTest(unittest.TestCase):
    def test_yolox_confidence_is_not_joint_score(self):
        outputs = [np.array([[[10, 20, 30, 50, .8], [10, 20, 30, 50, .2], [100, 20, 150, 80, .13]]])]
        boxes, scores = PoseDetector.decode(outputs, (416, 416), 2, .1)
        self.assertEqual(len(boxes), 2)
        np.testing.assert_allclose(sorted(scores), [.13, .8])
        np.testing.assert_allclose(boxes[0], [5, 10, 15, 25])

    def test_yolox_empty(self):
        boxes, scores = PoseDetector.decode([np.empty((1, 0, 5))], (416, 416), 1, .1)
        self.assertEqual(boxes.shape, (0, 4))

    def test_byte_track_data_identity_and_separate_camera_state(self):
        p = next(pairs())
        a, b = LocalTracker(), LocalTracker()
        for _ in range(3):
            one = a.update(p.a.detections)
        self.assertTrue(one)
        self.assertEqual(one[0].joints.shape, (17, 3))
        self.assertEqual(b.update([]), [])
        self.assertIsNot(a.tracker, b.tracker)

    def test_ambiguous_assignment_is_unmatched(self):
        self.assertEqual(assignment([[.1, .11], [.12, .1]], 1, .1), [])
        self.assertEqual(assignment([[.1, 3], [4, .2]], 1, .1), [(0, 0), (1, 1)])


class IntegrationTest(unittest.TestCase):
    def test_shared_runner_replay_is_idempotent(self):
        from campusvision.cli import run_pairs
        with tempfile.TemporaryDirectory() as directory:
            results = []
            for _ in range(2):
                results.append(run_pairs(pairs("enter"), rig(), door(), Settings(), directory,
                                         "replay-test", 4, False, "verified_synthetic"))
            self.assertEqual(results[0]["in_count"], 1)
            self.assertEqual(results[1]["in_count"], 1)
            events = (Path(directory) / "events.jsonl").read_text(encoding="utf-8").splitlines()
            self.assertEqual(len(events), 1)

    def run_scenario(self, name, fps=10, noise=0):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory) / "m.db", "test", {}, 4) as store:
                settings = Settings(processing_hz=fps)
                pipeline = Pipeline(rig(), door(), settings, store, "verified_synthetic")
                for pair in pairs(name, fps, noise):
                    pipeline.process(pair)
                return store.summary(), store.events()

    def test_true_2d_to_3d_to_count_pipeline(self):
        for name, expected in [("enter", (1, 0)), ("exit", (0, 1)), ("turn", (0, 0)),
                               ("sidewalk", (0, 0)), ("reentry", (1, 1)), ("empty", (0, 0))]:
            with self.subTest(name=name):
                summary, events = self.run_scenario(name)
                self.assertEqual((summary["in_count"], summary["out_count"]), expected)

    def test_camera_row_order_not_person_identity(self):
        p = list(pairs("two"))[10]
        obs, unmatched = stereo_match(p.a.detections, p.b.detections, rig(), Settings())
        self.assertEqual(len(obs), 2)
        self.assertEqual(unmatched, {"a": [], "b": []})
        self.assertAlmostEqual(obs[0].position[0], -.7, places=5)

    def test_lost_observation_is_not_confident_zero(self):
        for name in ("occlusion", "stream_gap"):
            summary, _ = self.run_scenario(name)
            self.assertEqual(summary["in_count"], 0)
            self.assertEqual(summary["occupancy_quality"], "degraded")

    def test_noisy_coordinates_still_count(self):
        summary, _ = self.run_scenario("enter", noise=.15)
        self.assertEqual(summary["in_count"], 1)

    def test_multiple_people_with_distinct_observed_geometry(self):
        for name, expected in (("two", 1), ("four", 2), ("six", 3)):
            with self.subTest(name=name):
                summary, events = self.run_scenario(name)
                self.assertEqual((summary["in_count"], summary["out_count"]), (expected, expected))
                self.assertEqual(len(events), expected * 2)

    def test_indistinguishable_people_are_not_forced_to_match(self):
        summary, _ = self.run_scenario("ambiguous")
        self.assertEqual(summary["occupancy_quality"], "degraded")
        self.assertEqual(summary["in_count"], 0)

    def test_ten_and_thirty_hz_count_the_same_crossing(self):
        for fps in (10, 30):
            summary, events = self.run_scenario("enter", fps=fps)
            self.assertEqual(summary["in_count"], 1)

    def test_recorded_detection_round_trip(self):
        with tempfile.TemporaryDirectory() as directory:
            generate(directory, "enter", 10)
            data = list(read_detection_pairs(Path(directory) / "detections.jsonl"))
            self.assertEqual(len(data), 81)
            self.assertEqual(data[0].a.timestamp_basis, "synthetic_known_time")

    def test_unverified_live_profile_blocked_without_experimental(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory) / "m.db", "test", {}) as store:
                with self.assertRaises(ValueError):
                    Pipeline(rig(), door(), Settings(), store, "unverified")


class EvaluationTest(unittest.TestCase):
    def test_maximum_valid_matches_before_minimum_time_distance(self):
        def event(t):
            return {"direction": "IN", "door_id": "d", "crossed_at": t}
        result = evaluate([event(0), event(-.49)], [event(0), event(.49)], .5)
        self.assertEqual(result["IN"]["tp"], 2)

    def test_one_prediction_cannot_match_two_people(self):
        event = {"direction": "IN", "door_id": "door", "crossed_at": 1}
        result = evaluate([event], [event, event])
        self.assertEqual(result["IN"]["tp"], 1)
        self.assertEqual(result["IN"]["fn"], 1)

    def test_reversed_direction_fp_and_fn(self):
        result = evaluate([{"direction": "OUT", "door_id": "d", "crossed_at": 1}],
                          [{"direction": "IN", "door_id": "d", "crossed_at": 1}])
        self.assertEqual(result["IN"]["fn"], 1)
        self.assertEqual(result["OUT"]["fp"], 1)
        self.assertIsNone(result["OUT"]["recall"])


if __name__ == "__main__":
    unittest.main()
