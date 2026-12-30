"""Mesh operations in metres. Keep position and UV topology separate through cuts."""

import itertools

import numpy as np
from scipy.sparse import csr_matrix


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-12)


def tangents(pos, uv, n, indices):
    """Angle-weighted tangent frames in final glTF UV space, including mirrored islands."""
    tri = indices.reshape(-1, 3)
    a, b, c = tri.T
    e1, e2 = pos[b] - pos[a], pos[c] - pos[a]
    s, t = uv[b] - uv[a], uv[c] - uv[a]
    det = s[:, 0] * t[:, 1] - s[:, 1] * t[:, 0]
    sign = np.sign(det)[:, None]
    u = unit(e1 * t[:, 1:] - e2 * s[:, 1:]) * sign
    v = unit(e2 * s[:, :1] - e1 * t[:, :1]) * sign
    du, dv = np.zeros_like(n), np.zeros_like(n)
    for i, j, k in ((a, b, c), (b, c, a), (c, a, b)):
        left, right = pos[j] - pos[i], pos[k] - pos[i]
        angle = np.arctan2(np.linalg.norm(np.cross(left, right), axis=1), (left * right).sum(1))
        np.add.at(du, i, u * angle[:, None])
        np.add.at(dv, i, v * angle[:, None])
    du -= n * (du * n).sum(1, keepdims=True)
    bad = np.linalg.norm(du, axis=1) < 1e-9
    du[bad] = np.cross(n[bad], np.eye(3)[abs(n[bad]).argmin(1)])
    du = unit(du)
    return np.column_stack([du, np.where((np.cross(n, du) * dv).sum(1) < 0, -1, 1)])


def refine(faces, uv, tables, normals, chosen=None):
    """Split curved patches, sharing new edge points even across texture seams.

    Project midpoint chords toward both endpoint tangent planes. Transition fans
    let dense eyelids and small fingers stay intact without introducing T-junctions.
    """
    pos = tables["verts"]
    edges, texture_edges, rows, uv_rows, result = {}, {}, [], [], []
    for i, face in enumerate(faces):
        if chosen is None or chosen[i]:
            for (a, _), (b, _) in zip(face, face[1:] + face[:1]):
                key = min(a, b), max(a, b)
                edges.setdefault(key, len(pos) + len(edges))
    rows.extend(edges)
    for face in faces:
        ring = []
        for p, q in zip(face, face[1:] + face[:1]):
            ring.append(p)
            a, s = p
            b, t = q
            mid = edges.get((min(a, b), max(a, b)))
            if mid is not None:
                key = min(s, t), max(s, t)
                if key not in texture_edges:
                    texture_edges[key] = len(uv) + len(uv_rows)
                    uv_rows.append(key)
                ring.append((mid, texture_edges[key]))
        if len(ring) == len(face):
            result.append([face])
            continue
        centre = len(pos) + len(rows), len(uv) + len(uv_rows)
        rows.append([v for v, _ in face])
        uv_rows.append([t for _, t in face])
        if len(ring) == 2 * len(face):
            result.append([[ring[k], ring[k + 1], centre, ring[k - 1]] for k in range(0, len(ring), 2)])
        else:
            result.append([[a, b, centre] for a, b in zip(ring, ring[1:] + ring[:1])])

    def interpolator(groups, n):
        sizes = np.array([len(g) for g in groups])
        return csr_matrix(
            (np.repeat(1 / sizes, sizes), [i for g in groups for i in g], np.r_[0, sizes.cumsum()]),
            shape=(len(groups), n),
        )

    mix = interpolator(rows, len(pos))
    full = {k: np.vstack([v, mix @ v]) for k, v in tables.items()}
    n = unit(mix @ normals)
    # Half of the tangent-plane correction approximates the circular arc.
    i, j = mix.nonzero()
    lift = ((pos[j] - full["verts"][len(pos) + i]) * normals[j]).sum(1)
    h = np.bincount(i, weights=lift * mix.data)
    full["verts"][len(pos) :] += n * np.clip(h * 0.5, -0.002, 0.002)[:, None]
    return result, np.vstack([uv, interpolator(uv_rows, len(uv)) @ uv]), full


