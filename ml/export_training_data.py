"""Export consented scans and their feedback from the backend database.

    pip install "psycopg[binary]>=3.2"
    DATABASE_URL=postgresql://user:pass@host:5432/collectioneer \
        python export_training_data.py --out data/raw [--include-unreviewed] [--include-implicit] [--dry-run]

Labels are taxonomy slugs (``categories.slug``, V11). By default only photos a
curator accepted or corrected (``recognition_reviews``) are exported; add
``--include-unreviewed`` to also use raw user feedback.

Writes ``data/raw/<label>/<source_id>/<analysis_id>.jpg`` for confirmed scans and
``data/raw/corrections/<label>/...`` for corrected ones, the layout that
``prepare_dataset.py`` reads. Only analyses whose user gave training consent have
a stored photo; everything else is skipped. Re-running is safe: files already
written are left as they are. Use a read-only database role.

Since V10 a photo can live in the private Supabase Storage bucket instead of the
row (``storage_key``). Those are downloaded with ``SUPABASE_URL`` and
``SUPABASE_SERVICE_ROLE_KEY`` (and ``RECOGNITION_TRAINING_BUCKET``, default
``recognition-training``); keep that key on the machine that runs the export.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

from collectioneer_ml.feedback import ScanRow, place

# Every *category column is a taxonomy slug; ScanRow takes the first 16 columns.
QUERY = """
SELECT a.id::text, a.user_id, a.training_consent, i.mime_type, a.category_slug,
       a.matched_collectible_id, mcat.slug,
       f.verdict, COALESCE(f.implicit, FALSE), f.collectible_id, fcat.slug, f.corrected_category_slug,
       a.published_collectible_id, pcat.slug,
       r.decision, r.label_slug,
       i.content, i.storage_key
FROM recognition_analyses a
JOIN recognition_training_images i ON i.analysis_id = a.id
LEFT JOIN recognition_feedback f ON f.analysis_id = a.id
LEFT JOIN recognition_reviews r ON r.analysis_id = a.id
LEFT JOIN collectibles mc ON mc.id = a.matched_collectible_id
LEFT JOIN categories mcat ON mcat.id = mc.category_id
LEFT JOIN collectibles fc ON fc.id = f.collectible_id
LEFT JOIN categories fcat ON fcat.id = fc.category_id
LEFT JOIN collectibles pc ON pc.id = a.published_collectible_id
LEFT JOIN categories pcat ON pcat.id = pc.category_id
WHERE a.training_consent
ORDER BY a.analyzed_at
"""


def download(key: str) -> bytes:
    """Fetches one photo from the private bucket with the service-role key."""
    base = os.environ.get("SUPABASE_URL", "").rstrip("/")
    secret = os.environ.get("SUPABASE_SERVICE_ROLE_KEY", "")
    if not base or not secret:
        raise RuntimeError("SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY are required for photos in object storage")
    bucket = os.environ.get("RECOGNITION_TRAINING_BUCKET", "recognition-training")
    url = f"{base}/storage/v1/object/{urllib.parse.quote(bucket)}/{urllib.parse.quote(key)}"
    request = urllib.request.Request(url, headers={"Authorization": f"Bearer {secret}", "apikey": secret})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--include-unreviewed", action="store_true",
                        help="also export photos no curator has reviewed yet, labelled by user feedback")
    parser.add_argument("--include-implicit", action="store_true",
                        help="also use answers inferred from what the user did (weaker labels)")
    parser.add_argument("--dry-run", action="store_true", help="count only, write nothing")
    args = parser.parse_args()

    url = os.environ.get("DATABASE_URL")
    if not url:
        print("DATABASE_URL is not set", file=sys.stderr)
        return 1
    try:
        import psycopg
    except ImportError:
        print('psycopg is required: pip install "psycopg[binary]>=3.2"', file=sys.stderr)
        return 1

    counts: Counter[str] = Counter()
    with psycopg.connect(url) as connection, connection.cursor(name="training_export") as cursor:
        cursor.execute(QUERY)
        for record in cursor:
            row = ScanRow(*record[:16])
            placement = place(row, include_implicit=args.include_implicit, require_review=not args.include_unreviewed)
            if placement is None:
                counts["skipped_no_label"] += 1
                continue
            base = args.out / "corrections" if placement.correction else args.out
            target = base / placement.label / placement.source_id / placement.filename
            counts["corrections" if placement.correction else "confirmed"] += 1
            if args.dry_run or target.exists():
                continue
            content, storage_key = record[16], record[17]
            data = bytes(content) if content is not None else download(storage_key)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
    print(json.dumps(dict(counts), indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
