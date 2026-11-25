"""Visual retrieval metrics and hybrid-weight tuning (plan phase 4). Standard library only.

Two uses:

* **Embedding benchmark** (ADR 0005): golden photos are compared with catalogue photos by cosine
  similarity; a piece is as close as its closest photo. ``recall@k`` is the share of golden
  photos of catalogue pieces whose piece is among the ``k`` closest.
* **Hybrid weights** (4.4): records written by evaluate_gemini_baseline.py carry, per candidate,
  the parts of its score (``visual``, ``lexical``, ``category``). They are re-scored here with
  other weights exactly like the backend's CatalogMatcher does, so weights are chosen on the
  golden set without calling the API again.
"""

from __future__ import annotations

import math
from dataclasses import dataclass

# --- Vectors -----------------------------------------------------------------------------


def cosine(a: list[float], b: list[float]) -> float:
    if len(a) != len(b):
        raise ValueError(f"dimension mismatch: {len(a)} vs {len(b)}")
    dot = sum(x * y for x, y in zip(a, b))
    norm = math.sqrt(sum(x * x for x in a)) * math.sqrt(sum(y * y for y in b))
    return 0.0 if norm == 0 else dot / norm


def rank_pieces(query: list[float], catalogue: list[tuple[int, list[float]]], k: int | None = None) -> list[tuple[int, float]]:
    """Pieces by their closest photo to ``query``, closest first (ties: lower id first)."""
    best: dict[int, float] = {}
    for piece, vector in catalogue:
        similarity = cosine(query, vector)
        if similarity > best.get(piece, -2.0):
            best[piece] = similarity
    ranked = sorted(best.items(), key=lambda item: (-item[1], item[0]))
    return ranked if k is None else ranked[:k]


@dataclass(frozen=True)
class RetrievalScore:
    queries: int
    recall: dict[int, float]
    mrr: float


def retrieval_metrics(rankings: list[tuple[int, list[int]]], ks: tuple[int, ...] = (1, 3, 5)) -> RetrievalScore:
    """``rankings``: (true piece, ranked piece ids) for photos of catalogue pieces."""
    if not rankings:
        return RetrievalScore(0, {k: 0.0 for k in ks}, 0.0)
    recall = {k: round(sum(truth in ranked[:k] for truth, ranked in rankings) / len(rankings), 4) for k in ks}
    reciprocal = [1 / (ranked.index(truth) + 1) if truth in ranked else 0.0 for truth, ranked in rankings]
    return RetrievalScore(len(rankings), recall, round(sum(reciprocal) / len(reciprocal), 4))


# --- Hybrid scores (mirror of CatalogMatcher) ----------------------------------------------


@dataclass(frozen=True)
class Weights:
    visual: float
    lexical: float
    category: float

    def __post_init__(self):
        if min(self.visual, self.lexical, self.category) < 0 or abs(self.visual + self.lexical + self.category - 1) > 1e-6:
            raise ValueError(f"weights must be non-negative and add up to 1: {self}")

    def env(self) -> dict[str, str]:
        return {"RECOGNITION_HYBRID_VISUAL": f"{self.visual:.2f}",
                "RECOGNITION_HYBRID_LEXICAL": f"{self.lexical:.2f}",
                "RECOGNITION_HYBRID_CATEGORY": f"{self.category:.2f}"}


LEXICAL_ONLY = Weights(0.0, 0.9, 0.1)


def _diagnostics(record: dict) -> dict:
    d = (record.get("response") or {}).get("diagnostics")
    if not d:
        raise ValueError("record has no diagnostics: rerun the evaluation with an admin token")
    return d


def visual_used(record: dict) -> bool:
    return (_diagnostics(record).get("visual_search") or {}).get("status") == "used"


def candidate_score(candidate: dict, weights: Weights, visual_ran: bool) -> float:
    """Score the backend would give this candidate with ``weights``. Without visual search the
    backend always uses the text-only blend, whatever the configured weights."""
    lexical = candidate.get("lexical")
    category = candidate.get("category")
    if lexical is None or category is None:
        raise ValueError("candidates lack score parts: evaluate against a phase 4 backend")
    if not visual_ran or weights.visual == 0:
        score = LEXICAL_ONLY.lexical * lexical + LEXICAL_ONLY.category * category
    else:
        visual = max(0.0, candidate.get("visual") or 0.0)
        score = weights.visual * visual + weights.lexical * lexical + weights.category * category
    return round(min(1.0, score), 3)


def rescore(record: dict, weights: Weights) -> list[dict]:
    """The record's candidates re-scored with ``weights``, best first, zero scores dropped."""
    ran = visual_used(record)
    scored = [{**c, "score": candidate_score(c, weights, ran)} for c in _diagnostics(record).get("candidates", [])]
    scored = [c for c in scored if c["score"] > 0]
    scored.sort(key=lambda c: (-c["score"], c["collectible_id"]))
    return scored


def piece_rankings(records: list[dict], weights: Weights | None = None) -> list[tuple[int, list[int]]]:
    """(true piece, ranked candidate ids) for golden photos of catalogue pieces without errors.
    ``weights`` None keeps the scores the backend returned."""
    rankings = []
    for r in records:
        if r.get("error") or r.get("collectible_id") is None:
            continue
        candidates = rescore(r, weights) if weights else _diagnostics(r).get("candidates", [])
        rankings.append((r["collectible_id"], [c["collectible_id"] for c in candidates]))
    return rankings


@dataclass(frozen=True)
class Tuning:
    weights: Weights
    score: RetrievalScore


def weight_grid(step: float = 0.05, max_category: float = 0.2) -> list[Weights]:
    grid = []
    steps = int(round(1 / step))
    for v in range(steps + 1):
        for c in range(int(round(max_category / step)) + 1):
            visual, category = round(v * step, 2), round(c * step, 2)
            lexical = round(1 - visual - category, 2)
            if lexical >= 0:
                grid.append(Weights(visual, lexical, category))
    return grid


def tune(records: list[dict], k: int = 3, grid: list[Weights] | None = None) -> tuple[Tuning, Tuning, list[Tuning]]:
    """Weights with the best piece recall@k (ties: better MRR, then less visual weight).
    Returns (best, text-only baseline, every combination best first)."""
    usable = [r for r in records if not r.get("error")]
    if not any(visual_used(r) for r in usable):
        raise ValueError("no record used visual search: enable RECOGNITION_EMBEDDINGS_PROVIDER and re-run the evaluation")
    results = [Tuning(w, retrieval_metrics(piece_rankings(usable, w), ks=(1, k, 5))) for w in (grid or weight_grid())]
    results.sort(key=lambda t: (-t.score.recall[k], -t.score.mrr, t.weights.visual))
    baseline = Tuning(LEXICAL_ONLY, retrieval_metrics(piece_rankings(usable, LEXICAL_ONLY), ks=(1, k, 5)))
    return results[0], baseline, results


def rescored_record(record: dict, weights: Weights) -> dict:
    """The record as if the backend had used ``weights``: candidates re-scored and re-sorted, so
    calibrate_thresholds.py can recalibrate the thresholds for the new score scale."""
    if record.get("error"):
        return record
    response = dict(record["response"])
    diagnostics = dict(response["diagnostics"])
    diagnostics["candidates"] = rescore(record, weights)
    diagnostics["weights"] = {"visual": weights.visual, "lexical": weights.lexical, "category": weights.category}
    response["diagnostics"] = diagnostics
    return {**record, "response": response}
