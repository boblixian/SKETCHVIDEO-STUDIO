#!/bin/bash
set -euo pipefail

if [ ! -f ".venv/bin/python" ]; then
  ./install.sh
fi

source .venv/bin/activate
python -m PyInstaller --noconfirm --clean SketchVideoStudio.spec
echo "Built: dist/SketchVideoStudio.app"
