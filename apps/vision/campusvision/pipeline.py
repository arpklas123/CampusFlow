import time

import numpy as np

from .association import WorldTracker, stereo_match
from .crossing import CrossingCounter


class Pipeline:
    def __init__(self, rig, door, settings, store, timing_quality="unverified", experimental=False):
        if door.registration and door.registration.get("calibration_id") != rig.id:
            raise ValueError("문 등록에 사용한 보정과 현재 보정이 다릅니다. 문을 다시 등록하세요.")
        if (not experimental and timing_quality != "verified_synthetic" and door.registration
                and door.registration.get("model", {}).get("checkpoint_conditions") != "verified"):
            raise ValueError("문 모델 체크포인트 조건 확인 전에는 --experimental 시험만 가능합니다.")
        if not experimental and (not rig.validated or timing_quality not in ("verified", "verified_synthetic")):
            raise ValueError("보정/촬영 시간 품질이 미검증입니다. 장비 시험은 --experimental을 명시하세요.")
        self.rig, self.door, self.settings, self.store = rig, door, settings, store
        self.counter = CrossingCounter(door, settings, store.session_id)
        self.world = WorldTracker(settings)
        self.timing_quality, self.experimental = timing_quality, experimental
        self.last_time = None
        self.processed = 0
        self.latencies = []
        # Conservative 2D ROI of the finite doorway and a surrounding 3D slab.
        self.door_rois = {}
        for name, camera in (("a", rig.a), ("b", rig.b)):
            corners = np.array([door.origin + door.width_axis * side * door.width / 2
                                + door.up * height * door.height + door.normal * depth * settings.max_world_distance
                                for side in (-1, 1) for height in (0, 1) for depth in (-1, 1)])
            pixels = camera.project(corners)
            front = (corners @ camera.R.T + camera.t)[:, 2] > .01
            self.door_rois[name] = (np.r_[pixels.min(axis=0)-10, pixels.max(axis=0)+10]
                                    if front.all() and np.isfinite(pixels).all() else None)

    def near_door(self, camera, detection):
        roi = self.door_rois[camera]
        box = detection.bbox
        # If the ROI cannot be projected reliably, keep the observation uncertain.
        return roi is None or (np.all(box[:2] <= roi[2:]) and np.all(box[2:] >= roi[:2]))

    def process(self, pair):
        start = time.perf_counter()
        t = pair.timestamp
        if self.last_time is not None and t <= self.last_time:
            raise ValueError("프레임 쌍 시각이 중복되거나 역순입니다.")
        unconfirmed = 0
        for frame in (pair.a, pair.b):
            for detection in frame.unconfirmed:
                if self.near_door(frame.camera, detection):
                    unconfirmed += 1
        if unconfirmed:
            self.counter.invalidate("unconfirmed_detection_near_door")
        if pair.delta > self.settings.max_pair_dt + 1e-9:
            self.counter.invalidate("pair_time_delta")
            observations, unmatched = [], {"a": [], "b": []}
        else:
            observations, unmatched = stereo_match(pair.a.detections, pair.b.detections, self.rig, self.settings,
                                                    list(self.world.tracks.values()), t)
        if self.last_time is not None and t - self.last_time > self.settings.max_gap + 1e-9:
            self.counter.invalidate("stream_gap")
        results, missing = self.world.update(observations, t)
        for key in missing:
            self.counter.missing(key, t)
        for key, state in list(self.counter.states.items()):
            if key not in self.world.tracks and (state.previous_time is None or t - state.previous_time > self.settings.track_ttl):
                del self.counter.states[key]
        # A visible but unpaired person near the portal is unknown, never a confident zero.
        unmatched_near = sum(1 for camera, detections in unmatched.items()
                             for detection in detections if self.near_door(camera, detection))
        if unmatched_near:
            self.counter.invalidate("unmatched_observation")
        events = []
        tracks = []
        for key, obs in results:
            evidence = {"pair_id": pair.key, "pair_time_delta_ms": pair.delta * 1000,
                        "calibration_id": self.rig.id, "timestamp_basis": pair.a.timestamp_basis,
                        "timing_quality": self.timing_quality, "experimental": self.experimental,
                        "local_ids": list(obs.ids), "reprojection_px": obs.reprojection}
            events.extend(self.counter.observe(key, t, obs.position, evidence))
            tracks.append({"id": key, "position": obs.position.tolist(), "local_ids": list(obs.ids)})
        if self.experimental:
            self.counter.degraded = True
        self.store.save(events, t, self.counter.checkpoint(), self.counter.degraded, self.counter.reasons[-1:])
        self.last_time, self.processed = t, self.processed + 1
        self.latencies.append(time.perf_counter() - start)
        if len(self.latencies) > 10000:
            self.latencies.pop(0)
        return {"timestamp": t, "events": events, "tracks": tracks,
                "unmatched": sum(len(detections) for detections in unmatched.values()),
                "unmatched_near_door": unmatched_near,
                "unmatched2d": {camera: [{"bbox": d.bbox.tolist(), "score": d.score, "local_id": d.local_id}
                                          for d in detections] for camera, detections in unmatched.items()},
                "unconfirmed_near_door": unconfirmed, "summary": self.store.summary()}

    def interrupt(self, timestamp, reason):
        self.counter.invalidate(reason)
        self.store.save([], timestamp, self.counter.checkpoint(), True, [reason])
