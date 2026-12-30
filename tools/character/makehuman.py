"""Readers for MakeHuman's CC0 assets. Units are converted from decimetres to metres."""

from __future__ import annotations

import gzip
import json
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np

SCALE = 0.1


@dataclass
class Obj:
    verts: np.ndarray
    uvs: np.ndarray
    faces: list[tuple[str, list[tuple[int, int]]]] = field(default_factory=list)


def read_obj(path: Path) -> Obj:
    verts, uvs, faces, group = [], [], [], ""
    for line in path.read_text(encoding="utf-8").splitlines():
        key, _, rest = line.partition(" ")
        if key == "v":
            verts.append([float(n) for n in rest.split()[:3]])
        elif key == "vt":
            uvs.append([float(n) for n in rest.split()[:2]])
        elif key == "g":
            group = rest.strip()
        elif key == "f":
            corners = []
            for corner in rest.split():
                ids = corner.split("/")
                corners.append((int(ids[0]) - 1, int(ids[1]) - 1 if len(ids) > 1 and ids[1] else 0))
            faces.append((group, corners))
    return Obj(np.array(verts) * SCALE, np.array(uvs or [[0.0, 0.0]]), faces)


def read_target(path: Path, count: int) -> np.ndarray:
    delta = np.zeros((count, 3))
    for line in gzip.decompress(path.read_bytes()).decode().splitlines():
        if line and not line.startswith("#"):
            index, x, y, z = line.split()
            delta[int(index)] = float(x), float(y), float(z)
    return delta * SCALE


def read_rig(skeleton: Path, weights: Path, verts: np.ndarray):
    rig = json.loads(skeleton.read_text())
    joints = {name: verts[ids].mean(axis=0) for name, ids in rig["joints"].items()}
    bones = {name: (bone["parent"], joints[bone["head"]]) for name, bone in rig["bones"].items()}
    return bones, json.loads(weights.read_text())["weights"]


class Proxy:
    """A garment, hair or eye mesh that follows the body surface."""

    def __init__(self, path: Path):
        self.scales: dict[int, tuple[int, int, float]] = {}
        self.deleted: set[int] = set()
        refs, weights, offsets, mode = [], [], [], ""
        for line in path.read_text(encoding="utf-8").splitlines():
            words = line.split()
            if not words or words[0].startswith("#"):
                continue
            if words[0] == "obj_file":
                self.obj = read_obj(path.parent / words[1])
            elif words[0] in ("x_scale", "y_scale", "z_scale"):
                self.scales["xyz".index(words[0][0])] = int(words[1]), int(words[2]), float(words[3]) * SCALE
            elif words[0] in ("verts", "delete_verts"):
                mode = words[0]
            elif mode == "verts" and words[0].lstrip("-").isdigit():
                if len(words) == 1:
                    refs.append([int(words[0])] * 3)
                    weights.append([1.0, 0.0, 0.0])
                    offsets.append([0.0] * 3)
                else:
                    refs.append([int(w) for w in words[:3]])
                    weights.append([float(w) for w in words[3:6]])
                    offsets.append([float(w) * SCALE for w in words[6:9]])
            elif mode == "delete_verts":
                self._read_deleted(words)
        self.refs, self.weights, self.offsets = np.array(refs), np.array(weights), np.array(offsets)
        if len(self.refs) != len(self.obj.verts):
            raise ValueError(f"{path.name}: {len(self.refs)} fitted vertices for {len(self.obj.verts)} in the mesh")

    def _read_deleted(self, words: list[str]) -> None:
        i = 0
        while i < len(words):
            start = end = int(words[i])
            if i + 2 < len(words) and words[i + 1] == "-":
                end = int(words[i + 2])
                i += 2
            self.deleted.update(range(start, end + 1))
            i += 1

    def fit(self, base: np.ndarray) -> np.ndarray:
        scale = np.ones(3)
        for axis, (a, b, size) in self.scales.items():
            scale[axis] = abs(base[a, axis] - base[b, axis]) / size
        return self.blend(base) + self.offsets * scale

    def blend(self, values: np.ndarray) -> np.ndarray:
        return np.einsum("ij,ijk->ik", self.weights, values[self.refs])
