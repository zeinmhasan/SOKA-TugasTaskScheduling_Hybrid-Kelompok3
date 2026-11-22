"""Inject the aggregated CloudSim results into the 3D explainer.

Usage:  python tools/build_presentation.py
Reads   results/results_hybrid.csv, results/convergence/*.csv, wave1 workloads (N = 300, 1000, 2000, 5000)
Writes  presentation/index.html  (from presentation/template.html)
"""
import csv
import glob
import json
import os

from aggregate_results import P, RES, aggregate, mean


def convergence(n):
    out = {}
    for a in ("HPSO", "PSOHC"):
        curves = []
        for fp in glob.glob(P(RES, "convergence", f"{a.lower()}_wave1_N{n}_seed*.csv")):
            curves.append([(int(r["fe"]), float(r["best_fitness"])) for r in csv.DictReader(open(fp))])
        if curves:
            L = min(len(c) for c in curves)
            out[a] = [[curves[0][i][0], round(mean([c[i][1] for c in curves]), 5)] for i in range(L)]
    return out


def main():
    rows, sizes, summary, wil = aggregate()
    workloads = {}
    for n in (300, 1000, 2000, 5000):
        fp = P("Heuristik_meta_data", "data", "wave1", f"workload_{n}.csv")
        workloads[n] = [[int(r["length"]), round(float(r["arrival_time"]), 2)] for r in csv.DictReader(open(fp))]
    data = {"sizes": sizes, "summary": summary, "wil": wil, "runs": len(rows),
            "conv": {str(n): convergence(n) for n in (1000, 5000)}, "workloads": workloads}
    tpl = open(P("presentation", "template.html"), encoding="utf-8").read()
    out = tpl.replace("/*__DATA__*/null", json.dumps(data, separators=(",", ":")))
    open(P("presentation", "index.html"), "w", encoding="utf-8").write(out)
    print(f"presentation/index.html written ({len(out) / 1024:.0f} KB)")


if __name__ == "__main__":
    main()
