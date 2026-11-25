"""Benchmark of image embedding models for visual retrieval (plan phase 4.2, ADR 0005).

    python benchmark_embeddings.py --golden data/golden-v1 --catalogue data/catalogue \\
        --provider gemini [--model gemini-embedding-2] [--usd-per-image 0.00012] --out runs/emb-gemini
    python benchmark_embeddings.py ... --provider hf --checkpoint google/siglip-base-patch16-224 --out runs/emb-siglip
    python benchmark_embeddings.py ... --provider http --url http://localhost:8090 --model siglip-base-768

``--catalogue`` holds the catalogue photos as ``<collectible_id>/<file>`` (export_catalogue_media.py
writes it); ``--golden`` is a frozen golden set with ``collectibles.csv`` (freeze_golden.py
--objects). Every photo is embedded once and cached in ``<out>/vectors.jsonl``, so a re-run only
embeds what is missing. Writes ``<out>/summary.json``:

* recall@1/3/5 and MRR of the right piece, for golden photos of catalogue pieces
* similarity of the closest piece for photos of objects *not* in the catalogue, the false friends
  the hybrid weights and thresholds must keep below a confident match
* embedding latency p50/p95 and, with ``--usd-per-image``, the cost of indexing and per scan

Only models with 768 dimensions can be deployed as they are (column vector(768)); the
benchmark still reports others so the ADR can say what a migration would buy.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import sys
import time
from pathlib import Path

from collectioneer_ml.embedders import DIMENSIONS, GeminiEmbedder, HttpEmbedder, HuggingFaceEmbedder, mime_type
from collectioneer_ml.evaluation import _percentile
from collectioneer_ml.retrieval import rank_pieces, retrieval_metrics

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".webp"}


def catalogue_photos(folder: Path) -> list[tuple[int, Path]]:
    photos = []
    for piece_dir in sorted(p for p in folder.iterdir() if p.is_dir() and p.name.isdigit()):
        photos += [(int(piece_dir.name), f) for f in sorted(piece_dir.iterdir()) if f.suffix.lower() in IMAGE_SUFFIXES]
    return photos


def golden_photos(folder: Path) -> list[tuple[int | None, Path]]:
    mapping = folder / "collectibles.csv"
    if not mapping.exists():
        raise SystemExit(f"{mapping} missing: freeze the golden set with --objects")
    with mapping.open(encoding="utf-8") as handle:
        pieces = {row["source_id"]: int(row["collectible_id"]) if row["collectible_id"] else None
                  for row in csv.DictReader(handle)}
    with (folder / "manifest.csv").open(encoding="utf-8") as handle:
        return [(pieces.get(row["source_id"]), Path(row["path"])) for row in csv.DictReader(handle)]


def build_embedder(args):
    if args.provider == "gemini":
        return GeminiEmbedder(os.environ.get("GEMINI_API_KEY", ""), args.model or "gemini-embedding-2")
    if args.provider == "http":
        if not args.url or not args.model:
            raise SystemExit("--provider http needs --url and --model")
        return HttpEmbedder(args.url, args.model, os.environ.get("RECOGNITION_EMBEDDINGS_TOKEN", ""))
    if not args.checkpoint:
        raise SystemExit("--provider hf needs --checkpoint")
    return HuggingFaceEmbedder(args.checkpoint, args.model)


def embed_all(embedder, paths: list[Path], cache_path: Path, pause: float) -> tuple[dict[str, list[float]], list[float]]:
    cache: dict[str, list[float]] = {}
    if cache_path.exists():
        for line in cache_path.read_text(encoding="utf-8").splitlines():
            row = json.loads(line)
            if row["model"] == embedder.name:
                cache[row["path"]] = row["vector"]
    latencies = []
    with cache_path.open("a", encoding="utf-8") as out:
        for index, path in enumerate(paths, 1):
            key = str(path)
            if key in cache:
                continue
            started = time.monotonic()
            vector = embedder.embed(path.read_bytes(), mime_type(path))
            latencies.append((time.monotonic() - started) * 1000)
            cache[key] = vector
            out.write(json.dumps({"path": key, "model": embedder.name, "vector": vector}) + "\n")
            out.flush()
            if index % 25 == 0:
                print(f"  {index}/{len(paths)} embedded", file=sys.stderr)
            if pause:
                time.sleep(pause)
    return cache, latencies


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--golden", type=Path, required=True)
    parser.add_argument("--catalogue", type=Path, required=True)
    parser.add_argument("--provider", choices=["gemini", "http", "hf"], required=True)
    parser.add_argument("--model", help="model id (gemini/http) or the name to report (hf)")
    parser.add_argument("--checkpoint", help="Hugging Face checkpoint for --provider hf")
    parser.add_argument("--url", help="embedding service for --provider http")
    parser.add_argument("--usd-per-image", type=float, help="price per embedded image, for the cost estimate")
    parser.add_argument("--pause", type=float, default=0.0, help="seconds between calls (rate limits)")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    catalogue = catalogue_photos(args.catalogue)
    golden = golden_photos(args.golden)
    if not catalogue or not golden:
        raise SystemExit("no catalogue or golden photos found")
    args.out.mkdir(parents=True, exist_ok=True)
    embedder = build_embedder(args)

    vectors, latencies = embed_all(embedder, [p for _, p in catalogue] + [p for _, p in golden],
                                   args.out / "vectors.jsonl", args.pause)
    indexed = [(piece, vectors[str(path)]) for piece, path in catalogue]
    dimensions = len(indexed[0][1])

    rankings, false_friends = [], []
    for piece, path in golden:
        ranked = rank_pieces(vectors[str(path)], indexed)
        if piece is None:
            false_friends.append(ranked[0][1])
        else:
            rankings.append((piece, [p for p, _ in ranked]))
    score = retrieval_metrics(rankings)

    summary = {
        "model": embedder.name,
        "provider": args.provider,
        "dimensions": dimensions,
        "deployable_without_migration": dimensions == DIMENSIONS,
        "catalogue_photos": len(catalogue),
        "catalogue_pieces": len({p for p, _ in catalogue}),
        "golden_photos": len(golden),
        "queries_in_catalogue": score.queries,
        "recall_at_1": score.recall[1],
        "recall_at_3": score.recall[3],
        "recall_at_5": score.recall[5],
        "mrr": score.mrr,
        "out_of_catalogue": {
            "photos": len(false_friends),
            "top_similarity_p50": _percentile(false_friends, 0.5),
            "top_similarity_p95": _percentile(false_friends, 0.95),
        },
        "latency_ms_new_embeddings": {"count": len(latencies), "p50": _percentile(latencies, 0.5),
                                      "p95": _percentile(latencies, 0.95)},
        "cost_usd": None if args.usd_per_image is None else {
            "index_catalogue": round(len(catalogue) * args.usd_per_image, 4),
            "per_1000_scans": round(1000 * args.usd_per_image, 4),
        },
    }
    (args.out / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))
    print("\nADR row:")
    print(f"| {embedder.name} | {dimensions} | {score.recall[1]:.3f} | {score.recall[3]:.3f} | {score.mrr:.3f} "
          f"| {summary['latency_ms_new_embeddings']['p95']} | "
          f"{'—' if args.usd_per_image is None else summary['cost_usd']['per_1000_scans']} |")
    return 0


if __name__ == "__main__":
    sys.exit(main())
