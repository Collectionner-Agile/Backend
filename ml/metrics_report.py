"""Weekly quality report of recognition in production, as Markdown (plan phase 3.4).

    python metrics_report.py --api https://<backend> --token <admin JWT> [--weeks 8] [--out report.md]

Reads GET /api/v1/admin/recognition/metrics: analyses, abstentions, "¿Acertamos?" answers,
curator reviews, confidence, latency and tokens/cost, per week, per category and per
model/prompt version.
"""

from __future__ import annotations

import argparse
import json
import sys
import urllib.request
from pathlib import Path

COLUMNS = [
    ("analyses", "Análisis"),
    ("abstention_rate", "Abstención"),
    ("answered", "Respondidas"),
    ("user_accuracy", "¿Acertamos? sí"),
    ("reviews_corrected", "Corregidas por curador"),
    ("mean_confidence", "Confianza media"),
    ("latency_p95_ms", "Latencia p95 (ms)"),
    ("estimated_cost_usd", "Costo (USD)"),
]


def percent(value):
    return "—" if value is None else f"{value * 100:.1f} %"


def cell(key: str, value) -> str:
    if key in ("abstention_rate", "user_accuracy"):
        return percent(value)
    return "—" if value is None else str(value)


def table(title: str, buckets: list[dict]) -> list[str]:
    lines = [f"### {title}", "", "| | " + " | ".join(label for _, label in COLUMNS) + " |",
             "| --- |" + " ---: |" * len(COLUMNS)]
    for bucket in buckets:
        lines.append(f"| `{bucket['key']}` | " + " | ".join(cell(k, bucket.get(k)) for k, _ in COLUMNS) + " |")
    return lines + [""]


def render(metrics: dict) -> str:
    lines = [f"## Reconocimiento: {metrics['from'][:10]} → {metrics['to'][:10]}", ""]
    if metrics.get("truncated"):
        lines += ["> Más análisis de los que el endpoint agrega: cifras parciales.", ""]
    if not metrics.get("cost_configured"):
        lines += ["> Precios del modelo sin configurar (RECOGNITION_COST_*): sin costo estimado.", ""]
    lines += table("Total", [metrics["totals"]])
    lines += table("Por semana", metrics["weeks"])
    lines += table("Por categoría", metrics["categories"])
    lines += table("Por modelo · prompt", metrics["versions"])
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--api", required=True)
    parser.add_argument("--token", required=True)
    parser.add_argument("--weeks", type=int, default=8)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()

    request = urllib.request.Request(f"{args.api.rstrip('/')}/api/v1/admin/recognition/metrics?weeks={args.weeks}",
                                     headers={"Authorization": f"Bearer {args.token}"})
    with urllib.request.urlopen(request, timeout=60) as response:
        report = render(json.load(response))
    print(report)
    if args.out:
        args.out.write_text(report, encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
