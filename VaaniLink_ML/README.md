# VaaniLink_ML — Adaptive Link Selection Training Pipeline

Python Machine Learning project for **VaaniLink AI** that trains, evaluates, visualizes, and exports **Decision Tree** and **Random Forest** classifiers to ONNX for on-device Android inference.

## 1. Environment Setup

```powershell
cd VaaniLink_ML
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
```

## 2. Dataset Schema & Zero-Leakage Policy
Export experimental datasets from the Android app's **Experiment Mode** (`vaanilink_ml_dataset_*.csv`) and place them inside `VaaniLink_ML/data/raw/`.

### Input Features (13 pre-transmission features)
| Column | Unit / Type | Description |
|---|---|---|
| `bluetooth_available` | `0` / `1` | Bluetooth Classic link availability prior to transmission |
| `wifi_direct_available` | `0` / `1` | Wi-Fi Direct link availability prior to transmission |
| `bluetooth_discovery_time` | ms | Measured Bluetooth Classic discovery duration |
| `wifi_discovery_time` | ms | Measured Wi-Fi Direct peer discovery duration |
| `bluetooth_connection_time` | ms | Measured RFCOMM setup time |
| `wifi_connection_time` | ms | Measured Wi-Fi Direct group + TCP setup time |
| `bluetooth_latency` | ms | Prior observed Bluetooth ACK RTT |
| `wifi_latency` | ms | Prior observed Wi-Fi Direct ACK RTT |
| `bluetooth_throughput` | kbps | Prior observed Bluetooth payload throughput |
| `wifi_throughput` | kbps | Prior observed Wi-Fi Direct payload throughput |
| `bluetooth_rssi` | dBm | Bluetooth RSSI when supplied by radio |
| `wifi_rssi` | dBm | Wi-Fi RSSI (empty when unavailable) |
| `message_size` | bytes | Configured payload size for the trial |

### Target Variable
- `preferred_link`: `BLUETOOTH_CLASSIC` or `WIFI_DIRECT`

### Preprocessing & Leakage Safeguards
- Coerces numeric features, removes invalid negative latencies/throughputs, and keeps missing values as `NaN` (imputed from training medians inside the Scikit-learn `Pipeline`).
- Automatically strips any post-transmission outcome columns (`ack_latency_ms`, `delivered`, `send_duration_ms`, etc.) if present.
- Removes exact duplicate rows.
- Uses `GroupShuffleSplit` on `experiment_id` when available (falling back to stratified splitting) so related trials from the same experiment run never span train and test splits.
- Refuses to train or report fabricated accuracy when the dataset is missing, has `< 20` valid rows, or contains only one target class.

## 3. Running Training & ONNX Export

```powershell
python run_pipeline.py
# Or specify a custom CSV path:
python run_pipeline.py --input data/raw/vaanilink_ml_dataset_20261218.csv
```

### Generated Artifacts (`artifacts/`)
- `artifacts/reports/training_status.json` — Honest sufficiency check or training/ONNX verification summary
- `artifacts/models/decision_tree.onnx` & `random_forest.onnx` — Self-contained ONNX models (including `SimpleImputer` + classifier)
- `artifacts/models/model_metadata.json` — Feature order, training medians, class index mapping (`0`/`1` -> link names), and evaluation metrics
- `artifacts/plots/`:
  - `class_distribution.png`
  - `decision_tree_structure.png`
  - `random_forest_feature_importance.png`
  - `confusion_matrices.png`
  - `model_performance_comparison.png`

## 4. Running Unit Tests

```powershell
python -m unittest discover -s tests -v
```
