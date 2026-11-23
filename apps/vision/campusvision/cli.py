import argparse
import hashlib
from dataclasses import asdict
import importlib.metadata
import json
from pathlib import Path
import platform
import sys
import time
import uuid

import cv2
import numpy as np

from . import __version__
from .types import Door, Settings, read_json, write_json


ROOT = Path(__file__).resolve().parents[1]


def emit(value):
    print(json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False))


def doctor(args):
    import onnxruntime as ort
    emit({"version": __version__, "python": platform.python_version(), "platform": platform.platform(),
          "machine": platform.machine(), "opencv": cv2.__version__, "providers": ort.get_available_providers(),
          "packages": {name: importlib.metadata.version(name) for name in ("numpy", "scipy", "onnxruntime", "rtmlib", "supervision")},
          "camera_test": "not_opened", "pi_performance": "not_measured"})


def test_command(args):
    import unittest
    suite = unittest.defaultTestLoader.discover(str(ROOT / "tests"))
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    return 0 if result.wasSuccessful() else 1


def models(args):
    from .models import download_models, verified_paths, PoseDetector
    if args.action == "download":
        emit(download_models(args.directory))
    elif args.action == "verify":
        _, manifest = verified_paths(args.directory)
        emit(manifest)
    else:
        model = PoseDetector(args.directory)
        # Generated input tests inference and output contracts, not human detection accuracy.
        image = np.full((720, 1280, 3), 128, np.uint8)
        start = time.perf_counter()
        found = model(image)
        pose_points, pose_scores = model.pose(image, [[200, 50, 900, 700]])
        assert pose_points.shape == (1, 17, 2) and pose_scores.shape == (1, 17)
        emit({"model_sha_verified": True, "generated_image_detections": len(found),
              "pose_shape": list(pose_points.shape), "elapsed_seconds": time.perf_counter() - start,
              "accuracy_test": False, "pi_benchmark": False})


