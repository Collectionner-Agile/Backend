"""Classification metrics without third-party dependencies, so the same code
scores the Gemini baseline and any trained model identically."""

from __future__ import annotations

from dataclasses import dataclass


@dataclass
class ClassReport:
    label: str
    precision: float
    recall: float
    f1: float
    support: int


@dataclass
class Report:
    accuracy: float
    macro_f1: float
    per_class: list[ClassReport]
    confusion: dict[str, dict[str, int]]
    abstained: int


def evaluate(truth: list[str], predicted: list[str | None]) -> Report:
    """``None`` in ``predicted`` means the system abstained (e.g. asked for
    another photo). Abstentions count as errors for recall, not for precision."""
    if len(truth) != len(predicted):
        raise ValueError("truth and predictions differ in length")
    labels = sorted(set(truth) | {p for p in predicted if p is not None})
    confusion = {t: {p: 0 for p in labels + ["<abstain>"]} for t in labels}
    for t, p in zip(truth, predicted):
        confusion[t][p if p is not None else "<abstain>"] += 1

    per_class: list[ClassReport] = []
    for label in labels:
        tp = confusion[label][label]
        fp = sum(confusion[other][label] for other in labels if other != label)
        fn = sum(count for column, count in confusion[label].items() if column != label)
        precision = tp / (tp + fp) if tp + fp else 0.0
        recall = tp / (tp + fn) if tp + fn else 0.0
        f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
        support = sum(confusion[label].values())
        per_class.append(ClassReport(label, round(precision, 4), round(recall, 4), round(f1, 4), support))

    correct = sum(1 for t, p in zip(truth, predicted) if t == p)
    supported = [c for c in per_class if c.support]
    return Report(
        accuracy=round(correct / len(truth), 4) if truth else 0.0,
        macro_f1=round(sum(c.f1 for c in supported) / len(supported), 4) if supported else 0.0,
        per_class=per_class,
        confusion=confusion,
        abstained=sum(1 for p in predicted if p is None),
    )
