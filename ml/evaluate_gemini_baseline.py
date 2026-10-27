"""Scores the deployed Gemini + catalogue pipeline on the test split, using the
same metrics as the trained classifier so both can be compared.

    python evaluate_gemini_baseline.py --prepared data/prepared \
        --api https://<backend> --token <JWT of a test account> --level category

``--level category`` compares the predicted catalogue category with the label;
``--level collectible`` compares the matched collectible id. Results that ask
for another photo or human review count as abstentions.
Requires GEMINI_API_KEY configured on the backend; respects its rate limit.
"""

from __future__ import annotations

import argparse
import json
import mimetypes
import time
import urllib.request
import uuid
from pathlib import Path

from collectioneer_ml.metrics import evaluate
from train_classifier import load_split


def analyze(api: str, token: str, path: Path) -> dict:
    boundary = uuid.uuid4().hex
    mime = mimetypes.guess_type(path.name)[0] or "image/jpeg"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"{path.name}\"\r\n"
            f"Content-Type: {mime}\r\n\r\n").encode() + path.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    request = urllib.request.Request(f"{api.rstrip('/')}/api/v1/recognition/analyze", data=body, method="POST", headers={
        "Authorization": f"Bearer {token}",
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Idempotency-Key": uuid.uuid4().hex,
    })
    with urllib.request.urlopen(request, timeout=90) as response:
        return json.load(response)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prepared", type=Path, required=True)
    parser.add_argument("--api", required=True)
    parser.add_argument("--token", required=True)
    parser.add_argument("--level", choices=["category", "collectible"], default="category")
    parser.add_argument("--pause", type=float, default=6.0, help="seconds between calls (rate limit)")
    args = parser.parse_args()

    paths, truth = load_split(args.prepared / "manifest.csv", "test")
    predicted: list[str | None] = []
    latencies: list[float] = []
    for path in paths:
        started = time.perf_counter()
        result = analyze(args.api, args.token, Path(path))
        latencies.append(time.perf_counter() - started)
        abstain = result.get("suggested_action") in {"retake_photo", "review_matches"}
        if args.level == "category":
            predicted.append(None if abstain else result.get("catalog_category"))
        else:
            match = result.get("catalog_match") or {}
            predicted.append(None if abstain or not match else str(match.get("collectible_id")))
        time.sleep(args.pause)

    report = evaluate(truth, predicted)
    print(json.dumps({
        "level": args.level,
        "accuracy": report.accuracy,
        "macro_f1": report.macro_f1,
        "abstained": report.abstained,
        "mean_latency_s": round(sum(latencies) / max(1, len(latencies)), 2),
        "per_class": [vars(c) for c in report.per_class],
    }, indent=2))


if __name__ == "__main__":
    main()
