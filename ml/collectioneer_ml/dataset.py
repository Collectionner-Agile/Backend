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


def scan(root: Path) -> list[Sample]:
    """Indexes curated and corrected images, dropping byte-identical duplicates."""
    samples: list[Sample] = []
    seen: set[str] = set()
    for origin, base in (("curated", root), ("correction", root / "corrections")):
        if not base.is_dir():
            continue
        for label_dir in sorted(p for p in base.iterdir() if p.is_dir() and p.name != "corrections"):
            for source_dir in sorted(p for p in label_dir.iterdir() if p.is_dir()):
                for image in sorted(source_dir.iterdir()):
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
