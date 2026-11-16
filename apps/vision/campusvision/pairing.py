from collections import deque

from .types import Pair


class Pairer:
    """Ordered streams, bounded queues, no frame reuse; drops are observable."""

    def __init__(self, max_dt=0.02, capacity=12):
        if max_dt <= 0 or capacity < 1:
            raise ValueError("pairing 한도는 양수여야 합니다.")
        self.max_dt = max_dt
        self.capacity = capacity
        self.queues = {"a": deque(), "b": deque()}
        self.last = {}
        self.drops = deque(maxlen=1000)
        self.drop_total = 0

    def drop(self, frame, reason):
        self.drop_total += 1
        self.drops.append((frame.camera, frame.sequence, reason))

    def push(self, frame):
        prev = self.last.get(frame.camera)
        if prev and (frame.sequence <= prev[0] or frame.timestamp <= prev[1]):
            self.drop(frame, "duplicate_or_out_of_order")
            return []
        self.last[frame.camera] = (frame.sequence, frame.timestamp)
        q = self.queues[frame.camera]
        q.append(frame)
        if len(q) > self.capacity:
            dropped = q.popleft()
            self.drop(dropped, "queue_overflow")
        result = []
        a, b = self.queues["a"], self.queues["b"]
        while a and b:
            diff = a[0].timestamp - b[0].timestamp
            if abs(diff) <= self.max_dt + 1e-12:
                if len(a) > 1 and abs(a[1].timestamp - b[0].timestamp) < abs(diff):
                    self.drop(a.popleft(), "closer_buffered_frame")
                    continue
                if len(b) > 1 and abs(a[0].timestamp - b[1].timestamp) < abs(diff):
                    self.drop(b.popleft(), "closer_buffered_frame")
                    continue
                result.append(Pair(a.popleft(), b.popleft()))
            else:
                dropped = (a if diff < 0 else b).popleft()
                self.drop(dropped, "time_delta")
        return result

    def flush(self):
        for q in self.queues.values():
            while q:
                frame = q.popleft()
                self.drop(frame, "unpaired_end")
