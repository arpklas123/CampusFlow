from dataclasses import dataclass

import numpy as np

from .types import finite


@dataclass
class GateState:
    stable: str | None = None
    candidate: str | None = None
    since: float = 0.0
    samples: int = 0
    previous: object = None
    previous_time: float | None = None
    crossing: object = None
    sequence: int = 0


class CrossingCounter:
    def __init__(self, door, settings, session_id):
        if not door.approved:
            raise ValueError("승인된 문 설정이 필요합니다.")
        self.door, self.settings, self.session_id = door, settings, session_id
        self.states = {}
        self.degraded = False
        self.reasons = []

    def invalidate(self, reason):
        self.degraded = True
        if not self.reasons or self.reasons[-1] != reason:
            self.reasons.append(reason)
            self.reasons = self.reasons[-100:]
        for state in self.states.values():
            state.stable = state.candidate = None
            state.samples = 0
            state.crossing = state.previous = None
            state.previous_time = None

    def missing(self, track_id, timestamp):
        state = self.states.get(track_id)
        if state is None or state.previous is None:
            return
        # Leaving the distant field of view is not automatically a missed crossing.
        if abs(self.door.signed(state.previous)) < 0.6 or state.crossing:
            self.invalidate(f"track_gap:{track_id}")
        else:
            state.stable = state.candidate = None
            state.samples = 0
            state.previous = state.crossing = None
            state.previous_time = None

    def observe(self, track_id, timestamp, position, evidence=None):
        p = finite(position, "추적 위치").reshape(3)
        finite(timestamp, "관측 시각")
        state = self.states.setdefault(track_id, GateState())
        if state.previous_time is not None:
            dt = timestamp - state.previous_time
            if dt <= 0:
                raise ValueError("관측 시각은 중복 없이 증가해야 합니다.")
            if dt > self.settings.max_gap + 1e-9:
                self.missing(track_id, timestamp)
        s = self.door.signed(p)
        side = "outside" if s < -self.settings.neutral_half_width else "inside" if s > self.settings.neutral_half_width else "band"
        if state.previous is not None and state.stable:
            hit = self.door.intersection(state.previous, p)
            if hit is not None:
                point, alpha = hit
                direction = "IN" if s > self.door.signed(state.previous) else "OUT"
                if direction == ("IN" if state.stable == "outside" else "OUT"):
                    state.crossing = {
                        "direction": direction, "position_world_m": point.tolist(),
                        "crossed_at": state.previous_time + alpha * (timestamp - state.previous_time),
                        "time_interval": [state.previous_time, timestamp], "evidence": evidence or {},
                    }
        result = []
        if side == "band":
            state.candidate, state.samples = None, 0
        else:
            if side == state.stable:
                state.crossing = None
            if state.candidate != side:
                state.candidate, state.since, state.samples = side, timestamp, 1
            else:
                state.samples += 1
            if timestamp - state.since + 1e-9 >= self.settings.stable_seconds and state.samples >= self.settings.stable_samples:
                if state.stable and state.stable != side:
                    if state.crossing:
                        state.sequence += 1
                        event = dict(state.crossing)
                        event.update({"event_id": f"{self.session_id}:{self.door.door_id}:{track_id}:{state.sequence}",
                                      "track_id": track_id, "door_id": self.door.door_id,
                                      "transition_seq": state.sequence, "confirmed_at": timestamp})
                        result.append(event)
                    else:
                        # An observed path entirely outside the finite door is a
                        # non-event, not a missing entrance event.
                        rel = p - self.door.origin
                        if abs(np.dot(rel, self.door.width_axis)) <= self.door.width / 2:
                            self.degraded = True
                            self.reasons.append(f"unproven_crossing:{track_id}")
                state.stable = side
                state.crossing = None
        state.previous, state.previous_time = p.copy(), float(timestamp)
        return result

    def checkpoint(self):
        return {str(key): {"stable": value.stable, "candidate": value.candidate,
                          "samples": value.samples, "sequence": value.sequence,
                          "last_time": value.previous_time,
                          "last_position": value.previous.tolist() if value.previous is not None else None}
                for key, value in self.states.items()}
