import json
from pathlib import Path


class DiagnosticLog:
    """Bound disk usage even if a live experiment is left running overnight."""

    def __init__(self, path, max_bytes=10 * 1024 * 1024, backups=3):
        self.path, self.max_bytes, self.backups = Path(path), max_bytes, backups
        self.stream = self.path.open("w", encoding="utf-8")
        self.size = 0

    def write(self, value):
        line = json.dumps(value, ensure_ascii=False, allow_nan=False) + "\n"
        length = len(line.encode("utf-8"))
        if self.size and self.size + length > self.max_bytes:
            self.stream.close()
            oldest = self.path.with_name(self.path.name + f".{self.backups}")
            if oldest.exists():
                oldest.unlink()
            for index in range(self.backups - 1, 0, -1):
                source = self.path.with_name(self.path.name + f".{index}")
                if source.exists():
                    source.replace(self.path.with_name(self.path.name + f".{index+1}"))
            self.path.replace(self.path.with_name(self.path.name + ".1"))
            self.stream = self.path.open("w", encoding="utf-8")
            self.size = 0
        self.stream.write(line)
        self.stream.flush()
        self.size += length

    def __enter__(self):
        return self

    def __exit__(self, *args):
        self.stream.close()
