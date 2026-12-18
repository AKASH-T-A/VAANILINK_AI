"""Data loading, validation, deduplication, leakage prevention, and splitting."""

from __future__ import annotations

from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import numpy as np
import pandas as pd
from sklearn.impute import SimpleImputer
from sklearn.model_selection import GroupShuffleSplit, train_test_split
from sklearn.preprocessing import LabelEncoder

from src.config import (
    CANONICAL_LABELS,
    FALLBACK_IMPUTE_DEFAULTS,
    FEATURE_COLUMNS,
    MIN_RECOMMENDED_SAMPLES,
    MIN_SAMPLES_PER_CLASS,
    OPTIONAL_GROUP_COLUMN,
    RANDOM_STATE,
    TARGET_COLUMN,
    TEST_SIZE,
)

LEAKAGE_COLUMNS = {
    "actual_transport",
    "send_duration_ms",
    "ack_latency_ms",
    "achieved_throughput_kbps",
    "delivery_outcome",
    "delivered",
    "ack_status",
    "retry_count",
}


@dataclass
class DatasetReport:
    source_files: List[str]
    raw_row_count: int
    valid_row_count: int
    duplicate_rows_removed: int
    invalid_target_rows_removed: int
    leakage_columns_dropped: List[str]
    missing_value_counts: Dict[str, int]
    class_distribution: Dict[str, int]
    split_strategy: str
    is_sufficient: bool
    insufficiency_reasons: List[str] = field(default_factory=list)


@dataclass
class PreparedDataset:
    X_train: pd.DataFrame
    X_test: pd.DataFrame
    y_train: np.ndarray
    y_test: np.ndarray
    class_names: List[str]
    class_mapping: Dict[int, str]
    label_encoder: LabelEncoder
    imputer_medians: Dict[str, float]
    full_clean_df: pd.DataFrame
    report: DatasetReport


def discover_csv_files(input_path: Path) -> List[Path]:
    if input_path.is_file():
        return [input_path]
    if input_path.is_dir():
        return sorted(input_path.glob("*.csv"))
    return []


def load_and_validate_csvs(csv_files: List[Path]) -> Tuple[pd.DataFrame, DatasetReport]:
    if not csv_files:
        report = DatasetReport(
            source_files=[],
            raw_row_count=0,
            valid_row_count=0,
            duplicate_rows_removed=0,
            invalid_target_rows_removed=0,
            leakage_columns_dropped=[],
            missing_value_counts={},
            class_distribution={},
            split_strategy="none",
            is_sufficient=False,
            insufficiency_reasons=[
                "No exported CSV dataset files were found in VaaniLink_ML/data/raw/."
            ],
        )
        return pd.DataFrame(), report

    frames = [pd.read_csv(f) for f in csv_files]
    df = pd.concat(frames, ignore_index=True)
    raw_count = len(df)

    missing_cols = [c for c in FEATURE_COLUMNS + [TARGET_COLUMN] if c not in df.columns]
    if missing_cols:
        raise ValueError(f"Dataset is missing required columns: {missing_cols}")

    # Explicitly strip any post-transmission outcome columns if an audit CSV was merged
    leakage_found = [c for c in df.columns if c in LEAKAGE_COLUMNS]
    if leakage_found:
        df = df.drop(columns=leakage_found)

    # Normalize & validate target labels
    df[TARGET_COLUMN] = (
        df[TARGET_COLUMN]
        .astype(str)
        .str.strip()
        .str.upper()
        .map(CANONICAL_LABELS)
    )
    before_target_filter = len(df)
    df = df[df[TARGET_COLUMN].notna()].copy()
    invalid_targets = before_target_filter - len(df)

    # Validate & coerce numeric feature columns
    for col in FEATURE_COLUMNS:
        df[col] = pd.to_numeric(df[col], errors="coerce")

    # Enforce physical validity constraints
    for non_neg_col in [
        "bluetooth_discovery_time",
        "wifi_discovery_time",
        "bluetooth_connection_time",
        "wifi_connection_time",
        "bluetooth_latency",
        "wifi_latency",
        "bluetooth_throughput",
        "wifi_throughput",
    ]:
        df.loc[df[non_neg_col] < 0, non_neg_col] = np.nan

    for flag_col in ["bluetooth_available", "wifi_direct_available"]:
        df[flag_col] = df[flag_col].fillna(0).clip(0, 1).astype(float)

    df = df[df["message_size"].notna() & (df["message_size"] > 0)].copy()

    # Deduplicate exact feature+target rows
    dedup_subset = FEATURE_COLUMNS + [TARGET_COLUMN]
    before_dedup = len(df)
    df = df.drop_duplicates(subset=dedup_subset).reset_index(drop=True)
    duplicates_removed = before_dedup - len(df)

    missing_counts = {col: int(df[col].isna().sum()) for col in FEATURE_COLUMNS}
    class_dist = {
        str(k): int(v) for k, v in df[TARGET_COLUMN].value_counts().to_dict().items()
    }

    reasons: List[str] = []
    if len(df) < MIN_RECOMMENDED_SAMPLES:
        reasons.append(
            f"Only {len(df)} unique valid rows found; at least {MIN_RECOMMENDED_SAMPLES} rows are recommended."
        )
    if len(class_dist) < 2:
        reasons.append(
            f"Only {len(class_dist)} target class present ({list(class_dist.keys())}); both BLUETOOTH_CLASSIC and WIFI_DIRECT are required for classification."
        )
    else:
        for cls_name, count in class_dist.items():
            if count < MIN_SAMPLES_PER_CLASS:
                reasons.append(
                    f"Class '{cls_name}' has only {count} samples (minimum {MIN_SAMPLES_PER_CLASS} required per class)."
                )

    report = DatasetReport(
        source_files=[str(p) for p in csv_files],
        raw_row_count=raw_count,
        valid_row_count=len(df),
        duplicate_rows_removed=duplicates_removed,
        invalid_target_rows_removed=invalid_targets,
        leakage_columns_dropped=leakage_found,
        missing_value_counts=missing_counts,
        class_distribution=class_dist,
        split_strategy="pending",
        is_sufficient=len(reasons) == 0,
        insufficiency_reasons=reasons,
    )
    return df, report


