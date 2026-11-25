# ADR 0005: Image embeddings for visual retrieval

**Status:** Proposed. The decision below is provisional until the benchmark has been run on
`golden-v1`. Fill in the results table and change the status to Accepted (or Rejected).

## Context
Recognition matches what Gemini *reads* on a photo against catalogue records by text overlap
(phases 1–3). It misses pieces whose name the model writes differently (language, abbreviations,
set numbers) and cannot use the catalogue's own photos. Plan phase 4 adds visual retrieval:

1. Every catalogue photo gets an image embedding, stored in `media_embeddings` (pgvector, HNSW,
   cosine). Migration V13.
2. At scan time the user's photo is embedded and its nearest catalogue photos join the text
   candidates. `CatalogMatcher` blends both:
   `score = α · visual similarity + β · text overlap + γ · same category`.

New pieces are recognisable as soon as their photos are indexed, with no retraining.

## Options
| | A. Managed: `gemini-embedding-2` (Gemini API) | B. Self-hosted: SigLIP / CLIP (`ml/embedding_server.py`) |
| --- | --- | --- |
| Operation | Nothing to run. Same `GEMINI_API_KEY`. | A service with 1–2 GB RAM (CPU works; a GPU is faster), and its updates. |
| Data | Photos already go to Google for the vision call: no new processor. | Photos stay with us. |
| Cost | About USD 0.00012 per image (model page, standard tier; check before quoting). | Hosting the service. |
| Latency | One HTTPS call, in parallel with the vision call. | One local call. |
| Quality | Unknown on our photos: **measure**. | Unknown on our photos: **measure**. |
| Limits | PNG and JPEG documented for images; WebP photos are skipped. | JPEG, PNG and WebP. |

Both are behind `ImageEmbeddingPort`
(`recognition.embeddings.provider = none | gemini | http`). Switching provider or model means
re-indexing: rows are keyed by model, the indexer fills the new model's rows automatically, and
vectors of different models are never compared.

## Fixed: 768 dimensions
`gemini-embedding-2` accepts any size from 128 to 3072 (768 is a recommended one).
`google/siglip-base-patch16-224` and `openai/clip-vit-large-patch14` produce 768. The column is
`vector(768)`, so both options fit without a migration. A model with another size needs a new
migration and a full re-index.

## How to decide
1. Export the catalogue photos: `ml/export_catalogue_media.py --out data/catalogue`.
2. Run `ml/benchmark_embeddings.py` for each candidate on `golden-v1` (needs
   `collectibles.csv`, from `freeze_golden.py --objects`). It reports recall@1/3/5 and MRR of the
   right piece, the similarity of the closest piece for objects **not** in the catalogue (false
   friends), latency and cost.
3. Choose by **recall@3**, then cost and latency. A model that does not clearly beat the
   others on recall@3 does not justify running a service, so A wins ties.
4. Enable the winner, let the indexer reach 100 % (`GET /api/v1/admin/recognition/embeddings`),
   run `evaluate_gemini_baseline.py` again, then `tune_hybrid.py` for α/β/γ and
   `calibrate_thresholds.py` on the rescored run. Deploy only if the hybrid recall@3 beats text
   only and the precision of confident answers stays ≥ 0.95.

## Results (golden-v1)
To be filled from `runs/*/summary.json`.

| Model | Dims | recall@1 | recall@3 | MRR | p95 ms | USD / 1000 scans |
| --- | --- | --- | --- | --- | --- | --- |
| gemini-embedding-2 | 768 | | | | | |
| google/siglip-base-patch16-224 | 768 | | | | | — |
| openai/clip-vit-large-patch14 | 768 | | | | | — |

## Decision (provisional)
Start with **A, `gemini-embedding-2` at 768 dimensions**: no service to run, no new data
processor, and the same key. Replace it with B only if the benchmark shows a clear recall@3
gain that is worth operating a service.

## Consequences
- **Positive:** pieces are found by how they look; new catalogue photos are usable within one
  indexer poll; everything degrades to text-only matching when the provider or pgvector is
  unavailable, slow (`recognition.hybrid.await-ms`) or off.
- **Negative:** one extra paid call per scan with option A; the database needs pgvector (Supabase
  has it; local Docker uses `pgvector/pgvector:pg16`); the thresholds must be recalibrated when
  the hybrid weights change, because the score scale changes.
- Catalogue photos stored as external URLs are not indexed: the server never downloads
  arbitrary addresses. When media moves to object storage, the indexer's loader must learn it.
