#!/usr/bin/env python3
"""Roboto (OFL) без лишних письменностей.   python3 tools/build_fonts.py <распакованный npm-пакет @expo-google-fonts/roboto>"""
import subprocess
import sys
from pathlib import Path

WEIGHTS = {"regular": "400Regular", "italic": "400Regular_Italic", "medium": "500Medium", "bold": "700Bold"}
# Латиница с диакритикой, кириллица, пунктуация, стрелки, математика, валюты.
RANGES = "U+0020-024F,U+02BB-02DD,U+0300-0304,U+0400-045F,U+0490-0491,U+2010-2044,U+2070-209F,U+20AC,U+20BD,U+2116,U+2122,U+2190-21FF,U+2200-22FF,U+25CA"
src = Path(sys.argv[1])
out = Path(__file__).resolve().parent.parent / "app/src/commonMain/composeResources"
for name, weight in WEIGHTS.items():
    target = out / f"font/roboto_{name}.ttf"
    subprocess.run(["pyftsubset", str(src / weight / f"Roboto_{weight}.ttf"), f"--unicodes={RANGES}", "--layout-features=*", "--no-hinting", f"--output-file={target}"], check=True)
    print(target.name, target.stat().st_size // 1024, "КБ")
(out / "files/licenses/OFL-Roboto.txt").write_text((src / "LICENSE_FONT").read_text())
