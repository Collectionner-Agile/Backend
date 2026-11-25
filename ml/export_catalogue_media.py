"""Export the catalogue photos for the embedding benchmark (plan phase 4.2).

    pip install "psycopg[binary]>=3.2"
    DATABASE_URL=postgresql://user:pass@host:5432/collectioneer \\
        python export_catalogue_media.py --out data/catalogue [--dry-run]

Writes ``<out>/<collectible_id>/<media_id>.<ext>`` for every photo uploaded through the API,
the layout benchmark_embeddings.py reads: inline ones (``data:image/...;base64,`` URIs) are
decoded, and those in the media bucket (``storage_key`` set, V15) are downloaded from their public
URL. Other external URLs are not downloaded, matching what the backend indexes. These are
public catalogue photos, not user scans. Re-running skips files already written. Use a
read-only database role.
"""

from __future__ import annotations

import argparse
import base64
import binascii
import os
import sys
from collections import Counter
from pathlib import Path

EXTENSIONS = {"image/jpeg": ".jpg", "image/png": ".png", "image/webp": ".webp"}
QUERY = """
    SELECT m.id, m.collectible_id, m.media_url, m.storage_key, m.content_type
    FROM media_assets m
    WHERE m.collectible_id IS NOT NULL
    ORDER BY m.collectible_id, m.id
"""


def decode(url: str) -> tuple[bytes, str] | None:
    """(bytes, extension) of a base64 image data URI, or None for anything else."""
    if not url or not url.startswith("data:") or "," not in url:
        return None
    header, data = url[5:].split(",", 1)
    if not header.endswith(";base64"):
        return None
    extension = EXTENSIONS.get(header[: -len(";base64")].strip().lower())
    if extension is None:
        return None
    try:
        content = base64.b64decode(data, validate=True)
    except (binascii.Error, ValueError):
        return None
    return (content, extension) if content else None


def download(url: str, content_type: str | None) -> tuple[bytes, str] | None:
    """A photo from our own public bucket (only rows that have a storage key get here)."""
    extension = EXTENSIONS.get((content_type or "").lower())
    if extension is None or not url.startswith("https://"):
        return None
    import urllib.request

    with urllib.request.urlopen(url, timeout=60) as response:
        content = response.read()
    return (content, extension) if content else None


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, required=True)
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
    pieces: set[int] = set()
    with psycopg.connect(url) as connection, connection.cursor(name="catalogue_export") as cursor:
        cursor.execute(QUERY)
        for media_id, collectible_id, media_url, storage_key, content_type in cursor:
            decoded = download(media_url, content_type) if storage_key else decode(media_url)
            if decoded is None:
                counts["skipped_not_uploaded_image"] += 1
                continue
            content, extension = decoded
            target = args.out / str(collectible_id) / f"{media_id}{extension}"
            pieces.add(collectible_id)
            if target.exists():
                counts["already_exported"] += 1
                continue
            counts["exported"] += 1
            if not args.dry_run:
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(content)
    print(dict(counts, pieces=len(pieces)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
