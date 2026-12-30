"""Build one customisable avatar: uv run build.py <makehuman-assets> <woman|man> <output-dir>"""

from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

import coils
import surfaces
from geometry import binding, fit_edges, folds, refine, tangents, unit
from glb import FLOAT, USHORT, Glb
from grooming import components, lash_fit, relax
from makehuman import Proxy, read_obj, read_rig, read_target

SIDES = ("L", "R")
KEPT = [
    "root",
    "spine05",
    "spine04",
    "spine03",
    "spine02",
    "spine01",
    "neck01",
    "neck02",
    "neck03",
    "head",
    "jaw",
    "tongue00",
] + [
    f"{bone}.{side}"
    for side in SIDES
    for bone in [
        "eye",
        "clavicle",
        "shoulder01",
        "upperarm01",
        "upperarm02",
        "lowerarm01",
        "lowerarm02",
        "wrist",
        *(f"finger{f}-{j}" for f in range(1, 6) for j in range(1, 4)),
        "upperleg01",
        "upperleg02",
        "lowerleg01",
        "lowerleg02",
        "foot",
        "toe",
    ]
]

UNIT = "{}.target.gz"
FACE_MORPHS = {
    "blinkL": ["eye-left-closure"],
    "blinkR": ["eye-right-closure"],
    "eyesWide": ["eye-left-opened-up", "eye-right-opened-up"],
    "browsUp": [
        "eyebrows-left-up",
        "eyebrows-right-up",
        "eyebrows-left-inner-up",
        "eyebrows-right-inner-up",
    ],
    "browsDown": ["eyebrows-left-down", "eyebrows-right-down"],
    "noseWrinkle": ["nose-left-elevation", "nose-right-elevation", "nose-compression"],
    "lipsReach": ["mouth-protusion"],
    "lipsPurse": ["mouth-pursing"],
    "lipsRetract": ["mouth-retraction"],
    "showTeeth": ["mouth-upward-retraction", "mouth-part-later"],
    "smile": ["mouth-corner-puller"],
}

BODIES = {
    "woman": {"sex": "female", "suit": "female_sportsuit01"},
    "man": {"sex": "male", "suit": None},
}
HAIR_PROXIES = {"braid": "braid01", "ponytail": "ponytail01"}
SKINS = {
    "dark": "young_african_{0}/young_darkskinned_{0}_diffuse.png",
    "light": "young_caucasian_{0}/young_lightskinned_{0}_diffuse.png",
    "warm": "young_asian_{0}/young_lightskinned_{0}_diffuse3.png",
}
FITTED = {"top": (0.045, 0.16, 0.13, 1), "shorts": (0.03, 0.035, 0.045, 1)}
FACES = {"faceB": "asian", "faceC": "caucasian"}  # face A is the base mesh
HEAD_JOINTS = ("head", "jaw", "tongue00", "eye.L", "eye.R")


def triangles(faces):
    for corners in faces:
        for i in range(1, len(corners) - 1):
            yield corners[0], corners[i], corners[i + 1]


def split(faces):
    """Give every (vertex, uv) pair its own index."""
    ids: dict[tuple[int, int], int] = {}
    index = [ids.setdefault(c, len(ids)) for tri in triangles(faces) for c in tri]
    pairs = np.array(list(ids))
    return pairs[:, 0], pairs[:, 1], np.array(index)


def vertex_normals(verts, faces):
    tri = np.array([[c[0] for c in t] for t in triangles(faces)])
    a, b, c = verts[tri[:, 0]], verts[tri[:, 1]], verts[tri[:, 2]]
    n = np.cross(b - a, c - a)
    out = np.zeros_like(verts)
    for k in range(3):
        np.add.at(out, tri[:, k], n)
    return out / np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-12)


def reduce_rig(bones, weights, count):
    """Keep the joints we animate and fold every other bone's weight into its nearest kept ancestor."""
    toes = {s: np.mean([bones[f"toe{t}-1.{s}"][1] for t in range(1, 6)], axis=0) for s in SIDES}

    def kept(name):
        while name not in KEPT:
            if name.startswith("toe"):
                return "toe." + name[-1]
            name = bones[name][0]
        return name

    joints = {}
    for name in KEPT:
        if name.startswith("toe."):
            joints[name] = ("foot." + name[-1], toes[name[-1]])
        else:
            parent, head = bones[name]
            joints[name] = (kept(parent) if parent else None, head)
    matrix = np.zeros((count, len(KEPT)))
    for bone, entries in weights.items():
        ids = np.array([e[0] for e in entries], dtype=int)
        np.add.at(matrix[:, KEPT.index(kept(bone))], ids, [e[1] for e in entries])
    return joints, matrix


