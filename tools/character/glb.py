"""Minimal binary glTF writer for skinned, morphing meshes."""

from __future__ import annotations

import json
import struct
from pathlib import Path

import numpy as np

FLOAT, USHORT, UINT, UBYTE = 5126, 5123, 5125, 5121


class Glb:
    def __init__(self) -> None:
        self.blob = bytearray()
        self.doc: dict = {
            "asset": {"version": "2.0", "generator": "bioenergetic character-builder"},
            "scene": 0, "scenes": [{"nodes": []}], "nodes": [], "meshes": [], "materials": [],
            "textures": [], "images": [], "accessors": [], "bufferViews": [], "skins": [],
            "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        }

    def view(self, data: bytes, target: int | None = None) -> int:
        self.blob += b"\0" * (-len(self.blob) % 4)
        view = {"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(data)}
        if target:
            view["target"] = target
        self.blob += data
        self.doc["bufferViews"].append(view)
        return len(self.doc["bufferViews"]) - 1

    def accessor(self, values: np.ndarray, component: int, kind: str, target: int | None = 34962, bounds=False) -> int:
        dtype = {FLOAT: "<f4", USHORT: "<u2", UINT: "<u4", UBYTE: "u1"}[component]
        values = np.ascontiguousarray(values, dtype=dtype)
        entry = {
            "bufferView": self.view(values.tobytes(), target),
            "componentType": component, "count": len(values), "type": kind,
        }
        if bounds:
            entry |= {"min": values.min(axis=0).tolist(), "max": values.max(axis=0).tolist()}
        self.doc["accessors"].append(entry)
        return len(self.doc["accessors"]) - 1

    def texture(self, data: bytes, mime: str) -> int:
        self.doc["images"].append({"bufferView": self.view(data), "mimeType": mime})
        self.doc["textures"].append({"sampler": 0, "source": len(self.doc["images"]) - 1})
        return len(self.doc["textures"]) - 1

    def add(self, section: str, item: dict) -> int:
        self.doc[section].append(item)
        return len(self.doc[section]) - 1

    def write(self, path: Path) -> int:
        doc = {k: v for k, v in self.doc.items() if v != []}
        doc["buffers"] = [{"byteLength": len(self.blob)}]
        text = json.dumps(doc, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        blob = bytes(self.blob) + b"\0" * (-len(self.blob) % 4)
        size = 12 + 8 + len(text) + 8 + len(blob)
        path.write_bytes(
            struct.pack("<4sII", b"glTF", 2, size)
            + struct.pack("<I4s", len(text), b"JSON") + text
            + struct.pack("<I4s", len(blob), b"BIN\0") + blob
        )
        return size
