import time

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

    def process(self, pair):
        start = time.perf_counter()
        t = pair.timestamp
        if self.last_time is not None and t <= self.last_time:
            raise ValueError("프레임 쌍 시각이 중복되거나 역순입니다.")
        if pair.delta > self.settings.max_pair_dt + 1e-9:
            self.counter.invalidate("pair_time_delta")
            observations, unmatched = [], 0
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
        if unmatched:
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
                "unmatched": unmatched, "summary": self.store.summary()}

    def interrupt(self, timestamp, reason):
        self.counter.invalidate(reason)
        self.store.save([], timestamp, self.counter.checkpoint(), True, [reason])
