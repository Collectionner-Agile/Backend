import unittest
from dataclasses import replace

from collectioneer_ml.feedback import ScanRow, label_folder, place

BASE = ScanRow(
    analysis_id="a1", user_id=7, training_consent=True, mime_type="image/jpeg",
    catalog_category="Relojes", matched_collectible_id=4, matched_category="Relojería Vintage",
    verdict=None, implicit=False, feedback_collectible_id=None, feedback_category=None,
    corrected_category=None, published_collectible_id=None, published_category=None,
)


class PlacementTest(unittest.TestCase):
    def test_without_consent_or_label_nothing_is_exported(self):
        self.assertIsNone(place(replace(BASE, training_consent=False, verdict="correct")))
        self.assertIsNone(place(BASE), "no feedback and not published: no label")
        self.assertIsNone(place(replace(BASE, verdict="incorrect")), "wrong, but the user did not say what it is")

    def test_confirmed_scan_uses_the_matched_piece_category(self):
        p = place(replace(BASE, verdict="correct"))
        self.assertEqual((p.label, p.correction, p.source_id, p.filename), ("Relojería Vintage", False, "u7-c4", "a1.jpg"))

    def test_chosen_alternative_uses_that_piece(self):
        p = place(replace(BASE, verdict="chose_match", feedback_collectible_id=9, feedback_category="Lego & Sets"))
        self.assertEqual((p.label, p.source_id), ("Lego & Sets", "u7-c9"))

    def test_correction_goes_to_the_corrections_tree(self):
        p = place(replace(BASE, verdict="incorrect", corrected_category="Videojuegos Retro", mime_type="image/png"))
        self.assertEqual((p.label, p.correction, p.source_id, p.filename), ("Videojuegos Retro", True, "u7-aa1", "a1.png"))

    def test_implicit_answers_are_opt_in(self):
        row = replace(BASE, verdict="chose_match", implicit=True, feedback_collectible_id=9, feedback_category="Lego & Sets")
        self.assertIsNone(place(row))
        self.assertEqual(place(row, include_implicit=True).label, "Lego & Sets")

    def test_publishing_the_scanned_piece_labels_it(self):
        p = place(replace(BASE, published_collectible_id=12, published_category="TCG & Cartas"))
        self.assertEqual((p.label, p.correction, p.source_id), ("TCG & Cartas", False, "u7-c12"))

    def test_a_review_overrides_user_signals(self):
        row = replace(BASE, verdict="correct", review_decision="corrected", review_label="consola")
        p = place(row)
        self.assertEqual((p.label, p.correction, p.source_id), ("consola", True, "u7-c4"))
        self.assertEqual(place(replace(row, review_decision="accepted", review_label="reloj")).correction, False)
        self.assertIsNone(place(replace(row, review_decision="discarded", review_label=None)), "discarded never exported")

    def test_require_review_exports_only_reviewed_photos(self):
        unreviewed = replace(BASE, verdict="correct")
        self.assertIsNone(place(unreviewed, require_review=True))
        self.assertEqual(place(unreviewed).label, "Relojería Vintage", "raw feedback still usable on request")
        reviewed = replace(unreviewed, review_decision="accepted", review_label="reloj")
        self.assertEqual(place(reviewed, require_review=True).label, "reloj")

    def test_labels_cannot_escape_the_output_folder(self):
        self.assertEqual(label_folder("../../etc/passwd"), "etc passwd")
        self.assertEqual(label_folder("  Lego   & Sets "), "Lego & Sets")
        self.assertIsNone(label_folder(" / "))


if __name__ == "__main__":
    unittest.main()
