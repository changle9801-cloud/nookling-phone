"""Keep only some of the clips of an actions .glb (a skeleton with animations and no body).

    python tools/pick_clips.py SOURCE.glb OUT.glb idle walk sit ...

The nodes (the skeleton) stay as they are; only the animations named are kept, with just the data they use.
The phone carries a handful of actions, not the whole batch the home on the computer has.
"""

from __future__ import annotations

import json
import struct
import sys
from pathlib import Path


def read_glb(path: Path) -> tuple[dict, bytes]:
    data = path.read_bytes()
    magic, version, _ = struct.unpack_from("<III", data, 0)
    if magic != 0x46546C67 or version != 2:
        raise SystemExit(f"{path}: not a glTF 2 binary")
    at, gltf, binary = 12, None, b""
    while at < len(data):
        length, kind = struct.unpack_from("<II", data, at)
        chunk = data[at + 8 : at + 8 + length]
        if kind == 0x4E4F534A:
            gltf = json.loads(chunk)
        elif kind == 0x004E4942:
            binary = chunk
        at += 8 + length
    return gltf, binary


def write_glb(path: Path, gltf: dict, binary: bytes) -> None:
    text = json.dumps(gltf, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    binary += b"\0" * (-len(binary) % 4)
    total = 12 + 8 + len(text) + 8 + len(binary)
    out = struct.pack("<III", 0x46546C67, 2, total)
    out += struct.pack("<II", len(text), 0x4E4F534A) + text
    out += struct.pack("<II", len(binary), 0x004E4942) + binary
    path.write_bytes(out)


def main() -> None:
    source, target, wanted = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3:]
    gltf, binary = read_glb(source)
    have = {a["name"]: a for a in gltf.get("animations", [])}
    missing = [w for w in wanted if w not in have]
    if missing:
        raise SystemExit(f"not in {source.name}: {missing}; it has {sorted(have)}")
    animations = [have[w] for w in wanted]
    used = sorted({s[k] for a in animations for s in a["samplers"] for k in ("input", "output")})
    new_index = {old: i for i, old in enumerate(used)}
    accessors, views, blob = [], [], bytearray()
    for old in used:
        acc = dict(gltf["accessors"][old])
        view = gltf["bufferViews"][acc["bufferView"]]
        size = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}[acc["type"]]
        width = {5126: 4, 5125: 4, 5123: 2, 5122: 2, 5121: 1, 5120: 1}[acc["componentType"]] * size
        stride = view.get("byteStride", width)
        start = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
        piece = b"".join(binary[start + i * stride : start + i * stride + width] for i in range(acc["count"]))
        blob += b"\0" * (-len(blob) % 4)
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(piece)})
        blob += piece
        acc["bufferView"] = len(views) - 1
        acc.pop("byteOffset", None)
        accessors.append(acc)
    for a in animations:
        for s in a["samplers"]:
            s["input"] = new_index[s["input"]]
            s["output"] = new_index[s["output"]]
    out = {k: v for k, v in gltf.items() if k not in ("animations", "accessors", "bufferViews", "buffers")}
    out.update(animations=animations, accessors=accessors, bufferViews=views,
               buffers=[{"byteLength": len(blob)}])
    write_glb(target, out, bytes(blob))
    print(f"{target}: {len(animations)} clips, {target.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
