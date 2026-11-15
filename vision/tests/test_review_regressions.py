from pathlib import Path
import queue
import sqlite3
import tempfile
import unittest
from unittest.mock import patch

import numpy as np

from campusvision.capture import StereoCapture, recording_source_id
from campusvision.association import stereo_match
from campusvision.cli import run_pairs
from campusvision.models import LocalTracker
from campusvision.synthetic import pairs, rig, door
from campusvision.storage import Store
from campusvision.types import Detection, Frame, Settings


class ReviewRegressionTest(unittest.TestCase):
    def test_unmatched_return_preserves_camera_and_original_detection(self):
        pair = list(pairs("two"))[10]
        extra = Detection(np.array([1, 1, 10, 10], float), .95, np.zeros((17, 3)))
        pair.b.detections.insert(0, extra)
        observations, unmatched = stereo_match(pair.a.detections, pair.b.detections, rig(), Settings())
        self.assertEqual(len(observations), 2)
        self.assertEqual(unmatched["a"], [])
        self.assertEqual(len(unmatched["b"]), 1)
        self.assertIs(unmatched["b"][0], extra)

    def run_with_unmatched_candidate(self, score, near=False, side=None):
        def source():
            for pair in pairs("enter"):
                for frame in (pair.a, pair.b):
                    if side and frame.camera != side:
                        continue
                    box = [550, 300, 620, 400] if near else [1, 1, 10, 10]
                    frame.detections.append(Detection(np.array(box, float), score, np.zeros((17, 3))))
                yield pair
        with tempfile.TemporaryDirectory() as directory:
            result = run_pairs(source(), rig(), door(), Settings(), directory,
                               "unmatched-roi", 4, False, "verified_synthetic")
            return result

    def test_far_tracked_unmatched_candidate_preserves_true_crossing(self):
        result = self.run_with_unmatched_candidate(.95)
        self.assertEqual(result["in_count"], 1)
        self.assertEqual(result["occupancy_quality"], "valid")

    def test_far_unconfirmed_candidate_preserves_true_crossing(self):
        result = self.run_with_unmatched_candidate(.2)
        self.assertEqual(result["in_count"], 1)
        self.assertEqual(result["occupancy_quality"], "valid")

    def test_near_tracked_unmatched_candidate_still_holds_count(self):
        result = self.run_with_unmatched_candidate(.95, near=True)
        self.assertEqual(result["in_count"], 0)
        self.assertEqual(result["occupancy_quality"], "degraded")

    def test_one_camera_far_unmatched_candidate_preserves_crossing(self):
        for side in ("a", "b"):
            with self.subTest(camera=side):
                result = self.run_with_unmatched_candidate(.95, side=side)
                self.assertEqual(result["in_count"], 1)
                self.assertEqual(result["occupancy_quality"], "valid")

    def test_one_camera_near_unmatched_candidate_still_degrades(self):
        for side in ("a", "b"):
            with self.subTest(camera=side):
                result = self.run_with_unmatched_candidate(.95, near=True, side=side)
                self.assertEqual(result["in_count"], 0)
                self.assertEqual(result["occupancy_quality"], "degraded")

    def test_unconfirmed_detection_is_not_valid_empty_scene(self):
        def low_confidence():
            for pair in pairs("enter"):
                for frame in (pair.a, pair.b):
                    for detection in frame.detections:
                        detection.score = .2
                yield pair
        with tempfile.TemporaryDirectory() as directory:
            result = run_pairs(low_confidence(), rig(), door(), Settings(), directory,
                               "unconfirmed", 4, False, "verified_synthetic")
            self.assertEqual(result["in_count"], 0)
            self.assertEqual(result["occupancy_quality"], "degraded")

    def test_local_tracker_preserves_unconfirmed_then_clears(self):
        detection = next(pairs()).a.detections[0]
        detection.score = .2
        tracker = LocalTracker()
        self.assertEqual(tracker.update([detection]), [])
        self.assertEqual(tracker.unconfirmed, [detection])
        tracker.update([])
        self.assertEqual(tracker.unconfirmed, [])

    def test_normal_empty_scene_stays_valid(self):
        with tempfile.TemporaryDirectory() as directory:
            result = run_pairs(pairs("empty"), rig(), door(), Settings(), directory,
                               "empty", 4, False, "verified_synthetic")
            self.assertEqual(result["occupancy_quality"], "valid")

    def test_far_unconfirmed_box_does_not_degrade_door(self):
        def distant():
            for pair in pairs("enter"):
                for frame in (pair.a, pair.b):
                    frame.detections[0].score = .2
                    frame.detections[0].bbox[:] = [1, 1, 10, 10]
                yield pair
        with tempfile.TemporaryDirectory() as directory:
            result = run_pairs(distant(), rig(), door(), Settings(), directory,
                               "distant", 4, False, "verified_synthetic")
            self.assertEqual(result["occupancy_quality"], "valid")

    def test_negative_then_zero_remains_degraded_after_restart(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/"events.sqlite3"
            with Store(path, "negative", {}, 0) as store:
                store.save([self.event("out", "OUT", 1)], 1, {})
                self.assertEqual(store.summary()["occupancy"], -1)
                store.save([self.event("in", "IN", 2)], 2, {})
                self.assertEqual(store.summary()["occupancy"], 0)
                self.assertEqual(store.summary()["occupancy_quality"], "degraded")
                reason = store.db.execute("SELECT reason FROM quality WHERE session='negative'").fetchall()
                self.assertIn(("negative_occupancy",), reason)
            with Store(path, "negative", {}, 0) as store:
                self.assertTrue(store.summary()["degraded"])

    def event(self, key, direction, time):
        return {"event_id": key, "direction": direction, "crossed_at": time, "confirmed_at": time}

    def test_negative_inside_one_batch_is_also_persistent(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory)/"events.sqlite3", "batch", {}, 0) as store:
                store.save([self.event("out", "OUT", 1), self.event("in", "IN", 2)], 2, {})
                self.assertEqual(store.summary()["occupancy"], 0)
                self.assertTrue(store.summary()["degraded"])

    def test_negative_quality_failure_rolls_back_events_and_aggregates(self):
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory)/"events.sqlite3", "rollback", {}, 0) as store:
                store.db.execute("CREATE TRIGGER fail_quality BEFORE INSERT ON quality BEGIN SELECT RAISE(ABORT,'quality failure'); END")
                with self.assertRaises(sqlite3.IntegrityError):
                    store.save([self.event("out", "OUT", 1)], 1, {})
                self.assertEqual(store.summary()["occupancy"], 0)
                self.assertFalse(store.summary()["degraded"])
                self.assertEqual(store.events(), [])
                self.assertEqual(store.db.execute("SELECT COUNT(*) FROM outbox").fetchone()[0], 0)

    def test_recording_identity_covers_each_video_and_metadata(self):
        with tempfile.TemporaryDirectory() as directory:
            paths = [Path(directory)/name for name in ("frames.jsonl", "a.avi", "b.avi")]
            for path in paths:
                path.write_bytes(b"original")
            original = recording_source_id(directory)
            self.assertEqual(original, recording_source_id(directory))
            for path in paths:
                path.write_bytes(b"changed")
                self.assertNotEqual(original, recording_source_id(directory))
                path.write_bytes(b"original")

    def test_slow_consumer_does_not_cause_capture_timeout(self):
        capture = StereoCapture()
        for frame in (Frame("a", 0, 0), Frame("b", 0, .003), Frame("a", 1, .1), Frame("b", 1, .103)):
            capture.messages.put(frame)
        clock = [0.]
        with patch("campusvision.capture.time.monotonic", side_effect=lambda: clock[0]):
            source = capture.pairs()
            next(source)
            clock[0] = 5.
            capture.last_received = {"a": 5., "b": 5.}
            self.assertEqual(next(source).a.sequence, 1)
            source.close()

    def test_stalled_receiver_still_times_out(self):
        capture = StereoCapture()
        capture.last_received = {"a": 0., "b": 5.}
        capture.messages.put(Frame("a", 0, 0))
        capture.messages.put(Frame("b", 0, .003))
        with patch("campusvision.capture.time.monotonic", return_value=5.):
            with self.assertRaisesRegex(RuntimeError, "수신"):
                next(capture.pairs())

    def test_no_valid_pairs_still_times_out_with_active_receivers(self):
        capture = StereoCapture()
        clock = [0.]
        def empty_get(timeout):
            clock[0] += 1
            capture.last_received = {"a": clock[0], "b": clock[0]}
            raise queue.Empty
        with patch("campusvision.capture.time.monotonic", side_effect=lambda: clock[0]), \
                patch.object(capture.messages, "get", side_effect=empty_get):
            with self.assertRaises(RuntimeError):
                next(capture.pairs())


if __name__ == "__main__":
    unittest.main()
