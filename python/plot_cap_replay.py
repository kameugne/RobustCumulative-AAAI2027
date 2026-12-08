#!/usr/bin/env python3
"""Supplementary figure: replay times of Profile and Sweep on the same recorded CAP tree (E5R).

One point per instance and factor f (log-log). The solid line is a speedup of 1, the dashed lines are
speedups of 1.25 and 1/1.25. The replay time of a propagator is the mean of its replay rounds.

Usage:
    python3 python/plot_cap_replay.py [results/E5R_CAP_replay] [figures/cap_replay_profile_vs_sweep.pdf]
"""
import glob
import json
import os
import sys
from collections import defaultdict

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

DATA = sys.argv[1] if len(sys.argv) > 1 else "results/E5R_CAP_replay"
OUT = sys.argv[2] if len(sys.argv) > 2 else "figures/cap_replay_profile_vs_sweep.pdf"

MARKERS = {1: ("o", "C0"), 2: ("s", "C1"), 4: ("^", "C2")}


def mean(values):
    return sum(values) / len(values)


def load(directory):
    """Returns {factor: [(sweep_replay, profile_replay), ...]}, one pair per instance."""
    points = defaultdict(list)
    for path in sorted(glob.glob(os.path.join(directory, "*__profile_*.json"))):
        with open(path) as f:
            run = json.load(f)
        if not run.get("replay_profile_seconds") or not run.get("replay_sweep_seconds"):
            continue
        points[run["factor"]].append((mean(run["replay_sweep_seconds"]),
                                      mean(run["replay_profile_seconds"])))
    return points


def main():
    points = load(DATA)
    fig, ax = plt.subplots(figsize=(4.2, 4.0))
    for factor in sorted(points):
        marker, color = MARKERS.get(factor, ("x", "k"))
        xs, ys = zip(*points[factor])
        ax.scatter(xs, ys, marker=marker, facecolors="none", edgecolors=color, s=28,
                   label=f"$f={factor}$ ({len(xs)})")
    lo, hi = 0.5, 2000
    ax.plot([lo, hi], [lo, hi], "k-", linewidth=1)
    for s in (1.25, 1 / 1.25):
        ax.plot([lo, hi], [lo * s, hi * s], "k--", linewidth=0.7)
    ax.set_xscale("log")
    ax.set_yscale("log")
    ax.set_xlim(lo, hi)
    ax.set_ylim(lo, hi)
    ax.set_xlabel("Sweep replay time (s)")
    ax.set_ylabel("Profile replay time (s)")
    ax.legend(loc="upper left", fontsize=8)
    os.makedirs(os.path.dirname(OUT) or ".", exist_ok=True)
    fig.savefig(OUT, bbox_inches="tight")
    print(f"Figure written to {OUT}")


if __name__ == "__main__":
    main()
