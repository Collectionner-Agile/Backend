import tempfile
import unittest
from pathlib import Path

from collectioneer_ml.dataset import assert_no_leakage, readiness, scan, split
from collectioneer_ml.metrics import evaluate


def make_dataset(root: Path, labels: dict[str, int], shots: int) -> None:
    for label, objects in labels.items():
        for obj in range(objects):
            folder = root / label / f"obj{obj}"
            folder.mkdir(parents=True)
            for shot in range(shots):
                (folder / f"{shot}.jpg").write_bytes(f"{label}-{obj}-{shot}".encode())


class DatasetTest(unittest.TestCase):
    def test_duplicates_are_dropped_and_corrections_merged(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            make_dataset(root, {"watches": 1}, 2)
            (root / "watches" / "obj0" / "copy.jpg").write_bytes(b"watches-0-0")
            fix = root / "corrections" / "games" / "fix1"
            fix.mkdir(parents=True)
            (fix / "a.jpg").write_bytes(b"corrected")
            samples = scan(root)
            self.assertEqual(len(samples), 3)
            self.assertEqual({s.origin for s in samples}, {"curated", "correction"})

    def test_insufficient_data_is_reported_not_hidden(self):
        with tempfile.TemporaryDirectory() as tmp:
            make_dataset(Path(tmp), {"watches": 2}, 3)
            status = readiness(scan(Path(tmp)))
            self.assertFalse(status.ready)
            self.assertTrue(any("classes" in p for p in status.problems))

    def test_split_keeps_each_object_in_one_split(self):
        with tempfile.TemporaryDirectory() as tmp:
            make_dataset(Path(tmp), {"watches": 10, "games": 10}, 4)
            samples = scan(Path(tmp))
            self.assertTrue(readiness(samples).ready)  # 40 images and 10 objects per class
            parts = split(samples, seed=7)
            assert_no_leakage(parts)
            self.assertEqual(len(parts.train) + len(parts.validation) + len(parts.test), len(samples))
            self.assertTrue(parts.test and parts.validation)
            again = split(samples, seed=7)
            self.assertEqual([s.path for s in parts.test], [s.path for s in again.test], "split is reproducible")


class MetricsTest(unittest.TestCase):
    def test_precision_recall_f1_and_abstentions(self):
        truth = ["a", "a", "b", "b"]
        predicted = ["a", "b", "b", None]
        report = evaluate(truth, predicted)
        by_label = {c.label: c for c in report.per_class}
        self.assertEqual(report.accuracy, 0.5)
        self.assertEqual(by_label["a"].precision, 1.0)
        self.assertEqual(by_label["a"].recall, 0.5)
        self.assertEqual(by_label["b"].precision, 0.5)
        self.assertEqual(by_label["b"].recall, 0.5)
        self.assertEqual(report.abstained, 1)
        self.assertEqual(report.confusion["b"]["<abstain>"], 1)


if __name__ == "__main__":
    unittest.main()
