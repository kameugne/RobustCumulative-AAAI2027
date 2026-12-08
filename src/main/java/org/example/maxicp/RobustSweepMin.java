package org.example.maxicp;

import org.maxicp.cp.engine.core.AbstractCPConstraint;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.util.exception.InconsistencyException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * Robust left-to-right dynamic sweep filtering the start-min bounds (ROBUST_SWEEP_MIN).
 *
 * <p>Generalisation to an arbitrary robustness order r of Algorithms 8-12 of Derrien's PhD thesis
 * (2015, Section 5.2.4), itself an adaptation of the dynamic sweep of Letort et al. The sweep keeps
 * the free capacity {@code gap} left by the regular compulsory parts and the set L of activities whose
 * delayed (K-)compulsory part covers the current segment. Compulsory parts are created dynamically:
 * the start of activity a is final when the sweep reaches its latest start (event SCP), and its
 * regular compulsory part [lst, est + p) and K-compulsory part [max(lst, est + p), est + p + k) are
 * then built from the filtered est.
 *
 * <p>Generalisation of the two capacity rules of the thesis to order r, with top_q(L) the sum of the
 * q largest heights of L:
 * <ul>
 *   <li>rule (51), nominal execution of a: h_a <= gap - top_r(L);</li>
 *   <li>rule (52), delay phase of a: h_a <= gap - top_{r-1}(L).</li>
 * </ul>
 * For r = 1 these are exactly h_a <= gap - max(L) and h_a <= gap.
 *
 * <p>Active activities are in one of three heaps, as in the thesis: hcheck (current candidate valid so
 * far), hrobust (candidate valid, current segment in the delay phase) and hconflict (no valid start
 * up to the current date).
 *
 * <p>Complexity of one call: O(n) events (SCP, PR, and at most one ECPD and one EKCP per activity), hence
 * O(n) segments; on each segment an activity changes heap at most once, and every heap or L operation
 * costs O(log n). Total O(n^2 log n), independent of the delays and of r.
 */
public class RobustSweepMin extends AbstractCPConstraint {
    private static final int PR = 0, SCP = 1, ECPD = 2, EKCP = 3;
    private static final int IDLE = 0, CHECK = 1, ROBUST = 2, CONFLICT = 3, FINAL = 4;

    private final CPIntervalVar[] intervals;
    private final int[] heights;
    private final int Capacity;
    private final int r;
    private final int[] delayProcessingTime;
    private final int n;

    private final int[] est, lst, p, k, mins, state, version;

