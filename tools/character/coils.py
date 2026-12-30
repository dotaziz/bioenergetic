"""Close crop and afro grown from the final, rigged scalp. Positions in metres, lengths and fades in millimetres."""

import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter
from scipy.spatial.distance import cdist

from geometry import unit
from surfaces import pixels, png


def smooth(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def dome(man):
    """Sample the hairline densely. Halve ring resolution toward the pole."""
    rings, triangles = [], []
    start = 0
    for row, count in enumerate([56] * 12 + [28] * 4 + [14] * 2 + [7, 1]):
        a = np.arange(count) * (2 * np.pi / count)
        theta = np.minimum(a, 2 * np.pi - a)
        # Forehead, temple point, sideburn, arch above ear and rounded nape.
        height = np.interp(
            theta,
            [0, 0.30, 0.55, 0.72, 0.89, 1.01, 1.12, 1.235, 1.35, 1.57, 1.79, 1.91, 2.02, 2.25, 2.58, np.pi],
            [45, 48, 45, 36, 21, 11, -13, -9, 1, 3, 0, -16, -34, -53, -65, -69],
        )
        if man:
            height += np.interp(theta, [0, 0.9, 1.1, 1.35, 1.8, 2.1, np.pi], [3, 0, 0, 13, 9, -3, -9])
        height += 1.0 * np.sin(7 * a) + 0.8 * np.cos(13 * a)
        radius = 67 + 18 * np.cos(a) ** 2
        edge = np.arctan2(height - 12, radius)
        # Blend to even latitude circles beyond the hairline.
        t = row / 19
        elevation = t * np.pi / 2 + edge * (1 - t) ** 1.65
        rings.append(np.c_[a, elevation, (elevation - edge) * radius])
        if row:
            prev = rings[-2].shape[0]
            for i in range(prev):
                j = (i + 1) % prev
                lo, hi = start - prev + i, start - prev + j
                left, right = start + i * count // prev, start + j * count // prev
                triangles.append((lo, hi, left))
                if left != right:
                    triangles.append((hi, right, left))
        start += count
    angle, elevation, distance = np.vstack(rings).T
    horizontal = np.c_[np.sin(angle), np.zeros(start), np.cos(angle)]
    rays = horizontal * np.cos(elevation[:, None])
    rays[:, 1] = np.sin(elevation)
    # Polar mapping avoids a back seam and a pinched crown.
    disk = horizontal[:, [0, 2]] * (np.pi / 2 - elevation[:, None])
    return np.array(triangles), rays, disk, distance


def intersect(pos, tri, origin, rays):
    """First outward hit from inside the skull, excluding the external ear."""
    tri = tri[pos[tri, 1].max(1) > origin[1] - 0.102]
    a, b, c = (pos[tri] - origin).transpose(1, 0, 2)
    e, f = b - a, c - a
    normal = np.cross(e, f)
    plane = (normal * a).sum(1)
    valid = plane > 1e-12
    normal = normal[valid] / plane[valid, None]
    s = np.cross(f, a)[valid] / plane[valid, None]
    t = np.cross(a, e)[valid] / plane[valid, None]
    tri = tri[valid]
    ids, coeff = [], []
    for batch in np.array_split(rays, 24):
        inv = batch @ normal.T
        u, v = batch @ s.T, batch @ t.T
        inv[(u < -1e-8) | (v < -1e-8) | (u + v > inv + 1e-8)] = 0
        hit = inv.argmax(1)
        key = np.arange(len(hit)), hit
        assert np.all(inv[key] > 0)
        i, j = u[key] / inv[key], v[key] / inv[key]
        ids.append(tri[hit])
        coeff.append(np.c_[1 - i - j, i, j])
    return np.vstack(ids), np.vstack(coeff)


def scalp(pos, tri, normals, weights, morphs, eye, who):
    man = who == "man"
    origin = np.array([0, eye[1] + 0.012, eye[2] - (0.080 if man else 0.070)])
    faces, rays, disk, distance = dome(man)
    indices, bary = intersect(pos, tri, origin, rays)

    def sample(table):
        return np.einsum("ij,ijk->ik", bary, table[indices])

    root = sample(pos)
    n = unit(sample(normals))
    skin = np.maximum(sample(weights), 0)
    fields = {k: sample(morphs[k]) for k in ("browsUp", "smile", "faceB", "faceC")}
    return faces, disk, distance, root, n, skin, fields


def fibres(afro):
    """Periodic, curved fibre strokes over a low-frequency clump field."""
    from PIL import ImageDraw

    rng = np.random.default_rng(457 if afro else 839)
    size = 256
    canvas = Image.new("L", (size * 3, size * 3))
    brush = ImageDraw.Draw(canvas)
    for _ in range(2450 if afro else 3400):
        x, y = rng.uniform(0, size, 2)
        angle = rng.uniform(0, 2 * np.pi) if afro else rng.normal(0, 0.65)
        radius = rng.uniform(2.2, 6.3) if afro else rng.uniform(4, 10)
        t = angle + np.linspace(-1, 1, 18) * rng.uniform(0.9, 2.9) * (1 if afro else 0.33)
        u = x + radius * np.cos(t)
        v = y + radius * np.sin(t) * rng.uniform(0.52, 1.14)
        colour, width = int(rng.uniform(60, 255)), int(rng.uniform(1, 4.4))
        for dx in [0, size] if u.min() < 0 else [0, -size] if u.max() >= size else [0]:
            for dy in [0, size] if v.min() < 0 else [0, -size] if v.max() >= size else [0]:
                brush.line(list(zip((u + dx) * 3, (v + dy) * 3)), colour, width)
    thread = np.asarray(canvas.resize((size, size), Image.Resampling.LANCZOS), float) / 255

    def noise(scale):
        field = gaussian_filter(rng.standard_normal(thread.shape), scale, mode="wrap")
        return field / field.std()

    tufts = 0.68 * noise(3.4) + 0.32 * noise(9)
    nap = noise(0.8)
    shade = 29 + 9 * tufts + 5 * nap + 55 * (thread - thread.mean())
    alpha = np.clip(0.48 + 0.105 * tufts + 0.081 * nap + 0.49 * thread, 0.325, 1)
    if not afro:
        alpha = np.clip(0.61 + 0.056 * tufts + 0.17 * nap + 0.53 * thread, 0.41, 1)
    return png(Image.merge("LA", (pixels(shade), pixels(255 * alpha))))


def grow(style, samples, smile_source=None):
    """Emit nested surfaces from the roots outward, with no separate card draws."""
    from scipy.spatial import cKDTree

    tri, disk, d, root, n, skin, fields = samples
    afro = style == "afro"
    deltas = {k: v for k, v in fields.items() if k != "smile" or not afro}
    if not afro:
        rest, motion = smile_source
        moving = np.linalg.norm(motion, axis=1) > 1e-7
        dist, near = cKDTree(rest[moving]).query(root)
        deltas["smile"] = motion[moving][near] * np.exp(-((dist[:, None] / 0.026) ** 2))

    # Width perpendicular to the edge prevents a steep temple or a sideburn
    # from receiving the same volume as the top of the head.
    edge = root[:56]
    segments = np.roll(edge, -1, axis=0) - edge
    delta = root[:, None] - edge
    f = np.clip((delta * segments).sum(2) / (segments**2).sum(1), 0, 1)
    rim = np.linalg.norm(delta - f[..., None] * segments, axis=2).min(1) * 1000
    d = np.minimum(d, rim * 1.18)
    # Grow out slowly at the temples, keeping the arch above the pinna.
    front = smooth((disk[:, 1] - 0.35) / 0.74)
    crown = smooth((1.52 - np.linalg.norm(disk, axis=1)) / 0.96)
    rng = np.random.default_rng(2501 if afro else 2502)
    if afro:
        fade = smooth(d / (17 - 5 * front))
        length = (32 + 13 * crown - 6 * front) * smooth(d / (44 - 11 * front))
        # Follow the cranium, rounding out the upper temples and occiput.
        length += 3 * smooth(d / 25)
        # Soften the outlines of the larger clumps, keeping the silhouette irregular.
        back = smooth((-disk[:, 1] - 0.4) / 0.9)
        length *= 1 - 0.24 * back
        # Relax the outer envelope over nearby scalp samples. Keep the rim fixed.
        kernel = np.exp(-cdist(root, root, "sqeuclidean") / (2 * 0.012**2))
        length += (kernel @ length / kernel.sum(1) - length) * 0.86
        length *= smooth(d / 18)
        length += rng.normal(0, 1.23, len(d)) * fade
        # Most of the volume is dense. Concentrate the tips in the last 8.5 mm.
        length = np.maximum(0, length)
        surface = np.maximum(0, length - 8.5)
        offsets = [0, 0.18, 0.34, 0.49, 0.63, 0.76, 0.89, 1]
        density = [1, 0.96, 0.69, 0.56, 0.49, 0.44, 0.39, 0.345]
    else:
        fade = smooth(d / (53 - 31 * front))
        length = (3.2 + 7.2 * crown) * smooth(d / (44 - 18 * front))
        length += rng.uniform(-0.45, 0.45, len(d)) * fade
        length = np.maximum(0, length)
        # A continuous fade, drawn from inside out, survives texture minification.
        offsets = [0, 0.43, 0.64, 0.74, 0.82, 0.89, 0.95, 1]
        density = [1, 1, 1, 1, 0.96, 0.79, 0.45, 0.18]
    vertices, coords, colours, triangles = [], [], [], []
    for i, (t, opacity) in enumerate(zip(offsets, density)):
        if afro:
            depth = 1.35 + surface + t * (length - surface)
            if i == 0:
                depth = 1.10 + 0.03 * length
            # Jitter within the shell spacing without inverting adjacent layers.
            depth += rng.uniform(-0.36, 0.36, len(d)) * t * np.minimum(length / 8.5, 1)
            uv = disk * 1.28 + rng.uniform(-0.035, 0.035, 2)
            alpha = opacity * (0.29 + 0.71 * fade)
        else:
            depth = 1.10 + t * length
            uv = disk * 1.28 + np.array([0.005, 0.012]) * t
            alpha = opacity * fade * (0.5 + 0.5 * fade)
        vertices.append(root + n * depth[:, None] * 0.001)
        coords.append(uv)
        light = np.clip((0.41 + 0.52 * t) * rng.uniform(0.76, 1.16, len(d)), 0, 1)
        colours.append(np.c_[light, light, light, alpha])
        triangles.extend([[(v, v) for v in row] for row in tri + i * len(root)])

    def repeat(a):
        return np.tile(a, (len(offsets), 1))

    return {
        "faces": triangles,
        "verts": np.vstack(vertices),
        "uvs": np.vstack(coords),
        "skinning": repeat(skin),
        "deltas": {k: repeat(v) for k, v in deltas.items()},
        "shading": repeat(n),
        "colours": np.vstack(colours),
        "required": tuple(deltas),
    }
