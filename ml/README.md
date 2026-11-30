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
| Gemini baseline evaluation (`evaluate_gemini_baseline.py`) | Rewritten for phase 3 (golden set, admin diagnostics, resumable, piece-level and PLACE_BID precision), unit-tested; **never executed**: needs a golden set, `GEMINI_API_KEY` and an admin account |
| Threshold calibration (`calibrate_thresholds.py`) | Implemented, unit-tested. Thresholds are configuration (`RECOGNITION_MIN_CONFIDENCE`, ...) |
| Prompt versions (`v1` default, `v2` candidate) and per-analysis telemetry (V12) | Implemented. `v2` is only for comparison until it wins on the golden set |
| Quality dashboard (`/api/v1/admin/recognition/metrics`, `metrics_report.py`) | Implemented, unit-tested |
| Trained model / accuracy figures | **None exist.** No percentages are claimed anywhere. |
| Fixed taxonomy (8 slugs, `src/main/resources/taxonomy/categories-v1.json`) | Implemented (V11). Labels, Gemini's `catalog_category` and corrections use slugs |
| Curation queue (`/api/v1/admin/recognition/review`, admins only) | Implemented (V11). Export uses only reviewed photos by default |
| Capture check, EXIF stripping, golden set freeze/exclusion | Implemented, unit-tested (`check_capture.py`, `freeze_golden.py`, `prepare_dataset.py --exclude`) |
| Visual retrieval (phase 4): catalogue photo embeddings in pgvector (V13), hybrid matcher | Implemented and tested in the backend, **off by default** (`RECOGNITION_EMBEDDINGS_PROVIDER=none`). Model not chosen yet: ADR 0005 |
| Embedding benchmark, hybrid weight tuning, self-hosted embedding server | Implemented, unit-tested (`benchmark_embeddings.py`, `tune_hybrid.py`, `embedding_server.py`); **never executed** on real photos |

The web and mobile catalogues ship ~10 illustrative images (some generated, see
`frontend/docs/final-pass/ASSET_INVENTORY.md`). They are not photos of real, verified
objects and must not be used as training data.

## Evaluation and calibration (phase 3)

1. Freeze the golden set with `--objects` so each object knows its catalogue piece (or none).
2. Run `evaluate_gemini_baseline.py` with an **admin** test account: every photo is analysed with
   `diagnostics=true`, which returns the raw signals (flags, confidence, up to 25 candidate scores
   before the listing minimum with their visual/text/category parts, latency, tokens).
   `summary.json` includes recall@1/3 of the right piece among the candidates. Results go to `runs/<name>/results.jsonl` and
   `summary.json`. The run is resumable (`--resume`) and respects the rate limit.
3. Compare prompts: same golden set with `--prompt-version v2`. Switch
   `RECOGNITION_PROMPT_VERSION` only if v2 improves category macro-F1 **without** lowering the
   precision of confident answers.
4. `calibrate_thresholds.py` replays the decision rules over a grid and prints the thresholds
   that maximise coverage with precision of confident answers ≥ target (0.95 by default), plus
   the environment variables to set. With too few confident answers it recommends nothing.
   One condition is not a threshold: the scan and the record must agree on the name in both
   directions (`CatalogMatcher.namesAgree`, reported as `names_agree` in the diagnostics).
5. Every week, `metrics_report.py` prints the production dashboard (user "¿Acertamos?" rate,
   abstentions, reviews, latency, tokens and cost when `RECOGNITION_COST_*` is set).

Figures from a run are only comparable with runs on the same golden version.

## Visual retrieval (phase 4)

The backend can blend in how the photo *looks*: catalogue photos are embedded in the background
(`media_embeddings`, pgvector) and each scan's photo is compared with them. Off until a model is
chosen (`docs/architecture/adr/0005-image-embeddings.md`):

1. `export_catalogue_media.py --out data/catalogue` writes the catalogue photos as
   `<collectible_id>/<media_id>.<ext>` (uploaded photos only; external URLs are not fetched).
