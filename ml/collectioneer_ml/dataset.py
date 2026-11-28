"""Dataset preparation for a specialised collectible classifier.

Pure standard library so it runs anywhere (CI, a laptop without GPU). It never
invents data: it only indexes images that curators placed under
``<root>/<label>/<source_id>/*.jpg`` and reports whether there is enough of it.

Layout
------
``label``      catalogue category or collectible id the image shows.
``source_id``  one physical object / photo session. All images of the same
               object stay in the same split, which prevents the classic
               leakage of near-identical shots across train and test.
``corrections/<label>/<source_id>/*``  examples relabelled by a person after a
               wrong prediction; they are merged with the same rules.
"""

from __future__ import annotations

import csv
import hashlib
import json
import random
from dataclasses import asdict, dataclass
from pathlib import Path

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".webp"}
MIN_IMAGES_PER_CLASS = 30
MIN_SOURCES_PER_CLASS = 5
MIN_CLASSES = 2


@dataclass(frozen=True)
class Sample:
    path: str
    label: str
    source_id: str
    sha256: str
    origin: str  # "curated" or "correction"


@dataclass
class Split:
    train: list[Sample]
    validation: list[Sample]
    test: list[Sample]


@dataclass
class Readiness:
    ready: bool
    classes: int
    images: int
    problems: list[str]


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 16), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _in_order(paths) -> list[Path]:
    """The same order on every system. Sorting paths ignores case on Windows but not on Linux, and
    the order decides which copy of a duplicated photo is kept, and so under which label."""
    return sorted(paths, key=lambda path: (path.name.casefold(), path.name))


def scan(root: Path) -> list[Sample]:
    """Indexes curated and corrected images, dropping byte-identical duplicates."""
    samples: list[Sample] = []
    seen: set[str] = set()
    for origin, base in (("curated", root), ("correction", root / "corrections")):
        if not base.is_dir():
            continue
        for label_dir in _in_order(p for p in base.iterdir() if p.is_dir() and p.name != "corrections"):
            for source_dir in _in_order(p for p in label_dir.iterdir() if p.is_dir()):
                for image in _in_order(source_dir.iterdir()):
                    if image.suffix.lower() not in IMAGE_SUFFIXES or not image.is_file():
                        continue
                    digest = _sha256(image)
                    if digest in seen:
                        continue
                    seen.add(digest)
                    samples.append(Sample(str(image), label_dir.name, f"{label_dir.name}/{source_dir.name}", digest, origin))
    return samples


def readiness(samples: list[Sample]) -> Readiness:
    """States plainly whether training would be meaningful with this data."""
    by_label: dict[str, list[Sample]] = {}
    for sample in samples:
        by_label.setdefault(sample.label, []).append(sample)
    problems: list[str] = []
    if len(by_label) < MIN_CLASSES:
        problems.append(f"need at least {MIN_CLASSES} classes, found {len(by_label)}")
    for label, rows in sorted(by_label.items()):
        sources = {row.source_id for row in rows}
        if len(rows) < MIN_IMAGES_PER_CLASS:
            problems.append(f"class '{label}': {len(rows)} images, need {MIN_IMAGES_PER_CLASS}")
        if len(sources) < MIN_SOURCES_PER_CLASS:
            problems.append(f"class '{label}': {len(sources)} distinct objects, need {MIN_SOURCES_PER_CLASS}")
    return Readiness(not problems, len(by_label), len(samples), problems)


def split(samples: list[Sample], seed: int = 42, validation: float = 0.15, test: float = 0.15) -> Split:
    """Group-aware, stratified split: every object (source_id) lands in exactly one split."""
    rng = random.Random(seed)
    result = Split([], [], [])
    by_label: dict[str, dict[str, list[Sample]]] = {}
    for sample in samples:
        by_label.setdefault(sample.label, {}).setdefault(sample.source_id, []).append(sample)
    for label in sorted(by_label):
        groups = sorted(by_label[label])
        rng.shuffle(groups)
        n = len(groups)
        n_test = max(1, round(n * test)) if n >= 3 else 0
        n_val = max(1, round(n * validation)) if n - n_test >= 2 else 0
        for index, group in enumerate(groups):
            target = result.test if index < n_test else result.validation if index < n_test + n_val else result.train
            target.extend(by_label[label][group])
    return result


