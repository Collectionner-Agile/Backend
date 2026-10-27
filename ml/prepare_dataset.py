"""Index labelled photos, check sufficiency and write a leakage-free split.

    python prepare_dataset.py --data data/raw --out data/prepared [--seed 42]

Exit code 2 means the data is not yet sufficient to train; the report lists why.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from collectioneer_ml.dataset import assert_no_leakage, readiness, scan, split, write_manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    samples = scan(args.data)
    status = readiness(samples)
    print(json.dumps({"ready": status.ready, "classes": status.classes, "images": status.images,
                      "problems": status.problems}, indent=2))
    if not status.ready:
        return 2
    parts = split(samples, seed=args.seed)
    assert_no_leakage(parts)
    manifest = write_manifest(parts, args.out, args.seed)
    print(f"train={len(parts.train)} validation={len(parts.validation)} test={len(parts.test)} -> {manifest}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
