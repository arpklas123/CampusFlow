import numpy as np
from scipy.optimize import linear_sum_assignment


def evaluate(predicted, truth, tolerance=.5):
    if tolerance < 0:
        raise ValueError("시간 허용 오차는 0 이상이어야 합니다.")
    metrics = {}
    for direction in ("IN", "OUT"):
        p = [event for event in predicted if event["direction"] == direction]
        g = [event for event in truth if event["direction"] == direction]
        # One missed event must cost more than the sum of ALL valid time errors.
        # Otherwise a shorter total time distance can incorrectly reduce TP count.
        costs = np.ones((len(g), len(p) + len(g)))
        for i, gt in enumerate(g):
            lo, hi = gt.get("time_interval", [gt.get("crossed_at"), gt.get("crossed_at")])
            if lo is None or hi is None or lo > hi:
                raise ValueError("정답 통과 시각/구간이 잘못됐습니다.")
            for j, event in enumerate(p):
                if gt["door_id"] != event["door_id"]:
                    continue
                timestamp = event["crossed_at"]
                gap = max(lo - timestamp, timestamp - hi, 0)
                if gap <= tolerance:
                    costs[i, j] = gap / ((tolerance + 1) * (len(g) + 1))
        if len(g):
            rr, cc = linear_sum_assignment(costs)
            tp = sum(c < len(p) and costs[r, c] < 1 for r, c in zip(rr, cc))
        else:
            tp = 0
        metrics[direction] = {"tp": int(tp), "fp": len(p) - int(tp), "fn": len(g) - int(tp),
                              "precision": tp / len(p) if p else None,
                              "recall": tp / len(g) if g else None}
    return metrics
