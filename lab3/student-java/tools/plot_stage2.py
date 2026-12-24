import csv
from pathlib import Path

import matplotlib

matplotlib.use("Agg")

import matplotlib.pyplot as plt


RESULTS = Path(__file__).resolve().parents[1] / "results"
MODES = {
    "pool128": ("Пул 128", "#167077"),
    "pool256": ("Пул 256", "#bd561d"),
    "async": ("Async", "#6655a6"),
}


def plot(rows, modes, metric, limit, title, ylabel, filename):
    figure, axis = plt.subplots(figsize=(8, 4.5), layout="constrained")
    for mode in modes:
        label, color = MODES[mode]
        series = [row for row in rows if row["mode"] == mode]
        rates = [int(row["rate"]) for row in series]
        values = [float(row[metric]) for row in series]
        axis.plot(rates, values, "o-", color=color, label=label)
        if series[-1]["status"] == "fails":
            axis.scatter(rates[-1], values[-1], color=color, marker="X", s=100, zorder=3)
            if metric == "answered_pct":
                axis.annotate(f"fails · {rates[-1]}", (rates[-1], values[-1]),
                              xytext=(-6, -14), ha="right", textcoords="offset points", color=color)

    axis.axhline(limit, color="#64748b", linestyle="--", label=f"Порог {limit}")
    axis.set(title=title, xlabel="Поисков в секунду", ylabel=ylabel)
    axis.grid(alpha=0.25)
    axis.legend(frameon=False)
    axis.margins(x=0.1, y=0.15)
    figure.savefig(RESULTS / filename, dpi=150)
    plt.close(figure)


def main():
    with (RESULTS / "stage2.csv").open(encoding="utf-8", newline="") as file:
        rows = list(csv.DictReader(file))
    plot(rows, MODES, "p99ms", 300, "Задержка поиска · X — первый fails",
         "p99, мс", "stage2-p99.png")
    plot(rows, MODES, "answered_pct", 98, "Доля ответов по ключам · X — первый fails",
         "answered, %", "stage2-answered.png")
    plot(rows, ("pool128", "pool256"), "answered_pct", 98, "Размер блокирующего пула",
         "answered, %", "stage2-pools.png")


if __name__ == "__main__":
    main()