def run_pairs(pairs, rig, door, settings, output, session_id, initial, experimental,
              timing_quality, detector=None, preview=False, use_tracker=True, max_pairs=None, recording=None,
              live_source=False, source_id=None):
    from .models import LocalTracker
    from .pipeline import Pipeline
    from .preview import Preview
    from .storage import Store
    from .logging import DiagnosticLog
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    session_id = session_id or uuid.uuid4().hex
    digest = hashlib.sha256()
    for path in sorted(Path(__file__).parent.glob("*.py")):
        digest.update(path.name.encode())
        digest.update(path.read_bytes())
    metadata = {"code_version": __version__, "code_sha256": digest.hexdigest(), "settings": asdict(settings), "calibration": rig.to_dict(),
                "door": door.to_dict(), "experimental": experimental, "timing_quality": timing_quality,
                "models": detector.manifest if detector else "synthetic_projected_joints"}
    metadata["source_id"] = source_id
    if detector and not experimental:
        if any(info.get("license_status") != "verified" for info in detector.manifest["models"].values()):
            raise ValueError("실제 체크포인트 사용 조건 확인 전에는 --experimental 시험만 가능합니다.")
    trackers = {name: LocalTracker(round(settings.processing_hz)) for name in ("a", "b")} if use_tracker else None
    display = Preview(rig, door) if preview else None
    started = time.perf_counter()
    processed = 0
    with Store(output / "measurement.sqlite3", session_id, metadata, initial) as store:
        if live_source and store.summary()["last_time"] is not None:
            raise ValueError("종료된 라이브 세션 ID는 재사용하지 않습니다. 새 세션에서 초기 인원을 다시 확인하세요.")
        write_json(output / "session.json", {"session_id": session_id, **metadata, "initial_occupancy": initial})
        pipeline = Pipeline(rig, door, settings, store, timing_quality, experimental)
        log_path = output / f"diagnostics-{session_id}.jsonl"
        last_selected = None
        try:
            with DiagnosticLog(log_path) as log:
                for pair in pairs:
                    # Subsample by capture time, not inference completion time. Never rewrite time gaps.
                    if last_selected is not None and pair.timestamp - last_selected + 1e-9 < 1 / settings.processing_hz:
                        continue
                    last_selected = pair.timestamp
                    if recording:
                        recording.write(pair)
                    for frame, cam in ((pair.a, rig.a), (pair.b, rig.b)):
                        if display and frame.image is None:
                            frame.image = np.full((cam.size[1], cam.size[0], 3), 245, np.uint8)
                        if frame.image is not None and tuple(frame.image.shape[1::-1]) != tuple(cam.size):
                            raise ValueError("현재 카메라 해상도가 보정 해상도와 다릅니다. 같은 모드로 다시 보정하세요.")
                        if detector:
                            frame.detections = detector.detect(frame.image)
                        if trackers:
                            frame.detections = trackers[frame.camera].update(frame.detections)
                            frame.unconfirmed = list(trackers[frame.camera].unconfirmed)
                        if detector:
                            frame.detections = detector.estimate_pose(frame.image, frame.detections)
                    result = pipeline.process(pair)
                    result["pair_id"], result["pair_dt_ms"] = pair.key, pair.delta * 1000
                    result["frame_times"] = {frame.camera: {"sequence": frame.sequence,
                        "received_at": frame.received_at, "paired_timestamp": frame.timestamp,
                        "timestamp_basis": frame.timestamp_basis} for frame in (pair.a, pair.b)}
                    result["observations2d"] = {frame.camera: [
                        {"bbox": d.bbox.tolist(), "score": d.score, "joints": d.joints.tolist(), "local_id": d.local_id}
                        for d in frame.detections] for frame in (pair.a, pair.b)}
                    result["unconfirmed2d"] = {frame.camera: [
                        {"bbox": d.bbox.tolist(), "score": d.score} for d in frame.unconfirmed]
                        for frame in (pair.a, pair.b)}
                    log.write(result)
                    processed += 1
                    if display and display.show(pair, result) in (27, ord("q")):
                        break
                    if max_pairs and processed >= max_pairs:
                        break
        except KeyboardInterrupt:
            pipeline.interrupt(pipeline.last_time or 0, "operator_interrupt")
        except Exception:
            pipeline.interrupt(pipeline.last_time or 0, "runtime_failure")
            store.export(output)
            raise
        finally:
            if display:
                display.close()
        if any(state.crossing for state in pipeline.counter.states.values()):
            pipeline.interrupt(pipeline.last_time or 0, "end_with_pending_crossing")
        store.export(output)
        summary = store.summary()
        elapsed = time.perf_counter() - started
        summary.update({"processed_pairs": processed, "wall_seconds": elapsed,
                        "pairs_per_second": processed / elapsed if elapsed else 0,
                        "core_processing_p95_ms": float(np.percentile(pipeline.latencies, 95) * 1000) if pipeline.latencies else None,
                        "end_to_end_latency_measured": False,
                        "experimental": experimental, "timing_quality": timing_quality,
                        "note": "합성 입력 속도는 Pi/실제 모델 속도가 아닙니다." if detector is None else "현장 정확도는 정답 영상과 별도 평가해야 합니다."})
        write_json(output / "report.json", summary)
        return summary


def simulate(args):
    from .synthetic import generate, read_detection_pairs, SCENARIOS, rig, door
    from .models import sha256
    names = SCENARIOS if args.all else [args.scenario]
    results = []
    for name in names:
        directory = Path(args.output) / name
        source = generate(directory / "input", name, args.fps, args.noise)
        settings = Settings.load(args.config)
        settings.processing_hz = args.fps
        result = run_pairs(read_detection_pairs(source / "detections.jsonl"), rig(), door(), settings,
                           directory / "result", args.session or ("synthetic-" + name), args.initial,
                           False, "verified_synthetic", use_tracker=True,
                           source_id=sha256(source / "detections.jsonl"))
        results.append({"scenario": name, **result})
    write_json(Path(args.output) / "suite-report.json", results)
    emit(results)


