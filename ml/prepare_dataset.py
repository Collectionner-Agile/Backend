"""Index labelled photos, check sufficiency and write a leakage-free split.

    python prepare_dataset.py --data data/raw --out data/prepared [--seed 42]
                              [--exclude data/golden-v1/manifest.csv]

Exit code 2 means the data is not yet sufficient to train; the report lists why.
Labels must be taxonomy slugs; ``--exclude`` drops every object and file of a frozen
golden set so the model never trains on what it is evaluated with.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from collectioneer_ml.dataset import (
    TAXONOMY,
    assert_no_leakage,
    exclude,
    load_taxonomy,
    readiness,
    scan,
    split,
    write_manifest,
)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--exclude", type=Path, action="append", default=[],
                        help="manifest.csv of a golden set to keep out of training (repeatable)")
    parser.add_argument("--taxonomy", type=Path, default=TAXONOMY)
    args = parser.parse_args()

    samples = scan(args.data)
    unknown = sorted({s.label for s in samples} - set(load_taxonomy(args.taxonomy)))
    if unknown:
        print(json.dumps({"ready": False, "problems": [f"labels outside the taxonomy: {unknown}"]}, indent=2))
        return 2
    excluded = 0
    for manifest in args.exclude:
        samples, removed = exclude(samples, manifest)
        excluded += removed
    status = readiness(samples)
    print(json.dumps({"ready": status.ready, "classes": status.classes, "images": status.images,
                      "excluded_golden": excluded, "problems": status.problems}, indent=2))
    if not status.ready:
        return 2
    parts = split(samples, seed=args.seed)
    assert_no_leakage(parts)
    manifest = write_manifest(parts, args.out, args.seed)
    print(f"train={len(parts.train)} validation={len(parts.validation)} test={len(parts.test)} -> {manifest}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