    public RobustSweepMin(CPIntervalVar[] intervals, int[] heights, int[] delayProcessingTime, int Capacity, int r) {
        super(intervals[0].getSolver());
        this.intervals = intervals;
        this.heights = heights;
        this.Capacity = Capacity;
        this.r = r;
        this.delayProcessingTime = delayProcessingTime;
        this.n = intervals.length;
        this.est = new int[n];
        this.lst = new int[n];
        this.p = new int[n];
        this.k = new int[n];
        this.mins = new int[n];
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
            est[i] = intervals[i].startMin();
            lst[i] = intervals[i].startMax();
            p[i] = intervals[i].lengthMin();
            k[i] = delayProcessingTime[i];
            mins[i] = est[i];
            state[i] = IDLE;
            version[i] = 0;
        }
        robustSweepMin();
        for (int i = 0; i < n; i++) {
            if (mins[i] > intervals[i].startMin()) {
                intervals[i].setStartMin(mins[i]);
            }
        }
    }

    /** Algorithm 8: main loop over the event dates. */
    private void robustSweepMin() {
        PriorityQueue<int[]> events = new PriorityQueue<>(Comparator.comparingInt(e -> e[0]));
        // Algorithm 9: one SCP event per activity, one PR event per unfixed activity.
        for (int a = 0; a < n; a++) {
            events.add(new int[]{lst[a], SCP, a});
            if (est[a] < lst[a]) {
                events.add(new int[]{est[a], PR, a});
            }
        }
        TopRSet delayed = new TopRSet(r, heights);
        PriorityQueue<int[]> hcheck = new PriorityQueue<>((x, y) -> Integer.compare(heights[y[0]], heights[x[0]]));
        PriorityQueue<int[]> hrobust = new PriorityQueue<>((x, y) -> Integer.compare(heights[y[0]], heights[x[0]]));
        PriorityQueue<int[]> hconflict = new PriorityQueue<>((x, y) -> Integer.compare(heights[x[0]], heights[y[0]]));
        ArrayList<Integer> newTasksToPrune = new ArrayList<>();
        int gap = Capacity;

        while (!events.isEmpty()) {
            int delta = events.peek()[0];
            // Algorithm 11: process all the events of the current date.
            while (!events.isEmpty() && events.peek()[0] == delta) {
                int[] ev = events.poll();
                int a = ev[2];
                switch (ev[1]) {
                    case PR:
                        newTasksToPrune.add(a);
                        break;
                    case SCP: {
                        // The start of a is final: build its compulsory parts from the filtered est.
                        if (state[a] == CHECK || state[a] == ROBUST) {
                            setFinal(a, mins[a]);
                        } else if (state[a] == CONFLICT) {
                            setFinal(a, lst[a]);
                        }
                        int end = mins[a] + p[a];
                        if (lst[a] < end) {
                            gap -= heights[a];
                            events.add(new int[]{end, ECPD, a});
                        } else if (k[a] > 0 && lst[a] < end + k[a]) {
                            delayed.add(a);
                            events.add(new int[]{end + k[a], EKCP, a});
                        }
                        break;
                    }
                    case ECPD:
                        gap += heights[a];
                        if (k[a] > 0) {
                            delayed.add(a);
                            events.add(new int[]{delta + k[a], EKCP, a});
                        }
                        break;
                    case EKCP:
                        delayed.remove(a);
                        break;
                    default:
                        throw new IllegalStateException();
                }
            }
            int deltaNext = events.isEmpty() ? Integer.MAX_VALUE : events.peek()[0];

            // [VERIFICATION DE LA COHERENCE]
            if (gap - delayed.topR() < 0) {
                throw new InconsistencyException();
            }
            int thresholdR = gap - delayed.topR();
            int thresholdD = gap - delayed.topRMinus1();
            long length = (long) deltaNext - delta;

            // Algorithm 8, lines 13-18: activities whose earliest start is the current date.
            for (int a : newTasksToPrune) {
                mins[a] = delta;
                if (heights[a] > thresholdR) {
                    push(hconflict, a, CONFLICT);
                } else if (length >= (long) p[a] + k[a]) {
                    setFinal(a, delta);
                } else {
                    push(hcheck, a, CHECK);
                }
            }
            newTasksToPrune.clear();

            // Algorithm 12 [MISE A JOUR DES ACTIVITES DE hcheck]: rule (51) violated on the segment.
            while (!hcheck.isEmpty() && heights[hcheck.peek()[0]] > thresholdR) {
                int a = pop(hcheck, CHECK);
                if (a < 0) continue;
                if ((long) delta - mins[a] >= (long) p[a] + k[a]) {
                    setFinal(a, mins[a]);
                } else if (delta < mins[a] + p[a] || heights[a] > thresholdD) {
                    push(hconflict, a, CONFLICT);
                } else {
                    push(hrobust, a, ROBUST);
                }
            }
            // [MISE A JOUR DES ACTIVITES DE hrobust]: rule (52) violated in the delay phase.
            while (!hrobust.isEmpty() && heights[hrobust.peek()[0]] > thresholdD) {
                int a = pop(hrobust, ROBUST);
                if (a < 0) continue;
                if ((long) delta - mins[a] >= (long) p[a] + k[a]) {
                    setFinal(a, mins[a]);
                } else {
                    push(hconflict, a, CONFLICT);
                }
            }
            // [MISE A JOUR DES ACTIVITES DE hconflict]: the nominal execution can start at delta.
            while (!hconflict.isEmpty() && heights[hconflict.peek()[0]] <= thresholdR) {
                int a = pop(hconflict, CONFLICT);
                if (a < 0) continue;
                mins[a] = delta;
                if (length >= (long) p[a] + k[a]) {
                    setFinal(a, delta);
                } else {
                    push(hcheck, a, CHECK);
                }
            }
        }
    }

    private void setFinal(int a, int start) {
        mins[a] = start;
        state[a] = FINAL;
        version[a]++;
    }

    private void push(PriorityQueue<int[]> heap, int a, int newState) {
        state[a] = newState;
        version[a]++;
        heap.add(new int[]{a, version[a]});
    }

    /** Pops the top entry; returns -1 for a stale entry (activity finalised or moved since). */
    private int pop(PriorityQueue<int[]> heap, int expectedState) {
        int[] entry = heap.poll();
        int a = entry[0];
        return state[a] == expectedState && version[a] == entry[1] ? a : -1;
    }
}
