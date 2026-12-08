#!/usr/bin/env python3
"""Tables of the experimental campaign (run_experiments.sh).

For every experiment, Profile and Sweep are paired on the same instance and parameters. Since both
propagators reach the same fixpoint, a pair with the same number of failures explored the same
search tree; the script reports how many pairs satisfy this check.

Reported per group: number of pairs, mean runtime (and standard deviation) of each propagator,
geometric mean and range of the per-pair speedup Sweep/Profile, number of pairs where Profile is
faster, number of runs that reached the time limit, and mean, minimum and maximum number of failures
(x 10^3) of the search.

Usage: python3 python/analyze_campaign.py [results_dir]   (default: results)
Writes Markdown tables to stdout and LaTeX tables to <results_dir>/campaign_tables.tex.
"""
import glob
import json
import math
import os
import re
import statistics
import sys
from collections import defaultdict

RESULTS = sys.argv[1] if len(sys.argv) > 1 else "results"
LATEX = []


def load(exp):
    """Returns {key: {"profile": run, "sweep": run}} for one experiment directory."""
    pairs = defaultdict(dict)
    for path in glob.glob(os.path.join(RESULTS, exp, "*.json")):
        with open(path) as f:
            try:
                j = json.load(f)
            except json.JSONDecodeError:
                continue
        prop = j.get("propagator", "").lower()
        if prop not in ("profile", "sweep"):
            continue
        stem = os.path.basename(path).split("__")[0]
        r = j.get("order", j.get("r", 1))
        factor = j.get("factor", 1)
        delay_factor = j.get("delay_factor", factor)
        key = (stem, r, factor, delay_factor)
        pairs[key][prop] = j
    return {k: v for k, v in pairs.items() if len(v) == 2}


def size_of(stem):
    """Number of tasks encoded in the instance name (RCuSP_<n>_... or CAP_<n>_...)."""
    m = re.match(r"(?:RCuSP|CAP)_(\d+)_", stem)
    return int(m.group(1)) if m else -1


def timed_out(run):
    return run.get("status") == "timeout" or run["time_seconds"] >= 0.999 * float(run.get("timeout", 1e18))


def summarize(rows):
    """rows: list of (profile_run, sweep_run)."""
    tp = [p["time_seconds"] for p, s in rows]
    ts = [s["time_seconds"] for p, s in rows]
    ratios = [s["time_seconds"] / max(p["time_seconds"], 1e-3) for p, s in rows]
    geo = math.exp(sum(math.log(x) for x in ratios) / len(ratios))
    # Same tree: same failures for Profile and Sweep, and for the replay by Sweep when there is one.
    same = sum(1 for p, s in rows if p.get("failures") == s.get("failures")
               and s.get("replay_sweep_failures", s.get("failures")) == s.get("failures"))
    faster = sum(1 for x in ratios if x > 1)
    fails = [s.get("failures", 0) for p, s in rows]
    to_p = sum(1 for p, s in rows if timed_out(p))
    to_s = sum(1 for p, s in rows if timed_out(s))
    sd = lambda v: statistics.stdev(v) if len(v) > 1 else 0.0
    return {
        "pairs": len(rows), "profile": statistics.mean(tp), "profile_sd": sd(tp),
        "sweep": statistics.mean(ts), "sweep_sd": sd(ts), "speedup": geo,
        "faster": faster, "same_tree": same, "to_profile": to_p, "to_sweep": to_s,
        "speedup_min": min(ratios), "speedup_max": max(ratios),
        "fail": statistics.mean(fails) / 1000, "fail_min": min(fails) / 1000, "fail_max": max(fails) / 1000,
    }


