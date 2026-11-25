"""Chooses decision thresholds from an evaluation run instead of by hand (plan phase 3.2).

    python calibrate_thresholds.py --results runs/<name>/results.jsonl [--target-precision 0.95]

Replays every golden photo through the backend's decision rules for a grid of thresholds
(confidence, strong match, margin, listing minimum) and picks the combination that names the
right catalogue piece for the most photos while keeping the precision of confident answers
(the ones that can lead to a bid) at or above the target. Prints the top combinations and the
environment variables to set on the backend. Needs a run made with an admin token (diagnostics).
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from collectioneer_ml.evaluation import Thresholds, calibrate, score


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--results", type=Path, required=True)
    parser.add_argument("--target-precision", type=float, default=0.95)
    parser.add_argument("--min-confident", type=int, default=20,
                        help="ignore combinations with fewer confident answers than this")
    args = parser.parse_args()

    records = [json.loads(line) for line in args.results.read_text(encoding="utf-8").splitlines() if line]
    if not any(r.get("collectible_id") is not None for r in records):
        print("no golden photo is mapped to a catalogue piece (collectibles.csv): nothing to calibrate", file=sys.stderr)
        return 2
    current = records[0]["response"]["diagnostics"]["thresholds"] if records and records[0].get("response") else None
    best, ranked = calibrate(records, args.target_precision, args.min_confident)

    print("| min_confidence | strong_match | min_margin | min_match_score | confident | precision | coverage |")
    print("| ---: | ---: | ---: | ---: | ---: | ---: | ---: |")
    for c in ranked[:10]:
        t = c.thresholds
        print(f"| {t.min_confidence} | {t.strong_match} | {t.min_margin} | {t.min_match_score} | "
              f"{c.confident} | {c.precision} | {c.coverage} |")
    if current:
        now = score(records, Thresholds(current["min_confidence"], current["strong_match"],
                                        current["min_margin"], current["min_match_score"]))
        print(f"\nCurrent thresholds {current}: precision={now.precision} coverage={now.coverage} confident={now.confident}")
    if best is None:
        print(f"\nNo combination reaches precision {args.target_precision} with at least {args.min_confident} "
              "confident answers. Keep the current thresholds and collect more golden photos.")
        return 1
    t = best.thresholds
    print(f"\nRecommended (precision={best.precision}, coverage={best.coverage}, confident={best.confident}):")
    print(f"RECOGNITION_MIN_CONFIDENCE={t.min_confidence}")
    print(f"RECOGNITION_STRONG_MATCH={t.strong_match}")
    print(f"RECOGNITION_MIN_MARGIN={t.min_margin}")
    print(f"RECOGNITION_MIN_MATCH_SCORE={t.min_match_score}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