def breath_morphs(base, faces, joints):
    normals = vertex_normals(base, faces)

    def swell(height, width, tall, amount):
        x, y = base[:, 0] / width, (base[:, 1] - height) / tall
        return (np.exp(-(x**2 + y**2)) * np.clip(normals[:, 2], 0, 1) * amount)[:, None] * [0.0, 0.15, 1.0]

    pelvis, chest = joints["root"][1][1], joints["spine01"][1][1]
    return {
        "bellyBreath": swell(pelvis + (chest - pelvis) * 0.25, 0.13, 0.10, 0.026),
        "chestBreath": swell(pelvis + (chest - pelvis) * 0.80, 0.17, 0.11, 0.012),
    }


def garment_fields(base, joints):
    """Signed distance to each garment's hems: positive inside the fabric."""
    x, y, z = np.abs(base[:, 0]), base[:, 1], base[:, 2]
    shoulder, neck = joints["upperarm01.L"][1], joints["neck01"][1]
    waist = joints["spine04"][1][1] - 0.03
    knee = joints["lowerleg01.L"][1][1]
    neckline = np.sqrt(x**2 + (y - neck[1] - 0.035) ** 2 + (z - neck[2] - 0.02) ** 2) - 0.105
    armpit = shoulder[1] - 0.10
    # Round the scye toward the armpit and finish inside the deltoid.
    inset = 0.026 + 0.012 * np.exp(-(((y - shoulder[1] + 0.047) / 0.062) ** 2))
    armhole = shoulder[0] - inset - x + 0.94 * np.clip(armpit + 0.028 - y, 0, None)
    below_neck = neck[1] + 0.03 - y - 0.8 * np.clip(z - neck[2] - 0.04, 0, None)  # keeps the chin bare
    torso = 0.30 - x
    return {
        "top": np.minimum.reduce([neckline, armhole, below_neck, y - waist + 0.02]),
        "shorts": np.minimum.reduce([waist - y, y - knee - 0.05, torso]),
    }


def cut(faces, field, tables):
    """Clip faces where the field crosses zero, so hems are smooth instead of following mesh edges.

    Cut points are appended to every per-vertex table by interpolation.
    """
    uvs, blends, new_uvs, cache, kept = tables.pop("uv"), [], [], {}, []
    count = len(field)
    seam = {}

    def crossing(p, q):
        key = (p, q) if p < q else (q, p)
        if key not in cache:
            (v0, t0), (v1, t1) = key
            f = field[v0] / (field[v0] - field[v1])
            if (v0, v1) not in seam:
                seam[v0, v1] = count + len(blends)
                blends.append((v0, v1, f))
            cache[key] = (seam[v0, v1], len(uvs) + len(new_uvs))
            new_uvs.append(uvs[t0] * (1 - f) + uvs[t1] * f)
        return cache[key]

    for face in faces:
        shape = []
        for p, q in zip(face, face[1:] + face[:1]):
            if field[p[0]] > 0:
                shape.append(p)
            if (field[p[0]] > 0) != (field[q[0]] > 0):
                shape.append(crossing(p, q))
        if len(shape) >= 3:
            kept.append(shape)
    v0, v1 = np.array([b[0] for b in blends]), np.array([b[1] for b in blends])
    f = np.array([b[2] for b in blends])[:, None]
    grown = {k: np.vstack([t, t[v0] * (1 - f) + t[v1] * f]) for k, t in tables.items()}
    return kept, np.vstack([uvs, new_uvs]), grown


def encode(path, size, shade: Path | None = None):
    image = Image.open(path).convert("RGB").resize((size, size), Image.Resampling.LANCZOS)
    if shade:
        ao = np.asarray(Image.open(shade).convert("L").resize((size, size)), dtype="f")[..., None] / 255
        image = surfaces.pixels(np.asarray(image, dtype="f") * (0.4 + 0.6 * ao))
    return surfaces.jpeg(image, 88)


