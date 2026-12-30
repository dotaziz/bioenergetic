"""Photograph the guide with the app's own 3D engine: uv run --with playwright stage/shoot.py <avatar-dir> <engine-web-dir> <out.png> <views.json>"""

import functools
import http.server
import io
import json
import struct
import sys
import threading
from pathlib import Path
from urllib.parse import quote

from PIL import Image
from playwright.sync_api import sync_playwright


def shows(part, look):
    kind, _, rest = part.partition(":")
    if kind == "hair":
        return rest.split(":")[0] == look["hair"]
    if kind == "outfit":
        return rest.split(":")[0] == look["outfit"]
    return look["outfit"] not in rest.removeprefix("under:").split("+") if part.startswith("body:under:") else True


def dress(folder, look):
    """The model wearing one look, put together the way the app does it."""
    data = (folder / f"{look['body']}.glb").read_bytes()
    size = struct.unpack_from("<I", data, 12)[0]
    doc, blob = json.loads(data[20:20 + size]), bytearray(data[28 + size:])
    skin = (folder / f"{look['body']}-skin-{look['skin']}.jpg").read_bytes()
    blob += b"\0" * (-len(blob) % 4)
    doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(skin)})
    blob += skin + b"\0" * (-len(skin) % 4)
    doc["images"].append({"bufferView": len(doc["bufferViews"]) - 1, "mimeType": "image/jpeg"})
    doc["textures"].append({"sampler": 0, "source": len(doc["images"]) - 1})
    for node in doc["nodes"]:
        if "mesh" not in node:
            continue
        mesh, part = doc["meshes"][node["mesh"]], node["name"].removeprefix("mesh:")
        if not shows(part, look):
            del node["mesh"], node["skin"]
            continue
        names = mesh.get("extras", {}).get("targetNames", [])
        if names:
            mesh["weights"] = [look.get("morphs", {}).get(n, 0) for n in names]
        pbr = doc["materials"][mesh["primitives"][0]["material"]]["pbrMetallicRoughness"]
        if part.startswith("body"):
            pbr["baseColorTexture"] = {"index": len(doc["textures"]) - 1}
            pbr["baseColorFactor"] = [*look["tint"], 1]
        elif part == "outfit:fitted:top":
            pbr["baseColorFactor"] = [*look["top"], 1]
    doc["buffers"][0]["byteLength"] = len(blob)
    text = json.dumps(doc).encode()
    text += b" " * (-len(text) % 4)
    return (struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(blob)) + struct.pack("<I4s", len(text), b"JSON") + text
            + struct.pack("<I4s", len(blob), b"BIN\0") + bytes(blob))


class Files(http.server.SimpleHTTPRequestHandler):
    roots: dict[str, Path] = {}
    looks: list[dict] = []

    def do_GET(self):
        if not self.path.startswith("/look/"):
            return super().do_GET()
        data = dress(self.roots["avatar"], self.looks[int(Path(self.path).stem)])
        self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def translate_path(self, path):
        first, _, rest = path.split("?")[0].lstrip("/").partition("/")
        return str(self.roots[first] / rest) if first in self.roots else str(Path(__file__).parent / (first or "index.html"))

    def log_message(self, *_):
        pass


def main(avatar, engine, out, views):
    Files.looks = [view | {"id": i} for i, view in enumerate(views)]
    Files.roots = {"avatar": Path(avatar), "engine": Path(engine)}
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Files))
    threading.Thread(target=server.serve_forever, daemon=True).start()
    shots = []
    with sync_playwright() as p:
        browser = p.chromium.launch(channel="chrome", args=["--use-angle=default", "--enable-unsafe-swiftshader", "--ignore-gpu-blocklist"])
        for view in Files.looks:
            page = browser.new_page(viewport={"width": view["w"], "height": view["h"]})
            page.on("console", lambda m: print("page:", m.text[:300]) if m.type in ("error", "warning") else None)
            page.goto(f"http://127.0.0.1:{server.server_port}/#{quote(json.dumps(view))}")
            page.wait_for_function("document.title.startsWith('ready') || document.title.startsWith('error')", timeout=50_000)
            if page.title() != "ready":
                raise RuntimeError(page.title())
            page.wait_for_timeout(200)
            shots.append(Image.open(io.BytesIO(page.screenshot())).convert("RGB"))
            page.close()
        browser.close()
    sheet = Image.new("RGB", (sum(s.width for s in shots) + 8 * (len(shots) - 1), max(s.height for s in shots)), "white")
    x = 0
    for s in shots:
        sheet.paste(s, (x, 0))
        x += s.width + 8
    sheet.save(out)


if __name__ == "__main__":
    main(*sys.argv[1:4], json.loads(Path(sys.argv[4]).read_text()))
