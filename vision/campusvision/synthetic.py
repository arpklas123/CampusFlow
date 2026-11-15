"""Ground-truth world points are projected into TWO images before reconstruction."""

import json
from pathlib import Path

import cv2
import numpy as np

from .geometry import Camera, Rig
from .types import Detection, Door, Frame, Pair, write_json


def look_at(center, target):
    center, target = np.asarray(center, float), np.asarray(target, float)
    forward = target - center
    forward /= np.linalg.norm(forward)
    right = np.cross(forward, [0, 0, 1])
    right /= np.linalg.norm(right)
    down = np.cross(forward, right)
    rotation = np.vstack([right, down, forward])
    return rotation, -rotation @ center


def rig():
    K = np.array([[700, 0, 640], [0, 700, 360], [0, 0, 1]], float)
    cams = []
    for center in ([-1.5, -2.7, 2.3], [1.5, -2.7, 2.3]):
        R, t = look_at(center, [0, 0, 1])
        cams.append(Camera(K, np.zeros(5), R, t, (1280, 720)))
    return Rig(*cams, validated=True)


def door():
    return Door("synthetic-door", [0, 0, 0], [1, 0, 0], [0, 1, 0], 1.8, 2.4, True)


def body(x, y):
    # COCO17; no identity label is passed to the actual association/tracking.
    return np.array([[x, y, 1.72], [x - .04, y - .02, 1.76], [x + .04, y - .02, 1.76],
                     [x - .09, y, 1.73], [x + .09, y, 1.73], [x - .22, y, 1.4],
                     [x + .22, y, 1.4], [x - .28, y, 1.18], [x + .28, y, 1.18],
                     [x - .3, y, 1.0], [x + .3, y, 1.0], [x - .14, y, .93],
                     [x + .14, y, .93], [x - .14, y, .48], [x + .14, y, .48],
                     [x - .14, y, .06], [x + .14, y, .06]])


SCENARIOS = ("enter", "exit", "turn", "two", "four", "six", "ambiguous", "occlusion", "stream_gap", "sidewalk", "reentry", "empty")


def positions(timestamp, scenario):
    progress = np.clip((timestamp - 1) / 6, 0, 1)
    y = -1.8 + 3.6 * progress
    if scenario == "empty":
        return []
    if scenario == "exit":
        return [(0, -y)]
    if scenario == "turn":
        return [(0, -1.8 + 1.88 * (1 - abs(2 * progress - 1)))]
    if scenario == "sidewalk":
        return [(1.4, y)]
    if scenario == "reentry":
        return [(0, -1.8 + 3.6 * (1 - abs(2 * progress - 1)))]
    if scenario == "ambiguous":
        return [(-.5, y), (.5, y)]
    if scenario in ("two", "four", "six"):
        count = {"two": 2, "four": 4, "six": 6}[scenario]
        # Stagger depth as well as width so this is not a degenerate identical epipolar scene.
        return [(-.7 + 1.4 * k / (count - 1), y if k % 2 == 0 else -y + .15 * k) for k in range(count)]
    return [(0, y)]


def pairs(scenario="enter", fps=10, noise_px=0.0, image=False):
    if scenario not in SCENARIOS or fps <= 0:
        raise ValueError("알 수 없는 합성 시나리오 또는 잘못된 FPS입니다.")
    stereo = rig()
    random = np.random.default_rng(2026)
    for index in range(int(8 * fps) + 1):
        timestamp = index / fps
        if scenario == "stream_gap" and 3.7 < timestamp < 4.3:
            continue
        frames = []
        for name, camera in (("a", stereo.a), ("b", stereo.b)):
            detections = []
            canvas = np.full((720, 1280, 3), 245, np.uint8) if image else None
            for person_index, (x, y) in enumerate(positions(timestamp, scenario)):
                world = body(x, y)
                if scenario in ("four", "six"):
                    # Distinct observed geometry, not an identity tag. The separate
                    # ambiguous fixture retains identical heights/poses on purpose.
                    world[:, 2] *= .85 + person_index * .065
                points = camera.project(world)
                points += random.normal(0, noise_px, points.shape)
                scores = np.ones(17) * .95
                if scenario == "occlusion" and name == "b" and 3.6 < timestamp < 4.5:
                    scores[11:13] = 0
                bbox = np.concatenate([points.min(axis=0) - 8, points.max(axis=0) + 8])
                detections.append(Detection(bbox, .95, np.column_stack([points, scores])))
                if image:
                    for point in points:
                        cv2.circle(canvas, tuple(np.round(point).astype(int)), 4, (70, 120, 170), -1)
            # Different ordering defeats accidental row-index matching.
            if name == "b":
                detections.reverse()
            frames.append(Frame(name, index, timestamp + (0.003 if name == "b" else 0),
                                canvas, detections, "synthetic_known_time"))
        yield Pair(*frames)


def generate(directory, scenario="enter", fps=10, noise_px=0.0):
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    expected = {"synthetic": True, "scenario": scenario, "fps": fps,
                "noise_px": noise_px, "ground_truth_used_by_pipeline": False}
    source_path = directory / "source.json"
    if source_path.exists():
        if json.loads(source_path.read_text(encoding="utf-8")) != expected:
            raise ValueError("기존 합성 입력의 조건이 다릅니다. 새 출력 경로를 사용하세요.")
        for name in ("calibration.json", "door.json", "detections.jsonl"):
            if not (directory / name).is_file():
                raise ValueError("기존 합성 입력이 불완전합니다. 새 경로에서 다시 생성하세요.")
        return directory
    if any(directory.iterdir()):
        raise ValueError("합성 입력 디렉터리가 비어 있지 않습니다. 새 경로를 사용하세요.")
    write_json(directory / "calibration.json", rig().to_dict())
    write_json(directory / "door.json", door().to_dict())
    with (directory / "detections.jsonl").open("w", encoding="utf-8") as output:
        for pair in pairs(scenario, fps, noise_px):
            output.write(json.dumps({"timestamp_basis": "synthetic_known_time", "frames": [
                {"camera": frame.camera, "sequence": frame.sequence, "timestamp": frame.timestamp,
                 "detections": [{"bbox": d.bbox.tolist(), "score": d.score, "joints": d.joints.tolist()} for d in frame.detections]}
                for frame in (pair.a, pair.b)]}, allow_nan=False) + "\n")
    write_json(source_path, expected)
    return directory


def read_detection_pairs(path):
    with open(path, encoding="utf-8") as source:
        for number, line in enumerate(source, 1):
            try:
                data = json.loads(line)
                frames = []
                for record in data["frames"]:
                    frames.append(Frame(record["camera"], record["sequence"], record["timestamp"],
                                        detections=[Detection(**d) for d in record["detections"]],
                                        timestamp_basis=data.get("timestamp_basis", "recorded_unknown")))
                if len(frames) != 2 or frames[0].camera != "a" or frames[1].camera != "b":
                    raise ValueError("a/b 프레임 쌍이 필요합니다.")
                yield Pair(*frames)
            except (ValueError, KeyError, TypeError) as exc:
                raise ValueError(f"{path}:{number}: {exc}") from exc
