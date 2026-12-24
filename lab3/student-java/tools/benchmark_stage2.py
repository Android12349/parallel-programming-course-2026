import argparse
import csv
import json
import socket
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RESULTS = ROOT / "results"
CASES = [
    ("pool128", "StudentAggregator", ["pool=128", "measure=1"], 5),
    ("pool256", "StudentAggregator", ["pool=256", "measure=1"], 10),
    ("async", "AsyncAggregator", ["reserveMs=35"], 25),
]


def mock_stats(port):
    with socket.create_connection(("127.0.0.1", port), timeout=5) as conn:
        conn.sendall(b"STATS\n")
        with conn.makefile() as reader:
            return json.loads(reader.readline())


def measure(port, name, implementation, options, rate, limits):
    command = [
        "java", "-Xmx2g", "-cp", "out", "lab3.Harness", "--data", "../data",
        "--impl", f"lab3.{implementation}", "--rate", str(rate), "--port", str(port),
        "--seconds", "12", "--warmup", "5",
    ]
    for option in options:
        command.extend(["--opt", option])
    output = subprocess.check_output(command, cwd=ROOT, text=True)
    lines = output.splitlines()
    metrics = next(line.split() for line in lines if line.strip().endswith(("HOLDS", "fails")))
    fields = ("rate", "n", "p50ms", "p99ms", "maxms", "late_pct", "partial_pct", "answered_pct",
              "wrong", "orphans", "limit", "req_per_search", "threads", "rss_mb", "status")
    row = dict(zip(fields, metrics, strict=True))
    row["mode"] = name
    row["worker_ms_per_search"] = next(
        (line.split("=")[1] for line in lines if line.startswith("worker_ms_per_search=")), "")
    stats = mock_stats(port)
    peak = stats["maxInFlight"]
    airline = max(peak, key=lambda code: peak[code] / limits[code])
    row["peak_airline"] = airline
    row["peak_requests"] = peak[airline]
    row["airline_limit"] = limits[airline]
    row["cancelled"] = stats["cancelled"]
    print(name, rate, row["status"], "p99", row["p99ms"], "answered", row["answered_pct"],
          "late", row["late_pct"], "wrong/orphans/LIMIT", row["wrong"], row["orphans"], row["limit"],
          "peak", airline, peak[airline], "/", limits[airline], flush=True)
    if "first problems:" in output:
        print(output.split("first problems:", 1)[1], flush=True)
    return row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=7700)
    args = parser.parse_args()
    limits = {}
    for line in (ROOT.parent / "data" / "airlines.conf").read_text().splitlines():
        if line.strip() and not line.startswith("#"):
            code, limit, *_ = line.split()
            limits[code] = int(limit)

    RESULTS.mkdir(exist_ok=True)
    with (RESULTS / "stage2.csv").open("w", encoding="utf-8", newline="") as file:
        writer = None
        for name, implementation, options, step in CASES:
            rate = 25
            while True:
                row = measure(args.port, name, implementation, options, rate, limits)
                if writer is None:
                    writer = csv.DictWriter(file, fieldnames=row.keys())
                    writer.writeheader()
                writer.writerow(row)
                file.flush()
                if row["status"] == "fails":
                    break
                rate += step


if __name__ == "__main__":
    main()
