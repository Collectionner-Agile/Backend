"""Transfer-learning classifier (MobileNetV3-Small) exported to TensorFlow Lite.

    pip install -r requirements.txt
    python train_classifier.py --prepared data/prepared --out models/v1 [--golden data/golden-v1]

Reads the manifest written by prepare_dataset.py, fine-tunes an ImageNet
backbone, evaluates on the held-out test split with the shared metrics module
and writes:
    model.keras, model.tflite (int8-dynamic), labels.json, metrics.json
The version folder is immutable: retrain into a new folder (v2, v3...).

Not executed in this repository yet: there is no licensed, labelled photo set
of real Collectioneer objects (see README.md).
"""

from __future__ import annotations

import argparse
import csv
import json
import time
from pathlib import Path

from collectioneer_ml.metrics import evaluate

IMAGE_SIZE = 224


def load_split(manifest: Path, name: str) -> tuple[list[str], list[str]]:
    with manifest.open(encoding="utf-8") as handle:
        rows = [row for row in csv.DictReader(handle) if row["split"] == name]
    return [row["path"] for row in rows], [row["label"] for row in rows]


def main() -> None:
    import tensorflow as tf  # imported lazily so the dataset tools need no TensorFlow

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prepared", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--epochs", type=int, default=12)
    parser.add_argument("--fine-tune-epochs", type=int, default=6)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--golden", type=Path, help="frozen golden set (freeze_golden.py) to also report on")
    args = parser.parse_args()
    if args.out.exists():
        raise SystemExit(f"{args.out} exists; model versions are immutable")
    tf.keras.utils.set_random_seed(args.seed)

    labels = json.loads((args.prepared / "labels.json").read_text(encoding="utf-8"))["labels"]
    index = {label: i for i, label in enumerate(labels)}
    manifest = args.prepared / "manifest.csv"

    def dataset(name: str, training: bool) -> "tf.data.Dataset":
        paths, names = load_split(manifest, name)
        ds = tf.data.Dataset.from_tensor_slices((paths, [index[n] for n in names]))

        def load(path, label):
            image = tf.io.decode_image(tf.io.read_file(path), channels=3, expand_animations=False)
            image = tf.image.resize(image, (IMAGE_SIZE, IMAGE_SIZE))
            return image, label

        ds = ds.map(load, num_parallel_calls=tf.data.AUTOTUNE)
        if training:
            augment = tf.keras.Sequential([
                tf.keras.layers.RandomFlip("horizontal"),
                tf.keras.layers.RandomRotation(0.05),
                tf.keras.layers.RandomZoom(0.1),
                tf.keras.layers.RandomContrast(0.15),
            ])
            ds = ds.shuffle(1024, seed=args.seed).map(lambda x, y: (augment(x, training=True), y))
        return ds.batch(32).prefetch(tf.data.AUTOTUNE)

    base = tf.keras.applications.MobileNetV3Small(include_top=False, input_shape=(IMAGE_SIZE, IMAGE_SIZE, 3),
                                                  weights="imagenet", pooling="avg")
    base.trainable = False
    inputs = tf.keras.Input((IMAGE_SIZE, IMAGE_SIZE, 3))
    x = tf.keras.applications.mobilenet_v3.preprocess_input(inputs)
    x = base(x, training=False)
    x = tf.keras.layers.Dropout(0.25)(x)
    outputs = tf.keras.layers.Dense(len(labels), activation="softmax")(x)
    model = tf.keras.Model(inputs, outputs)

    train, val = dataset("train", True), dataset("validation", False)
    stop = tf.keras.callbacks.EarlyStopping(patience=3, restore_best_weights=True)
    model.compile(tf.keras.optimizers.Adam(1e-3), "sparse_categorical_crossentropy", ["accuracy"])
    model.fit(train, validation_data=val, epochs=args.epochs, callbacks=[stop])

    base.trainable = True
    for layer in base.layers[:-30]:
        layer.trainable = False
    model.compile(tf.keras.optimizers.Adam(1e-5), "sparse_categorical_crossentropy", ["accuracy"])
    model.fit(train, validation_data=val, epochs=args.fine_tune_epochs, callbacks=[stop])

    test_paths, test_truth = load_split(manifest, "test")
    started = time.perf_counter()
    probabilities = model.predict(dataset("test", False))
    latency_ms = (time.perf_counter() - started) * 1000 / max(1, len(test_paths))
    predicted = [labels[int(row.argmax())] for row in probabilities]
    report = evaluate(test_truth, predicted)

    golden = None
    if args.golden:
        golden_paths, golden_truth = load_split(args.golden / "manifest.csv", "test")

        def load_image(path):
            image = tf.io.decode_image(tf.io.read_file(path), channels=3, expand_animations=False)
            return tf.image.resize(image, (IMAGE_SIZE, IMAGE_SIZE))

        golden_ds = tf.data.Dataset.from_tensor_slices(golden_paths).map(load_image).batch(32)
        golden_predicted = [labels[int(row.argmax())] for row in model.predict(golden_ds)]
        golden_report = evaluate(golden_truth, golden_predicted)
        golden = {
            "set": str(args.golden),
            "accuracy": golden_report.accuracy,
            "macro_f1": golden_report.macro_f1,
            "per_class": [vars(c) for c in golden_report.per_class],
            "images": len(golden_paths),
        }

    args.out.mkdir(parents=True)
    model.save(args.out / "model.keras")
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    (args.out / "model.tflite").write_bytes(converter.convert())
    (args.out / "labels.json").write_text(json.dumps({"labels": labels}, indent=2), encoding="utf-8")
    (args.out / "metrics.json").write_text(json.dumps({
        "accuracy": report.accuracy,
        "macro_f1": report.macro_f1,
        "per_class": [vars(c) for c in report.per_class],
        "confusion": report.confusion,
        "mean_latency_ms_per_image": round(latency_ms, 2),
        "test_images": len(test_paths),
        "golden": golden,
    }, indent=2), encoding="utf-8")
    print(json.dumps({"accuracy": report.accuracy, "macro_f1": report.macro_f1}, indent=2))


if __name__ == "__main__":
    main()
