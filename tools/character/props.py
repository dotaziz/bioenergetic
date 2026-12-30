"""Build the exercise props: uv run props.py <output.glb>. Each prop is a node named prop:<kind>."""

from __future__ import annotations

import sys
from itertools import pairwise
from pathlib import Path

import numpy as np

from glb import FLOAT, UINT, Glb

WOOD, CLOTH, WOOL = (0.42, 0.27, 0.15), (0.24, 0.36, 0.38), (0.36, 0.40, 0.36)
SHEET, MAT = (0.72, 0.76, 0.77), (0.16, 0.30, 0.34)


def box(size, at, colour):
    """A box centred on x and z, standing on at.y. Tilt-free, flat shaded."""
    x, y, z = (s / 2 for s in size)
    verts, normals = [], []
    for axis in range(3):
        for sign in (1, -1):
            n = np.zeros(3)
            n[axis] = sign
            u, v = np.roll(n, 1), np.roll(n, 2)
            corners = [n + a * u + b * v for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
            for i in (0, 1, 2, 0, 2, 3) if sign > 0 else (0, 2, 1, 0, 3, 2):
                verts.append(corners[i] * [x, y, z] + [0, y, 0] + at)
                normals.append(n)
    return np.array(verts), np.array(normals), colour


def rod(start, end, radius, colour, sides=20, radius_end=None):
    start, end = np.array(start, float), np.array(end, float)
    radius_end = radius if radius_end is None else radius_end
    along = (end - start) / np.linalg.norm(end - start)
    u = np.cross(along, [1, 0, 0] if abs(along[0]) < 0.9 else [0, 1, 0])
    u /= np.linalg.norm(u)
    w = np.cross(along, u)
    verts, normals = [], []
    ring = [np.cos(a) * u + np.sin(a) * w for a in np.linspace(0, 2 * np.pi, sides + 1)]
    for a, b in pairwise(ring):
        p = [start + a * radius, start + b * radius, end + b * radius_end, end + a * radius_end]
        for i, n in ((0, a), (1, b), (2, b), (0, a), (2, b), (3, a)):
            verts.append(p[i])
            normals.append(n)
        verts += [start, p[1], p[0], end, p[3], p[2]]
        normals += [-along] * 3 + [along] * 3
    return np.array(verts), np.array(normals), colour


def stool():
    """24 inch step stool with a tightly rolled blanket strapped on top, about 0.80 m high in all."""
    parts = [box((0.42, 0.035, 0.30), (0, 0.575, 0), WOOD), rod((-0.27, 0.70, 0), (0.27, 0.70, 0), 0.09, WOOL)]
    for x in (-1, 1):
        for z in (-1, 1):
            parts.append(rod((x * 0.17, 0.58, z * 0.11), (x * 0.24, 0, z * 0.21), 0.019, WOOD, 12))
        parts.append(rod((x * 0.212, 0.23, -0.17), (x * 0.212, 0.23, 0.17), 0.013, WOOD, 10))
        parts.append(rod((x * 0.17, 0.545, 0), (x * 0.33, 0.545, 0), 0.0127, WOOD, 10))
        parts.append(rod((x * 0.15, 0.70, 0), (x * 0.185, 0.70, 0), 0.0915, CLOTH, 20))
    return parts


def chair():
    parts = [box((0.42, 0.04, 0.42), (0, 0.43, 0), WOOD), box((0.40, 0.10, 0.025), (0, 0.80, 0.20), WOOD),
             box((0.40, 0.06, 0.02), (0, 0.62, 0.20), WOOD)]
    for x in (-1, 1):
        parts.append(rod((x * 0.18, 0, 0.19), (x * 0.18, 0.90, 0.205), 0.018, WOOD, 12))
        parts.append(rod((x * 0.18, 0, -0.18), (x * 0.18, 0.44, -0.18), 0.018, WOOD, 12))
    return parts


def racket():
    """Gripped at the origin, head towards +Y, strings facing +Z."""
    ring = [np.array([0.125 * np.sin(a), 0.52 + 0.165 * np.cos(a), 0]) for a in np.linspace(0, 2 * np.pi, 25)]
    parts = [rod((0, -0.09, 0), (0, 0.13, 0), 0.016, CLOTH, 12), rod((0, 0.13, 0), (0, 0.36, 0), 0.010, WOOD, 10)]
    parts += [rod(a, b, 0.008, WOOD, 8) for a, b in pairwise(ring)]
    for k in np.linspace(-0.75, 0.75, 7):
        reach = np.sqrt(1 - k * k)
        parts.append(rod((0.125 * k, 0.52 - 0.165 * reach, 0), (0.125 * k, 0.52 + 0.165 * reach, 0), 0.0012, SHEET, 4))
        parts.append(rod((-0.125 * reach, 0.52 + 0.165 * k, 0), (0.125 * reach, 0.52 + 0.165 * k, 0), 0.0012, SHEET, 4))
    return parts


PROPS = {
    "mat": lambda: [box((0.75, 0.015, 2.0), (0, 0, 0), MAT)],
    "stool": stool,
    "chair": chair,
    "bed": lambda: [box((1.4, 0.22, 2.05), (0, 0, 0), WOOD), box((1.4, 0.22, 2.0), (0, 0.22, 0), SHEET)],
    "mattress": lambda: [box((1.0, 0.13, 2.0), (0, 0, 0), SHEET)],
    "roll": lambda: [rod((-0.35, 0.075, 0), (0.35, 0.075, 0), 0.075, WOOL)],
    "blanket": lambda: [box((0.55, 0.06, 0.45), (0, 0, 0), WOOL)],
    "dowel": lambda: [rod((-0.25, 0.0127, 0), (0.25, 0.0127, 0), 0.0127, WOOD)],
    "racket": racket,
}


def main(out: Path) -> None:
    glb = Glb()
    materials: dict[tuple, int] = {}
    for kind, make in PROPS.items():
        groups: dict[tuple, list] = {}
        for verts, normals, colour in make():
            groups.setdefault(colour, []).append((verts, normals))
        primitives = []
        for colour, parts in groups.items():
            if colour not in materials:
                pbr = {"baseColorFactor": [*colour, 1], "metallicFactor": 0, "roughnessFactor": 0.85}
                materials[colour] = glb.add("materials", {
                    "name": f"prop{len(materials)}", "doubleSided": True, "pbrMetallicRoughness": pbr,
                })
            verts, normals = (np.vstack([p[i] for p in parts]) for i in (0, 1))
            primitives.append({"attributes": {
                "POSITION": glb.accessor(verts, FLOAT, "VEC3", bounds=True),
                "NORMAL": glb.accessor(normals, FLOAT, "VEC3"),
            }, "indices": glb.accessor(np.arange(len(verts)), UINT, "SCALAR", 34963), "material": materials[colour]})
        node = glb.add("nodes", {"name": f"prop:{kind}", "mesh": glb.add("meshes", {"name": kind, "primitives": primitives})})
        glb.doc["scenes"][0]["nodes"].append(node)
    print(out.name, glb.write(out) // 1024, "KB", ", ".join(PROPS))


if __name__ == "__main__":
    main(Path(sys.argv[1]))
