"""Paint and bake the studio with cmgen's default mirroring.

uv run stage/studio.py studio.hdr
cmgen --format=ktx --size=128 --deploy=studio studio.hdr
"""

# /// script
# dependencies = ["numpy"]
# ///

import sys

import numpy as np

W, H = 1024, 512


def box(d, centre, right, up, half, soft):
    """How much of a soft rectangle, facing the middle of the room, each direction sees."""
    facing = d @ centre
    u, v = d @ right / np.maximum(facing, 1e-3), d @ up / np.maximum(facing, 1e-3)
    edge = [1 / (1 + np.exp(np.clip((np.abs(a) - h) / soft, -50, 50))) for a, h in ((u, half[0]), (v, half[1]))]
    return edge[0] * edge[1] * (facing > 0)


def lamp(d, turn, lift, half, soft, colour, strength):
    a, b = np.radians(turn), np.radians(lift)
    centre = np.array([np.sin(a) * np.cos(b), np.sin(b), np.cos(a) * np.cos(b)])
    right = np.array([np.cos(a), 0, -np.sin(a)])
    return box(d, centre, right, np.cross(centre, right), half, soft)[..., None] * np.array(colour) * strength


def studio():
    theta = (np.arange(H) + 0.5) / H * np.pi
    phi = ((np.arange(W) + 0.5) / W * 2 - 1) * np.pi
    # Express the panels in stage coordinates, with +Z towards the front camera.
    ring = np.sin(theta)[:, None]
    d = np.stack((-ring * np.sin(phi), np.repeat(np.cos(theta)[:, None], W, 1), ring * np.cos(phi)), -1)
    up = d[..., 1:2]
    # Neutral floor bounce keeps detail under the chin and in dark clothes.
    room = (0.36 + 0.32 * np.maximum(up, 0) + 0.14 * np.maximum(-up, 0)) * np.ones(3)
    room += lamp(d, 36, 33, (0.58, 0.70), 0.065, (1.0, 1.0, 1.0), 6.2)
    room += lamp(d, -48, 12, (0.55, 0.82), 0.10, (0.96, 0.98, 1.0), 1.65)
    room += lamp(d, -141, 22, (0.21, 0.86), 0.045, (0.78, 0.89, 1.0), 5.8)
    return room


def main(out: str) -> None:
    room = studio()
    top = np.maximum(room.max(-1), 1e-9)
    mantissa, exponent = np.frexp(top)
    data = np.zeros((H, W, 4), "uint8")
    data[..., :3] = np.clip(room * (mantissa * 256 / top)[..., None], 0, 255)
    data[..., 3] = exponent + 128
    with open(out, "wb") as f:
        f.write(f"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y {H} +X {W}\n".encode() + data.tobytes())


if __name__ == "__main__":
    main(sys.argv[1])
