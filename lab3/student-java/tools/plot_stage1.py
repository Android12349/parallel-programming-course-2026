import csv
from pathlib import Path

import matplotlib

matplotlib.use("Agg")

import matplotlib.pyplot as plt
from matplotlib.ticker import FixedLocator, FuncFormatter, NullLocator


RESULTS = Path(__file__).resolve().parents[1] / "results"
MODES = {
    "static": ("Статическое деление", "#167077"),
    "forkjoin": ("Fork/Join", "#bd561d"),
}


def read_rows(name):
    with (RESULTS / name).open(encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file))


def save(figure, name):
    figure.savefig(RESULTS / name, dpi=150)
    plt.close(figure)


def set_log_ticks(axis, positions):
    axis.set_xscale("log", base=2)
    axis.xaxis.set_major_locator(FixedLocator(positions))
    axis.xaxis.set_major_formatter(FuncFormatter(lambda value, _: f"{value:g}"))
    axis.xaxis.set_minor_locator(NullLocator())


def plot_speedups(timings):
    rows = [row for row in timings if row["series"] == "threads" and row["mode"] in MODES]
    for query in sorted({int(row["query"]) for row in rows}):
        figure, axis = plt.subplots(figsize=(7.1, 4.2), layout="constrained")
        query_rows = [row for row in rows if int(row["query"]) == query]
        counts = sorted({int(row["threads"]) for row in query_rows})
        for mode, (label, color) in MODES.items():
            points = sorted((int(row["threads"]), float(row["speedup"]))
                            for row in query_rows if row["mode"] == mode)
            threads, speedup = zip(*points)
            axis.plot(threads, speedup, marker="o", color=color, label=label)

        axis.plot(counts, counts, "--", color="#64748b", label="Идеал y = x")
        axis.axhline(1, color="#a8b2bc", lw=0.8)
        axis.set(title=f"Q{query} · Ускорение от числа потоков",
                 xlabel="Рабочие потоки", ylabel="Ускорение относительно последовательной версии")
        set_log_ticks(axis, counts)
        axis.set_yscale("log", base=2)
        axis.yaxis.set_major_formatter(FuncFormatter(lambda value, _: f"{value:g}×"))
        axis.grid(axis="y", alpha=0.25)
        axis.legend(frameon=False, loc="upper left")
        save(figure, f"speedup-q{query}.png")


def plot_threshold(timings):
    rows = [row for row in timings if row["series"] == "threshold"]
    query = rows[0]["query"]
    threads = rows[0]["threads"]
    points = sorted((int(row["threshold"]), float(row["median_ms"])) for row in rows)
    thresholds, times = zip(*points)
    best_threshold, best_time = min(points, key=lambda point: point[1])

    figure, axis = plt.subplots(figsize=(7.1, 4.2), layout="constrained")
    axis.plot(thresholds, times, marker="o", color=MODES["forkjoin"][1])
    axis.axvline(best_threshold, linestyle="--", color="#64748b", label=f"Минимум · {best_time:.1f} мс")
    axis.set(title=f"Q{query} · Порог Fork/Join при {threads} потоках",
             xlabel="Порог, первые рейсы на конечную задачу", ylabel="Медиана, мс")
    set_log_ticks(axis, thresholds)
    axis.grid(axis="y", alpha=0.25)
    axis.legend(frameon=False)
    save(figure, f"threshold-q{query}.png")


def plot_workers(workers):
    figure, axes = plt.subplots(1, 2, figsize=(10.5, 4.0), sharey=True, layout="constrained")
    figure.suptitle(f"Q{workers[0]['query']} · Время работы потоков")
    for axis, (mode, (label, color)) in zip(axes, MODES.items()):
        rows = [row for row in workers if row["mode"] == mode]
        threshold = f", порог {rows[0]['threshold']}" if mode == "forkjoin" else ""
        positions = [int(row["worker"]) for row in rows]
        times = [float(row["search_ms"]) for row in rows]
        axis.bar(positions, times, color=color, width=0.74, zorder=2)
        axis.set(title=f"{label}{threshold}", xlabel="Рабочий поток")
        axis.set_xticks(positions[::max(1, (len(positions) + 15) // 16)])
        axis.grid(axis="y", alpha=0.25, zorder=0)
    axes[0].set_ylabel("Время поиска в задачах, мс")
    save(figure, "work.png")


def main():
    plt.rcParams.update({"font.family": "DejaVu Sans", "axes.spines.top": False, "axes.spines.right": False})
    timings = read_rows("timings.csv")
    plot_speedups(timings)
    plot_threshold(timings)
    plot_workers(read_rows("workers.csv"))


if __name__ == "__main__":
    main()
