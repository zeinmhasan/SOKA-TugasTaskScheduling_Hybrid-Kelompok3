"""Generate the SVG charts used in README.md (no third-party dependencies).

Usage:  python tools/plot_charts.py
Writes: results/charts/*.svg
"""
import math
import os

from aggregate_results import P, aggregate
from build_presentation import convergence

HPSO, PSOHC = "#1c7ed6", "#e8590c"
FONT = "font-family='Segoe UI,Helvetica,Arial,sans-serif'"


def fmt(v, d=0):
    s = f"{v:,.{d}f}"
    return s.replace(",", "X").replace(".", ",").replace("X", ".")


class Svg:
    def __init__(self, w=760, h=380, title=""):
        self.w, self.h, self.parts = w, h, []
        self.parts.append(f"<rect width='{w}' height='{h}' fill='#ffffff'/>")
        if title:
            self.text(20, 28, title, 16, weight=700)

    def text(self, x, y, s, size=12, color="#333", anchor="start", weight=400):
        self.parts.append(f"<text x='{x:.1f}' y='{y:.1f}' font-size='{size}' fill='{color}' text-anchor='{anchor}' "
                          f"font-weight='{weight}' {FONT}>{s}</text>")

    def line(self, x1, y1, x2, y2, color="#ddd", w=1, dash=""):
        d = f" stroke-dasharray='{dash}'" if dash else ""
        self.parts.append(f"<line x1='{x1:.1f}' y1='{y1:.1f}' x2='{x2:.1f}' y2='{y2:.1f}' stroke='{color}' stroke-width='{w}'{d}/>")

    def poly(self, pts, color, w=2.5):
        d = " ".join(f"{x:.1f},{y:.1f}" for x, y in pts)
        self.parts.append(f"<polyline points='{d}' fill='none' stroke='{color}' stroke-width='{w}' stroke-linejoin='round'/>")

    def rect(self, x, y, w, h, color):
        self.parts.append(f"<rect x='{x:.1f}' y='{y:.1f}' width='{max(w, 0):.1f}' height='{max(h, 0):.1f}' fill='{color}' rx='2'/>")

    def circle(self, x, y, r, color):
        self.parts.append(f"<circle cx='{x:.1f}' cy='{y:.1f}' r='{r}' fill='{color}'/>")

    def legend(self, items, x, y):
        for i, (name, c) in enumerate(items):
            self.rect(x + i * 110, y - 9, 14, 10, c)
            self.text(x + i * 110 + 20, y, name, 12, weight=600)

    def save(self, name):
        os.makedirs(P("results", "charts"), exist_ok=True)
        body = "".join(self.parts)
        open(P("results", "charts", name), "w", encoding="utf-8").write(
            f"<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 {self.w} {self.h}' width='{self.w}' height='{self.h}'>{body}</svg>")


def line_chart(name, title, series, xs, ylabel, logx=True, logy=True, yfmt=lambda v: fmt(v)):
    s = Svg(title=title)
    L, R, T, B = 70, 20, 50, 50
    W, H = s.w - L - R, s.h - T - B
    allv = [v for _, _, vals in series for v in vals]
    y0, y1 = min(allv), max(allv)
    if logy:
        y0, y1 = 10 ** math.floor(math.log10(y0)), 10 ** math.ceil(math.log10(y1))
    tx = (lambda v: math.log10(v)) if logx else (lambda v: v)
    ty = (lambda v: math.log10(v)) if logy else (lambda v: v)
    fx = lambda v: L + (tx(v) - tx(xs[0])) / (tx(xs[-1]) - tx(xs[0])) * W
    fy = lambda v: T + H - (ty(v) - ty(y0)) / (ty(y1) - ty(y0)) * H
    ticks = [k * 10 ** e for e in range(int(math.log10(y0)), int(math.log10(y1)) + 1) for k in (1, 2, 5)
             if y0 <= k * 10 ** e <= y1] if logy else [y0 + (y1 - y0) * i / 4 for i in range(5)]
    for v in ticks:
        s.line(L, fy(v), L + W, fy(v))
        s.text(L - 8, fy(v) + 4, yfmt(v), 11, "#777", "end")
    for x in (100, 200, 500, 1000, 2000, 5000, 10000) if logx else xs:
        if xs[0] <= x <= xs[-1]:
            s.text(fx(x), T + H + 18, fmt(x), 11, "#777", "middle")
    s.text(L + W, T + H + 38, "jumlah task (N)", 11, "#777", "end")
    s.text(L, T - 10, ylabel, 11, "#777")
    for nm, c, vals in series:
        pts = [(fx(x), fy(v)) for x, v in zip(xs, vals)]
        s.poly(pts, c)
        for x, y in pts:
            s.circle(x, y, 3, c)
    s.legend([(nm, c) for nm, c, _ in series], L + W - 220, 30)
    s.save(name)


