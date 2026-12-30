"""Contact sheet of sample avatar choices: uv run looks.py <avatar-dir> <out.png>"""

import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from preview import render

DEEP, RICH, TAN = (0.62, 0.55, 0.52), (1, 1, 1), (0.62, 0.50, 0.42)
LOOKS = [
    ("woman", "dark", DEEP, None, "afro", "sport", None),
    ("woman", "dark", RICH, None, "braid", "fitted", (0.30, 0.05, 0.10)),
    ("woman", "warm", TAN, "faceB", "ponytail", "fitted", (0.05, 0.12, 0.30)),
    ("woman", "light", RICH, "faceC", "short", "sport", None),
    ("man", "dark", RICH, None, "short", "fitted", (0.045, 0.16, 0.13)),
    ("man", "dark", DEEP, None, "none", "fitted", (0.55, 0.30, 0.04)),
    ("man", "warm", RICH, "faceB", "short", "fitted", (0.05, 0.12, 0.30)),
    ("man", "light", TAN, "faceC", "afro", "fitted", (0.30, 0.05, 0.10)),
]


def draw(job):
    folder, (who, skin, tone, face, hair, outfit, colour) = job
    look = {"hair": hair, "outfit": outfit, "skin": f"{folder}/{who}-skin-{skin}.jpg", "tints": {"skin": tone}}
    if colour:
        look["tints"]["outfit:fitted:top"] = colour
    height = json.loads(Path(f"{folder}/{who}.skeleton.json").read_text())["height"]
    morphs, path = {face: 1.0} if face else {}, f"{folder}/{who}.glb"
    body = render(path, morphs, 25, np.array([0, height / 2, 0]), height * 1.06, (400, 560), look)
    head = render(path, morphs, 20, np.array([0, height - 0.14, 0]), 0.36, (400, 380), look)
    tile = Image.new("RGB", (400, 940))
    tile.paste(body, (0, 0))
    tile.paste(head, (0, 560))
    return tile


if __name__ == "__main__":
    tiles = [draw((sys.argv[1], look)) for look in LOOKS]
    sheet = Image.new("RGB", (400 * len(tiles), 940))
    for i, tile in enumerate(tiles):
        sheet.paste(tile, (400 * i, 0))
    sheet.resize((sheet.width * 2 // 3, sheet.height * 2 // 3), Image.LANCZOS).save(sys.argv[2])
