"""Model training and evaluation for Decision Tree and Random Forest."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Dict, List, Optional

import numpy as np
from sklearn.ensemble import RandomForestClassifier
from sklearn.impute import SimpleImputer
from sklearn.metrics import (
    accuracy_score,
    confusion_matrix,
    f1_score,
    precision_score,
    recall_score,
    roc_auc_score,
)
from sklearn.pipeline import Pipeline
from sklearn.tree import DecisionTreeClassifier

from src.config import FEATURE_COLUMNS, RANDOM_STATE
from src.preprocess import PreparedDataset


@dataclass
class ModelEvaluationResult:
    model_name: str
    pipeline: Pipeline
    accuracy: float
    precision: float
    recall: float
    macro_f1: float
    roc_auc: Optional[float]
    confusion_matrix: List[List[int]]
    y_pred: np.ndarray
    y_prob: np.ndarray
    feature_importances: Dict[str, float]


def _make_imputer() -> SimpleImputer:
    """Creates a SimpleImputer preserving all 13 feature columns even if one is all-NaN."""
    return SimpleImputer(strategy="median", keep_empty_features=True)


def _evaluate_model(
    model_name: str,
    pipeline: Pipeline,
    X_test: np.ndarray,
    y_test: np.ndarray,
) -> ModelEvaluationResult:
    y_pred = pipeline.predict(X_test)
    y_prob = pipeline.predict_proba(X_test)

    acc = float(accuracy_score(y_test, y_pred))
    prec = float(precision_score(y_test, y_pred, average="macro", zero_division=0))
    rec = float(recall_score(y_test, y_pred, average="macro", zero_division=0))
    f1 = float(f1_score(y_test, y_pred, average="macro", zero_division=0))
    cm = confusion_matrix(y_test, y_pred).tolist()

    roc_auc: Optional[float] = None
    if len(np.unique(y_test)) == 2 and y_prob.shape[1] >= 2:
        roc_auc = float(roc_auc_score(y_test, y_prob[:, 1]))

    clf = pipeline.named_steps["classifier"]
    importances = {
        col: float(val)
        for col, val in zip(FEATURE_COLUMNS, clf.feature_importances_)
    }

    return ModelEvaluationResult(
        model_name=model_name,
        pipeline=pipeline,
        accuracy=acc,
        precision=prec,
        recall=rec,
        macro_f1=f1,
        roc_auc=roc_auc,
        confusion_matrix=cm,
        y_pred=y_pred,
        y_prob=y_prob,
        feature_importances=importances,
    )


def train_and_evaluate_models(prepared: PreparedDataset) -> List[ModelEvaluationResult]:
    X_train = prepared.X_train.to_numpy(dtype=np.float32)
    X_test = prepared.X_test.to_numpy(dtype=np.float32)

    dt_pipeline = Pipeline(
        steps=[
            ("imputer", _make_imputer()),
            (
                "classifier",
                DecisionTreeClassifier(
                    max_depth=5,
                    min_samples_leaf=2,
                    class_weight="balanced",
                    random_state=RANDOM_STATE,
                ),
            ),
        ]
    )
    dt_pipeline.fit(X_train, prepared.y_train)

    rf_pipeline = Pipeline(
        steps=[
            ("imputer", _make_imputer()),
            (
                "classifier",
                RandomForestClassifier(
                    n_estimators=100,
                    max_depth=7,
                    min_samples_leaf=2,
                    class_weight="balanced",
                    random_state=RANDOM_STATE,
                ),
            ),
        ]
    )
    rf_pipeline.fit(X_train, prepared.y_train)

    return [
        _evaluate_model("Decision Tree", dt_pipeline, X_test, prepared.y_test),
        _evaluate_model("Random Forest", rf_pipeline, X_test, prepared.y_test),
    ]