def replay(args):
    from .capture import recorded_pairs, recording_source_id
    from .geometry import Rig
    from .models import PoseDetector, sha256
    from .synthetic import read_detection_pairs
    directory = Path(args.input)
    synthetic = (directory / "detections.jsonl").exists()
    rig = Rig.load(args.calibration or directory / "calibration.json")
    door = Door.load(args.door or directory / "door.json")
    source = read_detection_pairs(directory / "detections.jsonl") if synthetic else recorded_pairs(directory)
    detector = None if synthetic else PoseDetector(args.models)
    timing = "verified_synthetic" if synthetic else (read_json(args.timing)["quality"] if args.timing else "unverified")
    if synthetic and not read_json(directory / "source.json").get("synthetic"):
        raise ValueError("합성 데이터 출처 표기가 필요합니다.")
    result = run_pairs(source, rig, door, Settings.load(args.config), args.output,
                       args.session, args.initial, args.experimental, timing, detector,
                       args.preview, max_pairs=args.max_pairs,
                       source_id=sha256(directory / "detections.jsonl") if synthetic else recording_source_id(directory))
    emit(result)


def live(args):
    from .capture import StereoCapture, Recorder
    from .geometry import Rig
    from .models import PoseDetector
    rig, door = Rig.load(args.calibration), Door.load(args.door)
    timing = read_json(args.timing) if args.timing else None
    detector = PoseDetector(args.models)
    settings = Settings.load(args.config)
    recorder = Recorder(Path(args.output) / "recording", settings.processing_hz) if args.record else None
    try:
        with StereoCapture(args.left, args.right, args.width, args.height, args.fps,
                           settings.max_pair_dt, timing, args.backend,
                           focus={"a": args.focus_a, "b": args.focus_b}, pair_capacity=settings.pair_queue_size) as capture:
            write_json(Path(args.output) / "capture.json", {"cameras": capture.cameras, "timing": capture.timing})
            emit(run_pairs(capture.pairs(), rig, door, settings, args.output, args.session, args.initial,
                           args.experimental, capture.timing["quality"], detector, args.preview,
                           max_pairs=args.max_pairs, recording=recorder, live_source=True))
    finally:
        if recorder:
            recorder.close()


def capture(args):
    from .capture import StereoCapture, Recorder
    from .preview import Preview
    timing = read_json(args.timing) if args.timing else None
    directory = Path(args.output)
    directory.mkdir(parents=True, exist_ok=True)
    display = Preview() if args.preview else None
    recorder = None if args.board else Recorder(directory, args.fps)
    saved, first, last_save = 0, None, -1e9
    try:
        with StereoCapture(args.left, args.right, args.width, args.height, args.fps,
                           timing=timing, backend=args.backend,
                           focus={"a": args.focus_a, "b": args.focus_b}) as device:
            write_json(directory / "capture.json", {"cameras": device.cameras, "timing": device.timing,
                                                     "board_static_required": args.board})
            for pair in device.pairs():
                first = pair.timestamp if first is None else first
                key = display.show(pair) if display else -1
                if key in (27, ord("q")):
                    break
                if args.board:
                    if key == ord("s") or (not display and pair.timestamp - last_save >= 2):
                        for frame in (pair.a, pair.b):
                            target = directory / f"{frame.camera}_{saved:04d}.png"
                            if target.exists() or not cv2.imwrite(str(target), frame.image):
                                raise ValueError("보정 이미지 경로가 중복되거나 저장에 실패했습니다.")
                        saved += 1
                        last_save = pair.timestamp
                        print(f"보정 쌍 {saved}개 저장", flush=True)
                else:
                    recorder.write(pair)
                if pair.timestamp - first >= args.seconds:
                    break
            write_json(directory / "capture-report.json", {"saved_board_pairs": saved,
                       "queue_drops": device.dropped, "pairing_drops": list(device.pairer.drops),
                       "pairing_drop_total": device.pairer.drop_total,
                       "timestamp_basis": "host_monotonic_receive", "exposure_sync_verified": False})
    finally:
        if recorder:
            recorder.close()
        if display:
            display.close()


