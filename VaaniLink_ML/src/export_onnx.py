"""ONNX export and parity verification against Scikit-learn predictions."""

from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List

import numpy as np
import onnxruntime as ort
from skl2onnx import convert_sklearn
from skl2onnx.common.data_types import FloatTensorType

from src.config import FEATURE_COLUMNS
from src.preprocess import PreparedDataset
from src.train_and_evaluate import ModelEvaluationResult


@dataclass
class OnnxExportVerification:
    model_name: str
    onnx_path: Path
    total_test_samples: int
    label_match_rate: float
    max_probability_diff: float
    verified: bool


def export_and_verify_models(
    prepared: PreparedDataset,
    results: List[ModelEvaluationResult],
    models_dir: Path,
) -> List[OnnxExportVerification]:
    models_dir.mkdir(parents=True, exist_ok=True)
    X_test = prepared.X_test.to_numpy(dtype=np.float32)

    verifications: List[OnnxExportVerification] = []
    exported_metrics: Dict[str, dict] = {}

    for res in results:
        slug = res.model_name.lower().replace(" ", "_")
        onnx_path = models_dir / f"{slug}.onnx"

        clf = res.pipeline.named_steps["classifier"]
        onnx_model = convert_sklearn(
            res.pipeline,
            initial_types=[("float_input", FloatTensorType([None, len(FEATURE_COLUMNS)]))],
            options={id(clf): {"zipmap": False}},
            target_opset=15,
        )
        onnx_path.write_bytes(onnx_model.SerializeToString())

        # Verify ONNXRuntime predictions match Scikit-learn predictions identically
        session = ort.InferenceSession(
            str(onnx_path), providers=["CPUExecutionProvider"]
        )
        input_name = session.get_inputs()[0].name
        outputs = session.run(None, {input_name: X_test})
        ort_labels = np.asarray(outputs[0]).reshape(-1)
        ort_probs = np.asarray(outputs[1], dtype=np.float32)

        label_matches = float(np.mean(ort_labels == res.y_pred))
        max_prob_diff = float(np.max(np.abs(ort_probs - res.y_prob)))
        verified = label_matches == 1.0 and max_prob_diff < 1e-4

        if not verified:
            raise AssertionError(
                f"ONNX parity check failed for {res.model_name}: "
                f"label_match_rate={label_matches}, max_prob_diff={max_prob_diff}"
            )

        verifications.append(
            OnnxExportVerification(
                model_name=res.model_name,
                onnx_path=onnx_path,
                total_test_samples=len(X_test),
                label_match_rate=label_matches,
                max_probability_diff=max_prob_diff,
                verified=verified,
            )
        )

        exported_metrics[res.model_name] = {
            "onnx_file": onnx_path.name,
            "accuracy": res.accuracy,
            "precision": res.precision,
            "recall": res.recall,
            "macro_f1": res.macro_f1,
            "roc_auc": res.roc_auc,
            "confusion_matrix": res.confusion_matrix,
            "feature_importances": res.feature_importances,
            "onnx_label_match_rate": label_matches,
            "onnx_max_prob_diff": max_prob_diff,
        }

    metadata = {
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "feature_columns": FEATURE_COLUMNS,
        "imputer_medians": prepared.imputer_medians,
        "class_mapping": {str(k): v for k, v in prepared.class_mapping.items()},
        "dataset_report": {
            "source_files": prepared.report.source_files,
            "raw_row_count": prepared.report.raw_row_count,
            "valid_row_count": prepared.report.valid_row_count,
            "duplicate_rows_removed": prepared.report.duplicate_rows_removed,
            "invalid_target_rows_removed": prepared.report.invalid_target_rows_removed,
            "leakage_columns_dropped": prepared.report.leakage_columns_dropped,
            "class_distribution": prepared.report.class_distribution,
            "split_strategy": prepared.report.split_strategy,
        },
        "models": exported_metrics,
    }
    (models_dir / "model_metadata.json").write_text(
        json.dumps(metadata, indent=2), encoding="utf-8"
    )
    return verifications
