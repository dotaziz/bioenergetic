"""Make the nature sounds from filtered noise: uv run make.py <output folder>

They are generated here, so they carry no licence. The app crossfades each file into itself.
"""

from __future__ import annotations

import subprocess
import sys
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

RATE = 48_000
SECONDS = 72
COUNT = RATE * SECONDS


def noise(rng: np.random.Generator, shape: Callable[[np.ndarray], np.ndarray]) -> np.ndarray:
    """Stereo noise whose loudness at each frequency follows [shape], with a level of one."""
    hz = np.fft.rfftfreq(COUNT, 1 / RATE)
    out = np.fft.irfft(np.fft.rfft(rng.standard_normal((2, COUNT)), axis=1) * shape(np.maximum(hz, 1)), COUNT, axis=1)
    return out / out.std()


def band(low: float, high: float, slope: float) -> Callable[[np.ndarray], np.ndarray]:
    return lambda f: (f / 500) ** -slope / np.sqrt(1 + (low / f) ** 4) / np.sqrt(1 + (f / high) ** 4)


def drift(rng: np.random.Generator, every: float) -> np.ndarray:
    """A slow random curve between 0 and 1 that changes about once in [every] seconds."""
    points = rng.random(int(SECONDS / every) + 3)
    at = np.linspace(0, len(points) - 1.001, COUNT)
    i = at.astype(int)
    part = (1 - np.cos((at - i) * np.pi)) / 2
    return points[i] * (1 - part) + points[i + 1] * part


def rain(rng: np.random.Generator) -> np.ndarray:
    fall = noise(rng, band(300, 6500, 0.55)) * (0.8 + 0.2 * drift(rng, 7))
    far = noise(rng, band(60, 500, 1.0)) * 0.45
    drops = np.zeros((2, COUNT))
    for _ in range(SECONDS * 16):
        size = rng.uniform(0.012, 0.045)
        t = np.arange(int(size * RATE)) / RATE
        pitch = rng.uniform(900, 2600)
        drop = np.sin(2 * np.pi * pitch * t * (1 + 2 * t)) * np.exp(-t / size * 6) * np.minimum(t * 900, 1)
        start = rng.integers(0, COUNT - len(t))
        pan = rng.random()
        drops[:, start : start + len(t)] += drop * rng.uniform(0.1, 0.7) ** 2 * np.array([[pan], [1 - pan]])
    return fall + far + drops * 2.2


def waves(rng: np.random.Generator) -> np.ndarray:
    t = np.arange(COUNT) / RATE
    swell = np.zeros(COUNT)
    foam = np.zeros(COUNT)
    start = -4.0
    while start < SECONDS:
        size = rng.uniform(0.7, 1.0)
        rise, fall = rng.uniform(3.2, 4.2), rng.uniform(5.5, 7.5)
        x = t - start
        up = np.clip(x / rise, 0, 1)
        shape = np.where(x < rise, up**2 * (3 - 2 * up), np.exp(-np.maximum(x - rise, 0) / fall * 3))
        swell += size * shape
        late = np.clip((x - rise * 0.7) / 1.2, 0, 1)
        foam += size * late * np.exp(-np.maximum(x - rise * 0.7 - 1.2, 0) / fall * 2.4)
        start += rise + fall * 0.8
    deep = noise(rng, band(50, 700, 1.0))
    wash = noise(rng, band(500, 5000, 0.6))
    return deep * (0.25 + 0.9 * swell) + wash * (0.05 + 0.55 * foam)


def leaves(rng: np.random.Generator) -> np.ndarray:
    gust = drift(rng, 5) ** 1.6
    air = noise(rng, band(80, 600, 0.9)) * (0.35 + 0.45 * gust)
    rustle = noise(rng, band(1200, 6000, 0.4)) * (0.06 + 0.5 * gust * (0.6 + 0.4 * drift(rng, 0.35)))
    return air + rustle


def write(name: str, data: np.ndarray, out: Path) -> str:
    pcm = (data / np.abs(data).max() * 0.7).astype(np.float32).T.tobytes()
    path = out / f"{name}.ogg"
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-",
         "-af", "loudnorm=I=-26:TP=-3:LRA=11", "-ar", str(RATE), "-c:a", "libopus", "-b:a", "56k", str(path)],
        input=pcm, check=True,
    )
    return f"{name}: {path.stat().st_size // 1024} KB"


def main(out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    made = {"rain": (rain, 1), "waves": (waves, 2), "leaves": (leaves, 3)}
    with ThreadPoolExecutor() as pool:
        jobs = [pool.submit(lambda n, f, s: write(n, f(np.random.default_rng(s)), out), n, f, s) for n, (f, s) in made.items()]
        for job in jobs:
            print(job.result())


if __name__ == "__main__":
    main(Path(sys.argv[1]))
