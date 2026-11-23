from dataclasses import dataclass

import numpy as np
from scipy.optimize import linear_sum_assignment


@dataclass
class Observation3D:
    position: np.ndarray
    joints: dict
    ids: tuple
    reprojection: float


def assignment(cost, limit, margin=0.0):
    """Dummy columns allow unmatched rows; ambiguous rows AND columns are rejected."""
    cost = np.asarray(cost, float)
    if cost.size == 0:
        return []
    rows, cols = cost.shape
    allowed = cost.copy()
    if margin:
        for axis in (0, 1):
            for index in range(cost.shape[1 - axis]):
                values = cost[:, index] if axis == 0 else cost[index, :]
                valid = np.sort(values[np.isfinite(values)])
                if len(valid) > 1 and valid[1] - valid[0] < margin:
                    if axis == 0:
                        allowed[:, index] = np.inf
                    else:
                        allowed[index, :] = np.inf
    augmented = np.full((rows, cols + rows), limit)
    augmented[:, :cols] = np.where(np.isfinite(allowed), allowed, limit * 1000)
    rr, cc = linear_sum_assignment(augmented)
    return [(int(r), int(c)) for r, c in zip(rr, cc) if c < cols and allowed[r, c] < limit]


def stereo_match(left, right, rig, settings, history=(), timestamp=None):
    costs = np.full((len(left), len(right)), np.inf)
    candidates = {}
    for i, a in enumerate(left):
        for j, b in enumerate(right):
            mask = (a.joints[:, 2] >= settings.joint_score) & (b.joints[:, 2] >= settings.joint_score)
            if mask.sum() < settings.min_joints or not mask[11:13].all():
                continue
            pa, pb = a.joints[mask, :2], b.joints[mask, :2]
            epi = rig.epipolar(pa, pb)
            if np.median(epi) > settings.epipolar_px or np.max(epi) > settings.epipolar_px * 3:
                continue
            try:
                xyz, error, angles = rig.triangulate(pa, pb)
            except ValueError:
                continue
            if np.max(error) > settings.reprojection_px or np.min(angles) < settings.min_ray_angle_deg:
                continue
            joints = {int(k): p for k, p in zip(np.where(mask)[0], xyz)}
            position = (joints[11] + joints[12]) / 2
            # Reject implausible reconstructed hip width, not just a good reprojection.
            if not 0.08 <= np.linalg.norm(joints[11] - joints[12]) <= 0.7:
                continue
            confidence = float(np.minimum(a.joints[mask, 2], b.joints[mask, 2]).mean())
            geometric = float(np.median(epi) / settings.epipolar_px + np.max(error) / settings.reprojection_px)
            temporal = None
            if timestamp is not None:
                distances = [np.linalg.norm(position - (track["position"] + track["velocity"] * (timestamp - track["time"])))
                             for track in history if 0 < timestamp - track["time"] <= settings.max_gap]
                if distances:
                    temporal = min(distances) / settings.max_world_distance
            costs[i, j] = ((.6 * geometric + .4 * temporal) if temporal is not None else geometric) + .2 * (1 - confidence)
            candidates[i, j] = Observation3D(position, joints, (a.local_id, b.local_id), float(np.max(error)))
    selected = assignment(costs, 2.1, settings.association_margin)
    matched_a = {a for a, b in selected}
    matched_b = {b for a, b in selected}
    unmatched = {"a": [detection for index, detection in enumerate(left) if index not in matched_a],
                 "b": [detection for index, detection in enumerate(right) if index not in matched_b]}
    return [candidates[key] for key in selected], unmatched


class WorldTracker:
    def __init__(self, settings):
        self.settings, self.tracks, self.next_id = settings, {}, 1

    def update(self, observations, timestamp):
        active = [(key, value) for key, value in self.tracks.items() if timestamp - value["time"] <= self.settings.track_ttl]
        costs = np.full((len(observations), len(active)), np.inf)
        for i, obs in enumerate(observations):
            for j, (_, track) in enumerate(active):
                dt = timestamp - track["time"]
                if dt <= 0:
                    continue
                predicted = track["position"] + track["velocity"] * dt
                distance = np.linalg.norm(obs.position - predicted)
                moved = np.linalg.norm(obs.position - track["position"])
                if distance <= self.settings.max_world_distance and moved <= self.settings.max_speed * dt + 0.05:
                    costs[i, j] = distance
        chosen = dict(assignment(costs, self.settings.max_world_distance, 0.06)) if active else {}
        results = []
        touched = set()
        for i, obs in enumerate(observations):
            if i in chosen:
                key, previous = active[chosen[i]]
                velocity = (obs.position - previous["position"]) / (timestamp - previous["time"])
            else:
                key, self.next_id = self.next_id, self.next_id + 1
                velocity = np.zeros(3)
            self.tracks[key] = {"position": obs.position.copy(), "time": timestamp, "velocity": velocity}
            touched.add(key)
            results.append((key, obs))
        missing = [key for key, track in self.tracks.items() if key not in touched and timestamp - track["time"] > self.settings.max_gap]
        self.tracks = {key: track for key, track in self.tracks.items() if timestamp - track["time"] <= self.settings.track_ttl}
        return results, missing
