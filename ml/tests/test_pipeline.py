import tempfile
import unittest
from pathlib import Path

import csv

from check_capture import check
from collectioneer_ml.dataset import (
    assert_no_leakage, exclude, jpeg_has_metadata, load_taxonomy, readiness, scan, split, strip_jpeg_metadata,
)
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


def jpeg_with_exif() -> bytes:
    exif = b"Exif\x00\x00GPS-and-device"
    app1 = b"\xff\xe1" + (len(exif) + 2).to_bytes(2, "big") + exif
    icc = b"ICC_PROFILE\x00"
    app2 = b"\xff\xe2" + (len(icc) + 2).to_bytes(2, "big") + icc
    scan_data = b"\xff\xda\x00\x02" + b"pixels" * 4000 + b"\xff\xd9"
    return b"\xff\xd8" + app1 + app2 + scan_data


class TaxonomyAndPrivacyTest(unittest.TestCase):
    def test_taxonomy_is_the_backend_file(self):
        slugs = load_taxonomy()
        self.assertEqual(len(slugs), len(set(slugs)))
        self.assertIn("reloj", slugs)
        for slug in slugs:
            self.assertRegex(slug, r"^[a-z0-9]+(-[a-z0-9]+)*$")

    def test_exif_is_removed_without_touching_pixels_or_colour_profile(self):
        data = jpeg_with_exif()
        self.assertTrue(jpeg_has_metadata(data))
        clean = strip_jpeg_metadata(data)
        self.assertFalse(jpeg_has_metadata(clean))
        self.assertNotIn(b"GPS-and-device", clean)
        self.assertIn(b"ICC_PROFILE", clean)
        self.assertTrue(clean.endswith(b"pixels" * 4000 + b"\xff\xd9"))

    def test_golden_objects_and_files_are_excluded_from_training(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "raw"
            make_dataset(root, {"reloj": 3}, 2)
            golden = Path(tmp) / "golden.csv"
            with golden.open("w", newline="", encoding="utf-8") as handle:
                writer = csv.DictWriter(handle, fieldnames=["split", "source_id", "sha256"])
                writer.writeheader()
                writer.writerow({"split": "test", "source_id": "reloj/obj0", "sha256": "x"})
            kept, removed = exclude(scan(root), golden)
            self.assertEqual(removed, 2)
            self.assertFalse(any(s.source_id == "reloj/obj0" for s in kept))

    def test_capture_check_flags_unknown_labels_and_strips_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "reloj" / "omega-1").mkdir(parents=True)
            (root / "reloj" / "omega-1" / "front.jpg").write_bytes(jpeg_with_exif())
            (root / "Relojes" / "x").mkdir(parents=True)
            (root / "Relojes" / "x" / "a.jpg").write_bytes(jpeg_with_exif())
            report, problems = check(root, load_taxonomy(), strip=True)
            self.assertGreaterEqual(problems, 1)
            self.assertIn("'Relojes' is not a taxonomy slug", report)
            self.assertFalse(jpeg_has_metadata((root / "reloj" / "omega-1" / "front.jpg").read_bytes()))
            self.assertIn("| `reloj` | 1 | 1 | 0 | missing 29 photos / 4 objects |", report)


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
