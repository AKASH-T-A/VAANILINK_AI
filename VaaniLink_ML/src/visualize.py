"""Visualizations for VaaniLink AI ML models and experimental dataset."""

from __future__ import annotations

from pathlib import Path
from typing import List

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import seaborn as sns
from sklearn.tree import plot_tree

from src.config import FEATURE_COLUMNS
from src.preprocess import PreparedDataset
from src.train_and_evaluate import ModelEvaluationResult


def generate_all_plots(
    prepared: PreparedDataset,
    results: List[ModelEvaluationResult],
    plots_dir: Path,
) -> List[Path]:
    plots_dir.mkdir(parents=True, exist_ok=True)
    generated: List[Path] = []

    # 1. Class Distribution
    fig, ax = plt.subplots(figsize=(6, 4))
    labels = list(prepared.report.class_distribution.keys())
    counts = list(prepared.report.class_distribution.values())
    sns.barplot(
        x=labels,
        y=counts,
        hue=labels,
        palette=["#1D4ED8", "#7C3AED"],
        legend=False,
        ax=ax,
    )
    ax.set_title("Class Distribution (preferred_link)")
    ax.set_xlabel("Communication Link")
    ax.set_ylabel("Sample Count")
    fig.tight_layout()
    class_path = plots_dir / "class_distribution.png"
    fig.savefig(class_path, dpi=150)
    plt.close(fig)
    generated.append(class_path)

    dt_res = next(r for r in results if r.model_name == "Decision Tree")
    rf_res = next(r for r in results if r.model_name == "Random Forest")

    # 2. Decision Tree Structure
    fig, ax = plt.subplots(figsize=(16, 9))
    plot_tree(
        dt_res.pipeline.named_steps["classifier"],
        feature_names=FEATURE_COLUMNS,
        class_names=prepared.class_names,
        filled=True,
        rounded=True,
        fontsize=8,
        ax=ax,
    )
    ax.set_title("Decision Tree Classifier Structure")
    fig.tight_layout()
    dt_path = plots_dir / "decision_tree_structure.png"
    fig.savefig(dt_path, dpi=150)
    plt.close(fig)
    generated.append(dt_path)

    # 3. Random Forest Feature Importance
    sorted_items = sorted(
        rf_res.feature_importances.items(), key=lambda kv: kv[1], reverse=True
    )
    feat_names = [k for k, _ in sorted_items]
    feat_vals = [v for _, v in sorted_items]
    fig, ax = plt.subplots(figsize=(8, 5))
    sns.barplot(x=feat_vals, y=feat_names, color="#1D4ED8", ax=ax)
    ax.set_title("Random Forest Feature Importance")
    ax.set_xlabel("Mean Decrease in Impurity")
    ax.set_ylabel("Feature")
    fig.tight_layout()
    rf_imp_path = plots_dir / "random_forest_feature_importance.png"
    fig.savefig(rf_imp_path, dpi=150)
    plt.close(fig)
    generated.append(rf_imp_path)

    # 4. Confusion Matrices
    fig, axes = plt.subplots(1, 2, figsize=(11, 4.5))
    for ax, res in zip(axes, [dt_res, rf_res]):
        sns.heatmap(
            np.array(res.confusion_matrix),
            annot=True,
            fmt="d",
            cmap="Blues",
            xticklabels=prepared.class_names,
            yticklabels=prepared.class_names,
            ax=ax,
        )
        ax.set_title(f"{res.model_name} Confusion Matrix")
        ax.set_xlabel("Predicted")
        ax.set_ylabel("Actual")
    fig.tight_layout()
    cm_path = plots_dir / "confusion_matrices.png"
    fig.savefig(cm_path, dpi=150)
    plt.close(fig)
    generated.append(cm_path)

    # 5. Model Performance Comparison
    metrics_names = ["Accuracy", "Precision", "Recall", "Macro-F1"]
    dt_scores = [dt_res.accuracy, dt_res.precision, dt_res.recall, dt_res.macro_f1]
    rf_scores = [rf_res.accuracy, rf_res.precision, rf_res.recall, rf_res.macro_f1]
    x = np.arange(len(metrics_names))
    width = 0.35

    fig, ax = plt.subplots(figsize=(8, 4.5))
    ax.bar(x - width / 2, dt_scores, width, label="Decision Tree", color="#1D4ED8")
    ax.bar(x + width / 2, rf_scores, width, label="Random Forest", color="#7C3AED")
    ax.set_ylim(0, 1.08)
    ax.set_xticks(x)
    ax.set_xticklabels(metrics_names)
    ax.set_ylabel("Score")
    ax.set_title("Decision Tree vs Random Forest Performance")
    ax.legend()
    fig.tight_layout()
    comp_path = plots_dir / "model_performance_comparison.png"
    fig.savefig(comp_path, dpi=150)
    plt.close(fig)
    generated.append(comp_path)

    return generated
