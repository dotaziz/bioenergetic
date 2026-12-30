"""List or download parts of MakeHuman's CC0 asset pack: uv run fetch.py <assets-folder> <pattern> [get]

The pack is large, so only the files asked for are fetched, several at a time.
"""

from __future__ import annotations

import io
import re
import sys
import time
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

URL = "https://files2.makehumancommunity.org/asset_packs/makehuman_system_assets/makehuman_system_assets_cc0.zip"
BLOCK = 1 << 18


def ask(headers: dict[str, str]):
    return urllib.request.urlopen(urllib.request.Request(URL, headers={"User-Agent": "curl/8", **headers}), timeout=20)


def part(start: int, end: int) -> bytes:
    for attempt in range(8):
        try:
            data = ask({"Range": f"bytes={start}-{end - 1}"}).read()
            if len(data) == end - start:
                return data
        except OSError as error:
            if attempt == 7:
                raise
            print(f"retrying {start}: {error}", file=sys.stderr)
        time.sleep(1 + attempt)
    raise OSError(f"Could not fetch bytes {start} to {end}")


class Remote(io.RawIOBase):
    """A file on the web, read in blocks."""

    def __init__(self) -> None:
        self.size = int(ask({"Range": "bytes=0-0"}).headers["Content-Range"].split("/")[1])
        self.at, self.blocks = 0, {}

    def seekable(self): return True
    def readable(self): return True
    def tell(self): return self.at

    def seek(self, offset, whence=0):
        self.at = (0, self.at, self.size)[whence] + offset
        return self.at

    def load(self, start: int, end: int, pool: ThreadPoolExecutor) -> None:
        wanted = [i for i in range(start // BLOCK, (min(end, self.size) - 1) // BLOCK + 1) if i not in self.blocks]
        self.blocks |= dict(zip(wanted, pool.map(lambda i: part(i * BLOCK, min(self.size, (i + 1) * BLOCK)), wanted)))

    def readinto(self, buffer):
        count = min(len(buffer), self.size - self.at)
        if count <= 0:
            return 0
        i, offset = divmod(self.at, BLOCK)
        if i not in self.blocks:
            self.blocks[i] = part(i * BLOCK, min(self.size, (i + 1) * BLOCK))
        data = self.blocks[i][offset:offset + count]
        buffer[:len(data)] = data
        self.at += len(data)
        return len(data)


def main(folder: Path, pattern: str, get: bool) -> None:
    remote = Remote()
    pack = zipfile.ZipFile(io.BufferedReader(remote, 1 << 16))
    root = (folder / "pack").resolve()
    with ThreadPoolExecutor(12) as pool:
        for entry in pack.infolist():
            target = (root / entry.filename).resolve()
            if entry.is_dir() or not re.search(pattern, entry.filename):
                continue
            if not get:
                print(entry.file_size, entry.filename)
            elif not target.is_relative_to(root):
                raise ValueError(f"Unsafe path {entry.filename}")
            elif not target.exists() or target.stat().st_size != entry.file_size:
                remote.load(entry.header_offset, entry.header_offset + entry.compress_size + 1024, pool)
                pack.extract(entry, root)  # checks the CRC
                remote.blocks = {}
    print("done", file=sys.stderr)


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    main(Path(sys.argv[1]).expanduser(), sys.argv[2], sys.argv[3:] == ["get"])
