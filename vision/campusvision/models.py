import hashlib
from pathlib import Path
import urllib.request
import zipfile
from datetime import datetime, timezone

import cv2
import numpy as np

from .types import Detection, finite, read_json, write_json


ASSETS = {
    "yolox_tiny": {"url": "https://download.openmmlab.com/mmpose/v1/projects/rtmposev1/onnx_sdk/yolox_tiny_8xb8-300e_humanart-6f3252f9.zip", "input_size": [416, 416]},
    "rtmpose_s": {"url": "https://download.openmmlab.com/mmpose/v1/projects/rtmposev1/onnx_sdk/rtmpose-s_simcc-body7_pt-body7_420e-256x192-acd4a1ef_20230504.zip", "input_size": [192, 256]},
}
EXPECTED_HASHES = {
    "yolox_tiny": ("36e09ca555916253fa1b5d51bec01e48e98e1f0af966c51ce3e844d8c8fc4cfc",
                   "ceb11c07298f95c50d7c5abeb906d03340c85f23aa79e3e66966e7fb6c307250"),
    "rtmpose_s": ("7673922e531014906ca4f0f239b7e233b740146a10b632deaa2a28d45470d802",
                  "9aeb635b83f86aea45cf45d85798f7eba1a162de8e0d721c44e54fe5eebaf47d"),
}


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def download_models(directory):
    directory = Path(directory).resolve()
    directory.mkdir(parents=True, exist_ok=True)
    manifest = {"schema": 1, "downloaded_at": datetime.now(timezone.utc).isoformat(), "models": {}}
    for name, asset in ASSETS.items():
        archive = directory / (name + ".zip")
        if not archive.exists():
            tmp = archive.with_suffix(".partial")
            request = urllib.request.Request(asset["url"], headers={"User-Agent": "CampusFlow-vision/0.1"})
            with urllib.request.urlopen(request, timeout=90) as source, tmp.open("wb") as target:
                total = 0
                while block := source.read(1024 * 1024):
                    total += len(block)
                    if total > 250 * 1024 * 1024:
                        raise ValueError("모델 아카이브가 허용 크기를 넘었습니다.")
                    target.write(block)
            tmp.replace(archive)
        if sha256(archive) != EXPECTED_HASHES[name][0]:
            raise ValueError(f"{archive}: 고정한 배포 파일 해시와 다릅니다. 임의로 덮어쓰지 않습니다.")
        # Never extract arbitrary archive paths, symlinks, or executables.
        with zipfile.ZipFile(archive) as zf:
            candidates = [entry for entry in zf.infolist() if entry.filename.endswith(".onnx")]
            if len(candidates) != 1 or candidates[0].file_size > 250 * 1024 * 1024:
                raise ValueError(f"{archive}: ONNX 파일을 하나로 식별할 수 없습니다.")
            path = directory / (name + ".onnx")
            with zf.open(candidates[0]) as source, path.open("wb") as target:
                while block := source.read(1024 * 1024):
                    target.write(block)
        if sha256(path) != EXPECTED_HASHES[name][1]:
            raise ValueError(f"{path}: ONNX 기준 해시 불일치")
        manifest["models"][name] = {**asset, "file": path.name, "sha256": sha256(path),
                                     "archive_sha256": sha256(archive), "bytes": path.stat().st_size,
                                     "license_status": "unverified_checkpoint",
                                     "code_license_source": "https://github.com/open-mmlab/mmpose/blob/main/LICENSE",
                                     "coordinate_order": "COCO17_original_image_xy_score"}
    write_json(directory / "manifest.json", manifest)
    return manifest


def verified_paths(directory):
    directory = Path(directory).resolve()
    manifest = read_json(directory / "manifest.json")
    if manifest.get("schema") != 1 or set(manifest.get("models", {})) != set(ASSETS):
        raise ValueError("모델 manifest 스키마/모델 목록이 다릅니다.")
    paths = {}
    for name, info in manifest["models"].items():
        path = (directory / info["file"]).resolve()
        if directory not in path.parents or info["sha256"] != EXPECTED_HASHES[name][1] or sha256(path) != info["sha256"]:
            raise ValueError(f"{name}: 모델 경로 또는 해시 불일치")
        paths[name] = path
    return paths, manifest