def assert_no_leakage(parts: Split) -> None:
    def keys(rows: list[Sample], attr: str) -> set[str]:
        return {getattr(row, attr) for row in rows}

    for attr in ("source_id", "sha256"):
        train, val, test = keys(parts.train, attr), keys(parts.validation, attr), keys(parts.test, attr)
        overlap = (train & val) | (train & test) | (val & test)
        if overlap:
            raise ValueError(f"leakage across splits on {attr}: {sorted(overlap)[:5]}")


def write_manifest(parts: Split, out_dir: Path, seed: int) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    manifest = out_dir / "manifest.csv"
    with manifest.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=["split", *Sample.__dataclass_fields__.keys()])
        writer.writeheader()
        for name in ("train", "validation", "test"):
            for row in getattr(parts, name):
                writer.writerow({"split": name, **asdict(row)})
    labels = sorted({row.label for row in parts.train + parts.validation + parts.test})
    (out_dir / "labels.json").write_text(json.dumps({"labels": labels, "seed": seed}, indent=2), encoding="utf-8")
    return manifest


# --- Taxonomy, metadata and golden-set guards (plan phase 2) -----------------------------

TAXONOMY = Path(__file__).resolve().parents[2] / "src" / "main" / "resources" / "taxonomy" / "categories-v1.json"
MIN_TARGET_IMAGES_PER_CLASS = 100
MIN_TARGET_SOURCES_PER_CLASS = 20


def load_taxonomy(path: Path = TAXONOMY) -> list[str]:
    """Slugs of the fixed taxonomy, the only valid labels (same file the backend seeds from)."""
    data = json.loads(path.read_text(encoding="utf-8"))
    return [entry["slug"] for entry in data["categories"]]


def _jpeg_segments(data: bytes):
    """Yields (marker, start, end) for JPEG header segments up to the start of scan."""
    if data[:2] != b"\xff\xd8":
        raise ValueError("not a JPEG")
    i = 2
    while i + 4 <= len(data):
        if data[i] != 0xFF:
            raise ValueError("corrupt JPEG segment")
        marker = data[i + 1]
        if marker == 0xDA:  # start of scan: image data follows, no more metadata
            return
        length = int.from_bytes(data[i + 2:i + 4], "big")
        yield marker, i, i + 2 + length
        i += 2 + length


# APP1 carries EXIF (camera, GPS, date) and XMP; APP13 carries IPTC/Photoshop data.
_METADATA_MARKERS = {0xE1, 0xED}


def jpeg_has_metadata(data: bytes) -> bool:
    try:
        return any(marker in _METADATA_MARKERS for marker, _, _ in _jpeg_segments(data))
    except ValueError:
        return False


def strip_jpeg_metadata(data: bytes) -> bytes:
    """Same image without EXIF/XMP/IPTC segments (GPS position, device, owner name...).
    Pixels and the ICC colour profile (APP2) are untouched, so nothing is re-encoded."""
    kept = bytearray(data[:2])
    end = 2
    for marker, start, end in _jpeg_segments(data):
        if marker not in _METADATA_MARKERS:
            kept += data[start:end]
    kept += data[end:]
    return bytes(kept)


def exclude(samples: list[Sample], manifest: Path) -> tuple[list[Sample], int]:
    """Drops every sample of an object (or byte-identical file) that is in the golden set, so the
    model never trains on what it will be judged on."""
    with manifest.open(encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    hashes = {row["sha256"] for row in rows}
    objects = {row["source_id"] for row in rows}
    kept = [s for s in samples if s.sha256 not in hashes and s.source_id not in objects]
    return kept, len(samples) - len(kept)
