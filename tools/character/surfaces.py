"""Offline texture bakes. UV coordinates below refer to the supplied MakeHuman atlases."""

import io

import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy.ndimage import distance_transform_edt, gaussian_filter

from grooming import rooted_alpha


def pixels(a):
    return Image.fromarray(np.clip(a, 0, 255).astype("uint8"))


def jpeg(image, quality=92, limit=None):
    for q in range(quality, 49, -3):
        stream = io.BytesIO()
        image.save(stream, "JPEG", subsampling=0, quality=q, optimize=True)
        if not limit or stream.tell() <= limit:
            return stream.getvalue(), "image/jpeg"
    raise ValueError("Texture did not fit the byte budget")


def png(image):
    stream = io.BytesIO()
    image.save(stream, "PNG", compress_level=6)
    return stream.getvalue(), "image/png"


def relief(height, strength=1):
    y, x = np.gradient(height)
    scale = 127 / np.sqrt(1 + strength**2 * (x * x + y * y))
    return pixels(np.stack([128 - x * strength * scale, 128 - y * strength * scale, 128 + scale], -1))


def zones(faces, uv, base, joints):
    """Rasterize anatomical masks, pad UV islands and fade height in the gutters."""
    labels = Image.new("L", (2048, 2048))
    draw = ImageDraw.Draw(labels)
    coords = (uv * [2048, -2048] + [0, 2048]).astype(int).tolist()
    wrist = joints["wrist.L"][1]
    hips = joints["root"][1][1]
    for face in faces:
        x, y, _z = base[[v for v, t in face]].mean(0)
        region = 1
        if abs(x) > wrist[0] - 0.01 and y < wrist[1] + 0.04:
            region = 3
        elif y < hips - 0.065:
            region = 2
        draw.polygon([tuple(coords[t]) for v, t in face], fill=region)
    label = np.asarray(labels)
    # Nearest border colour protects trilinear sampling on the small islands.
    outside = label == 0
    dist, near = distance_transform_edt(outside, return_indices=True)
    pad = np.where(outside & (dist < 18))
    src = tuple(near[:, pad[0], pad[1]])
    expanded = label.copy()
    expanded[pad] = label[src]

    def blur(k):
        return (
            np.asarray(
                Image.fromarray((expanded == k).astype("uint8") * 255).filter(ImageFilter.GaussianBlur(12)),
                np.float32,
            )
            / 255
        )

    edge = np.minimum(distance_transform_edt(~outside).astype("f") / 5, 1)
    return blur(2), blur(3), edge, pad, src


