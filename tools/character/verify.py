"""Offline checks for the two delivered avatars. Run with uv run verify.py out."""

import hashlib
import io
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from preview import load, shown

ALLOWED = {"KHR_materials_" + key for key in ("clearcoat", "sheen", "specular", "ior")}


ROUND_TWO = {
    "woman": (12_731_052, "d9d88abff6732cd6f8f9e6fb05710e01e747ec532290d92fb4c3d4caa328df1b"),
    "man": (11_870_812, "61ed720c61d95bf923f223ef37b400fa3bc7a112c4e926ae688bb0b34e59f1a2"),
}


def accepted(folder, who):
    """Hash round-two data independently of buffer offsets and accessor indices."""
    doc, raw, read = load(folder / f"{who}.glb")
    digest = hashlib.sha256()

    def record(data):
        digest.update(json.dumps(data, sort_keys=True).encode())

    for m in doc["meshes"]:
        if m["name"] in ("hair:afro", "hair:short"):
            continue
        record(m["name"])
        for p in m["primitives"]:
            for group in [p["attributes"], {"indices": p["indices"]}, *p.get("targets", [])]:
                for key, index in sorted(group.items()):
                    record(key)
                    digest.update(read(index).tobytes())
            record(doc["materials"][p["material"]])
    for mat in doc["materials"]:
        if mat["name"] in ("hair:afro", "hair:short"):
            continue
        for group in (mat, mat["pbrMetallicRoughness"]):
            for key, value in sorted(group.items()):
                if key.endswith("Texture"):
                    image = doc["textures"][value["index"]]["source"]
                    digest.update(raw(doc["images"][image]["bufferView"]))
    for tone in ("dark", "light", "warm"):
        digest.update((folder / f"{who}-skin-{tone}.jpg").read_bytes())
    digest.update(read(doc["skins"][0]["inverseBindMatrices"]).tobytes())
    record(doc["nodes"])
    record(doc["samplers"])
    return digest.hexdigest()


def interface(folder, who):
    doc, _, _ = load(folder / f"{who}.glb")
    return {
        "skeleton": hashlib.sha256((folder / f"{who}.skeleton.json").read_bytes()).hexdigest(),
        "nodes": [n for n in doc["nodes"] if "mesh" not in n],
        "mesh_nodes": {doc["meshes"][n["mesh"]]["name"]: n["name"] for n in doc["nodes"] if "mesh" in n},
        "joints": doc["skins"][0]["joints"],
        "targets": {m["name"]: m.get("extras", {}).get("targetNames", []) for m in doc["meshes"]},
    }


def visibility(doc, read):
    """Orthographic coverage of both irises in the neutral and closed poses."""

    def part(name):
        mesh = next(m for m in doc["meshes"] if m["name"] == name)
        p = mesh["primitives"][0]
        a = p["attributes"]
        d = {name: read(t["POSITION"]) for name, t in zip(mesh["extras"]["targetNames"], p["targets"])}
        return read(a["POSITION"]), read(p["indices"]).reshape(-1, 3), read(a["TEXCOORD_0"]), d

    eyes, tri, uv, ed = part("eyes")
    head, face, _, hd = part("body")

    # Test sight lines through the actual eye UVs at quarter-millimetre intervals.
    def project(vertices, faces, origin, coords=None):
        xyz = (vertices - origin) * 4000
        xyz[:, :2] += [210, 60]
        q = xyz[faces]
        valid = ((q[:, :, :2].min(1) < [420, 120]) & (q[:, :, :2].max(1) > 0)).all(1) & (
            q[:, :, 2].max(1) > -10
        )
        depth = np.full((120, 420), -np.inf)
        iris = np.zeros(depth.shape, bool)
        for ids in faces[valid]:
            a, b, c = xyz[ids]
            u, v = b - a, c - a
            det = u[0] * v[1] - v[0] * u[1]
            if det <= 1e-7:
                continue
            x0, y0 = np.maximum(np.floor(xyz[ids, :2].min(0)).astype(int), 0)
            x1, y1 = np.minimum(np.ceil(xyz[ids, :2].max(0)).astype(int), [420, 120])
            y, x = np.ogrid[y0:y1, x0:x1]
            i = ((x + 0.5 - a[0]) * v[1] - (y + 0.5 - a[1]) * v[0]) / det
            j = ((y + 0.5 - a[1]) * u[0] - (x + 0.5 - a[0]) * u[1]) / det
            z = a[2] + i * u[2] + j * v[2]
            d = depth[y0:y1, x0:x1]
            hit = (i >= 0) & (j >= 0) & (i + j <= 1) & (z > d)
            d[hit] = z[hit]
            if coords is not None:
                s, t, r = coords[ids] * 1024
                pt = s + i[hit, None] * (t - s) + j[hit, None] * (r - s)
                centre = [296, 727] if a[0] > 210 else [722, 305]
                iris[y0:y1, x0:x1][hit] = np.linalg.norm(pt - centre, axis=1) < 118
        return depth, iris

    for variant in ("base", "faceB", "faceC"):
        points = eyes + ed.get(variant, 0)
        origin = points.mean(0).astype(float)
        surface, iris = project(points, tri, origin, uv)
        opened = head + hd.get(variant, 0)
        rest, _ = project(opened, face, origin)
        closed, _ = project(opened + hd["blinkL"] + hd["blinkR"], face, origin)
        for side in (slice(0, 210), slice(210, None)):
            fraction = (surface > rest)[:, side][iris[:, side]].mean()
            assert 0.74 < fraction < 0.86, (variant, "iris coverage", fraction)
        assert not np.any(surface > closed), (variant, "incomplete blink")
        print(variant, f"{(surface > rest)[iris].mean():.1%} visible iris, blink closed")


