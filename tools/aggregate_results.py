"""Aggregate results/results_hybrid.csv: per-size summary + Wilcoxon signed-rank (H-PSO vs PSO-HC).

Usage:  python tools/aggregate_results.py
Writes: results/summary_by_size.csv, results/summary_by_instance.csv, results/summary_wilcoxon.csv
No third-party dependencies (Wilcoxon uses the normal approximation with tie correction).
"""
import csv
import math
import os
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = "results"


def P(*parts):
    """Absolute path under the repo (long-path prefix on Windows, so deep folders do not hit MAX_PATH)."""
    p = os.path.abspath(os.path.join(ROOT, *parts))
    return "\\\\?\\" + p if os.name == "nt" else p


ALGOS = ["HPSO", "PSOHC"]
METRICS = ["makespan_s", "energy_Wh", "energy_cost", "avg_response_s", "cpu_util_pct", "load_imbalance",
           "success_rate_pct", "sched_time_ms"]


def mean(xs):
    return sum(xs) / len(xs) if xs else float("nan")


def std(xs):
    if len(xs) < 2:
        return 0.0
    m = mean(xs)
    return math.sqrt(sum((x - m) ** 2 for x in xs) / (len(xs) - 1))


def wilcoxon(a, b):
    """Two-sided Wilcoxon signed-rank test (normal approximation, tie-corrected). Returns W, p, n."""
    d = [x - y for x, y in zip(a, b) if x != y]
    n = len(d)
    if n == 0:
        return 0.0, 1.0, 0
    order = sorted(range(n), key=lambda i: abs(d[i]))
    ranks, i, ties = [0.0] * n, 0, 0.0
    while i < n:
        j = i
        while j + 1 < n and abs(d[order[j + 1]]) == abs(d[order[i]]):
            j += 1
        for k in range(i, j + 1):
            ranks[order[k]] = (i + j) / 2 + 1
        ties += (j - i + 1) ** 3 - (j - i + 1)
        i = j + 1
    w = min(sum(r for r, x in zip(ranks, d) if x > 0), sum(r for r, x in zip(ranks, d) if x < 0))
    mu = n * (n + 1) / 4
    sigma = math.sqrt(n * (n + 1) * (2 * n + 1) / 24 - ties / 48)
    z = (w - mu) / sigma if sigma > 0 else 0.0
    return w, math.erfc(abs(z) / math.sqrt(2)), n


def load_rows():
    rows = list(csv.DictReader(open(P(RES, "results_hybrid.csv"), encoding="utf-8")))
    for r in rows:
        r["scheduler"] = r["scheduler"].upper()
        r["tasks"] = int(r["tasks"])
        r["wave"] = int(r["wave"])
    return rows


def aggregate():
    rows = load_rows()
    sizes = sorted({r["tasks"] for r in rows})

    by_size = defaultdict(lambda: defaultdict(list))
    by_inst = defaultdict(lambda: defaultdict(list))
    for r in rows:
        for m in METRICS:
            by_size[(r["scheduler"], r["tasks"])][m].append(float(r[m]))
            by_inst[(r["scheduler"], r["wave"], r["tasks"])][m].append(float(r[m]))

    summary = {a: {} for a in ALGOS}
    with open(P(RES, "summary_by_size.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["scheduler", "tasks", "runs"] + [f"{m}_mean" for m in METRICS] + ["makespan_s_std"])
        for a in ALGOS:
            for n in sizes:
                d = by_size[(a, n)]
                summary[a][n] = {m: round(mean(d[m]), 4) for m in METRICS}
                summary[a][n]["makespan_std"] = round(std(d["makespan_s"]), 3)
                w.writerow([a, n, len(d["makespan_s"])] + [round(mean(d[m]), 4) for m in METRICS]
                           + [round(std(d["makespan_s"]), 3)])

    keys = sorted({(r["wave"], r["tasks"]) for r in rows})
    with open(P(RES, "summary_by_instance.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["wave", "tasks", "hpso_makespan", "psohc_makespan", "hpso_energy", "psohc_energy", "winner",
                    "hpso_gain_pct"])
        for wv, n in keys:
            h, c = mean(by_inst[("HPSO", wv, n)]["makespan_s"]), mean(by_inst[("PSOHC", wv, n)]["makespan_s"])
            he, ce = mean(by_inst[("HPSO", wv, n)]["energy_Wh"]), mean(by_inst[("PSOHC", wv, n)]["energy_Wh"])
            w.writerow([wv, n, round(h, 2), round(c, 2), round(he, 3), round(ce, 3), "HPSO" if h < c else "PSOHC",
                        round((c - h) / c * 100, 2)])

    def test(sel, metric):
        a = [mean(by_inst[("HPSO",) + k][metric]) for k in keys if sel(k[1])]
        b = [mean(by_inst[("PSOHC",) + k][metric]) for k in keys if sel(k[1])]
        wv, p, _ = wilcoxon(a, b)
        return {"n": len(a), "wins": sum(1 for x, y in zip(a, b) if x < y), "W": wv, "p": p,
                "meanA": mean(a), "meanB": mean(b)}

    groups = {"all": lambda n: True, "small": lambda n: n <= 1000, "large": lambda n: n >= 2000}
    wil = {}
    with open(P(RES, "summary_wilcoxon.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["group", "metric", "n_instances", "hpso_wins", "W", "p_value", "hpso_mean", "psohc_mean"])
        for g, sel in groups.items():
            for metric in ("makespan_s", "energy_Wh", "success_rate_pct"):
                t = test(sel, metric)
                if metric == "success_rate_pct":   # higher is better
                    t["wins"] = t["n"] - t["wins"] - sum(1 for k in keys if sel(k[1]) and
                        mean(by_inst[("HPSO",) + k][metric]) == mean(by_inst[("PSOHC",) + k][metric]))
                if metric == "makespan_s":
                    wil[g] = t
                if metric == "energy_Wh":
                    wil[g + "_energy"] = t
                if metric == "success_rate_pct":
                    wil[g + "_success"] = t
                w.writerow([g, metric, t["n"], t["wins"], t["W"], f"{t['p']:.3g}", round(t["meanA"], 2),
                            round(t["meanB"], 2)])
    return rows, sizes, summary, wil


if __name__ == "__main__":
    rows, sizes, summary, wil = aggregate()
    print(f"rows={len(rows)} sizes={sizes}")
    for g in ("all", "small", "large"):
        t = wil[g]
        print(f"{g:>5}: H-PSO wins {t['wins']}/{t['n']}  p={t['p']:.3g}  mean {t['meanA']:.1f} vs {t['meanB']:.1f}")
