"""Freezes a golden evaluation set: a versioned manifest of photos that are never used to train.

    python freeze_golden.py --data data/golden --out data/golden-v1 [--objects data/golden-objects.csv]

Writes ``<out>/manifest.csv`` (every row in split "test") and ``<out>/labels.json``, the same
format prepare_dataset.py produces, so both evaluators read it directly:

    python evaluate_gemini_baseline.py --golden data/golden-v1 --api ... --token <admin JWT>
    python train_classifier.py --prepared data/prepared --golden data/golden-v1 --out models/vN

and prepare_dataset.py drops anything in it from training:

    python prepare_dataset.py --data data/raw --out data/prepared --exclude data/golden-v1/manifest.csv

``--objects`` is a CSV with columns ``object,collectible_id`` saying which catalogue piece each
golden object is (``object`` is its folder name; leave ``collectible_id`` empty for objects not
in the catalogue). It is copied as ``<out>/collectibles.csv`` and enables piece-level metrics and
threshold calibration.

A frozen version is never edited: build golden-v2 instead, so results stay comparable.
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path

from collectioneer_ml.dataset import Split, TAXONOMY, load_taxonomy, scan, write_manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--taxonomy", type=Path, default=TAXONOMY)
    parser.add_argument("--objects", type=Path, help="CSV object,collectible_id for piece-level evaluation")
    args = parser.parse_args()

    if args.out.exists():
        print(f"{args.out} exists; golden sets are immutable, create a new version", file=sys.stderr)
        return 1
    samples = scan(args.data)
    unknown = sorted({s.label for s in samples} - set(load_taxonomy(args.taxonomy)))
    if unknown:
        print(f"labels outside the taxonomy: {unknown}", file=sys.stderr)
        return 1
    if any(s.origin == "correction" for s in samples):
        print("a golden set has no corrections/ tree: label every photo directly", file=sys.stderr)
        return 1
    pieces: dict[str, str] = {}
    if args.objects:
        by_folder = {s.source_id.split("/", 1)[1]: s.source_id for s in samples}
        with args.objects.open(encoding="utf-8") as handle:
            for row in csv.DictReader(handle):
                source = by_folder.get(row["object"].strip())
                if source is None:
                    print(f"object '{row['object']}' is not a folder of the golden set", file=sys.stderr)
                    return 1
                value = (row.get("collectible_id") or "").strip()
                if value and not value.isdigit():
                    print(f"collectible_id of '{row['object']}' must be a number or empty", file=sys.stderr)
                    return 1
                pieces[source] = value
    manifest = write_manifest(Split([], [], samples), args.out, seed=0)
    if args.objects:
        with (args.out / "collectibles.csv").open("w", newline="", encoding="utf-8") as handle:
            writer = csv.writer(handle)
            writer.writerow(["source_id", "collectible_id"])
            for source in sorted({s.source_id for s in samples}):
                writer.writerow([source, pieces.get(source, "")])
    by_label: dict[str, int] = {}
    for sample in samples:
        by_label[sample.label] = by_label.get(sample.label, 0) + 1
    print(json.dumps({"manifest": str(manifest), "images": len(samples),
                      "objects": len({s.source_id for s in samples}), "per_class": by_label}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
