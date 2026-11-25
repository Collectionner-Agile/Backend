"""Self-hosted image embedding service (ADR 0005, option B) with the contract the backend's
``recognition.embeddings.provider=http`` expects.

    pip install -r requirements-embeddings.txt
    EMBEDDING_TOKEN=<random secret> python embedding_server.py \\
        --checkpoint google/siglip-base-patch16-224 --name siglip-base-768 [--host 0.0.0.0 --port 8090]

    POST /embed     body: the image bytes; Content-Type: image/jpeg|png|webp;
                    Authorization: Bearer <EMBEDDING_TOKEN>
                    → 200 {"model": "<name>", "vector": [768 numbers]}
    GET  /health    → 200 {"model": "<name>", "dimensions": 768}

Backend side: RECOGNITION_EMBEDDINGS_PROVIDER=http, RECOGNITION_EMBEDDINGS_URL=<this address>,
RECOGNITION_EMBEDDINGS_MODEL=<name> (must match, the backend refuses vectors of another model)
and RECOGNITION_EMBEDDINGS_TOKEN=<the same secret>. Run it on a private network: it receives
user photos. Images are processed in memory and never written or logged.
"""

from __future__ import annotations

import argparse
import hmac
import json
import os
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MAX_BYTES = 6 * 1024 * 1024
ACCEPTED = {"image/jpeg", "image/png", "image/webp"}


def make_handler(embedder, token: str, dimensions: int = 768):
    """Request handler around ``embedder`` (anything with ``.name`` and ``.embed(bytes, mime)``)."""

    class Handler(BaseHTTPRequestHandler):
        server_version = "collectioneer-embeddings"

        def _send(self, status: int, payload: dict) -> None:
            body = json.dumps(payload).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _authorized(self) -> bool:
            if not token:
                return True
            supplied = self.headers.get("Authorization", "")
            return hmac.compare_digest(supplied.encode(), f"Bearer {token}".encode())

        def do_GET(self):  # noqa: N802 - http.server naming
            if self.path != "/health":
                return self._send(404, {"error": "not_found"})
            self._send(200, {"model": embedder.name, "dimensions": dimensions})

        def do_POST(self):  # noqa: N802
            if self.path != "/embed":
                return self._send(404, {"error": "not_found"})
            if not self._authorized():
                return self._send(401, {"error": "unauthorized"})
            mime = (self.headers.get("Content-Type") or "").split(";")[0].strip().lower()
            if mime not in ACCEPTED:
                return self._send(415, {"error": "unsupported_media_type"})
            try:
                length = int(self.headers.get("Content-Length") or 0)
            except ValueError:
                length = 0
            if length <= 0 or length > MAX_BYTES:
                return self._send(413 if length > MAX_BYTES else 400, {"error": "bad_length"})
            image = self.rfile.read(length)
            try:
                vector = embedder.embed(image, mime)
            except Exception:  # the image could not be decoded or the model failed
                return self._send(422, {"error": "embedding_failed"})
            if len(vector) != dimensions:
                return self._send(500, {"error": "wrong_dimensions"})
            self._send(200, {"model": embedder.name, "vector": vector})

        def log_message(self, fmt, *args):
            # Method, path and status only: never the body.
            sys.stderr.write(f"{self.address_string()} {fmt % args}\n")

    return Handler


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--checkpoint", required=True, help="Hugging Face checkpoint with 768-dimensional image features")
    parser.add_argument("--name", required=True, help="model name reported to the backend (RECOGNITION_EMBEDDINGS_MODEL)")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8090)
    args = parser.parse_args()

    token = os.environ.get("EMBEDDING_TOKEN", "")
    if not token and args.host not in ("127.0.0.1", "localhost"):
        print("EMBEDDING_TOKEN is required when listening beyond localhost", file=sys.stderr)
        return 1

    from collectioneer_ml.embedders import DIMENSIONS, HuggingFaceEmbedder

    embedder = HuggingFaceEmbedder(args.checkpoint, args.name)
    probe = embedder.embed(_probe_png(), "image/png")
    if len(probe) != DIMENSIONS:
        print(f"{args.checkpoint} produces {len(probe)} dimensions; the backend stores {DIMENSIONS}", file=sys.stderr)
        return 1
    server = ThreadingHTTPServer((args.host, args.port), make_handler(embedder, token, DIMENSIONS))
    print(f"Serving {args.name} on http://{args.host}:{args.port}", file=sys.stderr)
    server.serve_forever()
    return 0


def _probe_png() -> bytes:
    """A 1×1 white PNG to check the model's output size at startup."""
    import base64

    return base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4//8/AAX+Av4N70a4AAAAAElFTkSuQmCC")


if __name__ == "__main__":
    sys.exit(main())
