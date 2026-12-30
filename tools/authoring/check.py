"""Check the words, safety rules and format of exercises: uv run check.py <content folder> <book text or -> <id>..."""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

POSITIONS = {
    "standing", "crouching", "sitting", "kneeling", "on all fours", "lying on your back", "lying face down",
    "over the stool", "with a partner",
}
FIELDS = {
    "id", "number", "title", "page", "section", "position", "seconds", "purpose", "why", "feels", "steps", "notice",
    "cautions", "equipment", "partner", "followUp", "still", "cues", "clip",
}
NEEDED = FIELDS - {"equipment", "partner", "followUp"}
STOOL = {"e083", "e083a", "e084", "e085", "e086", "e087"}
WORDS_PER_SECOND = 1.9
RUN = 8


def words(text: str) -> list[str]:
    return re.findall(r"[a-z]+", text.lower().replace("’", "").replace("'", ""))


def spoken(e: dict) -> list[str]:
    return [e["purpose"], e["why"], *e["feels"], *e["steps"], *e["notice"], *e["cautions"], *(c["say"] for c in e["cues"])]


def problems(path: Path, entry: dict, book: set[tuple[str, ...]]) -> list[str]:
    e = json.loads(path.read_text())
    out = [f"missing field {f}" for f in sorted(NEEDED - e.keys())] + [f"unknown field {f}" for f in sorted(e.keys() - FIELDS)]
    if out:
        return out
    out += [f"{k} should be {entry[k]!r} as in catalogue.json" for k in ("id", "number", "title", "page", "section") if e[k] != entry[k]]
    if e["position"] not in POSITIONS:
        out.append(f"position must be one of {sorted(POSITIONS)}")
    if not 45 <= e["seconds"] <= 150:
        out.append("seconds should be between 45 and 150")
    if e["clip"]["end"] != e["seconds"]:
        out.append("clip.end should equal seconds")
    if not 0 < e["still"] < e["seconds"]:
        out.append("still should be a moment inside the clip")
    for name, low, high in (("steps", 3, 7), ("notice", 2, 4), ("feels", 2, 4), ("cautions", 1, 4), ("cues", 5, 14)):
        if not low <= len(e[name]) <= high:
            out.append(f"{name} should have {low} to {high} items, has {len(e[name])}")
    if not 25 <= len(words(e["why"])) <= 65:
        out.append(f"why should be 25 to 65 words, is {len(words(e['why']))}")
    if len(words(e["purpose"])) > 22:
        out.append("purpose should be at most 22 words")
    cues = e["cues"]
    if cues[0]["at"] != 0:
        out.append("the first cue should be at 0")
    for cue, then in zip(cues, [c["at"] for c in cues[1:]] + [e["seconds"]]):
        count = len(words(cue["say"]))
        need = count / WORDS_PER_SECOND + 0.9
        if count > 15:
            out.append(f"cue at {cue['at']}s has {count} words, at most 15 fit on screen")
        if then - cue["at"] < need:
            out.append(f"cue at {cue['at']}s needs {need:.1f}s to say but has {then - cue['at']:.1f}s")
    for text in spoken(e):
        if "\u2014" in text or "\u2013" in text or ";" in text:
            out.append(f"no dashes or semicolons: {text}")
        w = words(text)
        out += [f"copied from the book: {' '.join(w[i:i + RUN])}" for i in range(len(w) - RUN + 1) if tuple(w[i : i + RUN]) in book]
        if re.search(r"\b(cure|cures|heals?|detox|orgasm|orgastic|sexual|buttocks?|ass|crotch|genital)\b", text.lower()):
            out.append(f"reword plainly, without health claims or sexual wording: {text}")
    if e.get("partner", False) != (entry["need"] == "partner" or e["id"] == "e076"):
        out.append("partner is wrong: true only for the partner section and the tantrum")
    if e["id"] in STOOL and e.get("followUp") != "e001":
        out.append("followUp must be e001 after the stool")
    if len(path.read_bytes()) > 60_000:
        out.append("file is over 60 KB: use fewer frames")
    return out


def main(content: Path, text: str, ids: list[str]) -> None:
    entries = {e["id"]: e for e in json.loads((content / "catalogue.json").read_text())}
    w = words(Path(text).read_text()) if text != "-" else []
    book = {tuple(w[i : i + RUN]) for i in range(len(w) - RUN + 1)}
    failed = False
    for name in ids:
        path = content / "exercises" / f"{name}.json"
        found = problems(path, entries[name], book) if path.exists() else ["not written yet"]
        print(f"{'FAIL' if found else 'OK  '} {name}", *(f"\n     {p}" for p in found))
        failed |= bool(found)
    sys.exit(failed)


if __name__ == "__main__":
    main(Path(sys.argv[1]), sys.argv[2], sys.argv[3:])
