"""Configuration constants for the VaaniLink AI ML pipeline."""

from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parent.parent
DATA_RAW_DIR = PROJECT_ROOT / "data" / "raw"
ARTIFACTS_DIR = PROJECT_ROOT / "artifacts"
PLOTS_DIR = ARTIFACTS_DIR / "plots"
MODELS_DIR = ARTIFACTS_DIR / "models"
REPORTS_DIR = ARTIFACTS_DIR / "reports"

FEATURE_COLUMNS = [
    "bluetooth_available",
    "wifi_direct_available",
    "bluetooth_discovery_time",
    "wifi_discovery_time",
    "bluetooth_connection_time",
    "wifi_connection_time",
    "bluetooth_latency",
    "wifi_latency",
    "bluetooth_throughput",
    "wifi_throughput",
    "bluetooth_rssi",
    "wifi_rssi",
    "message_size",
]

TARGET_COLUMN = "preferred_link"
OPTIONAL_GROUP_COLUMN = "experiment_id"

# Fallback constants only used when an entire column in the training split is missing (all-NaN)
FALLBACK_IMPUTE_DEFAULTS = {
    "bluetooth_available": 0.0,
    "wifi_direct_available": 0.0,
    "bluetooth_discovery_time": -1.0,
    "wifi_discovery_time": -1.0,
    "bluetooth_connection_time": -1.0,
    "wifi_connection_time": -1.0,
    "bluetooth_latency": -1.0,
    "wifi_latency": -1.0,
    "bluetooth_throughput": -1.0,
    "wifi_throughput": -1.0,
    "bluetooth_rssi": -127.0,
    "wifi_rssi": -127.0,
    "message_size": 256.0,
}

CANONICAL_LABELS = {
    "BLUETOOTH_CLASSIC": "BLUETOOTH_CLASSIC",
    "BLUETOOTH": "BLUETOOTH_CLASSIC",
    "WIFI_DIRECT": "WIFI_DIRECT",
    "WIFI": "WIFI_DIRECT",
}

MIN_RECOMMENDED_SAMPLES = 20
MIN_SAMPLES_PER_CLASS = 5
RANDOM_STATE = 42
TEST_SIZE = 0.25
