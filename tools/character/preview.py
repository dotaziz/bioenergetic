"""Render an avatar at rest: uv run preview.py <file.glb> <out.png> [morph=weight ...]"""

from __future__ import annotations

import io
import json
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image

TYPES = {5126: "<f4", 5123: "<u2", 5125: "<u4"}
WIDTHS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def load(path):
    data = Path(path).read_bytes()
    n = struct.unpack_from("<I", data, 12)[0]
    doc, blob = json.loads(data[20:20 + n]), data[28 + n:]

    def raw(view):
        v = doc["bufferViews"][view]
        return blob[v["byteOffset"]:v["byteOffset"] + v["byteLength"]]

    def read(i):
        a = doc["accessors"][i]
        return np.frombuffer(raw(a["bufferView"]), TYPES[a["componentType"]]).reshape(-1, WIDTHS[a["type"]])
    return doc, raw, read


def shown(name, look):
    """Which parts of the avatar a set of choices displays."""
    kind, _, rest = name.partition(":")
    if kind == "hair":
        return rest.split(":")[0] == look.get("hair", "afro")
    if kind == "outfit":
        return rest.split(":")[0] == look.get("outfit", "fitted")
    if name.startswith("body:under:"):
        return look.get("outfit", "fitted") not in name.split(":")[2].split("+")
    return True


def render(path, morphs, yaw, centre, span, size, look=None):
    look = look or {}
    doc, raw, read = load(path)
    outfit = look.get("outfit", "fitted")
    if not any(m["name"].split(":")[:2] == ["outfit", outfit] for m in doc["meshes"]):
        raise ValueError(f"No {outfit} outfit in {path}")
    w, h = size
    image, depth = np.full((h, w, 3), 232.0), np.full((h, w), -1e9)
    c, s = np.cos(np.radians(yaw)), np.sin(np.radians(yaw))
    turn = np.array([[c, 0, -s], [0, 1, 0], [s, 0, c]])
    light = np.array([-0.4, 0.55, 0.73])
    for mesh in sorted(doc["meshes"], key=lambda m: m["name"].split(":")[0] in ("hair", "brows", "lashes")):
        if not shown(mesh["name"], look):
            continue
        p = mesh["primitives"][0]
        pos = read(p["attributes"]["POSITION"]).astype(float)
        for name, target in zip(mesh.get("extras", {}).get("targetNames", []), p.get("targets", [])):
            pos = pos + read(target["POSITION"]) * morphs.get(name, 0.0)
        pos = (pos - centre) @ turn.T
        nor = read(p["attributes"]["NORMAL"]) @ turn.T
        mat = doc["materials"][p["material"]]
        pbr = mat["pbrMetallicRoughness"]
        tex = None
        if "baseColorTexture" in pbr:
            source = doc["images"][doc["textures"][pbr["baseColorTexture"]["index"]]["source"]]
            tex = np.asarray(Image.open(io.BytesIO(raw(source["bufferView"]))).convert("RGBA"), dtype=float)
        tint = look.get("tints", {}).get(mat["name"])
        if mat["name"] == "skin" and "skin" in look:
            tex = np.asarray(Image.open(look["skin"]).convert("RGBA"), dtype=float)
        factor = np.array(tint if tint is not None else pbr["baseColorFactor"][:3]) ** (1 / 2.2)
        if tex is not None:
            tex[..., :3] *= factor
        channel = pbr.get("baseColorTexture", {}).get("texCoord", 0)
        uv = read(p["attributes"][f"TEXCOORD_{channel}"])
        colors = read(p["attributes"]["COLOR_0"]) if "COLOR_0" in p["attributes"] else None
        xy = np.column_stack([w / 2 + pos[:, 0] * h / span, h / 2 - pos[:, 1] * h / span])
        for tri in read(p["indices"]).reshape(-1, 3):
            a, b, d = xy[tri]
            area = (b[0] - a[0]) * (d[1] - a[1]) - (b[1] - a[1]) * (d[0] - a[0])
            if abs(area) < 1e-9 or (area > 0 and not mat.get("doubleSided")):
                continue
            x0, y0 = np.maximum(np.floor(xy[tri].min(0)).astype(int), 0)
            x1, y1 = np.minimum(np.ceil(xy[tri].max(0)).astype(int) + 1, [w, h])
            if x0 >= x1 or y0 >= y1:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1) + 0.5, np.arange(y0, y1) + 0.5)
            v = ((gx - a[0]) * (d[1] - a[1]) - (gy - a[1]) * (d[0] - a[0])) / area
            t = ((b[0] - a[0]) * (gy - a[1]) - (b[1] - a[1]) * (gx - a[0])) / area
            bary = np.stack([1 - v - t, v, t], -1)
            z = bary @ pos[tri, 2]
            hit = (bary.min(-1) >= -1e-6) & (z > depth[y0:y1, x0:x1])
            if not hit.any():
                continue
            colour = np.array([*(factor * 255), 255.0])
            texel = np.broadcast_to(colour, (hit.sum(), 4))
            if tex is not None:
                st = (bary @ uv[tri])[hit] % 1
                texel = tex[(st[:, 1] * (tex.shape[0] - 1)).astype(int), (st[:, 0] * (tex.shape[1] - 1)).astype(int)]
            if colors is not None:
                texel = texel.copy()
                rgba = bary[hit] @ colors[tri]
                texel[:, :3] *= rgba[:, :3] ** (1 / 2.2)
                if rgba.shape[1] == 4:
                    texel[:, 3] *= rgba[:, 3]
            n = (bary @ nor[tri])[hit]
            n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
            lit = 0.45 + 0.75 * np.clip(n @ light, 0, 1)
            alpha = texel[:, 3] / 255
            if mat.get("alphaMode") == "MASK":
                alpha = (alpha > mat["alphaCutoff"]).astype(float)
            ys, xs = np.nonzero(hit)
            ys, xs = ys + y0, xs + x0
            image[ys, xs] = image[ys, xs] * (1 - alpha[:, None]) + np.clip(texel[:, :3] * lit[:, None], 0, 255) * alpha[:, None]
            solid = alpha > (0.999 if mesh["name"] == "hair:short" else 0.5)
            depth[ys[solid], xs[solid]] = z[hit][solid]
    return Image.fromarray(image.astype("uint8"))


if __name__ == "__main__":
    path, out = sys.argv[1:3]
    weights = {k: float(v) for k, v in (a.split("=") for a in sys.argv[3:])}
    height = json.loads(Path(path.replace(".glb", ".skeleton.json")).read_text())["height"]
    views = [render(path, weights, yaw, np.array([0, height / 2, 0]), height * 1.08, (430, 640)) for yaw in (0, 40, 90, 180)]
    views.append(render(path, weights, 25, np.array([0, height - 0.13, 0]), 0.36, (430, 640)))
    sheet = Image.new("RGB", (430 * len(views), 640))
    for i, view in enumerate(views):
        sheet.paste(view, (430 * i, 0))
    sheet.save(out)
