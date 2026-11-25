"""Checks a photo collection before it is used: labels, layout, metadata and how far each class is
from the minimum and from the target. Prints a Markdown report (paste it in the weekly update).

    python check_capture.py --data data/raw                 # report only
    python check_capture.py --data data/raw --strip-exif    # also remove EXIF/GPS from JPEGs in place
    python check_capture.py --data data/raw --out report.md

Layout: ``<data>/<slug>/<object_id>/<photo>`` (and ``<data>/corrections/<slug>/...``), where
``slug`` is one of src/main/resources/taxonomy/categories-v1.json and ``object_id`` names one
physical object. Exit code 1 when there are files the training would ignore or mislabel.
Standard library only.
"""

from __future__ import annotations

import argparse
import sys
from collections import defaultdict
from pathlib import Path

from collectioneer_ml.dataset import (
    IMAGE_SUFFIXES,
    MIN_IMAGES_PER_CLASS,
    MIN_SOURCES_PER_CLASS,
    MIN_TARGET_IMAGES_PER_CLASS,
    MIN_TARGET_SOURCES_PER_CLASS,
    TAXONOMY,
    jpeg_has_metadata,
    load_taxonomy,
    scan,
    strip_jpeg_metadata,
)

SMALL_FILE_BYTES = 20_000  # below this a photo is probably a thumbnail or a screenshot


def check(root: Path, taxonomy: list[str], strip: bool) -> tuple[str, int]:
    problems: list[str] = []
    stripped = 0
    for base in (root, root / "corrections"):
        if not base.is_dir():
            continue
        for label_dir in sorted(p for p in base.iterdir() if p.is_dir() and p.name != "corrections"):
            if label_dir.name not in taxonomy:
                problems.append(f"`{label_dir.relative_to(root)}`: '{label_dir.name}' is not a taxonomy slug")
            for item in sorted(label_dir.iterdir()):
                if item.is_file():
                    problems.append(f"`{item.relative_to(root)}`: photo outside an object folder")
                    continue
                for photo in sorted(item.iterdir()):
                    rel = photo.relative_to(root)
                    if photo.is_dir() or photo.suffix.lower() not in IMAGE_SUFFIXES:
                        problems.append(f"`{rel}`: not a .jpg/.jpeg/.png/.webp file")
                        continue
                    if photo.stat().st_size < SMALL_FILE_BYTES:
                        problems.append(f"`{rel}`: under 20 KB, probably a thumbnail")
                    if photo.suffix.lower() in {".jpg", ".jpeg"}:
                        data = photo.read_bytes()
                        if jpeg_has_metadata(data):
                            if strip:
                                photo.write_bytes(strip_jpeg_metadata(data))
                                stripped += 1
                            else:
                                problems.append(f"`{rel}`: has EXIF/XMP metadata (may include GPS); run with --strip-exif")

    samples = scan(root) if root.is_dir() else []
    per_class: dict[str, dict[str, set | int]] = defaultdict(lambda: {"images": 0, "objects": set(), "corrections": 0})
    for sample in samples:
        row = per_class[sample.label]
        row["images"] += 1
        row["objects"].add(sample.source_id)
        if sample.origin == "correction":
            row["corrections"] += 1

    lines = [
        f"## Dataset `{root}`",
        "",
        f"Minimum per class: {MIN_IMAGES_PER_CLASS} photos of {MIN_SOURCES_PER_CLASS} objects. "
        f"Target: {MIN_TARGET_IMAGES_PER_CLASS} photos of {MIN_TARGET_SOURCES_PER_CLASS} objects.",
        "",
        "| Class | Photos | Objects | Corrections | Status |",
        "| --- | ---: | ---: | ---: | --- |",
    ]
    for slug in taxonomy:
        row = per_class.get(slug, {"images": 0, "objects": set(), "corrections": 0})
        images, objects = row["images"], len(row["objects"])
        if images >= MIN_TARGET_IMAGES_PER_CLASS and objects >= MIN_TARGET_SOURCES_PER_CLASS:
            status = "target reached"
        elif images >= MIN_IMAGES_PER_CLASS and objects >= MIN_SOURCES_PER_CLASS:
            status = f"minimum ok; {max(0, MIN_TARGET_IMAGES_PER_CLASS - images)} photos / {max(0, MIN_TARGET_SOURCES_PER_CLASS - objects)} objects to target"
        else:
            status = f"missing {max(0, MIN_IMAGES_PER_CLASS - images)} photos / {max(0, MIN_SOURCES_PER_CLASS - objects)} objects"
        lines.append(f"| `{slug}` | {images} | {objects} | {row['corrections']} | {status} |")
    lines += ["", f"Unique photos: {len(samples)} (byte-identical copies are counted once)."]
    if stripped:
        lines.append(f"Metadata removed from {stripped} JPEG files.")
    if problems:
        lines += ["", f"### Problems ({len(problems)})", ""] + [f"- {p}" for p in problems[:200]]
        if len(problems) > 200:
            lines.append(f"- ... and {len(problems) - 200} more")
    return "\n".join(lines) + "\n", len(problems)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--taxonomy", type=Path, default=TAXONOMY)
    parser.add_argument("--strip-exif", action="store_true", help="remove EXIF/XMP/IPTC from JPEGs in place")
    parser.add_argument("--out", type=Path, help="also write the Markdown report here")
    args = parser.parse_args()

    report, problems = check(args.data, load_taxonomy(args.taxonomy), args.strip_exif)
    print(report)
    if args.out:
        args.out.write_text(report, encoding="utf-8")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
