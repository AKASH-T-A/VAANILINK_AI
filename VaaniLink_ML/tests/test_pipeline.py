"""Unit tests for the VaaniLink_ML preprocessing, training, plotting, and ONNX export pipeline."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np
import pandas as pd

ML_ROOT = Path(__file__).resolve().parent.parent
if str(ML_ROOT) not in sys.path:
    sys.path.insert(0, str(ML_ROOT))

from run_pipeline import run  # noqa: E402
from src.config import FEATURE_COLUMNS, TARGET_COLUMN  # noqa: E402
from src.preprocess import load_and_validate_csvs, prepare_train_test  # noqa: E402


class PipelineValidationTests(unittest.TestCase):

    def _write_synthetic_test_fixture(self, path: Path, rows: int = 36) -> None:
        rng = np.random.default_rng(7)
        records = []
        for i in range(rows):
            is_large = i % 2 == 1
            msg_size = int(rng.choice([1024, 2048, 4096]) if is_large else rng.choice([128, 256, 512]))
            bt_lat = float(rng.integers(15, 35))
            wifi_lat = float(rng.integers(12, 30))
            bt_tp = float(rng.uniform(80.0, 220.0))
            wifi_tp = float(rng.uniform(700.0, 2400.0))
            preferred = "WIFI_DIRECT" if msg_size > 512 else "BLUETOOTH_CLASSIC"
            records.append(
                {
                    "experiment_id": f"EXP_TEST_{i // 6}",
                    "bluetooth_available": 1,
                    "wifi_direct_available": 1,
                    "bluetooth_discovery_time": float(rng.integers(900, 1800)),
                    "wifi_discovery_time": float(rng.integers(1200, 2500)),
                    "bluetooth_connection_time": float(rng.integers(350, 900)),
                    "wifi_connection_time": float(rng.integers(1400, 3200)),
                    "bluetooth_latency": bt_lat,
                    "wifi_latency": wifi_lat,
                    "bluetooth_throughput": bt_tp,
                    "wifi_throughput": wifi_tp,
                    "bluetooth_rssi": int(rng.integers(-75, -45)),
                    "wifi_rssi": np.nan,  # Intentionally missing to test all-NaN column imputation & ONNX
                    "message_size": msg_size,
                    "preferred_link": preferred,
                    # Inject leakage columns to verify they are stripped automatically
                    "ack_latency_ms": 19,
                    "delivered": True,
                }
            )
        df = pd.DataFrame(records)
        # Add an intentional duplicate row to test deduplication
        df = pd.concat([df, df.iloc[[0]]], ignore_index=True)
        df.to_csv(path, index=False)

    def test_empty_dataset_directory_reports_insufficient_without_fabricating_models(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            raw_dir = tmp_path / "raw"
            out_dir = tmp_path / "out"
            raw_dir.mkdir(parents=True)

            code = run(raw_dir, out_dir)
            self.assertEqual(code, 0)

            status = json.loads((out_dir / "reports" / "training_status.json").read_text())
            self.assertEqual(status["status"], "INSUFFICIENT_DATASET")
            self.assertFalse((out_dir / "models" / "random_forest.onnx").exists())

    def test_single_class_dataset_is_flagged_insufficient(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            csv_path = tmp_path / "single_class.csv"
            rows = [
                {
                    **{col: 10.0 for col in FEATURE_COLUMNS},
                    "bluetooth_available": 1,
                    "wifi_direct_available": 0,
                    "message_size": 128 + i,
                    TARGET_COLUMN: "BLUETOOTH_CLASSIC",
                }
                for i in range(25)
            ]
            pd.DataFrame(rows).to_csv(csv_path, index=False)

            _, report = load_and_validate_csvs([csv_path])
            self.assertFalse(report.is_sufficient)
            self.assertTrue(any("target class" in r for r in report.insufficiency_reasons))

    def test_preprocessing_strips_leakage_deduplicates_and_uses_group_split(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            csv_path = Path(tmp) / "fixture.csv"
            self._write_synthetic_test_fixture(csv_path, rows=36)

            df, report = load_and_validate_csvs([csv_path])
            self.assertTrue(report.is_sufficient)
            self.assertEqual(report.duplicate_rows_removed, 1)
            self.assertIn("ack_latency_ms", report.leakage_columns_dropped)
            self.assertIn("delivered", report.leakage_columns_dropped)

            prepared = prepare_train_test(df, report)
            self.assertIn("group_shuffle_split", prepared.report.split_strategy)
            self.assertEqual(list(prepared.X_train.columns), FEATURE_COLUMNS)

    def test_end_to_end_training_plots_and_onnx_parity_in_temp_workspace(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            csv_path = tmp_path / "fixture.csv"
            out_dir = tmp_path / "artifacts"
            self._write_synthetic_test_fixture(csv_path, rows=40)

            code = run(csv_path, out_dir)
            self.assertEqual(code, 0)

            status = json.loads((out_dir / "reports" / "training_status.json").read_text())
            self.assertEqual(status["status"], "TRAINED_AND_VERIFIED")

            for plot_name in [
                "class_distribution.png",
                "decision_tree_structure.png",
                "random_forest_feature_importance.png",
                "confusion_matrices.png",
                "model_performance_comparison.png",
            ]:
                self.assertTrue((out_dir / "plots" / plot_name).exists(), f"Missing {plot_name}")

            self.assertTrue((out_dir / "models" / "decision_tree.onnx").exists())
            self.assertTrue((out_dir / "models" / "random_forest.onnx").exists())
            metadata = json.loads((out_dir / "models" / "model_metadata.json").read_text())
            self.assertEqual(metadata["models"]["Decision Tree"]["onnx_label_match_rate"], 1.0)
            self.assertEqual(metadata["models"]["Random Forest"]["onnx_label_match_rate"], 1.0)


if __name__ == "__main__":
    unittest.main()