def prepare_train_test(df: pd.DataFrame, report: DatasetReport) -> PreparedDataset:
    if not report.is_sufficient:
        raise ValueError(
            "Cannot prepare train/test split for insufficient dataset: "
            + "; ".join(report.insufficiency_reasons)
        )

    encoder = LabelEncoder()
    y = encoder.fit_transform(df[TARGET_COLUMN].values)
    class_names = [str(c) for c in encoder.classes_]
    class_mapping = {int(idx): name for idx, name in enumerate(class_names)}

    X = df[FEATURE_COLUMNS].astype(np.float32)

    # Split related trials by experiment_id group when available to prevent trial leakage
    use_groups = (
        OPTIONAL_GROUP_COLUMN in df.columns
        and df[OPTIONAL_GROUP_COLUMN].notna().all()
        and df[OPTIONAL_GROUP_COLUMN].nunique() >= 2
    )
    if use_groups:
        splitter = GroupShuffleSplit(
            n_splits=1, test_size=TEST_SIZE, random_state=RANDOM_STATE
        )
        train_idx, test_idx = next(splitter.split(X, y, groups=df[OPTIONAL_GROUP_COLUMN]))
        # Fallback to stratified split if group split produced single-class train or test
        if len(np.unique(y[train_idx])) < 2 or len(np.unique(y[test_idx])) < 2:
            X_train, X_test, y_train, y_test = train_test_split(
                X, y, test_size=TEST_SIZE, stratify=y, random_state=RANDOM_STATE
            )
            report.split_strategy = "stratified_split (group split lacked class balance)"
        else:
            X_train = X.iloc[train_idx].reset_index(drop=True)
            X_test = X.iloc[test_idx].reset_index(drop=True)
            y_train = y[train_idx]
            y_test = y[test_idx]
            report.split_strategy = f"group_shuffle_split ({OPTIONAL_GROUP_COLUMN})"
    else:
        X_train, X_test, y_train, y_test = train_test_split(
            X, y, test_size=TEST_SIZE, stratify=y, random_state=RANDOM_STATE
        )
        report.split_strategy = "stratified_train_test_split"

    # Compute imputation medians strictly from X_train (zero test leakage)
    imputer_medians: Dict[str, float] = {}
    for col in FEATURE_COLUMNS:
        non_null = X_train[col].dropna()
        med = non_null.median() if not non_null.empty else np.nan
        if pd.isna(med):
            med = FALLBACK_IMPUTE_DEFAULTS[col]
        imputer_medians[col] = float(med)

    return PreparedDataset(
        X_train=X_train.reset_index(drop=True),
        X_test=X_test.reset_index(drop=True),
        y_train=y_train,
        y_test=y_test,
        class_names=class_names,
        class_mapping=class_mapping,
        label_encoder=encoder,
        imputer_medians=imputer_medians,
        full_clean_df=df,
        report=report,
    )


def build_fitted_imputer(prepared: PreparedDataset) -> SimpleImputer:
    """Builds a SimpleImputer whose statistics_ reflect training medians (no NaNs)."""
    imputer = SimpleImputer(strategy="constant", fill_value=0.0)
    # Fit on dummy array first so internal sklearn attributes are initialized cleanly
    sample = prepared.X_train.to_numpy(dtype=np.float32).copy()
    for idx, col in enumerate(FEATURE_COLUMNS):
        col_vals = sample[:, idx]
        nan_mask = np.isnan(col_vals)
        if nan_mask.any():
            col_vals[nan_mask] = np.float32(prepared.imputer_medians[col])
    imputer.fit(sample)
    return imputer
