package org.example.maxicp;

import org.maxicp.cp.engine.core.AbstractCPConstraint;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.util.exception.InconsistencyException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * Robust right-to-left dynamic sweep filtering the end-max bounds (ROBUST_SWEEP_MAX).
 *
 * <p>Generalisation to an arbitrary robustness order r of Algorithms 13-16 of Derrien's PhD thesis
 * (2015, Section 5.2.4). The thesis describes this sweep on the mirrored problem; it is written here
 * directly in real time, sweeping from right to left, so that the delay phase [e, e + k) of a candidate
 * completion e is met before its nominal execution [e - p, e).
 *
 * <p>As in the thesis, compulsory parts are dynamic. The K-compulsory part of activity a is
 * [max(lst, ect), ect + k), where lst = lct - p decreases while a is filtered: it starts (in sweep
 * order) at the static date ect + k (event SKCP), and its end max(lst, ect) is a dynamic event (EKCPD)
 * that is postponed each time a is filtered during the sweep. The regular compulsory part [lst, ect)
 * starts at the static date ect (event SCP), where the end-max of a is final, and ends at lst (ECPD).
 *
 * <p>While the sweep crosses the K-compulsory part of a, a belongs to L and is still filtered; its own
 * contribution is then excluded from the capacity rules (function hauteurOk of the thesis, which uses
 * max2(L) when a is the highest activity of L). Generalised rules, with top_q the sum of the q largest
 * heights of L \ {a}: rule (51), nominal execution: h_a <= gap - top_r; rule (52), delay phase:
 * h_a <= gap - top_{r-1}.
 *
 * <p>Complexity of one call: as in the thesis (Section 5.2.5), the end of the K-compulsory part of an
 * activity is postponed O(1 + k_a / p_a) times, so there are O(d n) events and segments, with
 * d = max(1, max_a k_a / p_a). On each segment an activity changes heap at most once (plus the O(r)
 * activities of L whose own contribution is excluded), and every heap or L operation costs O(log n).
 * Total O(d n^2 log n).
 */
public class RobustSweepMax extends AbstractCPConstraint {
    private static final int PR = 0, SCP = 1, ECPD = 2, SKCP = 3, EKCPD = 4;
    private static final int IDLE = 0, CHECK = 1, CONFLICT = 2, FINAL = 3;

    private final CPIntervalVar[] intervals;
    private final int[] heights;
    private final int[] delayProcessingTime;
    private final int capacity;
    private final int r;
    private final int n;

    private final int[] ect, lct, p, k, maxe, state, version;
    // Date of the right end of the last processed segment: bound of the activities in conflict.
    private int sweepDate;

    public RobustSweepMax(CPIntervalVar[] intervals, int[] heights, int[] delayProcessingTime, int capacity, int r) {
        super(intervals[0].getSolver());
        this.intervals = intervals;
        this.heights = heights;
        this.delayProcessingTime = delayProcessingTime;
        this.capacity = capacity;
        this.r = r;
        this.n = intervals.length;
        this.ect = new int[n];
        this.lct = new int[n];
        this.p = new int[n];
        this.k = new int[n];
        this.maxe = new int[n];
        this.state = new int[n];
        this.version = new int[n];
    }

    @Override
    public void post() {
        for (CPIntervalVar interval : intervals) {
            interval.propagateOnChange(this);
        }
        propagate();
    }

    @Override
    public int priority() {
        return 1;
    }

    @Override
    public void propagate() {
        for (int i = 0; i < n; i++) {
            ect[i] = intervals[i].endMin();
            lct[i] = intervals[i].endMax();
            p[i] = intervals[i].lengthMin();
            k[i] = delayProcessingTime[i];
            maxe[i] = lct[i];
            state[i] = IDLE;
            version[i] = 0;
        }
        robustSweepMax();
        for (int i = 0; i < n; i++) {
            if (maxe[i] < intervals[i].endMax()) {
                intervals[i].setEndMax(maxe[i]);
            }
        }
    }

    /** Current upper bound of the end of a (an activity in conflict cannot end after sweepDate - k). */
    private int currentEndMax(int a) {
        if (state[a] == CONFLICT) {
            return Math.min(maxe[a], sweepDate - k[a]);
        }
        return maxe[a];
    }

