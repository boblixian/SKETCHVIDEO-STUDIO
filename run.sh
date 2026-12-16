#!/bin/bash
set -euo pipefail

if [ ! -f ".venv/bin/python" ]; then
  ./install.sh
fi

source .venv/bin/activate
exec python main.py
