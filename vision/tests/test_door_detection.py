from argparse import Namespace
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock

import cv2
import numpy as np

from campusvision.door_detection import approve, match_doors, overlays, propose, quadrilaterals
from campusvision.synthetic import rig, door, pairs
from campusvision.types import Door, Settings, write_json
from campusvision.pipeline import Pipeline
from campusvision.storage import Store
from campusvision.cli import accept_door_command


def fixture():
    stereo, portal = rig(), door()
    world = np.array([[-.9, 0, 0], [.9, 0, 0], [.9, 0, 2.4], [-.9, 0, 2.4]])
    images, detections, corners = [], [], []
    for camera in (stereo.a, stereo.b):
        points = camera.project(world)
        image = np.full((720, 1280, 3), 230, np.uint8)
        cv2.fillConvexPoly(image, np.round(points).astype(np.int32), (50, 70, 90))
        lo, hi = points.min(axis=0)-4, points.max(axis=0)+4
        images.append(image)
        detections.append([{"bbox": [*lo, *hi], "score": .9, "label": "door"}])
        corners.append([{"corners": points, "score": .9}])
    return stereo, images, detections, corners


class DoorProposalTest(unittest.TestCase):
    def test_exact_stereo_corners_reconstruct_door(self):
        stereo, images, detections, corners = fixture()
        found = match_doors(stereo, *corners)
        self.assertEqual(len(found), 1)
        self.assertAlmostEqual(found[0]["width"], 1.8)
        self.assertAlmostEqual(found[0]["height"], 2.4)
        self.assertFalse(found[0]["approved"])

    def test_semantic_boxes_alone_do_not_make_corners(self):
        _, images, detections, _ = fixture()
        self.assertEqual(quadrilaterals(np.full_like(images[0], 230), detections[0]), [])

    def test_projected_images_to_proposal_to_counter(self):
        stereo, images, detections, _ = fixture()
        detector = Mock(manifest={"test_double": True})
        detector.detect.side_effect = detections
        report = propose(images, stereo, detector)
        self.assertEqual(report["status"], "review_required")
        self.assertFalse(report["approved"])
        self.assertEqual(len(report["candidates"]), 1)
        portal = approve(report, 0, "outside", "entrance")
        self.assertAlmostEqual(portal.width, 1.8, delta=.04)
        self.assertAlmostEqual(portal.height, 2.4, delta=.04)
        with tempfile.TemporaryDirectory() as directory:
            overlays(images, report, directory)
            self.assertTrue((Path(directory)/"door-a.png").is_file())
            with Store(Path(directory)/"events.sqlite3", "auto-door", {}, 4) as store:
                pipeline = Pipeline(stereo, portal, Settings(), store, "verified_synthetic")
                for pair in pairs("enter"):
                    pipeline.process(pair)
                self.assertEqual(store.summary()["in_count"], 1)

    def test_no_detection_is_not_approved(self):
        stereo, images, _, _ = fixture()
        detector = Mock(manifest={"test_double": True})
        detector.detect.return_value = []
        report = propose(images, stereo, detector)
        self.assertEqual(report["status"], "no_valid_geometry")
        with self.assertRaises(ValueError):
            approve(report, 0, "outside", "entrance")

    def test_wrong_stereo_corners_rejected(self):
        stereo, _, _, corners = fixture()
        corners[1][0]["corners"] = np.roll(corners[1][0]["corners"], 1, axis=0)
        self.assertEqual(match_doors(stereo, *corners), [])

    def test_duplicate_same_portal_not_multiple_candidates(self):
        stereo, _, _, corners = fixture()
        corners[0] *= 2
        corners[1] *= 2
        self.assertEqual(len(match_doors(stereo, *corners)), 1)

    def test_resolution_mismatch(self):
        stereo, images, _, _ = fixture()
        with self.assertRaises(ValueError):
            propose([images[0][:100], images[1]], stereo, Mock())

    def test_approval_required_and_result_loads_without_model(self):
        stereo, images, detections, _ = fixture()
        detector = Mock(manifest={"test_double": True})
        detector.detect.side_effect = detections
        report = propose(images, stereo, detector)
        with tempfile.TemporaryDirectory() as directory:
            source, target = Path(directory)/"proposal.json", Path(directory)/"door.json"
            write_json(source, report)
            args = Namespace(approve=False, proposal=source, output=target,
                             candidate=0, camera_a_side="outside", door_id="entrance")
            with self.assertRaises(ValueError):
                accept_door_command(args)
            self.assertFalse(target.exists())
            args.approve = True
            with redirect_stdout(StringIO()):
                accept_door_command(args)
            portal = Door.load(target)
            self.assertEqual(portal.registration["calibration_id"], stereo.id)
            self.assertEqual(Door(**portal.to_dict()).registration, portal.registration)
            with self.assertRaises(ValueError):
                accept_door_command(args)

    def test_registered_door_rejects_changed_calibration(self):
        stereo, _, _, _ = fixture()
        portal = door()
        portal.registration = {"calibration_id": "wrong"}
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory)/"events.sqlite3", "mismatch", {}, 0) as store:
                with self.assertRaisesRegex(ValueError, "보정"):
                    Pipeline(stereo, portal, Settings(), store, "verified_synthetic")

    def test_planar_but_sheared_quadrilateral_is_rejected(self):
        stereo = rig()
        world = np.array([[-.9, 0, 0], [.9, 0, 0], [1.6, 0, 2.4], [-.2, 0, 2.4]])
        quads = [[{"corners": camera.project(world), "score": .9}] for camera in (stereo.a, stereo.b)]
        self.assertEqual(match_doors(stereo, *quads), [])

    def test_window_sized_quad_is_rejected(self):
        stereo = rig()
        world = np.array([[-.3, 0, 1], [.3, 0, 1], [.3, 0, 1.6], [-.3, 0, 1.6]])
        quads = [[{"corners": camera.project(world), "score": .9}] for camera in (stereo.a, stereo.b)]
        self.assertEqual(match_doors(stereo, *quads), [])

    def test_unverified_door_checkpoint_blocks_formal_real_measurement(self):
        stereo = rig()
        portal = door()
        portal.registration = {"calibration_id": stereo.id, "model": {"checkpoint_conditions": "unverified_checkpoint"}}
        with tempfile.TemporaryDirectory() as directory:
            with Store(Path(directory)/"events.sqlite3", "conditions", {}, 0) as store:
                with self.assertRaisesRegex(ValueError, "체크포인트"):
                    Pipeline(stereo, portal, Settings(), store, "verified")
                Pipeline(stereo, portal, Settings(), store, "unverified", experimental=True)

    def test_registration_metadata_must_be_object(self):
        data = door().to_dict()
        data["registration"] = "invalid"
        with self.assertRaises(ValueError):
            Door(**data)


if __name__ == "__main__":
    unittest.main()
