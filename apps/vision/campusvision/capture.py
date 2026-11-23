import json
import queue
import threading
import time
from pathlib import Path

import cv2

from .pairing import Pairer
from .types import Frame, Pair, fingerprint


def source_value(value):
    return int(value) if str(value).isdigit() else value


class StereoCapture:
    """Independent bounded receivers. Times are receive times, NOT exposure times."""

    def __init__(self, left="0", right="1", width=1280, height=720, fps=30,
                 max_dt=.02, timing=None, backend="auto", focus=None, pair_capacity=12):
        if str(left) == str(right):
            raise ValueError("서로 다른 카메라를 선택하세요.")
        self.sources = [left, right]
        self.width, self.height, self.fps = width, height, fps
        self.backend = {"auto": cv2.CAP_ANY, "dshow": cv2.CAP_DSHOW, "v4l2": cv2.CAP_V4L2}[backend]
        self.focus = focus or {}
        self.timing = timing or {"quality": "unverified", "offset_seconds": {"a": 0, "b": 0}}
        if self.timing.get("quality") == "verified" and not self.timing.get("method"):
            raise ValueError("검증된 시간 프로필에는 시험 방법 기록이 필요합니다.")
        self.messages = queue.Queue(maxsize=24)
        self.stop_event = threading.Event()
        self.pairer = Pairer(max_dt, pair_capacity)
        self.threads, self.errors, self.cameras = [], [], []
        self.dropped = 0
        self.last_received = {}

    def _worker(self, name, cap):
        sequence = 0
        try:
            while not self.stop_event.is_set():
                ok, image = cap.read()
                received = time.monotonic()
                if not ok:
                    raise RuntimeError(f"카메라 {name}: 프레임 수신 실패")
                self.last_received[name] = received
                offset = float(self.timing.get("offset_seconds", {}).get(name, 0))
                frame = Frame(name, sequence, received + offset, image,
                              timestamp_basis="host_receive_plus_offset" if offset else "host_monotonic_receive",
                              received_at=received)
                sequence += 1
                try:
                    self.messages.put_nowait(frame)
                except queue.Full:
                    self.dropped += 1
        except Exception as exc:
            self.errors.append(str(exc))
        finally:
            cap.release()

    def __enter__(self):
        try:
            for name, source in zip(("a", "b"), self.sources):
                cap = cv2.VideoCapture(source_value(source), self.backend)
                if not cap.isOpened():
                    cap.release()
                    raise RuntimeError(f"카메라 {name}({source})를 열 수 없습니다.")
                cap.set(cv2.CAP_PROP_FOURCC, cv2.VideoWriter_fourcc(*"MJPG"))
                cap.set(cv2.CAP_PROP_FRAME_WIDTH, self.width)
                cap.set(cv2.CAP_PROP_FRAME_HEIGHT, self.height)
                cap.set(cv2.CAP_PROP_FPS, self.fps)
                cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)
                focus = self.focus.get(name)
                focus_requested = None
                if focus is not None:
                    focus_requested = {"autofocus_off_accepted": cap.set(cv2.CAP_PROP_AUTOFOCUS, 0),
                                       "focus_set_accepted": cap.set(cv2.CAP_PROP_FOCUS, float(focus)), "requested": focus}
                self.cameras.append({"camera": name, "source": str(source), "backend": cap.getBackendName(),
                                     "width": cap.get(cv2.CAP_PROP_FRAME_WIDTH), "height": cap.get(cv2.CAP_PROP_FRAME_HEIGHT),
                                     "fps": cap.get(cv2.CAP_PROP_FPS), "focus_control": focus_requested,
                                     "focus_readback": cap.get(cv2.CAP_PROP_FOCUS),
                                     "autofocus_readback": cap.get(cv2.CAP_PROP_AUTOFOCUS)})
                thread = threading.Thread(target=self._worker, args=(name, cap), daemon=True)
                self.threads.append(thread)
                self.last_received[name] = time.monotonic()
                thread.start()
        except Exception:
            self.__exit__(None, None, None)
            raise
        return self

    def pairs(self, timeout=4.0):
        active_wait = 0.0
        while not self.stop_event.is_set():
            if self.errors:
                raise RuntimeError("; ".join(self.errors))
            now = time.monotonic()
            for name, received in tuple(self.last_received.items()):
                if now - received > timeout:
                    raise RuntimeError(f"카메라 {name}: 프레임 수신 시간 초과")
            waiting_since = now
            try:
                frame = self.messages.get(timeout=.2)
            except queue.Empty:
                active_wait += time.monotonic() - waiting_since
                if active_wait > timeout:
                    raise RuntimeError("카메라 시간 정렬/프레임 수신 시간 초과")
                continue
            paired = self.pairer.push(frame)
            active_wait += time.monotonic() - waiting_since
            for pair in paired:
                active_wait = 0.0
                yield pair
            if active_wait > timeout:
                raise RuntimeError("유효한 프레임 쌍이 없습니다. 시간 프로필과 카메라를 확인하세요.")

    def __exit__(self, *args):
        self.stop_event.set()
        for thread in self.threads:
            thread.join(timeout=2)


