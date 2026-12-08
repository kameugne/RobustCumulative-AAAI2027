#!/usr/bin/env bash
# run_experiments.sh — Experimental campaign for Profile (FlexCumulative2) vs Sweep
# (generalized dynamic sweep RobustSweepMin/RobustSweepMax).
#
# Usage:
#   ./run_experiments.sh [OPTIONS]
#
# Options:
#   --timeout <sec>    time limit per run (default: 1200)
#   --heap    <size>   JVM max heap per run (default: 20g)
#   --jobs    <n>      number of runs executed in parallel (default: 1).
#                      Keep 1 for the timing experiments: parallel runs share the memory
#                      bandwidth and the caches, which makes runtimes noisy.
#   --limit   <n>      max instances per experiment, 0 = no limit (default: 0)
#   --only    <list>   comma-separated experiments to run (default: all), among
#                      E1,E2,E3,E4,E5R,E6R
#   --replays <n>      E5R/E6R: replays of the recorded tree by each propagator (default: 1)
#   --smoke            quick check: --limit 1 --timeout 30, smallest instances. The outputs go to
#                      results/<experiment>_smoke, so the results of the paper are not touched.
#
# Experiments (each run executes one propagator; Profile and Sweep reach the same fixpoint,
# so with the same search both explore the same tree and the runtimes are directly comparable):
#   E1  RCuSP, scaling in n           static search (paper protocol), r in {1,5,10}, f=1
#   E2  RCuSP, scaling in r           static search, r in {1,10,20,30,40,50}, f=1
#   E3  RCuSP, delays only            static search, durations fixed, delays x {1,...,64}
#   E4  RCuSP, durations and delays   static search, joint factor in {1,2,4,8,10}
#   E5R CAP, makespan minimization    failure-directed search with Sweep, durations and delays x {1,2,4};
#                                     BOTH propagators replay the recorded tree
#   E6R RCuSP, failure-directed search, n in {200,400,800,1600}, r in {1,10};
#                                     BOTH propagators replay the recorded tree
#   In E5R and E6R, the tree is recorded by the search with Sweep, then replayed by Profile and by Sweep
#   (--replays times each), so that neither runtime includes the FDS heuristic and the recording.
#
# Outputs: results/<experiment>/*.json, logs/<experiment>/.
# Runs whose JSON files exist are skipped: the script can be interrupted and resumed.
# Tables: python3 python/analyze_campaign.py
#
# Examples:
#   ./run_experiments.sh --smoke
#   ./run_experiments.sh --only E1,E2,E3 --jobs 1
#   nohup ./run_experiments.sh --only E5R,E6R > run_replay.log 2>&1 &
#   nohup ./run_experiments.sh --heap 32g > run.log 2>&1 &
#   pgrep -f run_experiments.sh >/dev/null && echo "RUNNING" || { echo "STOPPED"; tail -12 run.log; }

set -uo pipefail
shopt -s nullglob

TIMEOUT=1200
HEAP="20g"
HEAP_INIT="512m"
JOBS=1
LIMIT=0
REPLAYS=1
ONLY="E1,E2,E3,E4,E5R,E6R"
SMOKE=0
SUFFIX=""   # appended to the experiment directories (smoke runs)

require_value() {
    if [[ -z "${2-}" || "${2-}" == --* ]]; then
        echo "ERROR: $1 requires a value" >&2; exit 1
    fi
}
while [[ $# -gt 0 ]]; do
    case "$1" in
        --timeout) require_value "$1" "${2-}"; TIMEOUT="$2"; shift 2 ;;
        --heap)    require_value "$1" "${2-}"; HEAP="$2";    shift 2 ;;
        --jobs)    require_value "$1" "${2-}"; JOBS="$2";    shift 2 ;;
        --limit)   require_value "$1" "${2-}"; LIMIT="$2";   shift 2 ;;
        --only)    require_value "$1" "${2-}"; ONLY="$2";    shift 2 ;;
        --replays) require_value "$1" "${2-}"; REPLAYS="$2"; shift 2 ;;
        --smoke)   SMOKE=1; LIMIT=1; TIMEOUT=30; SUFFIX="_smoke"; shift ;;
        *) echo "Unknown option: $1" >&2; exit 1 ;;
    esac
done

enabled() { [[ ",${ONLY}," == *",$1,"* ]]; }

# ---------------------------------------------------------------------------
# Build if needed
# ---------------------------------------------------------------------------
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAR="${SCRIPT_DIR}/target/RobustCumulative-1.0-SNAPSHOT-all.jar"
cd "$SCRIPT_DIR"