    /** Algorithm 14 (ROBUST_SYNCHRONIZE_MAX): postpones the end of a K-compulsory part if needed. */
    private void synchronize(PriorityQueue<int[]> events) {
        while (!events.isEmpty() && events.peek()[1] == EKCPD) {
            int[] ev = events.peek();
            int a = ev[2];
            int end = Math.max(currentEndMax(a) - p[a], ect[a]);
            if (end < ev[0]) {
                events.poll();
                events.add(new int[]{end, EKCPD, a});
            } else {
                return;
            }
        }
    }

    private void robustSweepMax() {
        PriorityQueue<int[]> events = new PriorityQueue<>(
                Comparator.<int[]>comparingInt(e -> -e[0]).thenComparingInt(e -> e[1] == EKCPD ? 0 : 1));
        // Algorithm 13: SKCP at the end of the K-compulsory part, SCP at the end of the regular one,
        // PR at the end of the latest robust placement for unfixed activities.
        for (int a = 0; a < n; a++) {
            events.add(new int[]{ect[a], SCP, a});
            if (k[a] > 0) {
                events.add(new int[]{ect[a] + k[a], SKCP, a});
            }
            if (ect[a] < lct[a]) {
                events.add(new int[]{lct[a] + k[a], PR, a});
            }
        }
        TopRSet delayed = new TopRSet(r, heights);
        PriorityQueue<int[]> hcheck = new PriorityQueue<>((x, y) -> Integer.compare(heights[y[0]], heights[x[0]]));
        // Activities in conflict, waiting for the rule of the first phase met by the sweep:
        // rule (52) if the activity has a delay, rule (51) otherwise.
        PriorityQueue<int[]> hconflictDelayed = new PriorityQueue<>((x, y) -> Integer.compare(heights[x[0]], heights[y[0]]));
        PriorityQueue<int[]> hconflictRegular = new PriorityQueue<>((x, y) -> Integer.compare(heights[x[0]], heights[y[0]]));
        ArrayList<Integer> newTasksToPrune = new ArrayList<>();
        ArrayList<Integer> keep = new ArrayList<>();
        int gap = capacity;
        sweepDate = Integer.MAX_VALUE;

        synchronize(events);
        while (!events.isEmpty()) {
            int delta = events.peek()[0];
            sweepDate = delta;
            // Algorithm 15: process all the events of the current date.
            while (!events.isEmpty() && events.peek()[0] == delta) {
                synchronize(events);
                if (events.isEmpty() || events.peek()[0] != delta) {
                    break;
                }
                int[] ev = events.poll();
                int a = ev[2];
                switch (ev[1]) {
                    case PR:
                        newTasksToPrune.add(a);
                        break;
                    case SKCP: {
                        int end = Math.max(currentEndMax(a) - p[a], ect[a]);
                        if (end < delta) {
                            delayed.add(a);
                            events.add(new int[]{end, EKCPD, a});
                        }
                        break;
                    }
                    case EKCPD:
                        delayed.remove(a);
                        break;
                    case SCP: {
                        // The end-max of a is final: what remains of its window is its regular part.
                        if (state[a] == CHECK || state[a] == CONFLICT) {
                            setFinal(a, currentEndMax(a));
                        }
                        int start = maxe[a] - p[a];
                        if (start < ect[a]) {
                            gap -= heights[a];
                            events.add(new int[]{start, ECPD, a});
                        }
                        break;
                    }
                    case ECPD:
                        gap += heights[a];
                        break;
                    default:
                        throw new IllegalStateException();
                }
            }
            synchronize(events);
            int deltaPrev = events.isEmpty() ? Integer.MIN_VALUE : events.peek()[0];

            // [VERIFICATION DE LA COHERENCE]
            if (gap - delayed.topR() < 0) {
                throw new InconsistencyException();
            }
            int thresholdR = gap - delayed.topR();
            int thresholdD = gap - delayed.topRMinus1();

            for (int a : newTasksToPrune) {
                maxe[a] = lct[a];
                push(hcheck, a, CHECK);
            }
            newTasksToPrune.clear();

            // [MISE A JOUR DES ACTIVITES DE hcheck] on the segment [deltaPrev, delta).
            keep.clear();
            while (!hcheck.isEmpty() && heights[hcheck.peek()[0]] > thresholdR) {
                int a = pop(hcheck, CHECK);
                if (a < 0) continue;
                int e = maxe[a];
                if (delta <= e - p[a]) {
                    setFinal(a, e);
                    continue;
                }
                int tR = gap - delayed.topRExcluding(a);
                int tD = gap - delayed.topRMinus1Excluding(a);
                boolean nominal = delta > e - p[a] && deltaPrev < e;
                boolean delay = k[a] > 0 && deltaPrev < e + k[a] && delta > e;
                if (nominal && heights[a] > tR) {
                    // Completions in (deltaPrev, deltaPrev + p] are forbidden (rule 51).
                    maxe[a] = deltaPrev;
                    if (k[a] > 0 && heights[a] > tD) {
                        // The delay phase [deltaPrev, deltaPrev + k) is forbidden too (rule 52).
                        maxe[a] = deltaPrev - k[a];
                        push(hconflictDelayed, a, CONFLICT);
                    } else {
                        keep.add(a);
                    }
                } else if (delay && heights[a] > tD) {
                    // Completions in (deltaPrev - k, deltaPrev] are forbidden (rule 52).
                    maxe[a] = deltaPrev - k[a];
                    push(hconflictDelayed, a, CONFLICT);
                } else {
                    keep.add(a);
                }
            }
            for (int a : keep) {
                push(hcheck, a, CHECK);
            }
            keep.clear();

            // [MISE A JOUR DES ACTIVITES DE hconflict]: the window can end at delta + k.
            sweepDate = delta;
            wakeUp(hconflictDelayed, thresholdD, delayed, gap, delta, deltaPrev, hcheck, true);
            wakeUp(hconflictRegular, thresholdR, delayed, gap, delta, deltaPrev, hcheck, false);
            // Activities among the r highest of L have a larger threshold once excluded (hauteurOk).
            for (int a : delayed.topMembers()) {
                if (state[a] == CONFLICT) {
                    keep.add(a);
                }
            }
            for (int a : keep) {
                if (state[a] != CONFLICT) continue;
                boolean hasDelay = k[a] > 0;
                int t = hasDelay ? gap - delayed.topRMinus1Excluding(a) : gap - delayed.topRExcluding(a);
                if (heights[a] <= t) {
                    resolveConflict(a, delayed, gap, delta, deltaPrev, hcheck);
                }
            }
            keep.clear();
            sweepDate = deltaPrev;
        }
    }

