"""Record every spoken cue: uv run record.py <model folder> <exercises folder> <output folder> [voice]

Files are named after the words they speak, so only new or changed cues are recorded again.
"""

from __future__ import annotations

import hashlib
import json
import os
import subprocess
import sys
from concurrent.futures import ProcessPoolExecutor
from multiprocessing import get_context
from pathlib import Path

import numpy as np
import onnxruntime as ort
from kokoro_onnx import Kokoro

SPEED = 0.82
PARTS = Path(__file__).parent / ".parts"
SOFTEN = "highpass=f=70,treble=g=-2.5:f=6000,aecho=0.9:0.5:38:0.05,loudnorm=I=-20:TP=-2:LRA=7,aresample=24000"


def name(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()[:16]


def intro(e: dict) -> str:
    """The same sentence as Exercise.intro in core."""
    need = [f"You need: {', '.join(e['equipment'])}."] if e.get("equipment") else []
    return " ".join([f"{e['title']}.", f"{e['position'][0].upper()}{e['position'][1:]}.", *need, " ".join(e["cautions"])])


def write(samples: np.ndarray, rate: int, out: Path) -> None:
    quiet = np.zeros(int(rate * 0.15), dtype=np.float32)
    data = np.concatenate([quiet, samples.astype(np.float32), quiet]).tobytes()
    subprocess.run(
        ["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(rate), "-ac", "1", "-i", "-",
         "-af", SOFTEN, "-c:a", "libopus", "-b:a", "18k", "-application", "voip", "-frame_duration", "60", "-f", "ogg", str(out)],
        input=data, check=True,
    )


def record(batch: tuple[Path, Path, str, list[tuple[str, str]]]) -> None:
    model, out, voice, lines = batch
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    session = ort.InferenceSession(str(model / "kokoro-v1.0.int8.onnx"), options, providers=["CPUExecutionProvider"])
    kokoro = Kokoro.from_session(session, str(model / "voices-v1.0.bin"))
    for key, text in lines:
        samples, rate = kokoro.create(text, voice=voice, speed=SPEED, lang="en-gb" if voice[0] == "b" else "en-us")
        # Finished files move into place, so a build never packs half a recording.
        part = PARTS / f"{key}.ogg"
        write(samples, rate, part)
        part.replace(out / f"{key}.ogg")


def main(model: Path, exercises: Path, out: Path, voice: str) -> None:
    out.mkdir(parents=True, exist_ok=True)
    PARTS.mkdir(exist_ok=True)
    cues = {c["say"] for f in exercises.glob("*.json") for c in json.loads(f.read_text())["cues"]}
    cues |= set(json.loads((exercises.parent / "lines.json").read_text()).values())
    for file in exercises.glob("*.json"):
        exercise = json.loads(file.read_text())
        cues |= {intro(exercise), exercise["notice"][0]}
    wanted = {name(text): text for text in cues}
    for old in out.glob("*.ogg"):
        if old.stem not in wanted:
            old.unlink()
    missing = {k: t for k, t in wanted.items() if not (out / f"{k}.ogg").exists()}
    # Many small recorders are far quicker than one that spreads each short line over every core.
    jobs = min(max(1, len(missing) // 8), max(1, (os.cpu_count() or 4) // 2))
    batches = [(model, out, voice, list(missing.items())[i::jobs]) for i in range(jobs)]
    with ProcessPoolExecutor(jobs, mp_context=get_context("spawn")) as pool:
        list(pool.map(record, batches))
    size = sum(f.stat().st_size for f in out.glob("*.ogg")) // 1024
    print(f"{voice}: recorded {len(missing)} of {len(wanted)} cues, {size} KB in all")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4] if len(sys.argv) > 4 else "af_heart")