command -v java >/dev/null 2>&1 || { echo "ERROR: java not found in PATH" >&2; exit 1; }
command -v mvn >/dev/null 2>&1 || { echo "ERROR: mvn not found in PATH" >&2; exit 1; }

needs_rebuild=0
[[ ! -f "$JAR" ]] && needs_rebuild=1
[[ "$needs_rebuild" -eq 0 && pom.xml -nt "$JAR" ]] && needs_rebuild=1
[[ "$needs_rebuild" -eq 0 ]] && \
    [[ -n "$(find src/main -type f -newer "$JAR" -print -quit 2>/dev/null)" ]] && \
    needs_rebuild=1
if [[ "$needs_rebuild" -eq 1 ]]; then
    echo "[run_experiments] Building JAR..."
    mvn -q -DskipTests clean package || { echo "ERROR: Maven build failed" >&2; exit 1; }
fi

JAVA=(java -Xms"${HEAP_INIT}" -Xmx"${HEAP}" -cp "$JAR")
echo "[run_experiments] timeout=${TIMEOUT}s heap=${HEAP} jobs=${JOBS} limit=${LIMIT} replays=${REPLAYS} only=${ONLY}"

# ---------------------------------------------------------------------------
# Job queue (portable: no `wait -n`)
# ---------------------------------------------------------------------------
cleanup() {
    local pid
    for pid in $(jobs -rp); do
        kill "$pid" 2>/dev/null || true
    done
}
trap 'echo ""; echo "[run_experiments] Interrupted"; cleanup; exit 130' INT TERM

throttle() {
    while [[ "$(jobs -rp | wc -l | tr -d ' ')" -ge "$JOBS" ]]; do
        sleep 0.2
    done
}

# submit <log> <command...>: runs the command in the background, at most JOBS at a time.
submit() {
    local log="$1"; shift
    throttle
    ( "$@" > "$log" 2>&1 ) &
}

limited() {  # prints at most LIMIT of the given files
    local count=0 f
    for f in "$@"; do
        (( LIMIT > 0 && count >= LIMIT )) && break
        echo "$f"
        (( count++ )) || true
    done
}

# ---------------------------------------------------------------------------
# Runners
# ---------------------------------------------------------------------------
SWEEP=0
PROFILE=1

# Static-search satisfaction model (protocol of the paper): one JVM per propagator.
# run_static <experiment> <instance> <r> <factor> <delayFactor>
run_static() {
    local exp="$1${SUFFIX}" inst="$2" r="$3" factor="$4" df="$5"
    local stem suffix prop code json
    stem="$(basename "$inst" .txt)"
    suffix=""; [[ "$df" != "$factor" ]] && suffix="_df${df}"
    mkdir -p "results/${exp}" "logs/${exp}"
    for prop in sweep profile; do
        json="results/${exp}/${stem}__${prop}_${r}_${factor}${suffix}.json"
        [[ -f "$json" ]] && continue
        [[ "$prop" == sweep ]] && code=$SWEEP || code=$PROFILE
        submit "logs/${exp}/${stem}__${prop}_r${r}_f${factor}${suffix}.log" \
            "${JAVA[@]}" org.example.maxicp.RCuSPSatisfactionModel \
            "$inst" "$factor" "$code" "$r" "$TIMEOUT" "$df" "$exp"
    done
}

# Replay model: the failure-directed search with Sweep records the tree, then Profile and Sweep both
# replay it.
run_replay() {
    local exp="$1${SUFFIX}" inst="$2" r="$3" factor="$4" df="$5"
    local stem suffix
    stem="$(basename "$inst" .txt)"
    suffix=""; [[ "$df" != "$factor" ]] && suffix="_df${df}"
    mkdir -p "results/${exp}" "logs/${exp}"
    [[ -f "results/${exp}/${stem}__profile_r${r}_f${factor}${suffix}.json" ]] && return 0
    submit "logs/${exp}/${stem}__r${r}_f${factor}${suffix}.log" \
        "${JAVA[@]}" org.example.maxicp.RCuSPReplayModel \
        "$inst" "$factor" "$r" "$TIMEOUT" "$df" "$exp" "$REPLAYS"
}

# run_cap <instance> <factor> <experiment>
run_cap() {
    local inst="$1" factor="$2" exp="${3}${SUFFIX}" r=1 stem
    stem="$(basename "$inst" .txt)"
    mkdir -p "results/${exp}" "logs/${exp}"
    [[ -f "results/${exp}/${stem}__profile_r${r}_f${factor}.json" ]] && return 0
    submit "logs/${exp}/${stem}__f${factor}.log" \
        java -Xms"${HEAP_INIT}" -Xmx"${HEAP}" -Dcap.results="results/${exp}" -cp "$JAR" \
        org.example.maxicp.CAPOptimizationModel "$inst" "$factor" "$TIMEOUT" "$r" "$REPLAYS"
}

