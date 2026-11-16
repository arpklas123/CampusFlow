import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, Mock

import cv2
import numpy as np

from campusvision.calibration import calibrate
from campusvision.capture import Recorder, StereoCapture, recorded_pairs
from campusvision.geometry import Rig
from campusvision.logging import DiagnosticLog
from campusvision.synthetic import pairs
from campusvision.types import write_json


class CameraIOTest(unittest.TestCase):
    def test_same_camera_is_rejected(self):
        with self.assertRaises(ValueError):
            StereoCapture("0", "0")

    def test_disconnected_camera_fails_cleanly(self):
        cap = Mock()
        cap.isOpened.return_value = False
        with patch("campusvision.capture.cv2.VideoCapture", return_value=cap):
            with self.assertRaisesRegex(RuntimeError, "열 수"):
                with StereoCapture("0", "1"):
                    pass
        cap.release.assert_called_once()

    def test_verified_timing_requires_test_method(self):
        with self.assertRaises(ValueError):
            StereoCapture(timing={"quality": "verified"})

    def test_recording_replay_preserves_capture_time(self):
        with tempfile.TemporaryDirectory() as directory:
            recorder = Recorder(directory, 10)
            original = list(pairs("two", image=True))[:3]
            for pair in original:
                pair.b.timestamp_basis = "host_receive_plus_offset"
            try:
                for pair in original:
                    recorder.write(pair)
            finally:
                recorder.close()
            restored = list(recorded_pairs(directory))
            self.assertEqual(len(restored), 3)
            for a, b in zip(original, restored):
                self.assertEqual(a.a.timestamp, b.a.timestamp)
                self.assertEqual(a.b.timestamp, b.b.timestamp)
                self.assertEqual(a.key, b.key)
                self.assertEqual(a.a.timestamp_basis, b.a.timestamp_basis)
                self.assertEqual(a.b.timestamp_basis, b.b.timestamp_basis)
                self.assertEqual(b.a.image.shape, (720, 1280, 3))
            with self.assertRaises(ValueError):
                Recorder(directory)

    def test_log_rotation_is_bounded(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "diagnostics.jsonl"
            with DiagnosticLog(path, max_bytes=80, backups=2) as log:
                for i in range(40):
                    log.write({"index": i, "value": "data"})
            files = list(Path(directory).glob("diagnostics.jsonl*"))
            self.assertLessEqual(len(files), 3)
            for path in files:
                for line in path.read_text().splitlines():
                    json.loads(line)


class CalibrationRenderTest(unittest.TestCase):
    def test_calibration_from_rendered_checkerboard(self):
        # A genuine image->corner detection->stereo calibration test. No camera.
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            K = np.array([[900, 0, 480], [0, 900, 320], [0, 0, 1]], float)
            square = .025
            for index in range(14):
                rotation = cv2.Rodrigues(np.array([.12 * np.sin(index), .18 * np.cos(index * .7), .06 * np.sin(index * .4)]))[0]
                origin = np.array([-.13 + .025 * np.sin(index), -.09 + .02 * np.cos(index), .65 + .015 * index])
                for name, tx in (("a", 0), ("b", -.12)):
                    image = np.full((640, 960, 3), 190, np.uint8)
                    for y in range(7):
                        for x in range(10):
                            quad = np.array([[x, y, 0], [x+1, y, 0], [x+1, y+1, 0], [x, y+1, 0]], float) * square
                            world = quad @ rotation.T + origin
                            pixels = cv2.projectPoints(world, np.zeros(3), np.array([tx, 0, 0], float), K, np.zeros(5))[0]
                            cv2.fillConvexPoly(image, np.round(pixels.reshape(-1, 2)).astype(np.int32),
                                               (0, 0, 0) if (x+y) % 2 == 0 else (255, 255, 255))
                    cv2.imwrite(str(root / f"{name}_{index:04d}.png"), image)
            output = root / "calibration.json"
            report = calibrate(root, 9, 6, square, output)
            self.assertGreaterEqual(len(report["used"]), 12)
            actual = Rig.load(output)
            self.assertFalse(actual.validated)  # fitting is NOT held-out field validation
            self.assertAlmostEqual(np.linalg.norm(actual.a.center - actual.b.center), .12, delta=.015)
            self.assertLess(report["stereo_fit_rms"], 1.0)


if __name__ == "__main__":
    unittest.main()