def main(assets: Path, who: str, out: Path) -> None:
    spec, pack = BODIES[who], assets / "pack"
    obj = read_obj(assets / "base/base.obj")
    base = obj.verts + read_target(
        assets / f"targets/african-{spec['sex']}-young.target.gz", len(obj.verts)
    )
    body_faces = [f for g, f in obj.faces if g == "body"]
    base[:, 1] -= base[np.unique([c[0] for f in body_faces for c in f]), 1].min()

    bones, raw = read_rig(assets / "base/default.mhskel", assets / "base/default_weights.mhw", base)
    joints, weights = reduce_rig(bones, raw, len(base))
    real_faces = [f for g, f in obj.faces if not g.startswith("joint-")]
    morphs = {
        name: sum(read_target(assets / "targets" / UNIT.format(u), len(base)) for u in units)
        for name, units in FACE_MORPHS.items()
    } | breath_morphs(base, real_faces, joints)
    # Other face shapes stay on the head, so every choice shares one skeleton and one set of animations.
    on_head = weights[:, [KEPT.index(j) for j in HEAD_JOINTS]].sum(axis=1, keepdims=True)
    own = read_target(assets / f"targets/african-{spec['sex']}-young.target.gz", len(base))
    for name, shape in FACES.items():
        delta = read_target(assets / f"targets/{shape}-{spec['sex']}-young.target.gz", len(base)) - own
        anchor = np.average(delta, axis=0, weights=weights[:, KEPT.index("neck03")])
        morphs[name] = (delta - anchor) * on_head

    # Keep the skeleton sampler on the original measurements. Ease the brow
    # and mouth at rest, retaining the original extremes of the expression rig.
    measurements = base
    original_joint = weights.argmax(axis=1)
    base = relax(base, morphs, joints["eye.L"][1], who)
    normals = vertex_normals(base, body_faces)

    # A fifth weight popping in and out of the four exported influences pulls the
    # binding into spikes. Move the inner shoulder's arm rotation to the clavicle.
    x, y = abs(base[:, 0]), base[:, 1]
    band = np.clip((0.153 - x) / 0.049, 0, 1) * np.clip(
        (y - joints["upperarm01.L"][1][1] + 0.075) / 0.055, 0, 1
    )
    for side in SIDES:
        arm, clavicle = (KEPT.index(b + "." + side) for b in ("upperarm01", "clavicle"))
        transfer = weights[:, arm] * band**2 * (3 - 2 * band)
        weights[:, arm] -= transfer
        weights[:, clavicle] += transfer

    glb = Glb()
    nodes = {}
    for name, (parent, head) in joints.items():
        origin = joints[parent][1] if parent else np.zeros(3)
        nodes[name] = glb.add(
            "nodes", {"name": name, "translation": [round(float(v), 6) for v in head - origin]}
        )
        if parent:
            glb.doc["nodes"][nodes[parent]].setdefault("children", []).append(nodes[name])
    glb.doc["scenes"][0]["nodes"].append(nodes["root"])
    inverse = np.tile(np.eye(4), (len(joints), 1, 1))
    inverse[:, 3, :3] = [-head for _, head in joints.values()]  # column-major translation
    skin = glb.add(
        "skins",
        {
            "joints": list(nodes.values()),
            "skeleton": nodes["root"],
            "inverseBindMatrices": glb.accessor(inverse.reshape(-1, 16), FLOAT, "MAT4", None),
        },
    )
    stats = {}
    glb.doc["extensionsUsed"] = ["KHR_materials_clearcoat", "KHR_materials_sheen", "KHR_materials_specular"]

    def material(
        name,
        texture=None,
        colour=(1, 1, 1, 1),
        rough=0.7,
        alpha="OPAQUE",
        two_sided=False,
        normal=None,
        strength=1.0,
        mr=None,
    ):
        pbr = {"baseColorFactor": list(colour), "metallicFactor": 0, "roughnessFactor": rough}
        if texture:
            pbr["baseColorTexture"] = {"index": glb.texture(*texture)}
        entry = {"name": name, "pbrMetallicRoughness": pbr}
        if normal is not None:
            entry["normalTexture"] = {"index": normal, "scale": strength}
        if mr is not None:
            pbr["metallicRoughnessTexture"] = {"index": mr}
        if name.startswith("outfit:"):
            entry["extensions"] = {
                "KHR_materials_sheen": {
                    "sheenColorFactor": [0.095, 0.095, 0.095],
                    "sheenRoughnessFactor": 0.79,
                }
            }
        if name == "eyes":
            entry["extensions"] = {
                "KHR_materials_clearcoat": {"clearcoatFactor": 0.14, "clearcoatRoughnessFactor": 0.19},
                "KHR_materials_specular": {"specularFactor": 0.16},
            }
        if name.startswith("hair:"):
            entry["extensions"] = {"KHR_materials_specular": {"specularFactor": 0.22}}
        if alpha == "MASK":
            entry["alphaCutoff"] = 0.32
        if name in ("hair:short", "hair:afro"):
            entry["extensions"]["KHR_materials_specular"]["specularFactor"] = 0.08
        if two_sided or alpha != "OPAQUE":
            entry["doubleSided"] = True
        if alpha != "OPAQUE":
            entry["alphaMode"] = alpha
        return glb.add("materials", entry)

    def emit(
        name,
        faces,
        verts,
        uvs,
        skinning,
        deltas,
        mat,
        shading=None,
        colours=None,
        stitch_uv=None,
        required=(),
    ):
        v, t, index = split(faces)
        shading = vertex_normals(verts, faces) if shading is None else shading
        shading = unit(shading)
        shading[np.linalg.norm(shading, axis=1) < 0.5] = [0, 1, 0]
        top = np.argsort(-skinning[v], axis=1)[:, :4]
        w = np.take_along_axis(skinning[v], top, axis=1)
        w = np.maximum(w, 0)
        w /= w.sum(axis=1, keepdims=True)
        uv = np.column_stack([uvs[t, 0], 1 - uvs[t, 1]])
        assert len(v) <= 65535
        primitive = {
            "attributes": {
                "POSITION": glb.accessor(verts[v], FLOAT, "VEC3", bounds=True),
                "NORMAL": glb.accessor(shading[v], FLOAT, "VEC3"),
                "TEXCOORD_0": glb.accessor(uv, FLOAT, "VEC2"),
                "JOINTS_0": glb.accessor(np.where(w > 0, top, 0), USHORT, "VEC4"),
                "WEIGHTS_0": glb.accessor(w, FLOAT, "VEC4"),
            },
            "indices": glb.accessor(index, USHORT, "SCALAR", 34963),
            "material": mat,
        }
        if "normalTexture" in glb.doc["materials"][mat]:
            frame = tangents(verts[v], uv, shading[v], index)
            primitive["attributes"]["TANGENT"] = glb.accessor(frame, FLOAT, "VEC4")
        if stitch_uv is not None:
            primitive["attributes"]["TEXCOORD_1"] = glb.accessor(stitch_uv[t], FLOAT, "VEC2")
            pbr = glb.doc["materials"][mat]["pbrMetallicRoughness"]
            pbr["baseColorTexture"] = {"index": stitch, "texCoord": 1}
        if colours is not None:
            primitive["attributes"]["COLOR_0"] = glb.accessor(colours[v], FLOAT, f"VEC{colours.shape[1]}")
        for n, d in deltas.items():
            if not np.isfinite(d).all():
                raise ValueError(f"{name}: morph {n} is not finite")
        used = {n: d for n, d in deltas.items() if n in required or np.abs(d[v]).max() > 1e-4}
        mesh = {"name": name, "primitives": [primitive]}
        if used:
            primitive["targets"] = [
                {"POSITION": glb.accessor(d[v], FLOAT, "VEC3", bounds=True)} for d in used.values()
            ]
            mesh |= {"weights": [0.0] * len(used), "extras": {"targetNames": list(used)}}
        node = glb.add("nodes", {"name": f"mesh:{name}", "mesh": glb.add("meshes", mesh), "skin": skin})
        glb.doc["scenes"][0]["nodes"].append(node)
        stats[name] = {"triangles": len(index) // 3, "morphs": len(used)}

    def emit_proxy(name, path, mat):
        proxy = path if isinstance(path, Proxy) else Proxy(pack / path)
        verts = proxy.fit(base)
        deltas = {n: proxy.fit(base + d) - verts for n, d in morphs.items()}
        faces = [f for _, f in proxy.obj.faces]
        uv = proxy.obj.uvs
        skinning = proxy.blend(weights)
        if name == "eyes":
            # Discard the separate transparent shell. Its opaque UV patch would hide both irises.
            faces = [f for f in faces if not all(uv[t, 0] > 0.87 and uv[t, 1] < 0.13 for _, t in f)]
        if name == "lashes":
            lash_fit(proxy.obj, verts, deltas)
        if name == "hair:ponytail":
            # The extra strips end in square tabs across the temples. Keep
            # the swept volume and the tail, including its loose strands.
            labels = components(proxy.obj)
            sizes = np.bincount(labels)
            front = np.unique(labels[verts[:, 2] > joints["eye.L"][1][2] - 0.054])
            remove = {i for i in front if sizes[i] < 100}
            faces = [f for f in faces if labels[f[0][0]] not in remove]
        if name in ("outfit:sport", "hair:braid", "hair:ponytail"):
            chosen = None
            if name.startswith("hair:"):
                # Refine the crown, keeping thin flyaway cards and braid lengths light.
                eye = joints["eye.L"][1][1]
                chosen = []
                for face in faces:
                    patch = verts[[v for v, _ in face]]
                    chosen.append(
                        patch[:, 1].mean() > eye + 0.03
                        and np.linalg.norm(np.ptp(patch, axis=0))
                        > (0.016 if name == "hair:ponytail" else 0.022)
                    )
            patches, uv, data = refine(
                faces,
                uv,
                dict(verts=verts, weights=skinning, **deltas),
                vertex_normals(verts, faces),
                chosen,
            )
            faces = [f for patch in patches for f in patch]
            verts, skinning = data.pop("verts"), data.pop("weights")
            deltas = data
        if name == "brows":
            # Ease the sharp inside angle of the brows in the neutral pose.
            arch = np.exp(-(((abs(verts[:, 0]) - 0.037) / 0.014) ** 2))
            verts[:, 1] += 0.0035 * np.exp(-(((abs(verts[:, 0]) - 0.013) / 0.019) ** 2))
            verts[:, 1] -= (0.0025 if who == "woman" else 0.0012) * arch
            verts[:, 1] -= 0.18 * (verts[:, 1] - joints["eye.L"][1][1] - 0.014)
        shading = None
        if name == "eyes":
            # The iris recess is behind a convex tear film. Shade the film, not the recess.
            origin = np.array([joints["eye.L" if x > 0 else "eye.R"][1] for x in verts[:, 0]])
            shading = unit(verts - origin)
        emit(name, faces, verts, uv, skinning, deltas, mat, shading=shading)
        return proxy

    hidden: dict[str, set[int]] = {}
    if spec["suit"]:
        folder = pack / "clothes" / spec["suit"]
        cloth = encode(
            folder / f"{spec['suit']}_diffuse.png", 1024, shade=folder / f"{spec['suit']}_ao.png"
        )
        hidden["sport"] = emit_proxy(
            "outfit:sport",
            f"clothes/{spec['suit']}/{spec['suit']}.mhclo",
            material(
                "outfit:sport",
                cloth,
                rough=0.82,
                two_sided=True,
                normal=glb.texture(
                    *surfaces.png(
                        Image.open(folder / f"{spec['suit']}_normal.png")
                        .convert("RGB")
                        .resize((1024, 1024))
                    )
                ),
            ),
        ).deleted

    form = [f for g, f in obj.faces if g == "helper-tights"]  # smooth clothing form, clear of body detail
    form_normals = vertex_normals(base, form)
    knit = glb.texture(*surfaces.knit())
    stitch = glb.texture(*surfaces.topstitch())
    body_tri = np.array([[v for v, _ in f] for f in triangles(body_faces)])
    original_fields = garment_fields(base, joints)
    for name, field in original_fields.items():
        top = name == "top"
        selected = [face for face in form if any(field[v] > -0.055 for v, _ in face)]
        tables = {
            "verts": base,
            "weights": weights,
            "normals": form_normals,
            **{k: d for k, d in morphs.items() if k.endswith("Breath")},
        }
        patches, uv, grown = refine(selected, obj.uvs, tables, form_normals)
        field2 = garment_fields(grown["verts"], joints)[name]
        faces, uv, grown = cut([f for patch in patches for f in patch], field2, dict(uv=uv, **grown))
        # Sample the tension ridges more finely than the surrounding panels.
        height = grown["verts"][:, 1]
        waist = joints["spine04"][1][1] - 0.03
        d = (height - waist) * (1 if top else -1)
        focus = [
            (0.025 if top else 0.065) < d[[v for v, t in f]].mean() < (0.19 if top else 0.205)
            for f in faces
        ]
        patches, uv, grown = refine(faces, uv, grown, unit(grown["normals"]), focus)
        faces = [f for patch in patches for f in patch]
        distance = np.maximum(garment_fields(grown["verts"], joints)[name], 0)
        n = unit(grown.pop("normals"))
        ids = np.unique([v for f in faces for v, _ in f])
        if top:
            fit_edges(grown, n, ids, base, body_tri, normals, weights, morphs, distance, joints)
        allowance = (0.003 if top else 0.0027) + (0.0028 if top else 0.00065) * np.clip(
            distance / 0.03, 0, 1
        )
        if top:
            # The shirt laps over the waistband. Keep enough room for both thicknesses.
            bottom = joints["spine04"][1][1] - 0.05
            allowance += 0.0013 * np.clip(
                (grown["verts"][:, 1] - joints["upperarm01.L"][1][1] + 0.12) / 0.09, 0, 1
            )
            allowance += 0.0057 * np.clip((bottom + 0.062 - grown["verts"][:, 1]) / 0.053, 0, 1)
        allowance += folds(grown["verts"], joints, top) * np.clip(distance / 0.018, 0, 1)
        grown["verts"] += n * allowance[:, None]
        if top:
            x, y, z = grown["verts"].T
            if who == "woman":
                # Tension across the front panel spans the centre. Ease the bridge
                # out gradually toward the side seams and the lower ribs.
                levels = np.array([1.10, 1.135, 1.16, 1.185, 1.21, 1.23, 1.25, 1.27, 1.29, 1.32, 1.35])
                depth = np.array(
                    [0.164, 0.167, 0.171, 0.177, 0.181, 0.180, 0.174, 0.162, 0.15, 0.134, 0.113]
                )
                goal = np.interp(y, levels, depth) - 0.008 * (x / 0.1) ** 2
                mask = np.clip((z - 0.085) / 0.045, 0, 1) * np.clip((0.137 - abs(x)) / 0.055, 0, 1)
                mask *= np.clip((y - 1.10) / 0.06, 0, 1) * np.clip((1.35 - y) / 0.045, 0, 1)
                z += mask * (0.5 * (goal - z + np.hypot(goal - z, 0.003)))
        faces, uv, grown, colors, seam_uv = binding(faces, uv * 395, grown, n)
        verts, skinning = grown.pop("verts"), grown.pop("weights")
        emit(
            f"outfit:fitted:{name}",
            faces,
            verts,
            uv,
            skinning,
            grown,
            material(
                f"outfit:fitted:{name}",
                colour=FITTED[name],
                rough=0.8,
                two_sided=True,
                normal=knit,
                strength=0.67,
            ),
            colours=colors,
            stitch_uv=seam_uv,
        )

    tones, skin_normal, mr = surfaces.skins(pack, SKINS, spec["sex"], body_faces, obj.uvs, base, joints)
    skin_texture = material(
        "skin", tones["dark"], rough=1.0, normal=glb.texture(*skin_normal), mr=glb.texture(*mr)
    )
    # Spend the geometry budget on coarse limb contours. Refine before separating
    # clothing variants so duplicated boundary positions, weights and normals agree.
    chosen = []
    for f in body_faces:
        pts = base[[v for v, t in f]]
        extent = np.ptp(pts, axis=0)
        chosen.append(
            np.linalg.norm(extent) > 0.034
            or (pts[:, 1].min() > joints["eye.L"][1][1] + 0.018 and np.linalg.norm(extent) > 0.014)
        )
    patches, body_uv, surface = refine(
        body_faces, obj.uvs, dict(verts=base, weights=weights, **morphs), normals, chosen
    )
    body_pos, body_weights = surface.pop("verts"), surface.pop("weights")
    body_n = vertex_normals(body_pos, [f for patch in patches for f in patch])
    pieces: dict[str, list] = {}
    covered = np.maximum.reduce(list(garment_fields(body_pos, joints).values())) > 0.002
    for face, patch in zip(body_faces, patches):
        sport = "sport" in hidden and all(c[0] in hidden["sport"] for c in face)
        for piece in patch:
            fitted = all(covered[v] for v, _ in piece)
            if fitted and (sport or not spec["suit"]):
                continue
            layer = "sport" if sport else "fitted" if fitted else ""
            pieces.setdefault(layer, []).append(piece)
    for under, faces in pieces.items():
        emit(
            f"body:under:{under}" if under else "body",
            faces,
            body_pos,
            body_uv,
            body_weights,
            surface,
            skin_texture,
            shading=body_n,
            required=("bellyBreath",) if who == "woman" else (),
        )
    emit_proxy(
        "eyes",
        "eyes/high-poly/high-poly.mhclo",
        material("eyes", surfaces.iris(pack / "eyes/materials/brown_eye.png"), rough=0.39),
    )
    emit_proxy(
        "teeth",
        "teeth/teeth_base/teeth_base.mhclo",
        material("teeth", encode(pack / "teeth/teeth_base/teeth.png", 256), rough=0.3),
    )
    emit_proxy(
        "tongue",
        "tongue/tongue01/tongue01.mhclo",
        material("tongue", encode(pack / "tongue/tongue01/tongue01_diffuse.png", 128), rough=0.4),
    )
    for name, folder in (
        ("brows", "eyebrows/eyebrow004" if who == "man" else "eyebrows/eyebrow002"),
        ("lashes", "eyelashes/eyelashes02"),
    ):
        stem = folder.split("/")[1]
        emit_proxy(
            name,
            f"{folder}/{stem}.mhclo",
            material(name, surfaces.fibres(pack / folder / f"{stem}.png", name), rough=0.77, alpha="BLEND"),
        )
    scalp = coils.scalp(
        body_pos,
        np.array([[v for v, _ in t] for t in triangles(pieces[""])]),
        body_n,
        body_weights,
        surface,
        joints["eye.L"][1],
        who,
    )
    for style in ("afro", "short"):
        name = f"hair:{style}"
        source_motion = None
        if style == "short":
            # The scalp has no smile delta. Retain the original sideburn motion.
            proxy = Proxy(pack / "hair/short04/short04.mhclo")
            rest = proxy.fit(base)
            source_motion = rest, proxy.fit(base + morphs["smile"]) - rest
        mat = material(
            name,
            coils.fibres(style == "afro"),
            colour=(1, 0.74, 0.57, 1),
            rough=0.96,
            alpha="MASK" if style == "afro" else "BLEND",
        )
        emit(name, mat=mat, **coils.grow(style, scalp, source_motion))
    for style, folder in HAIR_PROXIES.items():
        name = f"hair:{style}"
        source = next((pack / "hair" / folder).glob("*_diffuse.png"))
        proxy = Proxy(pack / f"hair/{folder}/{folder}.mhclo")
        emit_proxy(
            name,
            proxy,
            material(
                name,
                surfaces.fibres(source, style, proxy.obj, proxy.fit(base), joints["eye.L"][1]),
                colour=(1, 0.62, 0.45, 1),
                rough=0.79,
                alpha="BLEND",
            ),
        )

    out.mkdir(parents=True, exist_ok=True)
    size = glb.write(out / f"{who}.glb")
    if size > 14_000_000:
        raise ValueError(f"{who} exceeds the GLB budget at {size:,} bytes")
    for tone, (data, _) in tones.items():
        (out / f"{who}-skin-{tone}.jpg").write_bytes(data)
    solid = np.unique([c[0] for f in body_faces for c in f])[::11]
    surface = [[int(original_joint[i]), *(round(float(v), 4) for v in measurements[i])] for i in solid]
    skeleton = {
        "height": round(float(measurements[:, 1].max()), 4),
        "morphs": list(morphs),
        "surface": surface,
        "joints": [
            {"name": n, "parent": p, "position": [round(float(v), 5) for v in h]}
            for n, (p, h) in joints.items()
        ],
    }
    (out / f"{who}.skeleton.json").write_text(json.dumps(skeleton, separators=(",", ":")) + "\n")
    print(json.dumps({"file": f"{who}.glb", "MB": round(size / 1e6, 2), "meshes": stats}, indent=1))


if __name__ == "__main__":
    if len(sys.argv) != 4 or sys.argv[2] not in BODIES:
        sys.exit(__doc__)
    main(Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]))
