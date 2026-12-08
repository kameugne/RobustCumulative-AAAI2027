# A Scalable Filtering Algorithm for the Robust Cumulative Constraint

Code, instances and results of the paper

> Roger Kameugne and Pierre Schaus. *A Scalable Filtering Algorithm for the Robust Cumulative Constraint.*
> AAAI 2027.

The propagators are implemented in Java on top of the [MaxiCP](https://github.com/aia-uclouvain/maxicp) solver
(version 0.0.2, fetched by Maven).

---

## Propagators

| Name in the paper | Class | Description |
|-------------------|-------|-------------|
| **Profile** | `FlexCumulative` | The proposed propagator: profile construction (Algorithm 1) and bound filtering (Algorithm 2), in O(n²) time. The profile uses `Timepoint`, `Activity` and `Profile`. |
| **Sweep** | `RobustSweepMin` + `RobustSweepMax` | Our generalization to r ≥ 1 of the dynamic sweep of Derrien et al. (Algorithms 1 and 2 of the supplementary material). `TopRSet` maintains the r largest heights of the delayed compulsory parts. |

Both propagators reach the same fixpoint. With the same search, they explore the same tree.

The failure-directed search of E5R and E6R is `GeneralizedFDS`. The static search of E1-E4 is
`StaticOrderGreedySearch`.

---

## Requirements

| Tool | Version |
|------|---------|
| Java | 21 or later |
| Maven | 3.9+ |
| Python | 3.9+ (tables and figures only) |

---

## Build and test

```bash
mvn -DskipTests package     # builds target/RobustCumulative-1.0-SNAPSHOT-all.jar
mvn test                    # 90 unit and integration tests
```

`FlexCumulativeRobustRuleTest` checks the propagators on small random instances (Section "Experimental
check of the proofs" of the supplementary material). On 4,000 instances, Profile reaches the fixpoint of the
robust timetabling rule computed by exhaustive enumeration. On 1,500 instances for each propagator, no
r-robust schedule is removed, and Profile and Sweep reach the same bounds.
`ProfileSweepAgreementTest` runs the larger check of the supplementary material. On 14,000 instances (4,000
with delays up to 4 and 10,000 with delays up to 10), Profile and Sweep reach the same bounds and detect the
same failures, and neither removes an r-robust schedule.

---

## Instances

| Folder | Problem | Instances |
|--------|---------|-----------|
| `data/RCuSP` | RCuSP^r | 45 instances, C = 30, n ∈ {200, 400, 800, 1600, 3200, 4800, 6400, 9600, 12800}, 5 seeds per size. Durations in [5, 10], heights in [1, 5], delays in [1, 50] with mean 10. Tasks are sorted by decreasing height. |
| `data/CAP` | Crane Assignment Problem | 60 instances, n ∈ {12, 14, 16, 18, 20, 22}, m = 2 cranes, 10 seeds per size. |

The files in `data/` are the instances used in the paper. The instance generators are

```bash
java -cp target/RobustCumulative-1.0-SNAPSHOT-all.jar org.example.maxicp.RCuSPInstanceGenerator <dir>
java -cp target/RobustCumulative-1.0-SNAPSHOT-all.jar org.example.maxicp.CAPInstanceGenerator <dir>
```

---

## Experiments

Each run executes one propagator with a time limit of 20 minutes, one run at a time.
The paper used two Intel Xeon E5-2687W v3 (3.10 GHz), 125 GB of RAM and OpenJDK 21.

| Experiment | Setting | Results | Paper |
|------------|---------|---------|-------|
| E1 | RCuSP^r, static search, r ∈ {1, 5, 10} | `results/E1_RCuSP_n` | Table 2 (r = 10), supplementary table E1 |
| E2 | RCuSP^r, static search, r ∈ {1, 10, 20, 30, 40, 50} | `results/E2_RCuSP_r` | Figure 2, supplementary table E2 |
| E3 | RCuSP^r, n ∈ {800, 3200}, r ∈ {1, 10}, delays × f_δ ∈ {1, 2, 4, 8, 16, 32, 64} | `results/E3_RCuSP_delay` | Table 3, supplementary table E3 |
| E4 | RCuSP^r, n ∈ {800, 3200}, r ∈ {1, 5, 10}, durations and delays × f ∈ {1, 2, 4, 8, 10} | `results/E4_RCuSP_joint` | Supplementary material (text) |
| E6R | RCuSP^r, failure-directed search, n ∈ {200, 400, 800, 1600}, r ∈ {1, 10}, both propagators replay the recorded tree | `results/E6R_RCuSP_replay` | Failure-directed search paragraph, supplementary table |
| E5R | CAP, failure-directed search, durations and delays × f ∈ {1, 2, 4}, both propagators replay the recorded tree | `results/E5R_CAP_replay` | Table 4, supplementary CAP figure and table |

Every results folder holds one JSON file per run (`<instance>__<propagator>_...json`), with the runtime
(`time_seconds`), the number of failures, the status and the solution. In E5R and E6R, the JSON files
also hold the replay times of both propagators (`replay_profile_seconds`, `replay_sweep_seconds`).

### Run the experiments

```bash
./run_experiments.sh --smoke          # quick check: 1 instance per experiment, 30 s, outputs in results/*_smoke
./run_experiments.sh                  # full campaign (E1-E4, E5R, E6R), one run at a time
./run_experiments.sh --only E1,E3     # selected experiments
```

Runs whose JSON file already exists are skipped, so the script can be interrupted and resumed. To rerun
an experiment of the paper, first move its results folder away. The options (time limit, heap, number of
replays) are described at the top of `run_experiments.sh`.

### Run a single instance

```bash
JAR=target/RobustCumulative-1.0-SNAPSHOT-all.jar
# RCuSP^r, static search. propagator: 0 = Sweep, 1 = Profile
java -cp $JAR org.example.maxicp.RCuSPSatisfactionModel data/RCuSP/RCuSP_200_1_1.txt <factor> <propagator> <r> <timeout> [delayFactor] [outputSubdir]
# RCuSP^r, failure-directed search, recorded tree replayed by both propagators
java -cp $JAR org.example.maxicp.RCuSPReplayModel data/RCuSP/RCuSP_200_1_1.txt <factor> <r> <timeout> [delayFactor] [outputSubdir] [replays]
# CAP, failure-directed search, recorded tree replayed by both propagators
java -cp $JAR org.example.maxicp.CAPOptimizationModel data/CAP/CAP_12_2_1.txt <factor> <timeout> <r> [replays]
```

---

## Tables and figures

```bash
python3 -m venv .venv && source .venv/bin/activate
pip install -r python/requirements.txt

python3 python/analyze_campaign.py          # all tables (Markdown on stdout, LaTeX in results/campaign_tables.tex)
python3 python/plot_runtime_vs_n.py         # Figure 2 -> figures/rcusp_runtime_vs_n_linear.pdf
python3 python/plot_cap_replay.py           # CAP figure of the supplement -> figures/cap_replay_profile_vs_sweep.pdf
```

The speedup of Profile over Sweep is the runtime of Sweep divided by that of Profile. The tables report
its geometric mean over the pairs of runs.

---

## Project layout

```
├── data/
│   ├── RCuSP/                  RCuSP^r instances
│   └── CAP/                    CAP instances
├── results/                    JSON results of E1-E4, E5R and E6R
├── python/
│   ├── analyze_campaign.py     tables
│   ├── plot_runtime_vs_n.py    Figure 2
│   ├── plot_cap_replay.py      CAP figure of the supplement
│   └── requirements.txt
├── src/main/java/org/example/maxicp/
│   ├── FlexCumulative.java     Profile
│   ├── RobustSweepMin.java     Sweep, earliest starts
│   ├── RobustSweepMax.java     Sweep, latest completions
│   ├── RCuSPSatisfactionModel.java, RCuSPReplayModel.java, CAPOptimizationModel.java
│   ├── RCuSPInstanceGenerator.java, CAPInstanceGenerator.java
│   └── ...
├── src/test/java/              unit and integration tests
├── run_experiments.sh          experiment launcher
├── LICENSE                     MIT
└── pom.xml
```

## License

MIT, see `LICENSE`.