2. `benchmark_embeddings.py` per candidate model (`--provider gemini`, `--provider hf
   --checkpoint ...`, or `--provider http` for a running embedding server): recall@1/3/5 and MRR
   of the right piece on the golden set, similarity of false friends (objects not in the
   catalogue), latency and cost. Vectors are cached in `<out>/vectors.jsonl`. Paste its "ADR
   row" into ADR 0005.
3. Enable the winner (`RECOGNITION_EMBEDDINGS_PROVIDER=gemini`, or `http` with
   `embedding_server.py`), wait until `GET /api/v1/admin/recognition/embeddings` shows full
   coverage, then run `evaluate_gemini_baseline.py` again.
4. `tune_hybrid.py --results runs/<name>/results.jsonl` replays every blend of visual / text /
   category weights offline and keeps the one with the best recall@3 of the right piece. It
   must beat text only (it says so when it does not). It writes `results.rescored.jsonl`:
   recalibrate the thresholds on it, because the score scale changes with the weights.
5. Set `RECOGNITION_HYBRID_*` and the recalibrated `RECOGNITION_*` thresholds together.

The self-hosted option needs `pip install -r requirements-embeddings.txt` (PyTorch,
transformers). Run `embedding_server.py` on a private network with `EMBEDDING_TOKEN` set: it
receives user photos. The name it reports must equal `RECOGNITION_EMBEDDINGS_MODEL`.

## What is needed to train

1. Licensed photos of real objects, with the photographer's consent for model training.
2. Folder layout: `data/raw/<label>/<object_id>/<photo>.jpg`, where `label` is a taxonomy slug
   and `object_id` groups every shot of one physical object. See `PROTOCOLO_FOTOS.md` for how
   the team shoots, names, cleans and hands over photos, and for the third-party release form.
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

Since V11 a curator reviews each consented photo (accept, correct or discard, with a
taxonomy slug). `export_training_data.py` exports **only reviewed photos** unless
`--include-unreviewed` is given; a review always wins over the user's own signals.
Without a review, the signals below decide the label:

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
python check_capture.py --data data/raw --strip-exif --out report.md  # weekly report, removes GPS/EXIF
python freeze_golden.py --data data/golden --out data/golden-v1        # once per golden version
python prepare_dataset.py --data data/raw --out data/prepared --exclude data/golden-v1/manifest.csv  # exit 2 = not enough data
python train_classifier.py --prepared data/prepared --golden data/golden-v1 --out models/v1  # immutable version folder
python evaluate_gemini_baseline.py --golden data/golden-v1 --api https://<backend> --token <admin jwt> --out runs/v1
python evaluate_gemini_baseline.py --golden data/golden-v1 --api https://<backend> --token <admin jwt> --prompt-version v2 --out runs/v2
python calibrate_thresholds.py --results runs/v1/results.jsonl --target-precision 0.95
python metrics_report.py --api https://<backend> --token <admin jwt> --weeks 8 --out reporte.md
DATABASE_URL=postgresql://... python export_catalogue_media.py --out data/catalogue
GEMINI_API_KEY=... python benchmark_embeddings.py --golden data/golden-v1 --catalogue data/catalogue --provider gemini --usd-per-image 0.00012 --out runs/emb-gemini
python benchmark_embeddings.py --golden data/golden-v1 --catalogue data/catalogue --provider hf --checkpoint google/siglip-base-patch16-224 --out runs/emb-siglip
python tune_hybrid.py --results runs/hybrid/results.jsonl
python calibrate_thresholds.py --results runs/hybrid/results.rescored.jsonl
EMBEDDING_TOKEN=... python embedding_server.py --checkpoint google/siglip-base-patch16-224 --name siglip-base-768
python -m unittest discover -s tests -t .
```

Compare `models/vN/metrics.json` with the baseline output before deciding whether an
on-device TFLite model improves privacy, latency or cost enough to ship. `data/` and
`models/` are git-ignored: images and weights never go into the repository.
