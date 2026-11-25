# Collectioneer recognition — model improvement pipeline

The production recognizer is **Gemini (vision) + deterministic catalogue matching
+ commercial rules** in the Spring backend (`pe.collectioneer.recognition`). Prompting
Gemini is not training. This folder holds the separate, reproducible pipeline for a
specialised classifier that can be trained once real labelled photos exist.

## Current state (2026-10-27)

| Part | State |
| --- | --- |
| Dataset indexing, duplicate removal, leakage-free group split | Implemented, unit-tested (`tests/`) |
| Sufficiency check | Implemented. Run on this repository: **0 classes, 0 images → not ready** |
| Metrics (precision, recall, F1, confusion, abstentions) | Implemented, unit-tested |
| Transfer-learning trainer + TFLite export (`train_classifier.py`) | Written, **never executed**: no dataset |
| Gemini baseline evaluation (`evaluate_gemini_baseline.py`) | Written, **never executed**: needs `GEMINI_API_KEY` on the backend and a test split |
| Trained model / accuracy figures | **None exist.** No percentages are claimed anywhere. |

The web and mobile catalogues ship ~10 illustrative images (some generated, see
`frontend/docs/final-pass/ASSET_INVENTORY.md`). They are not photos of real, verified
objects and must not be used as training data.

## What is needed to train

1. Licensed photos of real objects, with the photographer's consent for model training.
2. Folder layout: `data/raw/<label>/<object_id>/<photo>.jpg`, where `label` is a catalogue
   category (or collectible id) and `object_id` groups every shot of one physical object.
3. At least 2 classes, 30 images and 5 distinct objects per class (`collectioneer_ml/dataset.py`).
4. Corrections from reviewers go to `data/raw/corrections/<label>/<object_id>/` and are merged
   by the same rules on the next run.

## Labelled data from the mobile app

Since V7 the backend records every analysis (`recognition_analyses`). It stores the
photo (`recognition_training_images`) **only** when the user turned on "Ayudar a
mejorar el reconocimiento" for that scan (`training_consent`). Users label scans in
two ways:

- the result screen's "¿Acertamos?" answer, sent to
  `POST /api/v1/recognition/{analysis_id}/feedback` and kept in `recognition_feedback`
  (one per analysis, last answer wins);
- publishing the scanned piece (`recognitionAnalysisId` on `POST /api/v1/collectibles`),
  which sets `recognition_analyses.published_collectible_id`.

`export_training_data.py` turns these into the layout above:

| Signal | Label | Tree |
| --- | --- | --- |
| `correct` | category of the confirmed piece (or the analysis' catalogue category) | `data/raw/<label>/` |
| `chose_match` | category of the chosen piece | `data/raw/<label>/` |
| `incorrect` + `corrected_category` | the corrected category | `data/raw/corrections/<label>/` |
| `incorrect` without a category | none, skipped | |
| published from the scan, no answer | category of the published piece | `data/raw/<label>/` |
| implicit answers | skipped unless `--include-implicit` | |

All scans of one piece by one user share a `source_id`, so `split` keeps them together.
Deleting an account deletes its analyses, photos and feedback (`ON DELETE CASCADE`).

```bash
pip install "psycopg[binary]>=3.2"
DATABASE_URL=postgresql://readonly@host:5432/collectioneer python export_training_data.py --out data/raw
python prepare_dataset.py --data data/raw --out data/prepared
```

## Commands

```bash
pip install -r requirements.txt
python prepare_dataset.py --data data/raw --out data/prepared          # exit 2 = not enough data
python train_classifier.py --prepared data/prepared --out models/v1     # immutable version folder
python evaluate_gemini_baseline.py --prepared data/prepared --api https://<backend> --token <jwt>
python -m unittest discover -s tests -t .
```

Compare `models/vN/metrics.json` with the baseline output before deciding whether an
on-device TFLite model improves privacy, latency or cost enough to ship. `data/` and
`models/` are git-ignored: images and weights never go into the repository.