# ---------------------------------------------------------------------------
# Instances
# ---------------------------------------------------------------------------
RCUSP_ALL=(data/RCuSP/*.txt)
# Mid-size subset used by the experiments that vary a second parameter.
RCUSP_MID=(data/RCuSP/RCuSP_800_*.txt data/RCuSP/RCuSP_3200_*.txt)
# Sizes for the failure-directed search (E6R): the gain of Profile grows with n in this range.
RCUSP_FDS=(data/RCuSP/RCuSP_200_*.txt data/RCuSP/RCuSP_400_*.txt data/RCuSP/RCuSP_800_*.txt data/RCuSP/RCuSP_1600_*.txt)
CAP_ALL=(data/CAP/*.txt)
if [[ "$SMOKE" -eq 1 ]]; then  # smallest instances for a quick check
    RCUSP_ALL=(data/RCuSP/RCuSP_200_*.txt)
    RCUSP_FDS=(data/RCuSP/RCuSP_200_*.txt)
    CAP_ALL=(data/CAP/CAP_12_*.txt)
fi

# ---------------------------------------------------------------------------
# Experiment matrix
# ---------------------------------------------------------------------------
if enabled E1; then
    echo "[E1] RCuSP scaling in n (static search), r in {1,5,10}"
    for r in 1 5 10; do
        while IFS= read -r inst; do run_static E1_RCuSP_n "$inst" "$r" 1 1; done < <(limited "${RCUSP_ALL[@]}")
    done
fi

if enabled E2; then
    echo "[E2] RCuSP scaling in r (static search), r in {1,10,20,30,40,50}"
    for r in 1 10 20 30 40 50; do
        while IFS= read -r inst; do run_static E2_RCuSP_r "$inst" "$r" 1 1; done < <(limited "${RCUSP_ALL[@]}")
    done
fi

if enabled E3; then
    echo "[E3] RCuSP delays only (static search), delay factor in {1,2,4,8,16,32,64}"
    for r in 1 10; do
        for df in 1 2 4 8 16 32 64; do
            while IFS= read -r inst; do run_static E3_RCuSP_delay "$inst" "$r" 1 "$df"; done < <(limited "${RCUSP_MID[@]}")
        done
    done
fi

if enabled E4; then
    echo "[E4] RCuSP durations and delays (static search), joint factor in {1,2,4,8,10}"
    for r in 1 5 10; do
        for f in 1 2 4 8 10; do
            while IFS= read -r inst; do run_static E4_RCuSP_joint "$inst" "$r" "$f" "$f"; done < <(limited "${RCUSP_MID[@]}")
        done
    done
fi

# E5R and E6R: the CAP instances with f=1 first, then E6R, then the CAP instances with f=2 and f=4.
if enabled E5R; then
    echo "[E5R] CAP, both propagators replay the recorded tree, factor 1"
    while IFS= read -r inst; do run_cap "$inst" 1 E5R_CAP_replay; done < <(limited "${CAP_ALL[@]}")
fi

if enabled E6R; then
    echo "[E6R] RCuSP failure-directed search, both propagators replay the recorded tree, r in {1,10}"
    for r in 1 10; do
        while IFS= read -r inst; do run_replay E6R_RCuSP_replay "$inst" "$r" 1 1; done < <(limited "${RCUSP_FDS[@]}")
    done
fi

if enabled E5R; then
    echo "[E5R] CAP, both propagators replay the recorded tree, factor in {2,4}"
    for f in 2 4; do
        while IFS= read -r inst; do run_cap "$inst" "$f" E5R_CAP_replay; done < <(limited "${CAP_ALL[@]}")
    done
fi

wait

# ---------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------
echo ""
echo "════════════════════════════════════════════════════════"
echo " Results"
echo "════════════════════════════════════════════════════════"
for e in E1_RCuSP_n E2_RCuSP_r E3_RCuSP_delay E4_RCuSP_joint E5R_CAP_replay E6R_RCuSP_replay; do
    d="results/${e}${SUFFIX}"
    [[ -d "$d" ]] && printf "  %-28s %s JSON files\n" "$d" "$(find "$d" -name '*.json' | wc -l | tr -d ' ')"
done
errors=$(grep -l -E "Exception|OutOfMemory" logs/*/*.log 2>/dev/null | wc -l | tr -d ' ')
[[ "$errors" -gt 0 ]] && echo "  ⚠ ${errors} log file(s) contain an exception (grep -l Exception logs/*/*.log)"
echo "  Tables: python3 python/analyze_campaign.py"