def register_door(args):
    from .calibration import door_from_corners, pick_corners
    from .geometry import Rig
    rig = Rig.load(args.calibration)
    if args.corners:
        data = read_json(args.corners)
        a, b = data["a"], data["b"]
    else:
        if not args.image_a or not args.image_b:
            raise ValueError("--corners 또는 --image-a/--image-b가 필요합니다.")
        images = [cv2.imread(path) for path in (args.image_a, args.image_b)]
        if any(image is None for image in images):
            raise ValueError("문 등록 이미지를 읽을 수 없습니다.")
        if any(tuple(image.shape[1::-1]) != tuple(cam.size) for image, cam in zip(images, (rig.a, rig.b))):
            raise ValueError("문 이미지와 보정 해상도가 다릅니다.")
        a, b = [pick_corners(image, name) for image, name in zip(images, ("A", "B"))]
    if not args.approve:
        raise ValueError("같은 고정 문틀 4점과 실내외 방향을 확인한 후 --approve를 지정하세요.")
    door = door_from_corners(rig, a, b, args.door_id, args.camera_a_side)
    write_json(args.output, door.to_dict())
    emit(door.to_dict())


def evaluate_command(args):
    from .evaluation import evaluate
    def lines(path):
        with open(path, encoding="utf-8") as source:
            return [json.loads(line) for line in source if line.strip()]
    result = evaluate(lines(args.predicted), lines(args.truth), args.tolerance)
    if args.output:
        write_json(args.output, result)
    emit(result)


def calibrate_command(args):
    from .calibration import calibrate
    emit(calibrate(args.input, args.columns, args.rows, args.square_m, args.output))


def board(args):
    if args.columns < 3 or args.rows < 3 or args.square_mm <= 0:
        raise ValueError("보드 크기를 확인하세요.")
    width, height = args.columns + 1, args.rows + 1
    content = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width*args.square_mm}mm" height="{height*args.square_mm}mm" viewBox="0 0 {width} {height}">',
               f'<rect width="{width}" height="{height}" fill="white"/>']
    for y in range(height):
        for x in range(width):
            if (x + y) % 2 == 0:
                content.append(f'<rect x="{x}" y="{y}" width="1" height="1" fill="black"/>')
    content.append('</svg>')
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("\n".join(content), encoding="utf-8")
    emit({"file": str(target), "internal_corners": [args.columns, args.rows],
          "square_mm_requested": args.square_mm, "physical_size_verified": False,
          "instruction": "100% 크기로 인쇄한 뒤 실제 칸 크기를 자로 재고 --square-m에 사용하세요."})


def door_model_command(args):
    from .door_detection import download
    emit(download(args.directory))


def detect_door_command(args):
    from .door_detection import GroundingDoorDetector, propose, overlays, file_sha
    from .geometry import Rig
    images = [cv2.imread(args.image_a), cv2.imread(args.image_b)]
    detector = GroundingDoorDetector(args.models, args.threshold, args.text_threshold)
    report = propose(images, Rig.load(args.calibration), detector)
    report["images"] = {name: {"path": str(Path(path).resolve()), "sha256": file_sha(path)}
                        for name, path in (("a", args.image_a), ("b", args.image_b))}
    report["threshold"] = args.threshold
    report["text_threshold"] = args.text_threshold
    report["packages"] = {name: importlib.metadata.version(name) for name in ("torch", "transformers", "torchvision")}
    directory = Path(args.output)
    directory.mkdir(parents=True, exist_ok=True)
    if (directory / "proposal.json").exists():
        raise ValueError("기존 문 후보 결과가 있습니다. 새 출력 경로를 사용하세요.")
    overlays(images, report, directory)
    write_json(directory / "proposal.json", report)
    emit({"status": report["status"], "candidates": len(report["candidates"]),
          "proposal": str(directory / "proposal.json"), "door_saved": False})


