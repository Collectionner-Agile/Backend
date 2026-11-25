"""Freezes a golden evaluation set: a versioned manifest of photos that are never used to train.

    python freeze_golden.py --data data/golden --out data/golden-v1

Writes ``<out>/manifest.csv`` (every row in split "test") and ``<out>/labels.json``, the same
format prepare_dataset.py produces, so both evaluators read it directly:

    python evaluate_gemini_baseline.py --prepared data/golden-v1 --api ... --token ...
    python train_classifier.py --prepared data/prepared --golden data/golden-v1 --out models/vN

and prepare_dataset.py drops anything in it from training:

    python prepare_dataset.py --data data/raw --out data/prepared --exclude data/golden-v1/manifest.csv

A frozen version is never edited: build golden-v2 instead, so results stay comparable.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from collectioneer_ml.dataset import Split, TAXONOMY, load_taxonomy, scan, write_manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--taxonomy", type=Path, default=TAXONOMY)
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
    manifest = write_manifest(Split([], [], samples), args.out, seed=0)
    by_label: dict[str, int] = {}
    for sample in samples:
        by_label[sample.label] = by_label.get(sample.label, 0) + 1
    print(json.dumps({"manifest": str(manifest), "images": len(samples),
                      "objects": len({s.source_id for s in samples}), "per_class": by_label}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