def skins(pack, sources, sex, faces, uv, base, joints):
    legs, hands, edge, pad, src = zones(faces, uv, base, joints)
    # The head island is rotated, with the chin toward +U.
    v, u = np.ogrid[:2048, :2048]
    u, v = (u.astype("f") + 0.5) / 2048, (v.astype("f") + 0.5) / 2048 - 0.5168

    def oval(cx, cy, w, h):
        return np.exp(-(((u - cx) / w) ** 2) - ((abs(v) - cy) / h) ** 2)

    nose = oval(0.864, 0, 0.020, 0.017)
    lips = oval(0.897, 0, 0.009, 0.023)
    forehead = oval(0.799, 0, 0.029, 0.047)
    lid = oval(0.831, 0.033, 0.006, 0.014)
    cheek = oval(0.856, 0.045, 0.023, 0.029)
    socket = oval(0.838, 0.033, 0.014, 0.022)
    albedos = {}
    for tone, pattern in sources.items():
        image = Image.open(pack / "skins" / pattern.format(sex)).convert("RGB")
        image = image.filter(ImageFilter.UnsharpMask(radius=1.6, percent=48, threshold=2))
        rgb = np.asarray(image, np.float32).copy()
        luma = np.asarray(image.convert("L"), np.float32)
        if tone == "dark":
            detail = luma
        # Preserve diffuse variation. Move excess red into a quieter golden/neutral range.
        chroma = 0.86 - 0.20 * legs + 0.13 * lips
        value = (
            (1.04 if tone == "dark" else 1.0) + 0.055 * legs + 0.035 * cheek + 0.095 * socket - 0.025 * lid
        )
        for k, bias in enumerate((1.0, 1.018, 1.036)):
            rgb[..., k] = (luma + (rgb[..., k] - luma) * chroma) * value * bias
        rgb += socket[..., None] * np.array([10, 8, 7] if tone == "dark" else [3, 3, 3], dtype="f")
        if tone != "dark":
            rgb *= np.array([0.959, 0.9, 0.862] if tone == "light" else [0.937, 0.865, 0.79], dtype="f")
            rgb += cheek[..., None] * [7, -4, -1]
            # Soften the wide painted vermilion border without tinting surrounding skin.
            border = np.maximum(0, oval(0.897, 0, 0.016, 0.030) - lips)
            rgb[..., 1] += 17 * border
            rgb[..., 2] += 8 * border
        rgb[..., 0] += 7 * lips
        rgb[..., 1] -= 4 * lips
        rgb[pad] = rgb[src]
        albedos[tone] = jpeg(pixels(rgb), 95, 900_000)
        del rgb, image
    # Remove illumination before extracting mesoscopic detail. Lightweight,
    # deterministic pore pits and directional lip ridges add the finer scales.
    rng = np.random.default_rng(413)
    high = detail - gaussian_filter(detail, 2.2)
    grain = rng.standard_normal(detail.shape, dtype=np.float32)
    pits = gaussian_filter(np.maximum(grain - 1.15, 0), 0.57)
    height = np.clip(high, -16, 16) * (0.009 + 0.012 * hands + 0.005 * lips)
    height -= pits * (0.24 + 0.12 * cheek + 0.1 * nose)
    height += 0.058 * lips * np.sin(2600 * v + 27 * np.sin(u * 58) + grain * 0.3)
    height -= hands * 0.095 * np.maximum(0, np.sin(940 * u + 410 * v + 2 * np.sin(240 * v))) ** 8
    normal = jpeg(relief(height * edge), 89)
    rough = 157 - 36 * nose - 21 * forehead - 44 * lips + 6 * lid - 0.65 * high * edge
    green = pixels(rough).resize((1024, 1024), Image.Resampling.LANCZOS)
    mr = Image.merge("RGB", (Image.new("L", green.size, 255), green, Image.new("L", green.size)))
    return albedos, normal, png(mr)


def knit():
    """A tile of interlocking jersey loops with a fine, slightly irregular yarn."""
    y, x = np.mgrid[:384, :384].astype("f") * (2 * np.pi * 24 / 384)
    phase = x + 1.52 * np.cos(y / 2) * np.sin(x / 2)
    h = 0.48 * np.cos(phase * 2) + 0.29 * np.sin(y + 1.7 * np.cos(x))
    h += 0.09 * np.cos(5 * phase + y * 2)
    # Periodic derivatives keep the knitted tile seamless.
    return png(relief(np.pad(h, 1, mode="wrap"), 0.68).crop((1, 1, 385, 385)))


