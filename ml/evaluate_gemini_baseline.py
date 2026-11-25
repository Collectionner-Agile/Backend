"""Scores the deployed pipeline (Gemini + catalogue + rules) on a frozen golden set.

    python evaluate_gemini_baseline.py --golden data/golden-v1 --api https://<backend> \\
        --token <JWT of an ADMIN test account> [--prompt-version v2] [--out runs/<name>] [--resume]

Every photo goes to /api/v1/recognition/analyze with diagnostics=true (admin only), so the run
records the raw signals that calibrate_thresholds.py needs. Writes into ``--out``:

    results.jsonl   one line per photo (label, piece, latency, full response or error)
    summary.json    category accuracy / macro-F1, piece precision and coverage, PLACE_BID
                    precision, abstentions, latency p50/p95, tokens, and the backend config used

``<golden>/collectibles.csv`` (written by freeze_golden.py --objects) says which catalogue piece
each golden object is; without it only category-level figures are computed. Use a test account:
each photo is a paid vision call and counts against that account's rate limit (--pause).
"""

from __future__ import annotations

import argparse
import csv
import json
import mimetypes
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

from collectioneer_ml.evaluation import summarize


def call(api: str, token: str, path: str, data: bytes | None = None, headers: dict | None = None) -> dict:
    request = urllib.request.Request(f"{api.rstrip('/')}{path}", data=data, method="POST" if data else "GET",
                                     headers={"Authorization": f"Bearer {token}", **(headers or {})})
    with urllib.request.urlopen(request, timeout=120) as response:
        return json.load(response)


def analyze(api: str, token: str, image: Path, prompt_version: str | None) -> dict:
    boundary = uuid.uuid4().hex
    mime = mimetypes.guess_type(image.name)[0] or "image/jpeg"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"{image.name}\"\r\n"
            f"Content-Type: {mime}\r\n\r\n").encode() + image.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    query = "?diagnostics=true" + (f"&prompt_version={prompt_version}" if prompt_version else "")
    return call(api, token, f"/api/v1/recognition/analyze{query}", body, {
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Idempotency-Key": uuid.uuid4().hex,
        "Accept-Language": "es",
    })


def load_golden(folder: Path) -> list[dict]:
    pieces: dict[str, int] = {}
    mapping = folder / "collectibles.csv"
    if mapping.exists():
        with mapping.open(encoding="utf-8") as handle:
            pieces = {row["source_id"]: int(row["collectible_id"]) for row in csv.DictReader(handle) if row["collectible_id"]}
    with (folder / "manifest.csv").open(encoding="utf-8") as handle:
        return [{"path": row["path"], "label": row["label"], "source_id": row["source_id"],
                 "collectible_id": pieces.get(row["source_id"])} for row in csv.DictReader(handle)]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--golden", "--prepared", dest="golden", type=Path, required=True)
    parser.add_argument("--api", required=True)
    parser.add_argument("--token", required=True, help="JWT of an administrator test account")
    parser.add_argument("--prompt-version", help="evaluate another prompt than the backend default (e.g. v2)")
    parser.add_argument("--out", type=Path, help="run folder (default runs/<timestamp>)")
    parser.add_argument("--pause", type=float, default=6.0, help="seconds between calls (rate limit)")
    parser.add_argument("--resume", action="store_true", help="skip photos already in results.jsonl")
    args = parser.parse_args()

    out = args.out or Path("runs") / time.strftime("%Y%m%d-%H%M%S")
    out.mkdir(parents=True, exist_ok=True)
    results_path = out / "results.jsonl"
    done = set()
    if args.resume and results_path.exists():
        done = {json.loads(line)["path"] for line in results_path.read_text(encoding="utf-8").splitlines() if line}

    config = call(args.api, args.token, "/api/v1/admin/recognition/config")
    photos = load_golden(args.golden)
    with results_path.open("a", encoding="utf-8") as sink:
        for index, photo in enumerate(photos, 1):
            if photo["path"] in done:
                continue
            started = time.perf_counter()
            record = {**photo, "error": None, "response": None}
            try:
                record["response"] = analyze(args.api, args.token, Path(photo["path"]), args.prompt_version)
            except urllib.error.HTTPError as ex:
                record["error"] = f"HTTP {ex.code}"
                if ex.code == 429:
                    retry = int(ex.headers.get("Retry-After", "60"))
                    print(f"rate limited, waiting {retry}s", file=sys.stderr)
                    time.sleep(retry)
            except (urllib.error.URLError, TimeoutError) as ex:
                record["error"] = type(ex).__name__
            record["latency_s"] = round(time.perf_counter() - started, 3)
            sink.write(json.dumps(record, ensure_ascii=False) + "\n")
            sink.flush()
            print(f"[{index}/{len(photos)}] {photo['label']} {record['error'] or record['response'].get('category_slug')}")
            time.sleep(args.pause)

    records = [json.loads(line) for line in results_path.read_text(encoding="utf-8").splitlines() if line]
    summary = {"golden": str(args.golden), "prompt_version": args.prompt_version or "(backend default)",
               "backend": config, **summarize(records)}
    (out / "summary.json").write_text(json.dumps(summary, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: summary[k] for k in ("photos", "errors", "category", "piece", "abstention_rate", "latency_ms")},
                     indent=2, default=str)[:4000])
    return 0


if __name__ == "__main__":
    sys.exit(main())
