from dataclasses import dataclass, field, asdict
import hashlib
import json
from pathlib import Path

import numpy as np


def finite(value, name):
    arr = np.asarray(value, dtype=float)
    if not np.isfinite(arr).all():
        raise ValueError(f"{name}: NaN 또는 무한대는 허용하지 않습니다.")
    return arr


def unit(value):
    arr = finite(value, "벡터")
    length = np.linalg.norm(arr)
    if length < 1e-9:
        raise ValueError("길이 0인 방향 벡터입니다.")
    return arr / length


def read_json(path):
    try:
        return json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as exc:
        raise ValueError(f"{path}: {exc}") from exc


def write_json(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False), encoding="utf-8")
    tmp.replace(path)


def fingerprint(value):
    raw = json.dumps(value, sort_keys=True, separators=(",", ":"), allow_nan=False)
    return hashlib.sha256(raw.encode()).hexdigest()


@dataclass
class Settings:
    max_pair_dt: float = 0.020
    pair_queue_size: int = 12
    joint_score: float = 0.5
    min_joints: int = 4
    epipolar_px: float = 3.0
    reprojection_px: float = 3.0
    min_ray_angle_deg: float = 1.0
    association_margin: float = 0.12
    max_world_distance: float = 0.65
    max_speed: float = 4.0
    max_gap: float = 0.15
    track_ttl: float = 0.5
    neutral_half_width: float = 0.15
    stable_seconds: float = 0.15
    stable_samples: int = 3
    processing_hz: float = 10.0

    def __post_init__(self):
        for key, val in asdict(self).items():
            finite(val, key)
            if val <= 0:
                raise ValueError(f"{key}: 양수여야 합니다.")
        for key in ("pair_queue_size", "min_joints", "stable_samples"):
            val = getattr(self, key)
            if isinstance(val, bool) or not isinstance(val, int):
                raise ValueError(f"{key}: 정수여야 합니다.")
        if self.min_joints > 17 or self.joint_score > 1 or self.track_ttl < self.max_gap:
            raise ValueError("관절/추적 설정 범위를 확인하세요.")

    @classmethod
    def load(cls, path=None):
        try:
            return cls(**read_json(path)) if path else cls()
        except TypeError as exc:
            raise ValueError(f"{path}: 알 수 없는 설정 필드 또는 잘못된 형식: {exc}") from exc


@dataclass
class Detection:
    bbox: np.ndarray
    score: float
    joints: np.ndarray
    local_id: int | None = None

    def __post_init__(self):
        self.bbox = finite(self.bbox, "박스")
        self.joints = finite(self.joints, "관절")
        finite(self.score, "검출 점수")
        if self.bbox.shape != (4,) or self.joints.shape != (17, 3):
            raise ValueError("박스는 4좌표, 관절은 COCO 17×(x,y,점수)여야 합니다.")
        if np.any(self.bbox[2:] <= self.bbox[:2]) or not 0 <= self.score <= 1:
            raise ValueError("잘못된 박스 또는 검출 점수입니다.")
        if np.any((self.joints[:, 2] < 0) | (self.joints[:, 2] > 1)):
            raise ValueError("관절 점수 범위는 0~1입니다.")


@dataclass
class Frame:
    camera: str
    sequence: int
    timestamp: float
    image: object = None
    detections: list[Detection] = field(default_factory=list)
    timestamp_basis: str = "host_monotonic_receive"
    received_at: float | None = None
    unconfirmed: list[Detection] = field(default_factory=list)

    def __post_init__(self):
        if self.camera not in ("a", "b") or isinstance(self.sequence, bool) or not isinstance(self.sequence, int) or self.sequence < 0:
            raise ValueError("카메라는 a/b, 순번은 0 이상이어야 합니다.")
        finite(self.timestamp, "프레임 시각")
        if self.received_at is None:
            self.received_at = self.timestamp
        finite(self.received_at, "수신 시각")


@dataclass
class Pair:
    a: Frame
    b: Frame

    @property
    def timestamp(self):
        return (self.a.timestamp + self.b.timestamp) / 2

    @property
    def delta(self):
        return abs(self.a.timestamp - self.b.timestamp)

    @property
    def key(self):
        return f"a{self.a.sequence}-b{self.b.sequence}"


@dataclass
class Door:
    door_id: str
    origin: np.ndarray
    width_axis: np.ndarray
    normal: np.ndarray
    width: float
    height: float
    approved: bool = False
    registration: dict = field(default_factory=dict)

    def __post_init__(self):
        if not isinstance(self.approved, bool):
            raise ValueError("문 승인 값은 JSON true/false여야 합니다.")
        if not isinstance(self.registration, dict):
            raise ValueError("문 등록 근거는 JSON 객체여야 합니다.")
        self.origin = finite(self.origin, "문 원점")
        self.width_axis = unit(self.width_axis)
        self.normal = unit(self.normal)
        if self.origin.shape != (3,) or self.width_axis.shape != (3,) or self.normal.shape != (3,):
            raise ValueError("문 좌표는 3차원이어야 합니다.")
        if abs(np.dot(self.width_axis, self.normal)) > 1e-5:
            raise ValueError("문 폭 방향과 법선은 직교해야 합니다.")
        finite([self.width, self.height], "문 크기")
        if not self.door_id or min(self.width, self.height) <= 0:
            raise ValueError("문 ID와 양수 치수가 필요합니다.")

    @property
    def up(self):
        return np.cross(self.width_axis, self.normal)

    def signed(self, point):
        return float(np.dot(np.asarray(point) - self.origin, self.normal))

    def contains(self, point):
        rel = np.asarray(point) - self.origin
        return abs(np.dot(rel, self.width_axis)) <= self.width / 2 and 0 <= np.dot(rel, self.up) <= self.height

    def intersection(self, a, b):
        sa, sb = self.signed(a), self.signed(b)
        if sa * sb > 0 or abs(sa - sb) < 1e-12:
            return None
        alpha = sa / (sa - sb)
        point = np.asarray(a) + alpha * (np.asarray(b) - a)
        return (point, alpha) if self.contains(point) else None

    def to_dict(self):
        result = {"door_id": self.door_id, "origin": self.origin.tolist(),
                "width_axis": self.width_axis.tolist(), "normal": self.normal.tolist(),
                "width": self.width, "height": self.height, "approved": self.approved}
        if self.registration:
            result["registration"] = self.registration
        return result

    @classmethod
    def load(cls, path):
        return cls(**read_json(path))