def iris(atlas):
    """Keep the CC0 iris fibres, adding depth beneath the upper lid and a small catchlight."""
    rgb = np.array(Image.open(atlas).convert("RGB"), dtype="f")
    y, x = np.mgrid[:1024, :1024].astype("f")
    for cx, cy in ((296, 727), (722, 305)):
        a, b = (x - cx) / 118, (y - cy) / 118
        r = np.hypot(a, b)
        inside = r < 2.25
        radial = np.arctan2(b, a)
        rays = np.cos(68 * radial + np.sin(radial * 17) * 3 + r * 9)
        fiber = rgb.mean(2)
        glow = np.exp(-(((r - 0.62) / 0.28) ** 2))
        amber = (fiber * 0.45 + glow * (34 + 8 * rays))[:, :, None] * np.array(
            [1.46, 0.725, 0.302], dtype="f"
        )
        limbus = np.clip((1.03 - r) * 17, 0, 1)
        pupil = np.clip((r - 0.39) * 38, 0, 1)
        tint = (6 + amber * pupil[:, :, None]) * (1 - 0.73 * np.exp(-(((r - 0.96) / 0.085) ** 2)))[
            :, :, None
        ]
        white = rgb * 0.65 + np.array([61, 57, 51], dtype="f")
        eye = white + (tint - white) * limbus[:, :, None]
        eye *= (0.995 - 0.24 * np.clip(-b + 0.10, 0, 1))[:, :, None]
        glint = np.exp(-((((a + 0.29) / 0.133) ** 2 + ((b + 0.32) / 0.108) ** 2) ** 2))
        glint += 0.62 * np.exp(-(((a + 0.075) / 0.05) ** 2) - ((b + 0.39) / 0.054) ** 2)
        eye += (251 - eye) * glint[:, :, None]
        rgb[inside] = eye[inside]
    return jpeg(pixels(rgb).resize((768, 768), Image.Resampling.LANCZOS), 95)


def fibres(source, style, obj=None, vertices=None, eye=None):
    """Premultiplied resampling, soft coverage and dark transparent gutters."""
    size = 512 if style in ("brows", "lashes") else 768
    im = Image.open(source).convert("RGBA").resize((size, size), Image.Resampling.LANCZOS)
    alpha = np.asarray(im.getchannel("A"), np.float32) / 255
    lum = np.asarray(im.convert("L"), np.float32)
    gain, black, opacity = {
        "braid": (0.82, 16, 1.0),
        "ponytail": (0.73, 10, 0.85),
        "brows": (0.64, 18, 0.91),
        "lashes": (0.52, 12, 0.88),
    }[style]
    shade = lum * gain + black
    shade = shade + 0.32 * (shade - gaussian_filter(shade, 1.4))

    a = gaussian_filter(alpha, 0.52) ** opacity
    if style == "ponytail":
        rooted_alpha(a, shade, obj, vertices, eye)
    if style == "brows":
        a *= 0.74
        shade += 7
    if style == "braid":
        # The braid atlas has a nearly solid alpha channel. Feather open card
        # edges in texture space while leaving internal UV cuts untouched.
        boundary = {}
        for _, face in obj.faces:
            for (i, s), (j, t) in zip(face, face[1:] + face[:1]):
                if (j, i) in boundary:
                    del boundary[j, i]
                else:
                    boundary[i, j] = (s, t)
        outline = Image.new("L", (size, size))
        draw = ImageDraw.Draw(outline)
        xy = obj.uvs * [size, -size] + [0, size]
        for s, t in boundary.values():
            draw.line([tuple(xy[s]), tuple(xy[t])], fill=255, width=2)
        band = gaussian_filter(np.asarray(outline, dtype="f") / 255, 1.0)
        a *= 1 - np.clip(band * (0.14 - np.minimum(lum / 500, 0.08)), 0, 0.8)
    if style == "lashes":
        a *= 0.68
    if vertices is not None:
        # One luminance channel plus coverage. The material supplies the hair tint.
        return png(Image.merge("LA", (pixels(shade), pixels(255 * a))))
    rgb = shade[..., None] * np.array([1.0, 0.78, 0.65])
    return png(pixels(np.dstack([rgb, 255 * a])))


def topstitch():
    """Neutral binding atlas. The flat centre of each panel samples the white gutter."""
    y, x = np.mgrid[:128, :512].astype("f")
    phase = x * (2 * np.pi * 12 / 512)
    groove = np.exp(-(((y - 41) / 10) ** 2))
    hole = np.exp(-(((y - 41) / 5) ** 2) - 10 * (1 - np.cos(phase)))
    thread = np.exp(-(((y - 40 + 1.7 * np.sin(phase)) / 3.4) ** 2)) * np.clip(2 - 2 * np.cos(phase), 0, 1)
    value = 254 - 52 * groove - 79 * hole + 53 * thread
    return png(pixels(value).convert("RGB"))
