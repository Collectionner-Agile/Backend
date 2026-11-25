"""Chooses the hybrid matcher weights on the golden set (plan phase 4.4).

    python tune_hybrid.py --results runs/<name>/results.jsonl [--k 3] [--out runs/<name>]

Needs a run of evaluate_gemini_baseline.py against a backend with visual search on
(RECOGNITION_EMBEDDINGS_PROVIDER set and the catalogue indexed): each candidate then carries
its visual, lexical and category parts. Every weight combination is replayed offline with the
backend's formula; the one with the best recall@k of the right piece wins (ties: better MRR,
then less weight on the visual signal). The text-only matcher is the baseline it must beat.

Writes ``<out>/hybrid.json`` and ``<out>/results.rescored.jsonl``: the same run as if the
backend had used the chosen weights. The score scale changes with the weights, so recalibrate
the thresholds on that file before deploying:

    python calibrate_thresholds.py --results runs/<name>/results.rescored.jsonl
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from collectioneer_ml.retrieval import rescored_record, tune


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--results", type=Path, required=True)
    parser.add_argument("--k", type=int, default=3)
    parser.add_argument("--out", type=Path, help="folder for hybrid.json and the rescored run (default: next to --results)")
    args = parser.parse_args()

    records = [json.loads(line) for line in args.results.read_text(encoding="utf-8").splitlines() if line.strip()]
    try:
        best, baseline, ranked = tune(records, k=args.k)
    except ValueError as exc:
        print(exc, file=sys.stderr)
        return 1

    out = args.out or args.results.parent
    out.mkdir(parents=True, exist_ok=True)
    k = args.k
    print(f"Photos of catalogue pieces: {best.score.queries}")
    print(f"Text only        recall@1 {baseline.score.recall[1]:.3f}  recall@{k} {baseline.score.recall[k]:.3f}  MRR {baseline.score.mrr:.3f}")
    print(f"Best hybrid      recall@1 {best.score.recall[1]:.3f}  recall@{k} {best.score.recall[k]:.3f}  MRR {best.score.mrr:.3f}"
          f"  weights {best.weights}")
    print("\nTop combinations:")
    for t in ranked[:10]:
        print(f"  visual {t.weights.visual:.2f} lexical {t.weights.lexical:.2f} category {t.weights.category:.2f}"
              f"  recall@{k} {t.score.recall[k]:.3f}  MRR {t.score.mrr:.3f}")

    improves = best.score.recall[k] > baseline.score.recall[k]
    report = {
        "k": k,
        "queries": best.score.queries,
        "baseline": {"weights": vars(baseline.weights), "recall": baseline.score.recall, "mrr": baseline.score.mrr},
        "best": {"weights": vars(best.weights), "recall": best.score.recall, "mrr": best.score.mrr},
        "improves_on_text_only": improves,
    }
    (out / "hybrid.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    with (out / "results.rescored.jsonl").open("w", encoding="utf-8") as handle:
        for record in records:
            handle.write(json.dumps(rescored_record(record, best.weights), ensure_ascii=False) + "\n")

    if not improves:
        print("\nThe hybrid matcher does not beat text only on this golden set: keep "
              "RECOGNITION_EMBEDDINGS_PROVIDER=none (or improve the catalogue photos) and record it in ADR 0005.")
        return 0
    print("\nSet, then recalibrate the thresholds on the rescored run:")
    for key, value in best.weights.env().items():
        print(f"  {key}={value}")
    print(f"  python calibrate_thresholds.py --results {out / 'results.rescored.jsonl'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