    private void wakeUp(PriorityQueue<int[]> hconflict, int threshold, TopRSet delayed, int gap,
                        int delta, int deltaPrev, PriorityQueue<int[]> hcheck, boolean hasDelay) {
        while (!hconflict.isEmpty() && heights[hconflict.peek()[0]] <= threshold) {
            int a = pop(hconflict, CONFLICT);
            if (a < 0) continue;
            resolveConflict(a, delayed, gap, delta, deltaPrev, hcheck);
        }
    }

    /** a can end at delta - k: its delay phase covers the end of the segment [deltaPrev, delta). */
    private void resolveConflict(int a, TopRSet delayed, int gap, int delta, int deltaPrev, PriorityQueue<int[]> hcheck) {
        int e = delta - k[a];
        if (e > deltaPrev && heights[a] > gap - delayed.topRExcluding(a)) {
            // The nominal execution would intersect the segment: rule (51) forces e <= deltaPrev.
            e = deltaPrev;
        }
        maxe[a] = Math.min(maxe[a], e);
        push(hcheck, a, CHECK);
    }

    private void setFinal(int a, int end) {
        maxe[a] = end;
        state[a] = FINAL;
        version[a]++;
    }

    private void push(PriorityQueue<int[]> heap, int a, int newState) {
        state[a] = newState;
        version[a]++;
        heap.add(new int[]{a, version[a]});
    }

    private int pop(PriorityQueue<int[]> heap, int expectedState) {
        int[] entry = heap.poll();
        int a = entry[0];
        return state[a] == expectedState && version[a] == entry[1] ? a : -1;
    }
}
