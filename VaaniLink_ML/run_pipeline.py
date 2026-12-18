"""CLI entry point for the VaaniLink AI ML training, evaluation, and ONNX export pipeline."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from src.config import ARTIFACTS_DIR, DATA_RAW_DIR
from src.export_onnx import export_and_verify_models
from src.preprocess import discover_csv_files, load_and_validate_csvs, prepare_train_test
from src.train_and_evaluate import train_and_evaluate_models
from src.visualize import generate_all_plots


def run(input_path: Path, output_dir: Path) -> int:
    csv_files = discover_csv_files(input_path)
    df, report = load_and_validate_csvs(csv_files)

    reports_dir = output_dir / "reports"
    reports_dir.mkdir(parents=True, exist_ok=True)

    if not report.is_sufficient:
        status_payload = {
            "status": "INSUFFICIENT_DATASET",
            "source_files": report.source_files,
            "raw_row_count": report.raw_row_count,
            "valid_row_count": report.valid_row_count,
            "class_distribution": report.class_distribution,
            "reasons": report.insufficiency_reasons,
            "next_action": (
                "Export real experiment trials from VaaniLink AI (vaanilink_ml_dataset_*.csv) "
                "covering both BLUETOOTH_CLASSIC and WIFI_DIRECT into VaaniLink_ML/data/raw/ "
                "and re-run python run_pipeline.py."
            ),
        }
        (reports_dir / "training_status.json").write_text(
            json.dumps(status_payload, indent=2), encoding="utf-8"
        )
        print(json.dumps(status_payload, indent=2))
        return 0

    prepared = prepare_train_test(df, report)
    results = train_and_evaluate_models(prepared)
    plots = generate_all_plots(prepared, results, output_dir / "plots")
    verifications = export_and_verify_models(prepared, results, output_dir / "models")

    summary = {
        "status": "TRAINED_AND_VERIFIED",
        "split_strategy": prepared.report.split_strategy,
        "train_samples": len(prepared.X_train),
        "test_samples": len(prepared.X_test),
        "plots_generated": [str(p) for p in plots],
        "onnx_verifications": [
            {
                "model": v.model_name,
                "onnx_path": str(v.onnx_path),
                "label_match_rate": v.label_match_rate,
                "max_probability_diff": v.max_probability_diff,
                "verified": v.verified,
            }
            for v in verifications
        ],
    }
    (reports_dir / "training_status.json").write_text(
        json.dumps(summary, indent=2), encoding="utf-8"
    )
    print(json.dumps(summary, indent=2))
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(
        description="VaaniLink AI Decision Tree & Random Forest training pipeline"
    )
    parser.add_argument(
        "--input",
        type=Path,
        default=DATA_RAW_DIR,
        help="Path to exported vaanilink_ml_dataset CSV file or directory (default: data/raw)",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=ARTIFACTS_DIR,
        help="Directory for models, plots, and evaluation reports (default: artifacts)",
    )
    args = parser.parse_args()
    return run(args.input, args.output)


if __name__ == "__main__":
    sys.exit(main())