def table(title, group_names, groups):
    """groups: {group_key_tuple: [(profile, sweep), ...]}"""
    print(f"\n### {title}\n")
    head = list(group_names) + ["pairs", "Profile (s)", "Sweep (s)", "speedup", "range", "P faster",
                                "same tree", "timeouts P/S", "failures x10^3 [min, max]"]
    print("| " + " | ".join(head) + " |")
    print("|" + "---|" * len(head))
    latex_rows = []
    for key in sorted(groups):
        s = summarize(groups[key])
        cells = [str(k) for k in key] + [
            str(s["pairs"]),
            f"{s['profile']:.2f} ± {s['profile_sd']:.2f}",
            f"{s['sweep']:.2f} ± {s['sweep_sd']:.2f}",
            f"{s['speedup']:.2f}",
            f"{s['speedup_min']:.2f}-{s['speedup_max']:.2f}",
            f"{s['faster']}/{s['pairs']}",
            f"{s['same_tree']}/{s['pairs']}",
            f"{s['to_profile']}/{s['to_sweep']}",
            f"{s['fail']:.1f} [{s['fail_min']:.1f}, {s['fail_max']:.1f}]",
        ]
        print("| " + " | ".join(cells) + " |")
        latex_rows.append(" & ".join([str(k) for k in key] + [
            f"{s['profile']:.2f}", f"{s['sweep']:.2f}", f"{s['speedup']:.2f}",
            f"{s['speedup_min']:.2f}--{s['speedup_max']:.2f}",
            f"{s['faster']}/{s['pairs']}", f"{s['to_profile']}/{s['to_sweep']}", f"{s['fail']:.1f}"]) + r" \\")
    cols = "r" * (len(group_names) + 7)
    LATEX.append("% " + title + "\n\\begin{tabular}{" + cols + "}\n\\toprule\n"
                 + " & ".join(list(group_names) + ["Profile (s)", "Sweep (s)", "Speedup", "Range", "P faster",
                                                   "Timeouts P/S", "Failures ($\\times10^3$)"]) + r" \\" + "\n\\midrule\n"
                 + "\n".join(latex_rows) + "\n\\bottomrule\n\\end{tabular}\n")


def grouped(pairs, keyfun):
    groups = defaultdict(list)
    for key, runs in pairs.items():
        groups[keyfun(key)].append((runs["profile"], runs["sweep"]))
    return groups


def main():
    e1 = load("E1_RCuSP_n")
    if e1:
        table("E1 — RCuSP, scaling in n (static search)", ("n", "r"),
              grouped(e1, lambda k: (size_of(k[0]), k[1])))
    e2 = load("E2_RCuSP_r")
    if e2:
        table("E2 — RCuSP, scaling in r (all sizes)", ("r",), grouped(e2, lambda k: (k[1],)))
        table("E2 — RCuSP, scaling in r per size", ("n", "r"), grouped(e2, lambda k: (size_of(k[0]), k[1])))
    e3 = load("E3_RCuSP_delay")
    if e3:
        table("E3 — RCuSP, delays only (durations fixed)", ("n", "r", "delay x"),
              grouped(e3, lambda k: (size_of(k[0]), k[1], k[3])))
    e4 = load("E4_RCuSP_joint")
    if e4:
        table("E4 — RCuSP, durations and delays scaled jointly", ("n", "r", "factor"),
              grouped(e4, lambda k: (size_of(k[0]), k[1], k[2])))
    cap_r = load("E5R_CAP_replay")
    if cap_r:
        table("E5R — CAP (both propagators replay the recorded tree)", ("n", "factor"),
              grouped(cap_r, lambda k: (size_of(k[0]), k[2])))
    e6_r = load("E6R_RCuSP_replay")
    if e6_r:
        table("E6R — RCuSP, failure-directed search (both propagators replay the recorded tree)", ("n", "r"),
              grouped(e6_r, lambda k: (size_of(k[0]), k[1])))

    out = os.path.join(RESULTS, "campaign_tables.tex")
    with open(out, "w") as f:
        f.write("\n".join(LATEX))
    print(f"\nLaTeX tables written to {out}")


if __name__ == "__main__":
    main()
