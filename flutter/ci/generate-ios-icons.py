"""Replace the generated Flutter iOS AppIcon images using the asset manifest."""

import json
import subprocess
import sys
from decimal import Decimal
from pathlib import Path


def main(source: Path, iconset: Path) -> None:
    manifest = json.loads((iconset / "Contents.json").read_text())
    icons = {}
    for entry in manifest["images"]:
        filename = entry.get("filename")
        if not filename:
            continue
        scale = Decimal(entry.get("scale", "1x").removesuffix("x"))
        dimensions = tuple(Decimal(n) * scale for n in entry["size"].split("x"))
        if len(dimensions) != 2 or any(n <= 0 or n != int(n) for n in dimensions):
            raise ValueError(f"Invalid icon dimensions: {entry}")
        size = tuple(map(int, dimensions))
        if filename in icons and icons[filename] != size:
            raise ValueError(f"Conflicting sizes for {filename}")
        icons[filename] = size
    if not icons:
        raise ValueError("No AppIcon filenames found in Contents.json")

    for filename, (width, height) in icons.items():
        destination = iconset / filename
        subprocess.run(
            ["sips", "-z", str(height), str(width), str(source),
             "--out", str(destination)],
            check=True,
            stdout=subprocess.DEVNULL,
        )


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
