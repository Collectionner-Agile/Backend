import unittest

from collectioneer_ml.evaluation import Thresholds, calibrate, decide, score, summarize

DEFAULTS = Thresholds(0.40, 0.60, 0.15, 0.30)


def record(label, piece, confidence, candidates, status="unavailable", action="view_record", slug=None,
           usable=True, error=None, latency=1000):
    response = None if error else {
        "category_slug": slug or label,
        "confidence": confidence,
        "purchase_status": status,
        "suggested_action": action,
        "catalog_match": {"collectible_id": candidates[0][0]} if candidates and status in ("available", "unavailable") else None,
        "diagnostics": {
            "image_usable": usable, "detected": True, "is_collectible": True,
            "latency_ms": latency, "input_tokens": 1000, "output_tokens": 100,
            "thresholds": {"min_confidence": 0.4, "strong_match": 0.6, "min_margin": 0.15, "min_match_score": 0.3},
            "candidates": [{"collectible_id": cid, "score": sc} for cid, sc in candidates],
        },
    }
    return {"path": f"{label}-{piece}-{confidence}", "label": label, "source_id": f"{label}/o",
            "collectible_id": piece, "latency_s": 2.0, "error": error, "response": response}


class DecisionTest(unittest.TestCase):
    def test_decide_mirrors_backend_rules(self):
        self.assertEqual(decide(record("reloj", 1, 0.9, [(1, 0.8)]), DEFAULTS), 1)
        self.assertIsNone(decide(record("reloj", 1, 0.3, [(1, 0.8)]), DEFAULTS), "low confidence")
        self.assertIsNone(decide(record("reloj", 1, 0.9, [(1, 0.55)]), DEFAULTS), "weak match")
        self.assertIsNone(decide(record("reloj", 1, 0.9, [(1, 0.8), (2, 0.7)]), DEFAULTS), "ambiguous")
        self.assertEqual(decide(record("reloj", 1, 0.9, [(1, 0.8), (2, 0.2)]), DEFAULTS), 1,
                         "a candidate below the listing minimum does not make it ambiguous")
        self.assertIsNone(decide(record("reloj", 1, 0.9, [(1, 0.8)], usable=False), DEFAULTS))

    def test_decide_does_not_name_a_piece_whose_name_does_not_agree(self):
        r = record("reloj", 1, 0.9, [(1, 0.8)])
        r["response"]["diagnostics"]["candidates"][0]["names_agree"] = False
        self.assertIsNone(decide(r, DEFAULTS), "names differ, whatever the score")
        r["response"]["diagnostics"]["candidates"][0]["names_agree"] = True
        self.assertEqual(decide(r, DEFAULTS), 1)

    def test_records_without_diagnostics_are_refused(self):
        r = record("reloj", 1, 0.9, [(1, 0.8)])
        del r["response"]["diagnostics"]
        with self.assertRaises(ValueError):
            decide(r, DEFAULTS)


class CalibrationTest(unittest.TestCase):
    def setUp(self):
        # 30 easy right answers, 10 lookalikes the default rules get wrong (score 0.65, other piece),
        # 5 objects not in the catalogue that still produce a 0.62 match.
        self.records = ([record("reloj", 1, 0.9, [(1, 0.9)]) for _ in range(30)]
                        + [record("reloj", 2, 0.9, [(3, 0.65)]) for _ in range(10)]
                        + [record("reloj", None, 0.9, [(4, 0.62)]) for _ in range(5)])

    def test_defaults_are_measured_honestly(self):
        now = score(self.records, DEFAULTS)
        self.assertEqual(now.confident, 45)
        self.assertEqual(now.correct, 30)
        self.assertAlmostEqual(now.precision, 0.6667, places=3)
        self.assertAlmostEqual(now.coverage, 0.75, places=3)

    def test_calibration_finds_thresholds_that_reach_the_precision_target(self):
        best, ranked = calibrate(self.records, target_precision=0.95, min_confident=20)
        self.assertIsNotNone(best)
        self.assertGreaterEqual(best.precision, 0.95)
        self.assertGreater(best.thresholds.strong_match, 0.65, "must reject the 0.65 lookalikes")
        self.assertAlmostEqual(best.coverage, 0.75, places=3)
        self.assertGreater(len(ranked), 100)

    def test_no_recommendation_when_the_target_is_unreachable(self):
        best, _ = calibrate(self.records[30:], target_precision=0.95, min_confident=1)
        self.assertIsNone(best)


class SummaryTest(unittest.TestCase):
    def test_summary_counts_errors_abstentions_and_place_bid_precision(self):
        records = [
            record("reloj", 1, 0.9, [(1, 0.9)], status="available", action="place_bid"),
            record("reloj", 1, 0.9, [(2, 0.9)], status="available", action="place_bid"),
            record("consola", None, 0.3, [], status="requires_verification", action="retake_photo"),
            record("consola", None, 0.9, [], error="HTTP 503"),
        ]
        s = summarize(records)
        self.assertEqual(s["photos"], 4)
        self.assertEqual(s["errors"], 1)
        self.assertEqual(s["piece"]["place_bid"], 2)
        self.assertEqual(s["piece"]["place_bid_precision"], 0.5)
        self.assertAlmostEqual(s["abstention_rate"], 0.3333, places=3)
        self.assertEqual(s["category"]["abstained"], 1)
        self.assertEqual(s["latency_ms"]["p95"], 1000)
        self.assertEqual(s["tokens"]["mean_input"], 1000)


if __name__ == "__main__":
    unittest.main()
