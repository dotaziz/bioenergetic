"""Fit and shade the CC0 hair meshes directly, without overlaying the skin."""

import numpy as np
from scipy.sparse import csr_matrix
from scipy.spatial import cKDTree


def components(obj):
    from scipy.sparse.csgraph import connected_components

    edges = np.array([(a[0], b[0]) for _, f in obj.faces for a, b in zip(f, f[1:] + f[:1])])
    graph = csr_matrix((np.ones(len(edges)), edges.T), shape=(len(obj.verts),) * 2)
    return connected_components(graph, directed=False)[1]


def lash_fit(obj, pos, deltas):
    """Contract each strip along its own rows toward the attached eyelid."""
    # The source has 25 roots on each eye, followed by four rings of tips.
    pairs = [(a[0], b[0]) for _, f in obj.faces for a, b in zip(f, f[1:] + f[:1])]
    adj = [[] for _ in pos]
    for i, j in pairs:
        adj[i].append(j)
        adj[j].append(i)
    # Each connected strip has five rows. Trace from the low-index (lid) row.
    from scipy.sparse.csgraph import connected_components

    edges = np.array(pairs)
    count, labels = connected_components(
        csr_matrix((np.ones(len(edges)), edges.T), shape=(len(pos),) * 2), directed=False
    )
    for comp in range(count):
        ids = np.flatnonzero(labels == comp)
        rows = len(ids) // 5
        roots = ids[:rows]
        owner = {i: i for i in roots}
        frontier = list(roots)
        for _ in range(4):
            new = []
            for i in frontier:
                for j in adj[i]:
                    if j not in owner:
                        owner[j] = owner[i]
                        new.append(j)
            frontier = new
        assert len(owner) == len(ids)
        anchor = np.array([owner[i] for i in ids])
        scale = 0.48 - 0.21 * np.clip((abs(pos[anchor, 0]) - 0.034) / 0.007, 0, 1)
        for values in (pos, *deltas.values()):
            values[ids] = values[anchor] + (values[ids] - values[anchor]) * scale[:, None]
        # Fold only the outermost tips inward on wider lids.
        bend = 0.5 * np.clip((abs(pos[ids, 0]) - 0.0445) / 0.002, 0, 1)
        for values in (pos, *deltas.values()):
            values[ids, 0] += bend * (values[anchor, 0] - values[ids, 0])
        pos[ids, 2] -= 0.00045 * np.clip((abs(pos[ids, 0]) - 0.035) / 0.008, 0, 1)


def rooted_alpha(alpha, shade, obj, vertices, eye):
    """Bake a feathered temple curve into the existing shell's UV islands.

    Work in head coordinates, so strand direction survives mirrored UVs. Exclude
    stacked flyaway cards that reuse the same small texture patch.
    """
    size = len(alpha)
    xyz = vertices - [0, eye[1], eye[2] - 0.084]
    x, y, z = xyz.T
    angle = np.arctan2(x, z)
    profile = [0.061, 0.066, 0.068, 0.052, 0.021, 0.005]
    line = np.interp(abs(angle), [0, 0.27, 0.54, 0.76, 0.96, 1.20], profile)
    height = y - line
    lab = components(obj)
    large = np.bincount(lab)[lab] > 300
    tex = obj.uvs * [size, -size] + [0, size]
    # Oversample the patch, then interpolate into texels including a 2-pixel gutter.
    samples, fields = [], []
    for _, face in obj.faces:
        vs, ts = np.array(face).T
        if not large[vs[0]] or z[vs].max() < 0.022 or height[vs].min() > 0.035:
            continue
        for i in range(1, len(vs) - 1):
            ids = [0, i, i + 1]
            texels = tex[ts[ids]]
            n = max(3, int(np.ptp(texels, axis=0).max() / 2) + 1)
            a, b = np.triu_indices(n + 1)
            weights = np.stack([a, b - a, n - b], axis=1) / n
            samples.append(weights @ texels)
            fields.append(weights @ np.stack([angle[vs[ids]], height[vs[ids]], z[vs[ids]]], axis=1))
    pts = np.vstack(samples)
    values = np.vstack(fields)
    yy, xx = np.mgrid[:size, :size]
    valid = np.zeros(alpha.shape, bool)
    ix, iy = np.clip(pts.astype(int), 0, size - 1).T
    valid[iy, ix] = True
    from scipy.ndimage import maximum_filter

    area = np.where(maximum_filter(valid, size=7))
    dist, near = cKDTree(pts).query(np.stack([xx[area] + 0.5, yy[area] + 0.5], 1), k=4)
    coeff = 1 / (0.12 + dist**2)
    theta, h, depth = (np.einsum("ij,ijk->ik", coeff, values[near]) / coeff.sum(1, keepdims=True)).T
    # Narrow, irregular roots comb away from the temple on a tied style.
    slope = 0.62
    phase = theta * 84 - slope * h * 1000 * np.tanh(5 * theta)
    phase += 0.48 * np.sin(phase * 0.91 + 160 * h) + 0.36 * np.sin(phase * 1.7 + 70 * h)
    fibre = 0.5 * np.cos(phase * 4.8) + 0.3 * np.cos(phase * 2.5) + 0.2 * np.sin(phase * 9.3)
    d = h + 0.0014 * np.sin(15 * theta) + 0.001 * np.sin(31 * theta) + 0.004 * fibre
    mask = np.clip((d + 0.001) / 0.013, 0, 1)
    mask = mask * mask * (3 - 2 * mask)
    ratio = np.clip((depth - 0.024) / 0.018, 0, 1) * np.clip(3.6 - dist[:, 0], 0, 1)
    alpha[area] *= 1 - ratio * (1 - mask)
    shade[area] += 9 * fibre * ratio


def relax(base, morphs, eye, who):
    """Move the neutral pose part way towards existing targets and rebase their deltas."""
    pos = base.copy()
    lift = morphs["eyesWide"] * (0.23 if who == "woman" else 0.61)
    for side, sign in (("L", 1), ("R", -1)):
        morphs["blink" + side] -= lift * (pos[:, 0:1] * sign > 0)
    pos += lift
    morphs["eyesWide"] -= lift
    for name, fraction in [("smile", 0.29), ("browsUp", 0.23)]:
        offset = morphs[name] * fraction
        pos += offset
        morphs[name] -= offset
    # Reduce protrusion and height gently in the shared lip area. Keep the
    # crease closed and taper the change through the cheeks and philtrum.
    x, y, z = (pos - [0, eye[1] - (0.060 if who == "woman" else 0.070), eye[2]]).T
    lip = np.exp(-((x / 0.026) ** 4) - (y / 0.021) ** 4) * np.clip((z - 0.015) / 0.018, 0, 1)
    pos[:, 1] -= 0.21 * lip * y
    pos[:, 2] -= 0.0026 * lip
    pos[:, 1] += (0.0013 if who == "woman" else 0.0024) * lip * np.clip(abs(x) / 0.021, 0, 1)
    return pos