class PoseDetector:
    """RTMLib preprocessing/pose; YOLOX adapter retains true detector confidence."""

    def __init__(self, directory, threads=2, score_threshold=0.1):
        from rtmlib import RTMPose, YOLOX
        self.paths, self.manifest = verified_paths(directory)
        self.threshold = score_threshold
        self.detector = YOLOX(str(self.paths["yolox_tiny"]), model_input_size=(416, 416),
                              backend="onnxruntime", device="cpu")
        self.pose = RTMPose(str(self.paths["rtmpose_s"]), model_input_size=(192, 256),
                            to_openpose=False, backend="onnxruntime", device="cpu")
        import onnxruntime as ort
        options = ort.SessionOptions()
        options.intra_op_num_threads = max(1, int(threads))
        options.inter_op_num_threads = 1
        for tool in (self.detector, self.pose):
            tool.session = ort.InferenceSession(tool.onnx_model, sess_options=options, providers=["CPUExecutionProvider"])

    @staticmethod
    def decode(outputs, size, ratio, threshold):
        arr = np.asarray(outputs[0]).copy()
        if arr.ndim != 3:
            raise ValueError(f"지원하지 않는 YOLOX 출력: {arr.shape}")
        if arr.shape[-1] == 5:
            boxes, scores = arr[0, :, :4] / ratio, arr[0, :, 4]
        elif arr.shape[-1] > 5:
            grids, strides = [], []
            for stride in (8, 16, 32):
                yy, xx = np.mgrid[:size[0] // stride, :size[1] // stride]
                grids.append(np.stack([xx, yy], axis=-1).reshape(-1, 2))
                strides.append(np.full((xx.size, 1), stride))
            grid, stride = np.concatenate(grids), np.concatenate(strides)
            if len(grid) != arr.shape[1]:
                raise ValueError("YOLOX 앵커 크기가 모델 입력과 다릅니다.")
            center = (arr[0, :, :2] + grid) * stride
            wh = np.exp(np.clip(arr[0, :, 2:4], -20, 20)) * stride
            boxes = np.column_stack([center - wh / 2, center + wh / 2]) / ratio
            scores = arr[0, :, 4] * arr[0, :, 5]  # Human/person class, not pose confidence.
        else:
            raise ValueError("YOLOX 출력 계약을 확인하세요.")
        valid = np.isfinite(boxes).all(axis=1) & np.isfinite(scores) & (scores >= threshold)
        boxes, scores = boxes[valid], scores[valid]
        if not len(boxes):
            return np.empty((0, 4)), np.empty(0)
        xywh = boxes.copy()
        xywh[:, 2:] -= xywh[:, :2]
        keep = np.asarray(cv2.dnn.NMSBoxes(xywh.tolist(), scores.tolist(), threshold, 0.45)).reshape(-1)
        return boxes[keep], scores[keep]

    def __call__(self, image):
        return self.estimate_pose(image, self.detect(image))

    def detect(self, image):
        if image is None or image.ndim != 3:
            raise ValueError("BGR 영상 프레임이 필요합니다.")
        processed, ratio = self.detector.preprocess(image)
        outputs = self.detector.inference(processed)
        boxes, confidences = self.decode(outputs, (416, 416), ratio, self.threshold)
        if not len(boxes):
            return []  # RTMPose's empty-box API would otherwise infer the entire image.
        height, width = image.shape[:2]
        boxes[:, [0, 2]] = boxes[:, [0, 2]].clip(0, width - 1)
        boxes[:, [1, 3]] = boxes[:, [1, 3]].clip(0, height - 1)
        valid = np.all(boxes[:, 2:] > boxes[:, :2], axis=1)
        boxes, confidences = boxes[valid], confidences[valid]
        if not len(boxes):
            return []
        return [Detection(box, float(np.clip(conf, 0, 1)), np.zeros((17, 3)))
                for box, conf in zip(boxes, confidences)]

    def estimate_pose(self, image, detections):
        if not detections:
            return []
        boxes = np.array([d.bbox for d in detections])
        points, scores = self.pose(image, bboxes=boxes.tolist())
        finite(points, "모델 관절 좌표")
        finite(scores, "모델 관절 점수")
        if points.shape[:2] != (len(boxes), 17) or scores.shape != (len(boxes), 17):
            raise ValueError("RTMPose COCO 17관절 계약 불일치")
        for detection, point, score in zip(detections, points, scores):
            detection.joints = np.column_stack([point, np.clip(score, 0, 1)])
        return detections


class LocalTracker:
    def __init__(self, fps=10):
        import supervision as sv
        self.sv = sv
        self.unconfirmed = []
        self.tracker = sv.ByteTrack(track_activation_threshold=0.25, lost_track_buffer=5,
                                    minimum_matching_threshold=0.8, frame_rate=fps,
                                    minimum_consecutive_frames=1)

    def update(self, detections):
        sv = self.sv
        if detections:
            data = sv.Detections(xyxy=np.array([d.bbox for d in detections]),
                                 confidence=np.array([d.score for d in detections]),
                                 class_id=np.zeros(len(detections), dtype=int),
                                 data={"source_index": np.arange(len(detections))})
        else:
            data = sv.Detections.empty()
        tracked = self.tracker.update_with_detections(data)
        result = []
        matched = set()
        if tracked.tracker_id is not None:
            for index, local_id in zip(tracked.data.get("source_index", []), tracked.tracker_id):
                detection = detections[int(index)]
                detection.local_id = int(local_id)
                result.append(detection)
                matched.add(int(index))
        self.unconfirmed = [detection for index, detection in enumerate(detections) if index not in matched]
        return result
