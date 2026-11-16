import json
import sqlite3
from pathlib import Path


def encode(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, allow_nan=False)


class Store:
    """Single writer: events, aggregate, checkpoint and outbox share a transaction."""

    def __init__(self, path, session_id, metadata, initial_occupancy=None):
        if initial_occupancy is not None and (not isinstance(initial_occupancy, int) or initial_occupancy < 0):
            raise ValueError("초기 인원은 0 이상 정수 또는 미지정이어야 합니다.")
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(path)
        self.db.execute("PRAGMA foreign_keys=ON")
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("PRAGMA synchronous=FULL")
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS sessions(
                id TEXT PRIMARY KEY, metadata TEXT NOT NULL, initial_count INTEGER,
                ins INTEGER NOT NULL DEFAULT 0, outs INTEGER NOT NULL DEFAULT 0,
                degraded INTEGER NOT NULL DEFAULT 0, last_time REAL,
                checkpoint TEXT NOT NULL DEFAULT '{}');
            CREATE TABLE IF NOT EXISTS events(
                id TEXT PRIMARY KEY, session TEXT NOT NULL REFERENCES sessions(id),
                direction TEXT NOT NULL CHECK(direction IN ('IN','OUT')), payload TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS outbox(
                event_id TEXT PRIMARY KEY REFERENCES events(id), delivered INTEGER NOT NULL DEFAULT 0);
            CREATE TABLE IF NOT EXISTS quality(
                session TEXT NOT NULL REFERENCES sessions(id), timestamp REAL NOT NULL,
                reason TEXT NOT NULL, PRIMARY KEY(session,timestamp,reason));
        """)
        self.session_id = session_id
        existing = self.db.execute("SELECT metadata,initial_count FROM sessions WHERE id=?", (session_id,)).fetchone()
        if existing and existing != (encode(metadata), initial_occupancy):
            self.db.close()
            raise ValueError("같은 세션 ID의 설정/모델/보정/초기 인원이 다릅니다. 새 세션을 사용하세요.")
        with self.db:
            self.db.execute("INSERT OR IGNORE INTO sessions(id,metadata,initial_count) VALUES (?,?,?)",
                            (session_id, encode(metadata), initial_occupancy))

    def save(self, events, timestamp, checkpoint, degraded=False, reasons=()):
        with self.db:
            initial, ins, outs = self.db.execute("SELECT initial_count,ins,outs FROM sessions WHERE id=?",
                                                (self.session_id,)).fetchone()
            negative = initial is not None and initial + ins - outs < 0
            for event in events:
                payload = encode(event)
                found = self.db.execute("SELECT session,payload FROM events WHERE id=?", (event["event_id"],)).fetchone()
                if found:
                    if found != (self.session_id, payload):
                        raise ValueError("동일한 이벤트 ID에 다른 내용이 있습니다.")
                    continue
                self.db.execute("INSERT INTO events VALUES (?,?,?,?)",
                                (event["event_id"], self.session_id, event["direction"], payload))
                self.db.execute("INSERT INTO outbox(event_id) VALUES (?)", (event["event_id"],))
                self.db.execute("UPDATE sessions SET ins=ins+?,outs=outs+? WHERE id=?",
                                (int(event["direction"] == "IN"), int(event["direction"] == "OUT"), self.session_id))
                ins += int(event["direction"] == "IN")
                outs += int(event["direction"] == "OUT")
                negative = negative or (initial is not None and initial + ins - outs < 0)
            if negative:
                # Persist even when a later event (including in this batch) returns the count to zero.
                self.db.execute("UPDATE sessions SET degraded=1 WHERE id=?", (self.session_id,))
                recorded = self.db.execute("SELECT 1 FROM quality WHERE session=? AND reason='negative_occupancy' LIMIT 1",
                                           (self.session_id,)).fetchone()
                if recorded is None:
                    self.db.execute("INSERT INTO quality VALUES (?,?,?)", (self.session_id, timestamp, "negative_occupancy"))
            for reason in reasons:
                last = self.db.execute("SELECT timestamp,reason FROM quality WHERE session=? ORDER BY timestamp DESC LIMIT 1",
                                       (self.session_id,)).fetchone()
                if last is None or last[1] != reason or timestamp - last[0] >= 60:
                    self.db.execute("INSERT OR IGNORE INTO quality VALUES (?,?,?)", (self.session_id, timestamp, reason))
            self.db.execute("""UPDATE sessions SET degraded=MAX(degraded,?),last_time=?,checkpoint=?
                WHERE id=? AND (last_time IS NULL OR last_time<=?)""",
                            (int(degraded), timestamp, encode(checkpoint), self.session_id, timestamp))

    def summary(self):
        row = self.db.execute("SELECT initial_count,ins,outs,degraded,last_time FROM sessions WHERE id=?", (self.session_id,)).fetchone()
        initial, ins, outs, degraded, last = row
        count = None if initial is None else initial + ins - outs
        return {"session_id": self.session_id, "in_count": ins, "out_count": outs,
                "net_change": ins - outs, "occupancy": count,
                "occupancy_quality": "unknown_initial" if initial is None else "degraded" if degraded or count < 0 else "valid",
                "degraded": bool(degraded) or (count is not None and count < 0), "last_time": last}

    def events(self):
        values = [json.loads(row[0]) for row in self.db.execute(
            "SELECT payload FROM events WHERE session=? ORDER BY id", (self.session_id,))]
        return sorted(values, key=lambda event: (event["crossed_at"], event["event_id"]))

    def export(self, directory):
        directory = Path(directory)
        directory.mkdir(parents=True, exist_ok=True)
        target = directory / "events.jsonl"
        tmp = target.with_suffix(".tmp")
        tmp.write_text("".join(encode(e) + "\n" for e in self.events()), encoding="utf-8")
        tmp.replace(target)
        from .types import write_json
        write_json(directory / "summary.json", self.summary())

    def close(self):
        self.db.close()

    def __enter__(self):
        return self

    def __exit__(self, *args):
        self.close()
