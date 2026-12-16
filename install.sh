#!/bin/bash
set -euo pipefail

PYTHON="${PYTHON:-python3}"

if ! command -v "$PYTHON" >/dev/null 2>&1; then
  echo "Python 3.9 or newer is required" >&2
  exit 1
fi

"$PYTHON" -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade "pip<24.1"
python -m pip install -r requirements.txt

if ! command -v ffmpeg >/dev/null 2>&1; then
  echo "FFmpeg is not in PATH. Install it with: brew install ffmpeg" >&2
fi

echo "Installation complete."
