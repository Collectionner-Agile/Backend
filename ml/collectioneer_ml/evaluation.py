"""Scoring of recorded /analyze results and threshold calibration (plan phase 3).

Pure standard library. A *record* is one golden photo evaluated against the deployed backend,
as written by evaluate_gemini_baseline.py (one JSON object per line):

    {"path", "label", "source_id", "collectible_id" (int or null), "latency_s",
     "error" (null or code), "response" ({...} from /analyze with diagnostics)}

``collectible_id`` is the catalogue piece the photo shows, or null when the object is not in
the catalogue: then any confident match is a false positive.
"""

from __future__ import annotations

import itertools
import math
from dataclasses import asdict, dataclass

from collectioneer_ml.metrics import evaluate

ABSTAIN_ACTIONS = {"retake_photo", "review_matches"}
CONFIDENT_STATUSES = {"available", "unavailable"}


def _percentile(values: list[float], p: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    rank = max(1, math.ceil(p * len(ordered)))
    return ordered[min(len(ordered), rank) - 1]


def _recall(rankings: list[tuple[int, list[int]]], k: int) -> float | None:
    """Share of photos of catalogue pieces whose piece is among the first ``k`` candidates."""
    if not rankings:
        return None
    return round(sum(truth in ranked[:k] for truth, ranked in rankings) / len(rankings), 4)


def summarize(records: list[dict]) -> dict:
    """Category- and piece-level quality, abstentions, latency and tokens of one run."""
    ok = [r for r in records if not r.get("error")]
    errors = len(records) - len(ok)

    truth = [r["label"] for r in ok]
    predicted_category = []
    for r in ok:
        resp = r["response"]
        abstain = resp.get("suggested_action") in ABSTAIN_ACTIONS
        predicted_category.append(None if abstain else resp.get("category_slug"))
    category = evaluate(truth, predicted_category) if ok else None

    confident = correct = place_bid = place_bid_correct = in_catalogue = 0
    for r in ok:
        resp, piece = r["response"], r.get("collectible_id")
        if piece is not None:
            in_catalogue += 1
        match = resp.get("catalog_match") or {}
        if resp.get("purchase_status") in CONFIDENT_STATUSES:
            confident += 1
            hit = piece is not None and match.get("collectible_id") == piece
            correct += hit
            if resp.get("suggested_action") == "place_bid":
                place_bid += 1
                place_bid_correct += hit

    diagnostics = [r["response"].get("diagnostics") or {} for r in ok]
    # Phase 4: is the right piece among the top candidates (before thresholds)? And how often
    # did visual search take part?
    rankings = [(r["collectible_id"], [c["collectible_id"] for c in d.get("candidates", [])])
                for r, d in zip(ok, diagnostics) if r.get("collectible_id") is not None and d]
    visual_statuses = [(d.get("visual_search") or {}).get("status") for d in diagnostics if d]
    latencies_ms = [d["latency_ms"] for d in diagnostics if d.get("latency_ms") is not None]
    inputs = [d["input_tokens"] for d in diagnostics if d.get("input_tokens") is not None]
    outputs = [d["output_tokens"] for d in diagnostics if d.get("output_tokens") is not None]

    return {
        "photos": len(records),
        "errors": errors,
        "category": None if category is None else {
            "accuracy": category.accuracy,
            "macro_f1": category.macro_f1,
            "abstained": category.abstained,
            "per_class": [asdict(c) for c in category.per_class],
        },
        "piece": {
            "in_catalogue": in_catalogue,
            "confident": confident,
            "confident_precision": round(correct / confident, 4) if confident else None,
            "coverage": round(correct / in_catalogue, 4) if in_catalogue else None,
            "place_bid": place_bid,
            "place_bid_precision": round(place_bid_correct / place_bid, 4) if place_bid else None,
            "recall_at_1": _recall(rankings, 1),
            "recall_at_3": _recall(rankings, 3),
        },
        "visual_search": {
            "used": sum(s == "used" for s in visual_statuses),
            "not_used": sum(s is not None and s != "used" for s in visual_statuses),
        },
        "abstention_rate": round(sum(p is None for p in predicted_category) / len(ok), 4) if ok else None,
        "latency_ms": {"p50": _percentile(latencies_ms, 0.5), "p95": _percentile(latencies_ms, 0.95)},
        "client_latency_s_p95": _percentile([r["latency_s"] for r in ok if r.get("latency_s") is not None], 0.95),
        "tokens": {
            "mean_input": round(sum(inputs) / len(inputs), 1) if inputs else None,
            "mean_output": round(sum(outputs) / len(outputs), 1) if outputs else None,
        },
    }


@dataclass(frozen=True)
class Thresholds:
    min_confidence: float
    strong_match: float
    min_margin: float
    min_match_score: float


def decide(record: dict, t: Thresholds) -> int | None:
    """Piece id the backend would name with these thresholds, or None (abstain / not listed).
    Mirrors CommercialRules + CatalogMatcher; needs the response's diagnostics."""
    resp = record["response"]
    d = resp.get("diagnostics")
    if not d:
        raise ValueError("record has no diagnostics: rerun the evaluation with an admin token")
    if not (d.get("image_usable") and d.get("detected") and d.get("is_collectible")):
        return None
    confidence = resp.get("confidence")
    if confidence is not None and confidence < t.min_confidence:
        return None
    listed = [c for c in d.get("candidates", []) if c["score"] >= t.min_match_score]
    if not listed:
        return None
    best = listed[0]
    ambiguous = len(listed) > 1 and best["score"] - listed[1]["score"] < t.min_margin
    # No threshold changes this one. Runs made before the rule existed do not report it.
    if best["score"] < t.strong_match or ambiguous or not best.get("names_agree", True):
        return None
    return best["collectible_id"]


@dataclass(frozen=True)
class Calibration:
    thresholds: Thresholds
    confident: int
    correct: int
    precision: float | None
    coverage: float | None


def score(records: list[dict], t: Thresholds) -> Calibration:
    usable = [r for r in records if not r.get("error")]
    in_catalogue = sum(r.get("collectible_id") is not None for r in usable)
    confident = correct = 0
    for r in usable:
        named = decide(r, t)
        if named is None:
            continue
        confident += 1
        correct += named == r.get("collectible_id")
    return Calibration(
        t, confident, correct,
        round(correct / confident, 4) if confident else None,
        round(correct / in_catalogue, 4) if in_catalogue else None,
    )


def _grid(start: float, stop: float, step: float) -> list[float]:
    count = int(round((stop - start) / step)) + 1
    return [round(start + i * step, 2) for i in range(count)]


GRID = {
    "min_confidence": _grid(0.20, 0.80, 0.05),
    "strong_match": _grid(0.40, 0.90, 0.05),
    "min_margin": _grid(0.00, 0.30, 0.05),
    "min_match_score": _grid(0.20, 0.40, 0.05),
}


def calibrate(records: list[dict], target_precision: float = 0.95, min_confident: int = 20,
              grid: dict[str, list[float]] = GRID) -> tuple[Calibration | None, list[Calibration]]:
    """Thresholds with the highest coverage whose precision on confident answers reaches the
    target, with at least ``min_confident`` confident answers so the precision means something.
    Returns (best or None, every scored combination sorted best first)."""
    results = []
    for mc, sm, mm, ms in itertools.product(grid["min_confidence"], grid["strong_match"],
                                            grid["min_margin"], grid["min_match_score"]):
        if ms > sm:
            continue
        results.append(score(records, Thresholds(mc, sm, mm, ms)))

    def key(c: Calibration):
        return (c.coverage or 0, c.precision or 0, -c.thresholds.strong_match, -c.thresholds.min_confidence)

    results.sort(key=key, reverse=True)
    eligible = [c for c in results
                if c.precision is not None and c.precision >= target_precision and c.confident >= min_confident]
    return (eligible[0] if eligible else None), results
