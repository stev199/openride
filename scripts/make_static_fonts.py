#!/usr/bin/env python3
"""Instantiate static Manrope weights from the bundled variable font.

The variable manrope.ttf (fvar/gvar) renders blank on the API 30 emulator
(Compose text layout hangs on pre-31 variable font handling). Replace with
static instances at the 4 weights the app actually uses, keeping names
Android-friendly: manrope_regular.ttf, manrope_medium.ttf, manrope_bold.ttf,
manrope_extrabold.ttf.
"""
from pathlib import Path
from fontTools import ttLib
from fontTools.varLib import instancer

SRC = Path("/home/z/my-project/android/app/src/main/res/font/manrope.ttf")
OUT = SRC.parent

# weight axis value -> Android resource filename
WEIGHTS = {
    400: "manrope_regular.ttf",
    500: "manrope_medium.ttf",
    700: "manrope_bold.ttf",
    800: "manrope_extrabold.ttf",
}

for wght, name in WEIGHTS.items():
    f = ttLib.TTFont(SRC)
    inst = instancer.instantiateVariableFont(f, {"wght": wght}, inplace=False, updateFontNames=True)
    out = OUT / name
    inst.save(out)
    # verify: static (no fvar) and sfnt version valid
    check = ttLib.TTFont(out)
    assert "fvar" not in check.keys(), f"{name} still variable!"
    print(f"{name}: saved, tables={sorted(k for k in check.keys() if k in ('fvar','gvar')) or 'STATIC OK'}, size={out.stat().st_size}")
print("done")
