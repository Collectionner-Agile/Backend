"""Turns recorded scans and user feedback into the curated / corrections layout.

Pure standard library. The database query lives in ``export_training_data.py``;
this module only decides, row by row, whether a scan becomes a training image,
under which label, and in which tree:

``<root>/<label>/<source_id>/<analysis_id>.<ext>``              user-confirmed
``<root>/corrections/<label>/<source_id>/<analysis_id>.<ext>``  user-corrected

A scan is used only when the user consented for that analysis (the backend only
stores the photo then). ``source_id`` groups every scan one user made of the
same piece, so ``dataset.split`` keeps them in a single split.

Since V11 labels are taxonomy slugs and curators review photos
(``recognition_reviews``). A review always wins over user signals: ``discarded``
drops the photo, ``accepted``/``corrected`` set its label. With
``require_review`` only reviewed photos are exported (the default of
``export_training_data.py``), because user feedback alone is noisy.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

EXTENSIONS = {"image/jpeg": ".jpg", "image/png": ".png", "image/webp": ".webp"}


@dataclass(frozen=True)
class ScanRow:
    analysis_id: str
    user_id: int
    training_consent: bool
    mime_type: str | None
    catalog_category: str | None
    matched_collectible_id: int | None
    matched_category: str | None
    verdict: str | None
    implicit: bool
    feedback_collectible_id: int | None
    feedback_category: str | None
    corrected_category: str | None
    published_collectible_id: int | None
    published_category: str | None
    review_decision: str | None = None
    review_label: str | None = None


@dataclass(frozen=True)
class Placement:
    label: str
    source_id: str
    correction: bool
    filename: str


def label_folder(value: str | None) -> str | None:
    """Folder-safe label that stays readable ("Lego & Sets" -> "Lego & Sets")."""
    if value is None:
        return None
    # One path component only: separators and control characters become spaces and
    # dot-only words ("..") are dropped, so a label can never leave the output folder.
    words = re.sub(r"[\\/\x00-\x1f]+", " ", value).split()
    cleaned = " ".join(word for word in words if word.strip("."))
    return cleaned or None


def place(row: ScanRow, include_implicit: bool = False, require_review: bool = False) -> Placement | None:
    """Where this scan goes in the dataset, or None when it carries no usable label."""
    if not row.training_consent or row.mime_type not in EXTENSIONS:
        return None

    label: str | None = None
    correction = False
    piece: int | None = None
    usable_verdict = row.verdict is not None and (include_implicit or not row.implicit)

    if row.review_decision == "discarded":
        return None
    if row.review_decision in ("accepted", "corrected") and row.review_label:
        label, correction = row.review_label, row.review_decision == "corrected"
        piece = row.feedback_collectible_id or row.published_collectible_id or (
            row.matched_collectible_id if row.verdict == "correct" else None)
        return _placement(row, label, correction, piece)
    if require_review:
        return None

    if usable_verdict and row.verdict == "incorrect":
        label, correction = row.corrected_category, True
    elif usable_verdict and row.verdict in ("correct", "chose_match"):
        piece = row.feedback_collectible_id or (row.matched_collectible_id if row.verdict == "correct" else None)
        if row.feedback_collectible_id:
            label = row.feedback_category
        elif row.verdict == "correct":
            label = row.matched_category or row.catalog_category
    if label is None and row.published_collectible_id is not None:
        # Publishing the scanned piece is the author's own label for it.
        label, correction, piece = row.published_category, False, row.published_collectible_id

    return _placement(row, label, correction, piece)


def _placement(row: ScanRow, label: str | None, correction: bool, piece: int | None) -> Placement | None:
    folder = label_folder(label)
    if folder is None:
        return None
    source = f"u{row.user_id}-c{piece}" if piece is not None else f"u{row.user_id}-a{row.analysis_id}"
    return Placement(folder, source, correction, f"{row.analysis_id}{EXTENSIONS[row.mime_type]}")
