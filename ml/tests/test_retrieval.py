import base64
import json
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer

from collectioneer_ml.evaluation import summarize
from collectioneer_ml.retrieval import (LEXICAL_ONLY, Weights, candidate_score, cosine, piece_rankings, rank_pieces,
                                        rescored_record, retrieval_metrics, tune, weight_grid)
from embedding_server import make_handler
from export_catalogue_media import decode


def candidate(cid, visual, lexical, category=1.0):
    c = {"collectible_id": cid, "lexical": lexical, "category": category, "score": 0.0}
    if visual is not None:
        c["visual"] = visual
    return c


def record(piece, candidates, status="used"):
    return {"path": f"p{piece}", "label": "reloj", "source_id": "reloj/o", "collectible_id": piece, "error": None,
            "latency_s": 1.0,
            "response": {"confidence": 0.9, "purchase_status": "requires_verification", "suggested_action": "review_matches",
                         "category_slug": "reloj", "catalog_match": None,
                         "diagnostics": {"image_usable": True, "detected": True, "is_collectible": True,
                                         "visual_search": {"status": status},
                                         "candidates": candidates}}}


class VectorTest(unittest.TestCase):
    def test_cosine_and_piece_ranking_keep_each_piece_best_photo(self):
        self.assertAlmostEqual(cosine([1, 0], [1, 0]), 1.0)
        self.assertAlmostEqual(cosine([1, 0], [0, 1]), 0.0)
        with self.assertRaises(ValueError):
            cosine([1, 0], [1, 0, 0])
        catalogue = [(7, [1, 0]), (7, [0, 1]), (8, [0.9, 0.1]), (9, [-1, 0])]
        ranked = rank_pieces([1, 0], catalogue)
        self.assertEqual([p for p, _ in ranked], [7, 8, 9])
        self.assertAlmostEqual(ranked[0][1], 1.0)

    def test_recall_and_mrr(self):
        score = retrieval_metrics([(1, [1, 2, 3]), (2, [1, 2, 3]), (3, [4, 5, 6, 7, 8, 3])])
        self.assertEqual(score.queries, 3)
        self.assertAlmostEqual(score.recall[1], 0.3333, places=3)
        self.assertAlmostEqual(score.recall[3], 0.6667, places=3)
        self.assertAlmostEqual(score.mrr, round((1 + 0.5 + 1 / 6) / 3, 4))


class HybridTest(unittest.TestCase):
    def test_scores_mirror_the_backend_formula(self):
        hybrid = Weights(0.5, 0.4, 0.1)
        # Same numbers as HybridCatalogMatcherTest.visualOnlyMatch: 0.5·0.95 + 0.4·0 + 0.1·1.
        self.assertEqual(candidate_score(candidate(3, 0.95, 0.0), hybrid, True), 0.575)
        # Without visual search the backend uses the text-only blend whatever the weights.
        self.assertEqual(candidate_score(candidate(1, None, 1.0), hybrid, False), 1.0)
        self.assertEqual(candidate_score(candidate(1, 0.99, 0.5556), LEXICAL_ONLY, True), 0.6)
        with self.assertRaises(ValueError):
            Weights(0.5, 0.5, 0.1)
        self.assertTrue(all(abs(w.visual + w.lexical + w.category - 1) < 1e-9 for w in weight_grid()))

    def test_tuning_finds_weights_that_beat_text_only(self):
        # Text alone ranks a lookalike first; the right piece is visually closest.
        records = [record(2, [candidate(1, 0.30, 0.9), candidate(2, 0.95, 0.6), candidate(3, 0.2, 0.5)])
                   for _ in range(8)]
        best, baseline, ranked = tune(records, k=1)
        self.assertEqual(baseline.score.recall[1], 0.0)
        self.assertEqual(best.score.recall[1], 1.0)
        self.assertGreater(best.weights.visual, 0)
        self.assertGreater(len(ranked), 50)
        rescored = rescored_record(records[0], best.weights)
        self.assertEqual(rescored["response"]["diagnostics"]["candidates"][0]["collectible_id"], 2)
        self.assertEqual(records[0]["response"]["diagnostics"]["candidates"][0]["score"], 0.0, "original untouched")

    def test_tuning_refuses_runs_without_visual_search(self):
        with self.assertRaises(ValueError):
            tune([record(1, [candidate(1, None, 1.0)], status="disabled")])

    def test_photos_of_objects_outside_the_catalogue_are_not_ranked(self):
        rankings = piece_rankings([record(None, [candidate(1, 0.9, 0.9)]), record(1, [candidate(1, 0.9, 0.9)])])
        self.assertEqual(rankings, [(1, [1])])

    def test_summary_reports_recall_and_visual_usage(self):
        records = [record(1, [{"collectible_id": 2, "score": 0.7}, {"collectible_id": 1, "score": 0.6}]),
                   record(1, [{"collectible_id": 1, "score": 0.7}], status="timeout")]
        s = summarize(records)
        self.assertEqual(s["piece"]["recall_at_1"], 0.5)
        self.assertEqual(s["piece"]["recall_at_3"], 1.0)
        self.assertEqual(s["visual_search"], {"used": 1, "not_used": 1})


class FakeEmbedder:
    name = "fake-768"

    def embed(self, image, mime):
        if image == b"broken":
            raise ValueError("cannot decode")
        return [0.5] * 768


class EmbeddingServerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(FakeEmbedder(), "secret"))
        cls.url = f"http://127.0.0.1:{cls.server.server_address[1]}"
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def post(self, body, mime="image/jpeg", token="secret"):
        headers = {"Content-Type": mime}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        request = urllib.request.Request(f"{self.url}/embed", data=body, headers=headers)
        try:
            with urllib.request.urlopen(request, timeout=5) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            with error:
                return error.code, json.load(error)

    def test_contract_the_backend_expects(self):
        status, payload = self.post(b"\xff\xd8\xff")
        self.assertEqual(status, 200)
        self.assertEqual(payload["model"], "fake-768")
        self.assertEqual(len(payload["vector"]), 768)

    def test_rejections(self):
        self.assertEqual(self.post(b"\xff\xd8\xff", token="wrong")[0], 401)
        self.assertEqual(self.post(b"\xff\xd8\xff", token=None)[0], 401)
        self.assertEqual(self.post(b"<svg/>", mime="image/svg+xml")[0], 415)
        self.assertEqual(self.post(b"broken")[0], 422)
        with urllib.request.urlopen(f"{self.url}/health", timeout=5) as response:
            self.assertEqual(json.load(response), {"model": "fake-768", "dimensions": 768})


class CatalogueExportTest(unittest.TestCase):
    def test_only_uploaded_images_are_exported(self):
        jpeg = base64.b64encode(b"\xff\xd8\xff\x01").decode()
        self.assertEqual(decode(f"data:image/jpeg;base64,{jpeg}"), (b"\xff\xd8\xff\x01", ".jpg"))
        self.assertIsNone(decode("https://example.com/a.jpg"))
        self.assertIsNone(decode("data:image/svg+xml;base64,PHN2Zy8+"))
        self.assertIsNone(decode("data:image/png;base64,***"))


if __name__ == "__main__":
    unittest.main()
