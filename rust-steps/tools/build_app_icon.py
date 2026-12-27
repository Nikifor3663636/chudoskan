#!/usr/bin/env python3
"""app/icons/*.png → app.ico для Windows и app.icns для macOS. Сначала запустите build_app_icon.cjs."""
from pathlib import Path

from PIL import Image

icons = Path(__file__).resolve().parent.parent / "app/icons"
Image.open(icons / "app.png").save(icons / "app.ico", sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
Image.open(icons / "mac.png").save(icons / "app.icns")
(icons / "mac.png").unlink()