def shells(name, mat, attrs, idx, targets, alpha):
    """Check each exported scalp disk and its deformation correspondence."""
    layers = 8
    vertices = attrs["POSITION"].reshape(layers, -1, 3)
    count = vertices.shape[1]
    triangles = idx.astype(int).reshape(layers, -1, 3) - np.arange(layers)[:, None, None] * count
    assert np.all(triangles == triangles[0]), (name, "mismatched layer topology")
    assert triangles.min() == 0 and triangles.max() == count - 1
    edges = np.concatenate([triangles[0][:, [i, (i + 1) % 3]] for i in range(3)])
    pairs, uses = np.unique(np.sort(edges, axis=1), axis=0, return_counts=True)
    assert uses.max() == 2 and count - len(pairs) + triangles.shape[1] == 1
    rim = np.unique(pairs[uses == 1])
    assert len(rim) == 56, (name, "unexpected boundary in scalp")
    for field in (attrs["JOINTS_0"], attrs["WEIGHTS_0"], *targets):
        values = field.reshape(layers, count, -1)
        assert np.any(values[0]) and np.all(values == values[0]), (name, "lost deformation")
    depth = ((vertices - vertices[0]) * attrs["NORMAL"][:count]).sum(2)
    assert np.diff(depth, axis=0).min() >= -2e-7, (name, "crossed shells")
    colors = attrs["COLOR_0"].reshape(layers, count, 4)
    assert colors.min() >= 0 and colors.max() <= 1
    opacity = colors[:, :, 3]
    assert (np.diff(opacity, axis=0) <= 0).all() and mat.get("doubleSided")
    texture = mat["pbrMetallicRoughness"]
    assert texture["roughnessFactor"] >= 0.9 and alpha.std() > 15
    if name == "hair:afro":
        assert mat["alphaMode"] == "MASK" and 0 < mat["alphaCutoff"] <= alpha.min() / 255
        assert opacity[:, rim].max() < mat["alphaCutoff"]
        assert depth.max() > 0.035
    else:
        assert mat["alphaMode"] == "BLEND" and opacity[:, rim].max() < 0.001
        assert 0.007 < depth.max() < 0.013 and depth[:, rim].max() < 1e-6
        assert np.count_nonzero((opacity[0] > 0.05) & (opacity[0] < 0.95)) > count // 6
    print(name, len(idx) // 3, "triangles,", layers, "shells, matched rig and morphs")


def check(folder, who):
    reference = json.loads(Path(__file__).with_name("interfaces.json").read_text())[who]
    actual = interface(folder, who)
    for key, value in reference.items():
        if isinstance(value, dict):
            for name in value:
                assert actual[key][name] == value[name], (key, name, actual[key][name], value[name])
            assert all(name.startswith("hair:") for name in actual[key].keys() - value.keys())
        else:
            assert actual[key] == value, key
    path = folder / f"{who}.glb"
    print(who, path.stat().st_size, "bytes")
    limit, expected = ROUND_TWO[who]
    assert path.stat().st_size <= limit, "GLB grew since round two"
    assert accepted(folder, who) == expected, "accepted geometry, UVs, rig, material or image changed"
    doc, raw, read = load(path)
    assert set(doc.get("extensionsUsed", [])) <= ALLOWED
    assert set(doc.get("extensionsRequired", [])) <= ALLOWED
    assert doc["asset"]["version"] == "2.0"
    assert len(actual["mesh_nodes"]) == len(doc["meshes"])

    def image_bytes(texture):
        src = doc["textures"][texture["index"]]["source"]
        return raw(doc["images"][src]["bufferView"])

    for tone in ("dark", "light", "warm"):
        jpg = folder / f"{who}-skin-{tone}.jpg"
        print(tone, jpg.stat().st_size)
        assert jpg.stat().st_size <= 900_000 and Image.open(jpg).size == (2048, 2048)
    for src in doc["images"]:
        Image.open(io.BytesIO(raw(src["bufferView"]))).load()
    # The four old scalp overlays ended on the forehead in opaque polygons.
    assert not any(n.endswith(":scalp") for n in actual["mesh_nodes"]), "visible scalp overlay"
    joints = {n["name"]: i for i, n in enumerate(doc["nodes"])}
    eye_y = next(
        j["position"][1]
        for j in json.loads((folder / f"{who}.skeleton.json").read_text())["joints"]
        if j["name"] == "eye.L"
    )
    counts = {}
    for mesh in doc["meshes"]:
        name = mesh["name"]
        (p,) = mesh["primitives"]
        attrs = {k: read(v) for k, v in p["attributes"].items()}
        assert len(p.get("targets", [])) == len(actual["targets"][name])
        for key, target in zip(actual["targets"][name], p.get("targets", [])):
            assert np.any(read(target["POSITION"])), (name, key, "empty morph")
        n = len(attrs["POSITION"])
        idx = read(p["indices"])
        assert idx.max() < n and len(idx) % 3 == 0
        counts[name] = len(idx) // 3
        for data in [*attrs.values(), *(read(t["POSITION"]) for t in p.get("targets", []))]:
            assert len(data) == n and np.isfinite(data).all(), name
        assert attrs["JOINTS_0"].max() < len(actual["joints"])
        w = attrs["WEIGHTS_0"]
        assert w.min() >= 0 and np.allclose(w.sum(1), 1), name
        normals = attrs["NORMAL"]
        assert np.allclose(np.linalg.norm(normals, axis=1), 1, atol=1e-4), name
        mat = doc["materials"][p["material"]]
        pbr = mat["pbrMetallicRoughness"]
        assert set(mat.get("extensions", {})) <= ALLOWED
        if "baseColorTexture" in pbr:
            assert f"TEXCOORD_{pbr['baseColorTexture'].get('texCoord', 0)}" in attrs
        if name.startswith(("body", "outfit")):
            assert mat.get("alphaMode", "OPAQUE") == "OPAQUE" and "normalTexture" in mat
        if name.startswith("body"):
            assert "metallicRoughnessTexture" in pbr
            assert image_bytes(pbr["baseColorTexture"]) == (folder / f"{who}-skin-dark.jpg").read_bytes()
        if name == "lashes":
            assert abs(attrs["POSITION"][:, 0]).max() < 0.046, "lash tip outside lid"
        if name == "eyes":
            assert mat["extensions"]["KHR_materials_clearcoat"]["clearcoatFactor"] < 0.3
            pixels = np.asarray(Image.open(io.BytesIO(image_bytes(pbr["baseColorTexture"]))).convert("RGB"))
            for cx, cy in ((296, 727), (722, 305)):
                y, x = np.ogrid[: pixels.shape[0], : pixels.shape[1]]
                r = np.hypot(x * 1024 / pixels.shape[1] - cx, y * 1024 / pixels.shape[0] - cy) / 118
                iris = np.median(pixels[(r > 0.48) & (r < 0.78)], axis=0)
                assert 42 < iris[0] < 105 and iris[0] > iris[1] * 1.5 > iris[2] * 1.8, iris
                assert np.median(pixels[r < 0.24]) < 16
                assert np.median(pixels[(r > 0.90) & (r < 0.95), 0]) < iris[0] * 0.64
        if name == "outfit:fitted:top":
            x, y, z = attrs["POSITION"].T
            collar = (abs(x) < 0.096) & (y > eye_y - 0.22)
            for side in ("L", "R"):
                influence = (w * (attrs["JOINTS_0"] == joints["upperarm01." + side])).sum(1)
                assert influence[collar].max() < 0.035, "arm pulls on collar"
            if who == "woman":
                chest = abs(y - (eye_y - 0.34)) < 0.012
                mid = z[chest & (abs(x) < 0.012)].max()
                assert mid > z[chest].max() - 0.005, "cloth pulls into centre of chest"
        if name.startswith("hair:"):
            assert counts[name] <= 24_000, name
            alpha = np.asarray(Image.open(io.BytesIO(image_bytes(pbr["baseColorTexture"]))).getchannel("A"))
            if name in ("hair:afro", "hair:short"):
                shells(name, mat, attrs, idx, [read(t["POSITION"]) for t in p["targets"]], alpha)
            else:
                assert mat["alphaMode"] == "BLEND"
            assert ((alpha > 0) & (alpha < 255)).sum() > 100, name
        if "normalTexture" in mat:
            uv = attrs["TEXCOORD_0"]
            a, b, c = uv[idx.reshape(-1, 3).T]
            assert np.all(abs(np.linalg.det(np.stack([b - a, c - a], axis=1))) > 1e-12), name
            t = attrs["TANGENT"]
            assert np.allclose(np.linalg.norm(t[:, :3], axis=1), 1) and (abs(t[:, 3]) == 1).all()
            assert abs((normals * t[:, :3]).sum(1)).max() < 1e-4, name
    visibility(doc, read)
    for outfit in ["fitted", "sport"] if who == "woman" else ["fitted"]:
        for hair in ("none", "short", "afro", "braid", "ponytail"):
            total = sum(c for name, c in counts.items() if shown(name, {"hair": hair, "outfit": outfit}))
            print(outfit, hair, total)
            assert total <= 90_000


if __name__ == "__main__":
    for body in ("woman", "man"):
        check(Path(sys.argv[1]), body)
