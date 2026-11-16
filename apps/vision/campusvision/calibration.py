from pathlib import Path

import cv2
import numpy as np

from .geometry import Camera, Rig
from .types import Door, unit, write_json


def calibrate(directory, columns, rows, square_m, output):
    if columns < 3 or rows < 3 or not 0 < square_m < 1:
        raise ValueError("내부 코너 수와 보드 칸 크기(m)를 확인하세요.")
    directory = Path(directory)
    obj = np.zeros((columns * rows, 3), np.float32)
    obj[:, :2] = np.mgrid[:columns, :rows].T.reshape(-1, 2) * square_m
    objects, lefts, rights, used = [], [], [], []
    size = None
    rejected = []
    for left in sorted(directory.glob("a_*.png")):
        right = directory / left.name.replace("a_", "b_", 1)
        images = [cv2.imread(str(p)) for p in (left, right)]
        if any(image is None for image in images):
            raise ValueError(f"{left}/{right}: 보정 이미지 쌍을 읽을 수 없습니다.")
        if images[0].shape != images[1].shape:
            raise ValueError("좌우 영상 크기가 다릅니다.")
        current_size = images[0].shape[1::-1]
        if size and size != current_size:
            raise ValueError("보정 샘플 해상도가 섞여 있습니다.")
        size = current_size
        corners = [cv2.findChessboardCornersSB(cv2.cvtColor(image, cv2.COLOR_BGR2GRAY), (columns, rows),
                                              flags=cv2.CALIB_CB_NORMALIZE_IMAGE) for image in images]
        if not all(result[0] for result in corners):
            rejected.append(left.name)
            continue
        objects.append(obj.copy())
        lefts.append(corners[0][1])
        rights.append(corners[1][1])
        used.append(left.name)
    if len(objects) < 12:
        raise ValueError(f"양쪽에서 코너가 보이는 보정 쌍이 최소 12개 필요합니다. 현재 {len(objects)}개")
    ra, ka, da, _, _ = cv2.calibrateCamera(objects, lefts, size, None, None)
    rb, kb, db, _, _ = cv2.calibrateCamera(objects, rights, size, None, None)
    rms, ka, da, kb, db, R, T, _, _ = cv2.stereoCalibrate(
        objects, lefts, rights, ka, da, kb, db, size, flags=cv2.CALIB_FIX_INTRINSIC,
        criteria=(cv2.TERM_CRITERIA_EPS + cv2.TERM_CRITERIA_MAX_ITER, 100, 1e-7))
    rig = Rig(Camera(ka, da.ravel(), np.eye(3), np.zeros(3), size),
              Camera(kb, db.ravel(), R, T.ravel(), size), validated=False)
    write_json(output, rig.to_dict())
    report = {"internal_rms_a": ra, "internal_rms_b": rb, "stereo_fit_rms": rms,
              "used": used, "rejected": rejected, "square_m": square_m,
              "held_out_metric_validation": "not_performed", "validated": False}
    write_json(Path(output).with_suffix(".report.json"), report)
    return report


def door_from_corners(rig, pixels_a, pixels_b, door_id="entrance", camera_a_side="outside"):
    """Same physical corners: bottom-left, bottom-right, top-right, top-left."""
    if np.asarray(pixels_a).shape != (4, 2) or np.asarray(pixels_b).shape != (4, 2):
        raise ValueError("양쪽 영상의 같은 물리 코너 4개가 필요합니다.")
    xyz, error, angles = rig.triangulate(pixels_a, pixels_b)
    if np.max(error) > 5 or np.min(angles) < 1:
        raise ValueError("문 코너 대응/삼각측량 품질을 확인하세요.")
    bottom, top = (xyz[0] + xyz[1]) / 2, (xyz[2] + xyz[3]) / 2
    width_axis = unit(xyz[1] - xyz[0])
    up = top - bottom
    up -= np.dot(up, width_axis) * width_axis
    height = np.linalg.norm(up)
    up = unit(up)
    normal = unit(np.cross(up, width_axis))
    camera_signed = np.dot(rig.a.center - bottom, normal)
    should_be_positive = camera_a_side == "inside"
    if (camera_signed > 0) != should_be_positive:
        normal, width_axis = -normal, -width_axis
    width = (np.linalg.norm(xyz[1] - xyz[0]) + np.linalg.norm(xyz[2] - xyz[3])) / 2
    if np.max(np.abs((xyz - bottom) @ normal)) > .05:
        raise ValueError("등록한 문 코너가 하나의 고정 평면에 있지 않습니다.")
    return Door(door_id, bottom, width_axis, normal, float(width), float(height), approved=True)


def pick_corners(image, name):
    points = []
    original = image.copy()
    window = f"{name}: same corners BL BR TR TL; Enter=accept, R=reset, Esc=cancel"
    def callback(event, x, y, flags, param):
        if event == cv2.EVENT_LBUTTONDOWN and len(points) < 4:
            points.append([x, y])
    cv2.namedWindow(window, cv2.WINDOW_NORMAL)
    cv2.setMouseCallback(window, callback)
    try:
        while True:
            view = original.copy()
            for index, point in enumerate(points):
                cv2.circle(view, tuple(point), 5, (30, 160, 60), -1)
                cv2.putText(view, str(index + 1), tuple(point), cv2.FONT_HERSHEY_SIMPLEX, .8, (0, 0, 220), 2)
            cv2.imshow(window, view)
            key = cv2.waitKey(30) & 0xff
            if key == 27:
                raise ValueError("문 등록을 취소했습니다.")
            if key in (10, 13) and len(points) == 4:
                return points
            if key == ord("r"):
                points.clear()
    finally:
        cv2.destroyWindow(window)