def main():
    rows, sizes, summary, wil = aggregate()
    g = lambda a, k: [summary[a][n][k] for n in sizes]

    line_chart("makespan_vs_tasks.svg", "Rata-rata makespan vs jumlah task (log-log)",
               [("H-PSO", HPSO, g("HPSO", "makespan_s")), ("PSO-HC", PSOHC, g("PSOHC", "makespan_s"))],
               sizes, "makespan (s)")
    line_chart("energy_vs_tasks.svg", "Rata-rata energi vs jumlah task (log-log)",
               [("H-PSO", HPSO, g("HPSO", "energy_Wh")), ("PSO-HC", PSOHC, g("PSOHC", "energy_Wh"))],
               sizes, "energi (Wh)")
    line_chart("success_rate_vs_tasks.svg", "Success rate (deadline terpenuhi) vs jumlah task",
               [("H-PSO", HPSO, g("HPSO", "success_rate_pct")), ("PSO-HC", PSOHC, g("PSOHC", "success_rate_pct"))],
               sizes, "success rate (%)", logy=False, yfmt=lambda v: fmt(v) + "%")

    # gain bar chart
    s = Svg(title="Selisih makespan: (PSO-HC − H-PSO) / PSO-HC  · positif = H-PSO lebih cepat")
    L, T, W, H = 70, 50, 670, 280
    gains = [(summary["PSOHC"][n]["makespan_s"] - summary["HPSO"][n]["makespan_s"]) / summary["PSOHC"][n]["makespan_s"] * 100
             for n in sizes]
    lo, hi = min(-5, min(gains)), max(gains) + 5
    fy = lambda v: T + H - (v - lo) / (hi - lo) * H
    for v in range(int(lo // 10 * 10), int(hi) + 1, 10):
        s.line(L, fy(v), L + W, fy(v), "#333" if v == 0 else "#e5e5e5")
        s.text(L - 8, fy(v) + 4, f"{v}%", 11, "#777", "end")
    bw = W / len(sizes)
    for i, (n, v) in enumerate(zip(sizes, gains)):
        x = L + i * bw + 6
        s.rect(x, min(fy(v), fy(0)), bw - 12, abs(fy(v) - fy(0)), HPSO if v >= 0 else PSOHC)
        s.text(x + (bw - 12) / 2, fy(v) + (-5 if v >= 0 else 13), fmt(abs(v) if abs(v) < 0.05 else v, 1), 10, "#333", "middle")
        s.text(x + (bw - 12) / 2, T + H + 18, fmt(n), 10, "#777", "middle")
    s.save("gain_hpso_vs_psohc.svg")

    # convergence
    s = Svg(w=760, h=360, title="Kurva konvergensi (wave 1, rata-rata seed): fitness gBest vs FE")
    for j, n in enumerate((1000, 5000)):
        c = convergence(n)
        L, T, W, H = 60 + j * 360, 60, 310, 250
        vals = [v for a in c for _, v in c[a]]
        y0, y1 = min(vals) * .97, max(vals) * 1.03
        fx = lambda x: L + x / 3000 * W
        fy = lambda v: T + H - (v - y0) / (y1 - y0) * H
        for i in range(5):
            v = y0 + (y1 - y0) * i / 4
            s.line(L, fy(v), L + W, fy(v))
            s.text(L - 6, fy(v) + 4, fmt(v, 2), 10, "#777", "end")
        for x in (0, 1000, 2000, 3000):
            s.text(fx(x), T + H + 16, fmt(x), 10, "#777", "middle")
        s.text(L, T - 8, f"N = {fmt(n)}", 13, "#333", weight=700)
        s.poly([(fx(x), fy(v)) for x, v in c["HPSO"]], HPSO)
        s.poly([(fx(x), fy(v)) for x, v in c["PSOHC"]], PSOHC)
    s.legend([("H-PSO", HPSO), ("PSO-HC", PSOHC)], 540, 52)
    s.save("convergence_n1000_n5000.svg")
    print("charts written to results/charts/")


if __name__ == "__main__":
    main()
