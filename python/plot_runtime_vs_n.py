#!/usr/bin/env python3
"""Figure 2 of the paper: mean runtime of Profile and Sweep on RCuSP^r by task count (E2).

The bands show the range (min to max) over the 5 seeds and the 6 orders r in {1,10,20,30,40,50}.

Usage:
    python3 python/plot_runtime_vs_n.py [results/E2_RCuSP_r] [figures/rcusp_runtime_vs_n_linear.pdf]
"""
import glob
import json
import os
import re
import sys
from collections import defaultdict

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

DATA = sys.argv[1] if len(sys.argv) > 1 else "results/E2_RCuSP_r"
OUT = sys.argv[2] if len(sys.argv) > 2 else "figures/rcusp_runtime_vs_n_linear.pdf"

STYLE = {
    "Sweep": dict(color="#e8642c", marker="s", linestyle="-"),
    "Profile": dict(color="#2f7ed8", marker="o", linestyle="--"),
}


def load(directory):
    """Returns {propagator: {n: [runtime, ...]}}."""
    times = defaultdict(lambda: defaultdict(list))
    for path in glob.glob(os.path.join(directory, "*.json")):
        with open(path) as f:
            run = json.load(f)
        n = int(re.match(r"RCuSP_(\d+)_", os.path.basename(path)).group(1))
        times[run["propagator"]][n].append(run["time_seconds"])
    return times


def main():
    times = load(DATA)
    # LaTeX typesets the text with the Times fonts of the paper, embedded as Type 1 fonts (AAAI rule).
    plt.rcParams.update({
        "font.family": "serif",
        "font.size": 9,
        "text.usetex": True,
        "text.latex.preamble": r"\usepackage{newtxtext,newtxmath}",
    })
    fig, ax = plt.subplots(figsize=(3.3, 2.1))
    for prop in ("Sweep", "Profile"):
        ns = sorted(times[prop])
        mean = [sum(times[prop][n]) / len(times[prop][n]) for n in ns]
        lo = [min(times[prop][n]) for n in ns]
        hi = [max(times[prop][n]) for n in ns]
        st = STYLE[prop]
        ax.fill_between(ns, lo, hi, color=st["color"], alpha=0.2, linewidth=0)
        ax.plot(ns, mean, label=prop, color=st["color"], marker=st["marker"],
                linestyle=st["linestyle"], linewidth=1.8, markersize=4)
        ax.annotate(prop, (ns[-1], mean[-1]), xytext=(4, 0), textcoords="offset points",
                    va="center", fontsize=8)
    ax.set_xlabel("Number of tasks $n$")
    ax.set_ylabel("Runtime (s)")
    ax.set_xticks([200, 3200, 6400, 9600, 12800])
    ax.set_xticklabels(["200", "3.2k", "6.4k", "9.6k", "12.8k"])
    ax.set_yticks([0, 250, 500, 750, 1000])
    ax.grid(alpha=0.3)
    ax.spines["top"].set_visible(False)
    ax.spines["right"].set_visible(False)
    ax.legend(loc="upper left", frameon=False)
    os.makedirs(os.path.dirname(OUT) or ".", exist_ok=True)
    fig.savefig(OUT, bbox_inches="tight")
    print(f"Figure written to {OUT}")


if __name__ == "__main__":
    main()
