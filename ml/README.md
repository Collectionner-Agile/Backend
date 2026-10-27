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