def binding(faces, uv, data, normals):
    """Roll each cut loop over a raised piping cord and return it toward the skin."""
    edges = {}
    for face in faces:
        for a, b in zip(face, face[1:] + face[:1]):
            if (b[0], a[0]) in edges:
                del edges[b[0], a[0]]
            else:
                edges[a[0], b[0]] = (a, b)
    ids = np.unique(list(edges))
    pos = data["verts"]
    n = normals[ids]
    lookup = np.full(len(pos), -1)
    lookup[ids] = np.arange(len(ids))
    # Fair small kinks left by polygon clipping. Apply the same local stencil to
    # weights and breathing deltas, so the trim does not shear during movement.
    previous = {b: a for a, b in edges}
    following = dict(edges.keys())
    left = [previous[i] for i in ids]
    right = [following[i] for i in ids]
    for _ in range(3):
        for values in data.values():
            values[ids] = 0.60 * values[ids] + 0.20 * (values[left] + values[right])
    direction = np.zeros_like(pos)
    for a, b in edges:
        direction[a] += pos[b] - pos[a]
        direction[b] += pos[b] - pos[a]
    outward = unit(np.cross(direction[ids], n))
    # Follow each directed loop. Give the rolled strip its own UV chart in metres,
    # with an integer repeat count at the closing seam.
    loops = []
    pending = dict(edges)
    successor = dict(edges.keys())
    chart = []
    while pending:
        start = next(iter(pending))[0]
        loop = [start]
        while (loop[-1], successor[loop[-1]]) in pending:
            a, b = loop[-1], successor[loop[-1]]
            pending.pop((a, b))
            loop.append(b)
        assert loop[-1] == start
        length = np.r_[0, np.cumsum(np.linalg.norm(np.diff(pos[loop], axis=0), axis=1))]
        u = length / length[-1] * max(1, round(length[-1] / 0.046))
        loops.append((lookup[loop], len(chart)))
        chart.extend(u)
    profile = [
        (1.0, 0.65, 0.66),
        (1.7, 0.65, 0.95),
        (4.6, 0.72, 0.90),
        (5.3, 0.25, 0.81),
        (5.5, -0.95, 0.62),
        (5.0, -3.15, 0.49),
    ]
    out = list(faces)
    colors = [np.ones((len(pos), 3))]
    points = [pos]
    last = ids
    strip = [
        np.column_stack([chart, np.full(len(chart), h / 0.046)])
        for h in (0, 0.0012, 0.0019, 0.0048, 0.0057, 0.0069, 0.0092)
    ]
    for step, (width, raised, shade) in enumerate(profile):
        ring = len(pos) + step * len(ids) + np.arange(len(ids))
        points.append(pos[ids] + (outward * width + n * raised) * 0.001)
        colors.append(np.full((len(ids), 3), shade))
        for loop, offset in loops:
            for k, (i, j) in enumerate(itertools.pairwise(loop)):
                t = len(uv) + len(chart) * step + offset + k
                r = t + len(chart)
                out.append([(last[j], t + 1), (last[i], t), (ring[i], r), (ring[j], r + 1)])
        last = ring
    stitch_uv = np.vstack([np.zeros((len(uv), 2)), *[row * [1.0, 4.6] for row in strip]])
    uv = np.vstack([uv, *strip])
    grown = {k: np.vstack([v, *([v[ids]] * len(profile))]) for k, v in data.items() if k != "verts"}
    grown["verts"] = np.vstack(points)
    return out, uv, grown, np.vstack(colors), stitch_uv


def folds(pos, joints, top):
    x, y, z = pos.T
    waist = joints["spine04"][1][1] - 0.03
    side = np.clip((abs(x) - 0.04) / 0.09, 0, 1)
    q = (y - waist) if top else (waist - y)
    # A pair of asymmetric tension lines drawn diagonally toward the side seams.
    bend = 0.033 * np.sin(13 * x + 0.5) + 0.052 * side + 0.016 * np.sin(21 * z)
    d = q - bend - (0.064 if top else 0.102)
    ridge = np.exp(-((d / 0.018) ** 2)) - 0.56 * np.exp(-(((d + 0.021) / 0.016) ** 2))
    secondary = np.exp(-(((d - 0.044 + 0.022 * np.cos(15 * x)) / 0.016) ** 2))
    return (0.0021 + 0.0025 * side) * (ridge + 0.63 * secondary) * np.clip(q / 0.04, 0, 1)


def fit_edges(data, n, ids, base, body, normals, weights, morphs, distance, joints):
    """Drape the scye and collar onto the nearest body triangles, including their rig."""
    from scipy.spatial import cKDTree

    y = data["verts"][:, 1]
    shoulder = joints["upperarm01.L"][1][1]
    ids = ids[(distance[ids] < 0.043) & (y[ids] > shoulder - 0.21)]
    q = data["verts"][ids]
    candidates = body[(base[body, 1].max(1) > shoulder - 0.23) & (base[body, 1].min(1) < shoulder + 0.14)]
    tree = cKDTree(base[candidates].mean(1))
    tri = candidates[tree.query(q, k=20)[1]]
    a, b, c = (base[tri[:, :, k]] for k in range(3))

    def dot(a, b):
        return (a * b).sum(-1)

    ab, ac, ap = b - a, c - a, q[:, None] - a
    xx, xy, yy, xp, yp = dot(ab, ab), dot(ab, ac), dot(ac, ac), dot(ab, ap), dot(ac, ap)
    det = np.maximum(xx * yy - xy**2, 1e-18)
    v, w = (yy * xp - xy * yp) / det, (xx * yp - xy * xp) / det
    bary = np.maximum(np.stack([1 - v - w, v, w], -1), 0)
    bary /= bary.sum(-1, keepdims=True)
    near = (base[tri] * bary[..., None]).sum(2)
    # Favour surfaces facing the cloth, especially where arm and torso meet.
    penalty = 0.012 * (1 - dot(n[ids, None], normals[tri].mean(2)))
    error = np.linalg.norm(near - q[:, None], axis=2) + penalty
    pick = np.arange(len(q)), error.argmin(1)
    indices, coeff = tri[pick], bary[pick]
    blend = np.clip(1 - distance[ids, None] / 0.043, 0, 1) ** 1.25

    def follow(dest, source):
        target = np.einsum("ij,ijk->ik", coeff, source[indices])
        dest[ids] += (target - dest[ids]) * blend

    follow(data["verts"], base)
    follow(data["weights"], weights)
    follow(n, normals)
    n[ids] = unit(n[ids])
    for k in ("bellyBreath", "chestBreath"):
        follow(data[k], morphs[k])
