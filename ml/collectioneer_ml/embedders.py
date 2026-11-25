"""Image embedders compared by benchmark_embeddings.py (ADR 0005) and served by embedding_server.py.

* ``GeminiEmbedder``: the managed option, the same REST call the backend makes
  (``models/<model>:embedContent``, 768 dimensions). Standard library only.
* ``HttpEmbedder``: any service with the backend's self-hosted contract
  (``POST /embed`` with the raw image → ``{"model", "vector"}``), e.g. embedding_server.py.
* ``HuggingFaceEmbedder``: an open checkpoint run locally (SigLIP, CLIP). Needs
  ``pip install -r requirements-embeddings.txt``; imported only when used.
"""

from __future__ import annotations

import base64
import json
import math
import mimetypes
import urllib.request
from pathlib import Path

DIMENSIONS = 768  # the backend's vector(768) column (migration V13)


def mime_type(path: Path) -> str:
    return mimetypes.guess_type(path.name)[0] or "image/jpeg"


def normalize(vector: list[float]) -> list[float]:
    norm = math.sqrt(sum(v * v for v in vector))
    return vector if norm == 0 else [v / norm for v in vector]


class GeminiEmbedder:
    """Managed multimodal embeddings. Pricing on the model page at the time of writing: about
    USD 0.00012 per image (standard tier); check before quoting it."""

    def __init__(self, api_key: str, model: str = "gemini-embedding-2",
                 base_url: str = "https://generativelanguage.googleapis.com", dimensions: int = DIMENSIONS):
        if not api_key:
            raise ValueError("GEMINI_API_KEY is required for the gemini provider")
        self.api_key, self.model, self.base_url, self.dimensions = api_key, model, base_url.rstrip("/"), dimensions
        self.name = model

    def embed(self, image: bytes, mime: str) -> list[float]:
        body = json.dumps({
            "content": {"parts": [{"inline_data": {"mime_type": mime, "data": base64.b64encode(image).decode()}}]},
            "output_dimensionality": self.dimensions,
        }).encode()
        request = urllib.request.Request(f"{self.base_url}/v1beta/models/{self.model}:embedContent", data=body,
                                         headers={"Content-Type": "application/json", "x-goog-api-key": self.api_key})
        with urllib.request.urlopen(request, timeout=60) as response:
            payload = json.load(response)
        values = (payload.get("embedding") or {}).get("values") or ((payload.get("embeddings") or [{}])[0]).get("values")
        if not values or len(values) < self.dimensions:
            raise ValueError("unexpected embedContent response")
        # Same rule as the backend: a longer (Matryoshka) vector is cut and re-normalised.
        return values if len(values) == self.dimensions else normalize(values[: self.dimensions])


class HttpEmbedder:
    def __init__(self, url: str, model: str, token: str = ""):
        self.url, self.name, self.token = url.rstrip("/"), model, token

    def embed(self, image: bytes, mime: str) -> list[float]:
        headers = {"Content-Type": mime, "Accept": "application/json"}
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        request = urllib.request.Request(f"{self.url}/embed", data=image, headers=headers)
        with urllib.request.urlopen(request, timeout=60) as response:
            payload = json.load(response)
        if payload.get("model") != self.name:
            raise ValueError(f"server runs {payload.get('model')!r}, expected {self.name!r}")
        return payload["vector"]


class HuggingFaceEmbedder:
    """Local SigLIP/CLIP image tower. ``checkpoint`` is a Hugging Face id, e.g.
    ``google/siglip-base-patch16-224`` (768 dimensions) or ``openai/clip-vit-large-patch14``
    (768). Vectors are L2-normalised so cosine and dot product agree."""

    def __init__(self, checkpoint: str, name: str | None = None, device: str | None = None):
        try:
            import torch  # noqa: F401
            from transformers import AutoModel, AutoProcessor
        except ImportError as exc:  # pragma: no cover - depends on optional packages
            raise SystemExit("pip install -r requirements-embeddings.txt to use local checkpoints") from exc
        import torch

        self._torch = torch
        self.device = device or ("cuda" if torch.cuda.is_available() else "cpu")
        self.processor = AutoProcessor.from_pretrained(checkpoint)
        self.model = AutoModel.from_pretrained(checkpoint).to(self.device).eval()
        self.name = name or checkpoint

    def embed(self, image: bytes, mime: str) -> list[float]:  # pragma: no cover - needs the model
        import io

        from PIL import Image

        picture = Image.open(io.BytesIO(image)).convert("RGB")
        inputs = self.processor(images=picture, return_tensors="pt").to(self.device)
        with self._torch.no_grad():
            features = self.model.get_image_features(**inputs)
        return normalize(features[0].float().cpu().tolist())
