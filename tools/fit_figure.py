"""Scale a figure .glb from the computer home so its body stands 1.45 m tall in its own mesh space.

    python tools/fit_figure.py SOURCE.glb OUT.glb

The computer home's figures (Tripo, Mixamo skeleton) are about 0.98 high in mesh space. On the phone the body is
scaled to HEIGHT anyway, but the eye blink, blush and the accessories work in the mesh's own coordinates, which
the phone's figures keep at 1.45 m with the feet at 0. So the scale is baked into the file: every vertex position,
every node translation and the translation part of every inverse bind matrix are multiplied by the same factor.
Rotations, normals, UVs, skin weights and textures stay as they are, so the shared actions play as before.
"""

from __future__ import annotations

import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from pick_clips import read_glb, write_glb  # noqa: E402

HEIGHT = 1.45
WIDTH = {5126: 4, 5125: 4, 5123: 2, 5122: 2, 5121: 1, 5120: 1}
SIZE = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def places(gltf: dict, index: int) -> tuple[list[int], int]:
    """Byte offset of each element of a float accessor, and its component count."""
    acc = gltf["accessors"][index]
    if acc["componentType"] != 5126 or "sparse" in acc:
        raise SystemExit(f"accessor {index}: only plain float data is handled")
    view = gltf["bufferViews"][acc["bufferView"]]
    size = SIZE[acc["type"]]
    stride = view.get("byteStride", 4 * size)
    start = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    return [start + i * stride for i in range(acc["count"])], size


def scale_floats(gltf: dict, binary: bytearray, index: int, factor: float, comps: list[int] | None = None) -> None:
    starts, size = places(gltf, index)
    picked = comps if comps is not None else list(range(size))
    for at in starts:
        for c in picked:
            (v,) = struct.unpack_from("<f", binary, at + 4 * c)
            struct.pack_into("<f", binary, at + 4 * c, v * factor)
    acc = gltf["accessors"][index]
    for key in ("min", "max"):
        if key in acc:
            acc[key] = [v * factor if i in picked else v for i, v in enumerate(acc[key])]


def main() -> None:
    source, target = Path(sys.argv[1]), Path(sys.argv[2])
    gltf, blob = read_glb(source)
    binary = bytearray(blob)
    for node in gltf["nodes"]:
        if "mesh" in node and any(k in node for k in ("translation", "rotation", "scale", "matrix")):
            raise SystemExit(f"{source.name}: a mesh node carries its own transform; not handled")
    positions = sorted({p["attributes"]["POSITION"] for m in gltf["meshes"] for p in m["primitives"]})
    low = min(gltf["accessors"][i]["min"][1] for i in positions)
    high = max(gltf["accessors"][i]["max"][1] for i in positions)
    factor = HEIGHT / (high - low)
    for i in positions:
        scale_floats(gltf, binary, i, factor)
    for m in gltf["meshes"]:
        for p in m["primitives"]:
            for t in p.get("targets", []):
                if "POSITION" in t:
                    scale_floats(gltf, binary, t["POSITION"], factor)
    for node in gltf["nodes"]:
        if "translation" in node:
            node["translation"] = [v * factor for v in node["translation"]]
    for skin in gltf.get("skins", []):
        if "inverseBindMatrices" in skin:
            scale_floats(gltf, binary, skin["inverseBindMatrices"], factor, comps=[12, 13, 14])
    write_glb(target, gltf, bytes(binary))
    print(f"{target}: x{factor:.4f}, feet {low * factor:.3f}, top {high * factor:.3f}, "
          f"{target.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
