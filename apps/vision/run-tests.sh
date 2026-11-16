#!/bin/sh
set -eu
VISION_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
export PYTHONPATH="$VISION_DIR"
exec "$VISION_DIR/.venv/bin/python" -m unittest discover -s "$VISION_DIR/tests" -v