class Recorder:
    def __init__(self, directory, fps=30):
        self.directory, self.fps = Path(directory), fps
        self.directory.mkdir(parents=True, exist_ok=True)
        if (self.directory / "frames.jsonl").exists():
            raise ValueError("녹화 디렉터리가 이미 있습니다. 새 경로를 사용하세요.")
        self.writers = {}
        self.metadata = (self.directory / "frames.jsonl").open("w", encoding="utf-8")
        self.index = 0

    def write(self, pair):
        for frame in (pair.a, pair.b):
            h, w = frame.image.shape[:2]
            if frame.camera not in self.writers:
                writer = cv2.VideoWriter(str(self.directory / (frame.camera + ".avi")),
                                         cv2.VideoWriter_fourcc(*"MJPG"), self.fps, (w, h))
                if not writer.isOpened():
                    raise RuntimeError("영상 기록기를 열 수 없습니다.")
                self.writers[frame.camera] = writer
            self.writers[frame.camera].write(frame.image)
        self.metadata.write(json.dumps({"index": self.index, "a": pair.a.timestamp, "b": pair.b.timestamp,
                                        "a_received_at": pair.a.received_at, "b_received_at": pair.b.received_at,
                                        "a_sequence": pair.a.sequence, "b_sequence": pair.b.sequence,
                                        "timestamp_basis": pair.a.timestamp_basis,
                                        "a_timestamp_basis": pair.a.timestamp_basis,
                                        "b_timestamp_basis": pair.b.timestamp_basis}) + "\n")
        self.metadata.flush()
        self.index += 1

    def close(self):
        for writer in self.writers.values():
            writer.release()
        self.metadata.close()


def recording_source_id(directory):
    from .models import sha256
    directory = Path(directory)
    return fingerprint({name: sha256(directory / name) for name in ("frames.jsonl", "a.avi", "b.avi")})


def recorded_pairs(directory):
    directory = Path(directory)
    a, b = cv2.VideoCapture(str(directory / "a.avi")), cv2.VideoCapture(str(directory / "b.avi"))
    try:
        if not a.isOpened() or not b.isOpened():
            raise ValueError("a.avi/b.avi 녹화 파일이 필요합니다.")
        with (directory / "frames.jsonl").open(encoding="utf-8") as metadata:
            for line_number, line in enumerate(metadata, 1):
                try:
                    info = json.loads(line)
                    oka, ia = a.read()
                    okb, ib = b.read()
                    if not oka or not okb:
                        raise ValueError("녹화 프레임과 메타데이터 개수가 다릅니다.")
                    yield Pair(Frame("a", info["a_sequence"], info["a"], ia,
                                     timestamp_basis=info.get("a_timestamp_basis", info["timestamp_basis"]),
                                     received_at=info.get("a_received_at", info["a"])),
                               Frame("b", info["b_sequence"], info["b"], ib,
                                     timestamp_basis=info.get("b_timestamp_basis", info["timestamp_basis"]),
                                     received_at=info.get("b_received_at", info["b"])))
                except (ValueError, KeyError) as exc:
                    raise ValueError(f"frames.jsonl:{line_number}: {exc}") from exc
    finally:
        a.release()
        b.release()
