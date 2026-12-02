import argparse
import csv
from pathlib import Path

import matplotlib

matplotlib.use("Agg")

import matplotlib.pyplot as plt
from matplotlib.ticker import FixedLocator, FuncFormatter, NullLocator


COLORS = {"static": "#03676b", "forkjoin": "#c14b18"}
NAMES = {"static": "Статическое деление", "forkjoin": "Fork/Join"}


def read_rows(path):
    with path.open(encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file))


def save(figure, path):
    figure.savefig(path, dpi=150, bbox_inches="tight")
    plt.close(figure)


def plot_speedups(results, timings):
    threads = [row for row in timings if row["series"] == "threads" and row["mode"] != "seq"]
    queries = sorted({int(row["query"]) for row in threads})
    for query in queries:
        figure, axis = plt.subplots(figsize=(7.1, 4.1), layout="constrained")
        for mode, color in COLORS.items():
            points = sorted(
                (int(row["threads"]), float(row["speedup"]))
                for row in threads
                if int(row["query"]) == query and row["mode"] == mode
            )
            x, y = zip(*points)
            axis.plot(x, y, marker="o", color=color, label=NAMES[mode])

        axis.plot(x, x, "--", color="#64748b", label="Идеал y = x")
        axis.axhline(1, color="#a8b2bc", lw=0.8)
        axis.set(title=f"Q{query} · Ускорение от числа потоков",
                 xlabel="Потоки", ylabel="Ускорение относительно последовательной версии")
        axis.set_xscale("log", base=2)
        axis.set_yscale("log", base=2)
        axis.xaxis.set_major_locator(FixedLocator(x))
        axis.xaxis.set_major_formatter(FuncFormatter(lambda value, _: f"{value:g}"))
        axis.xaxis.set_minor_locator(NullLocator())
        axis.yaxis.set_major_formatter(FuncFormatter(lambda value, _: f"{value:g}×"))
        axis.grid(axis="y", alpha=0.25)
        axis.legend(frameon=False, loc="upper left")
        save(figure, results / f"speedup-q{query}.png")


def plot_thresholds(results, timings):
    rows = [row for row in timings if row["series"] == "threshold"]
    first = rows[0]
    points = sorted((int(row["threshold"]), float(row["median_ms"])) for row in rows)
    x, y = zip(*points)
    figure, axis = plt.subplots(figsize=(7.1, 4.1), layout="constrained")
    axis.plot(x, y, marker="o", color=COLORS["forkjoin"])
    best_threshold, best_time = min(points, key=lambda point: point[1])
    axis.axvline(best_threshold, linestyle="--", color="#64748b", label=f"Минимум · {best_time:.1f} мс")
    axis.set(title=f"Q{first['query']} · Порог Fork/Join при {first['threads']} потоках",
             xlabel="Порог, первые рейсы на задачу", ylabel="Медиана, мс")
    axis.set_xscale("log", base=2)
    axis.xaxis.set_major_locator(FixedLocator(x))
    axis.xaxis.set_major_formatter(FuncFormatter(lambda value, _: f"{value:g}"))
    axis.xaxis.set_minor_locator(NullLocator())
    axis.grid(axis="y", alpha=0.25)
    axis.legend(frameon=False)
    save(figure, results / f"threshold-q{first['query']}.png")


def plot_work(results, work):
    figure, axes = plt.subplots(1, 2, figsize=(10.5, 4.0), sharey=True, layout="constrained")
    figure.suptitle(f"Q{work[0]['query']} · Время работы потоков")
    faster_forkjoin = any(row["role"] == "fastest" for row in work)
    roles = ("simple", "fastest" if faster_forkjoin else "comparison")
    titles = ("Простой вариант", "Быстрый вариант") if faster_forkjoin else ("Простой и быстрый вариант", "Для сравнения")
    for axis, role, role_name in zip(axes, roles, titles):
        rows = [row for row in work if row["role"] == role]
        mode = rows[0]["mode"]
        threshold = rows[0]["threshold"]
        details = f", порог {threshold}" if mode == "forkjoin" else ""
        x = [int(row["worker"]) for row in rows]
        y = [int(row["search_nanos"]) / 1e6 for row in rows]
        axis.bar(x, y, color=COLORS[mode], width=0.74, zorder=2)
        axis.set(title=f"{role_name}\n{NAMES[mode]}{details}", xlabel="Рабочий поток")
        axis.set_xticks(x[::max(1, len(x) // 16)])
        axis.grid(axis="y", alpha=0.25, zorder=0)
    axes[0].set_ylabel("Время поиска в задачах, мс")
    save(figure, results / "work.png")


def main():
    parser = argparse.ArgumentParser(description="Render the required stage 1 figures from Stage1Benchmark's CSV files.")
    parser.add_argument("results", type=Path)
    results = parser.parse_args().results
    plt.rcParams.update({"font.family": "DejaVu Sans", "axes.spines.top": False, "axes.spines.right": False})
    timings = read_rows(results / "timings.csv")
    plot_speedups(results, timings)
    plot_thresholds(results, timings)
    plot_work(results, read_rows(results / "work.csv"))


if __name__ == "__main__":
    main()
