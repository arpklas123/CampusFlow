from dataclasses import dataclass

import cv2
import numpy as np

from .types import finite, fingerprint, read_json


@dataclass
class Camera:
    K: np.ndarray
    distortion: np.ndarray
    R: np.ndarray
    t: np.ndarray
    size: tuple

    def __post_init__(self):
        self.K = finite(self.K, "내부 행렬").reshape(3, 3)
        self.distortion = finite(self.distortion, "왜곡").reshape(-1)
        self.R = finite(self.R, "회전").reshape(3, 3)
        self.t = finite(self.t, "이동").reshape(3)
        if not np.allclose(self.R @ self.R.T, np.eye(3), atol=1e-5) or np.linalg.det(self.R) < 0.99:
            raise ValueError("올바른 회전 행렬이 아닙니다.")
        if len(self.size) != 2 or min(self.size) <= 0 or min(self.K[0, 0], self.K[1, 1]) <= 0:
            raise ValueError("카메라 크기/초점 설정을 확인하세요.")

    @property
    def center(self):
        return -self.R.T @ self.t

    @property
    def projection(self):
        return np.column_stack([self.R, self.t])

    def normalized(self, pixels):
        return cv2.undistortPoints(np.asarray(pixels, float).reshape(-1, 1, 2), self.K, self.distortion).reshape(-1, 2)

    def project(self, world):
        rvec = cv2.Rodrigues(self.R)[0]
        return cv2.projectPoints(np.asarray(world, float).reshape(-1, 3), rvec, self.t, self.K, self.distortion)[0].reshape(-1, 2)

    def to_dict(self):
        return {"K": self.K.tolist(), "distortion": self.distortion.tolist(),
                "R": self.R.tolist(), "t": self.t.tolist(), "size": list(self.size)}


class Rig:
    def __init__(self, a, b, validated=False):
        if not isinstance(validated, bool):
            raise ValueError("보정 검증 값은 JSON true/false여야 합니다.")
        self.a, self.b, self.validated = a, b, validated
        if np.linalg.norm(a.center - b.center) < 0.01:
            raise ValueError("기선이 없거나 너무 작은 보정입니다.")
        relative_R = b.R @ a.R.T
        relative_t = b.t - relative_R @ a.t
        x, y, z = relative_t
        self.E = np.array([[0, -z, y], [z, 0, -x], [-y, x, 0]]) @ relative_R
        self.id = fingerprint(self.to_dict())[:16]

    def to_dict(self):
        return {"schema": 1, "unit": "m", "validated": self.validated,
                "a": self.a.to_dict(), "b": self.b.to_dict()}

    @classmethod
    def load(cls, path):
        data = read_json(path)
        if data.get("schema") != 1 or data.get("unit") != "m":
            raise ValueError("보정 스키마/길이 단위는 schema=1, m여야 합니다.")
        return cls(Camera(**data["a"]), Camera(**data["b"]), data.get("validated", False))

    def epipolar(self, pa, pb):
        a, b = self.a.normalized(pa), self.b.normalized(pb)
        ah, bh = np.column_stack([a, np.ones(len(a))]), np.column_stack([b, np.ones(len(b))])
        ea, etb = ah @ self.E.T, bh @ self.E
        numerator = np.abs(np.sum(bh * ea, axis=1))
        denominator = np.sqrt(ea[:, 0] ** 2 + ea[:, 1] ** 2 + etb[:, 0] ** 2 + etb[:, 1] ** 2)
        focal = min(self.a.K[0, 0], self.a.K[1, 1], self.b.K[0, 0], self.b.K[1, 1])
        return numerator / np.maximum(denominator, 1e-12) * focal

    def triangulate(self, pa, pb):
        pa, pb = np.asarray(pa, float).reshape(-1, 2), np.asarray(pb, float).reshape(-1, 2)
        points = cv2.triangulatePoints(self.a.projection, self.b.projection,
                                      self.a.normalized(pa).T, self.b.normalized(pb).T)
        if np.any(np.abs(points[3]) < 1e-10):
            raise ValueError("삼각측량 점이 무한대에 있습니다.")
        xyz = (points[:3] / points[3]).T
        finite(xyz, "복원 좌표")
        for cam in (self.a, self.b):
            if np.any((xyz @ cam.R.T + cam.t)[:, 2] <= 0):
                raise ValueError("카메라 뒤쪽의 점입니다.")
        error = np.maximum(np.linalg.norm(self.a.project(xyz) - pa, axis=1),
                           np.linalg.norm(self.b.project(xyz) - pb, axis=1))
        va, vb = xyz - self.a.center, xyz - self.b.center
        cosine = np.sum(va * vb, axis=1) / (np.linalg.norm(va, axis=1) * np.linalg.norm(vb, axis=1))
        angles = np.rad2deg(np.arccos(np.clip(cosine, -1, 1)))
        return xyz, error, angles
