"""Offline door proposals. Detection boxes are NEVER physical stereo corners."""
import hashlib
from datetime import datetime, timezone
from itertools import product
from pathlib import Path

import cv2
import numpy as np

from .calibration import door_from_corners
from .types import finite, read_json, write_json


MODEL_ID = "IDEA-Research/grounding-dino-tiny"
REVISION = "a2bb814dd30d776dcf7e30523b00659f4f141c71"
WEIGHT_SHA256 = "1a2412ef99bd74bcd3c2a246fa1e48581f8889a1300c9051974741314fc042f3"
PROMPT = "a door. a doorway. a door frame."


def file_sha(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(directory):
    try:
        from huggingface_hub import snapshot_download
    except ImportError as exc:
        raise RuntimeError("문 모델은 apps/vision/requirements-door.txt를 먼저 설치하세요.") from exc
    directory = Path(directory)
    snapshot_download(MODEL_ID, revision=REVISION, local_dir=str(directory),
                      allow_patterns=["*.json", "vocab.txt", "model.safetensors", "README.md"])
    if file_sha(directory / "model.safetensors") != WEIGHT_SHA256:
        raise ValueError("Grounding DINO 가중치 SHA-256이 다릅니다.")
    files = {p.name: file_sha(p) for p in directory.iterdir() if p.is_file() and p.name != "manifest.json"}
    manifest = {"model_id": MODEL_ID, "revision": REVISION, "files": files,
                "downloaded_at": datetime.now(timezone.utc).isoformat(),
                "checkpoint_conditions": "unverified_checkpoint", "purpose": "offline_door_proposal"}
    write_json(directory / "manifest.json", manifest)
    return manifest


class GroundingDoorDetector:
    def __init__(self, directory, threshold=.3, text_threshold=.25):
        if not 0 < threshold <= 1 or not 0 < text_threshold <= 1:
            raise ValueError("문 검출 임계값은 0 초과 1 이하여야 합니다.")
        directory = Path(directory)
        self.manifest = read_json(directory / "manifest.json")
        if self.manifest.get("revision") != REVISION or self.manifest.get("model_id") != MODEL_ID:
            raise ValueError("고정한 문 모델 리비전이 아닙니다.")
        if file_sha(directory / "model.safetensors") != WEIGHT_SHA256:
            raise ValueError("문 모델 가중치 해시가 다릅니다.")
        for name, digest in self.manifest["files"].items():
            if Path(name).name != name or file_sha(directory / name) != digest:
                raise ValueError("문 모델 설정/토크나이저 해시가 다릅니다.")
        try:
            import torch
            from transformers import AutoProcessor, AutoModelForZeroShotObjectDetection
        except ImportError as exc:
            raise RuntimeError("apps/vision/requirements-door.txt를 설치하세요.") from exc
        torch.set_num_threads(2)
        self.torch = torch
        self.processor = AutoProcessor.from_pretrained(str(directory), local_files_only=True, use_fast=False)
        self.model = AutoModelForZeroShotObjectDetection.from_pretrained(
            str(directory), local_files_only=True, use_safetensors=True).to("cpu").eval()
        self.threshold, self.text_threshold = threshold, text_threshold

    def detect(self, image):
        from PIL import Image
        rgb = Image.fromarray(cv2.cvtColor(image, cv2.COLOR_BGR2RGB))
        inputs = self.processor(images=rgb, text=PROMPT, return_tensors="pt")
        with self.torch.inference_mode():
            outputs = self.model(**inputs)
        result = self.processor.post_process_grounded_object_detection(
            outputs, inputs.input_ids, threshold=self.threshold, text_threshold=self.text_threshold,
            target_sizes=[rgb.size[::-1]])[0]
        labels = result.get("text_labels", result.get("labels", []))
        return [{"bbox": box.tolist(), "score": float(score), "label": str(label)}
                for box, score, label in zip(result["boxes"], result["scores"], labels)]


def quadrilaterals(image, detections):
    """Find image-supported convex contours within semantic boxes, not box corners."""
    height, width = image.shape[:2]
    edges = cv2.Canny(cv2.cvtColor(image, cv2.COLOR_BGR2GRAY), 50, 150)
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    found = []
    for detection in sorted(detections, key=lambda d: d["score"], reverse=True)[:10]:
        box = finite(detection["bbox"], "문 후보 박스").reshape(4)
        x1, y1, x2, y2 = box
        if x2 <= x1 or y2 <= y1:
            continue
        margin = .12 * max(x2 - x1, y2 - y1)
        candidates = []
        for contour in contours:
            area = abs(cv2.contourArea(contour))
            if area < max(200, (x2-x1)*(y2-y1)*.2):
                continue
            approx = cv2.approxPolyDP(contour, .015 * cv2.arcLength(contour, True), True)
            if len(approx) != 4 or not cv2.isContourConvex(approx):
                continue
            points = approx.reshape(4, 2).astype(float)
            if (np.any(points[:, 0] < max(1, x1-margin)) or np.any(points[:, 0] > min(width-2, x2+margin))
                    or np.any(points[:, 1] < max(1, y1-margin)) or np.any(points[:, 1] > min(height-2, y2+margin))):
                continue
            # No rolled/sideways camera assumption is hidden: this is a restricted upright-door proposal.
            top = points[np.argsort(points[:, 1])[:2]]
            bottom = points[np.argsort(points[:, 1])[2:]]
            top, bottom = top[np.argsort(top[:, 0])], bottom[np.argsort(bottom[:, 0])]
            ordered = np.array([bottom[0], bottom[1], top[1], top[0]])
            if np.min(np.linalg.norm(np.roll(ordered, -1, axis=0)-ordered, axis=1)) < 15:
                continue
            if any(np.max(np.linalg.norm(ordered-old["corners"], axis=1)) < 6 for old in found + candidates):
                continue
            candidates.append({"corners": ordered, "score": float(detection["score"]),
                               "label": detection["label"], "area": area})
        found.extend(sorted(candidates, key=lambda c: c["area"], reverse=True)[:4])
    return found[:12]


def match_doors(rig, left, right):
    proposals = []
    for a, b in product(left, right):
        try:
            pa, pb = a["corners"], b["corners"]
            if np.max(rig.epipolar(pa, pb)) > 3:
                continue
            xyz, error, angles = rig.triangulate(pa, pb)
            edges = np.roll(xyz, -1, axis=0) - xyz
            lengths = np.linalg.norm(edges, axis=1)
            unit = edges / lengths[:, None]
            # Reject sheared/nonrectangular panels and inconsistent opposite edges.
            if (np.max(np.abs(np.sum(unit*np.roll(unit, -1, axis=0), axis=1))) > .15
                    or np.dot(unit[0], unit[2]) > -.98 or np.dot(unit[1], unit[3]) > -.98):
                continue
            door = door_from_corners(rig, pa, pb)
            if not .5 <= door.width <= 4 or not 1.5 <= door.height <= 4:
                continue
            if any(np.linalg.norm(door.origin-np.asarray(p["origin"])) < .08
                   and abs(door.width-p["width"]) < .08 and abs(door.height-p["height"]) < .08 for p in proposals):
                continue
            proposals.append({"a": pa.tolist(), "b": pb.tolist(), "origin": door.origin.tolist(),
                              "width": door.width, "height": door.height,
                              "reprojection_max_px": float(np.max(error)), "min_ray_angle_deg": float(np.min(angles)),
                              "score": min(a["score"], b["score"]), "approved": False})
        except (ValueError, FloatingPointError):
            continue
    proposals.sort(key=lambda p: (-p["score"], p["reprojection_max_px"]))
    for index, proposal in enumerate(proposals):
        proposal["id"] = index
    return proposals


def propose(images, rig, detector):
    for image, camera in zip(images, (rig.a, rig.b)):
        if image is None or tuple(image.shape[1::-1]) != tuple(camera.size):
            raise ValueError("문 이미지 크기와 보정 해상도가 다릅니다.")
    detections = [detector.detect(image) for image in images]
    quads = [quadrilaterals(image, boxes) for image, boxes in zip(images, detections)]
    proposals = match_doors(rig, *quads)
    return {"schema": 1, "calibration": rig.to_dict(), "calibration_id": rig.id,
            "model": detector.manifest, "prompt": PROMPT, "detections": detections, "candidates": proposals,
            "approved": False, "status": "review_required" if proposals else "no_valid_geometry",
            "note": "문짝/창/고정 문틀 의미와 물리 코너 대응은 운영자가 확인해야 합니다."}


def approve(report, candidate_id, camera_a_side, door_id):
    from .geometry import Rig, Camera
    data = report["calibration"]
    rig = Rig(Camera(**data["a"]), Camera(**data["b"]), data["validated"])
    if rig.id != report["calibration_id"] or camera_a_side not in ("inside", "outside"):
        raise ValueError("보정 식별자 또는 카메라 실내외 방향을 확인하세요.")
    candidates = [p for p in report["candidates"] if p["id"] == candidate_id]
    if len(candidates) != 1:
        raise ValueError("고유한 유효 문 후보 번호가 필요합니다.")
    p = candidates[0]
    check = match_doors(rig, [{"corners": np.asarray(p["a"]), "score": 1}],
                        [{"corners": np.asarray(p["b"]), "score": 1}])
    if not check:
        raise ValueError("승인하려는 후보가 기하 검사를 통과하지 못했습니다.")
    return door_from_corners(rig, p["a"], p["b"], door_id, camera_a_side)


def overlays(images, report, directory):
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    for name, image, detections in zip(("a", "b"), images, report["detections"]):
        view = image.copy()
        for detection in detections:
            x1, y1, x2, y2 = np.round(detection["bbox"]).astype(int)
            cv2.rectangle(view, (x1, y1), (x2, y2), (170, 120, 20), 1)
        for candidate in report["candidates"]:
            points = np.round(candidate[name]).astype(np.int32)
            cv2.polylines(view, [points], True, (30, 170, 50), 2)
            for index, point in enumerate(points):
                cv2.putText(view, f"{candidate['id']}:{index+1}", tuple(point), cv2.FONT_HERSHEY_SIMPLEX, .65, (0, 0, 200), 2)
        if not cv2.imwrite(str(directory / f"door-{name}.png"), view):
            raise OSError("문 후보 미리보기 저장에 실패했습니다.")