def accept_door_command(args):
    from .door_detection import approve
    if not args.approve:
        raise ValueError("양쪽 미리보기의 같은 고정 문틀 코너와 실내외 방향 확인 후 --approve를 지정하세요.")
    if Path(args.output).exists():
        raise ValueError("기존 문 설정을 덮어쓰지 않습니다. 새 출력 경로를 사용하세요.")
    report = read_json(args.proposal)
    door = approve(report, args.candidate, args.camera_a_side, args.door_id)
    value = door.to_dict()
    value["registration"] = {"method": "grounding_dino_contour_operator_approved",
                             "proposal_sha256": hashlib.sha256(Path(args.proposal).read_bytes()).hexdigest(),
                             "candidate": args.candidate, "model": report["model"],
                             "calibration_id": report["calibration_id"], "images": report.get("images", {}),
                             "metric_validation": "not_performed"}
    write_json(args.output, value)
    emit(value)


def parser():
    p = argparse.ArgumentParser(description="CampusFlow C920 스테레오 출입 측정 / 노캠 논리 시험")
    sub = p.add_subparsers(dest="command", required=True)
    sub.add_parser("doctor", help="설치 환경 확인 (카메라를 열지 않음)").set_defaults(func=doctor)
    sub.add_parser("test", help="카메라 없는 논리·영상 파일·보정 회귀 검사").set_defaults(func=test_command)
    b = sub.add_parser("board", help="인쇄용 체커보드 SVG 생성 (물리 크기는 출력 후 실측)")
    b.add_argument("--columns", type=int, default=9)
    b.add_argument("--rows", type=int, default=6)
    b.add_argument("--square-mm", type=float, default=20)
    b.add_argument("--output", default=str(ROOT / "local" / "checkerboard.svg"))
    b.set_defaults(func=board)
    m = sub.add_parser("models", help="고정 모델 내려받기·해시 확인·생성 영상 추론 시험")
    m.add_argument("action", choices=["download", "verify", "smoke"])
    m.add_argument("--directory", default=str(ROOT / "models" / "runtime"))
    m.set_defaults(func=models)
    s = sub.add_parser("simulate", help="가상 관절을 두 영상에 투영해 실제 코어로 재구성")
    from .synthetic import SCENARIOS
    s.add_argument("--scenario", choices=SCENARIOS, default="enter")
    s.add_argument("--all", action="store_true")
    s.add_argument("--fps", type=float, default=10)
    s.add_argument("--noise", type=float, default=0)
    s.add_argument("--output", default=str(ROOT / "output" / "simulation"))
    s.add_argument("--initial", type=int, default=4)
    s.add_argument("--session")
    s.add_argument("--config")
    s.set_defaults(func=simulate)
    for name, function in (("capture", capture), ("live", live)):
        cmd = sub.add_parser(name)
        cmd.set_defaults(func=function)
        cmd.add_argument("--left", default="0")
        cmd.add_argument("--right", default="1")
        cmd.add_argument("--width", type=int, default=1280)
        cmd.add_argument("--height", type=int, default=720)
        cmd.add_argument("--fps", type=int, default=30)
        cmd.add_argument("--backend", choices=["auto", "dshow", "v4l2"], default="auto")
        cmd.add_argument("--focus-a", type=float, help="장치별 고정 초점 값 (지원/단위는 실제 장치에서 확인)")
        cmd.add_argument("--focus-b", type=float)
        cmd.add_argument("--timing")
        cmd.add_argument("--preview", action="store_true")
        cmd.add_argument("--output", default=str(ROOT / "output" / name / time.strftime("%Y%m%d-%H%M%S")))
        if name == "capture":
            cmd.add_argument("--seconds", type=float, default=60)
            cmd.add_argument("--board", action="store_true")
        else:
            cmd.add_argument("--calibration", required=True)
            cmd.add_argument("--door", required=True)
            cmd.add_argument("--models", default=str(ROOT / "models" / "runtime"))
            cmd.add_argument("--config")
            cmd.add_argument("--session")
            cmd.add_argument("--initial", type=int)
            cmd.add_argument("--experimental", action="store_true")
            cmd.add_argument("--record", action="store_true")
            cmd.add_argument("--max-pairs", type=int)
    r = sub.add_parser("replay", help="합성 또는 카메라 녹화 쌍 재생")
    r.set_defaults(func=replay)
    r.add_argument("--input", required=True)
    r.add_argument("--calibration")
    r.add_argument("--door")
    r.add_argument("--models", default=str(ROOT / "models" / "runtime"))
    r.add_argument("--timing")
    r.add_argument("--experimental", action="store_true")
    r.add_argument("--preview", action="store_true")
    r.add_argument("--output", default=str(ROOT / "output" / "replay"))
    r.add_argument("--config")
    r.add_argument("--session")
    r.add_argument("--initial", type=int)
    r.add_argument("--max-pairs", type=int)
    c = sub.add_parser("calibrate")
    c.add_argument("--input", required=True)
    c.add_argument("--columns", type=int, default=9)
    c.add_argument("--rows", type=int, default=6)
    c.add_argument("--square-m", type=float, required=True)
    c.add_argument("--output", required=True)
    c.set_defaults(func=calibrate_command)
    m = sub.add_parser("door-model", help="고정 리비전의 초기 문 탐지 모델 설치")
    m.add_argument("--directory", default=str(ROOT / "models" / "door"))
    m.set_defaults(func=door_model_command)
    a = sub.add_parser("detect-door", help="양쪽 문 자동 탐지와 3D 후보 제안; 승인 전 계수 비활성")
    a.add_argument("--calibration", required=True)
    a.add_argument("--image-a", required=True)
    a.add_argument("--image-b", required=True)
    a.add_argument("--models", default=str(ROOT / "models" / "door"))
    a.add_argument("--threshold", type=float, default=.3)
    a.add_argument("--text-threshold", type=float, default=.25)
    a.add_argument("--output", required=True)
    a.set_defaults(func=detect_door_command)
    a = sub.add_parser("accept-door", help="자동 후보의 물리 문틀·대응·방향 확인 후 저장")
    a.add_argument("--proposal", required=True)
    a.add_argument("--candidate", type=int, required=True)
    a.add_argument("--camera-a-side", choices=["inside", "outside"], required=True)
    a.add_argument("--door-id", default="entrance")
    a.add_argument("--approve", action="store_true")
    a.add_argument("--output", required=True)
    a.set_defaults(func=accept_door_command)
    d = sub.add_parser("register-door")
    d.add_argument("--calibration", required=True)
    d.add_argument("--corners")
    d.add_argument("--image-a")
    d.add_argument("--image-b")
    d.add_argument("--door-id", default="entrance")
    d.add_argument("--camera-a-side", choices=["outside", "inside"], default="outside")
    d.add_argument("--approve", action="store_true")
    d.add_argument("--output", required=True)
    d.set_defaults(func=register_door)
    e = sub.add_parser("evaluate")
    e.add_argument("--predicted", required=True)
    e.add_argument("--truth", required=True)
    e.add_argument("--tolerance", type=float, default=.5)
    e.add_argument("--output")
    e.set_defaults(func=evaluate_command)
    return p


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")
    cv2.setNumThreads(1)
    try:
        args = parser().parse_args()
        result = args.func(args)
    except (ValueError, RuntimeError, OSError, KeyError, cv2.error) as exc:
        print(f"오류: {exc}", file=sys.stderr)
        return 2
    return result if isinstance(result, int) else 0
