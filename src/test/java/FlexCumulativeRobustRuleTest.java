import org.example.maxicp.FlexCumulative;
import org.example.maxicp.FlexCumulative2;
import org.example.maxicp.RobustSweepMax;
import org.example.maxicp.RobustSweepMin;
import org.junit.jupiter.api.Test;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.util.exception.InconsistencyException;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks {@link FlexCumulative} against an exhaustive evaluation of the robust timetabling rule
 * (regular and delay phases) and against the set of r-robust schedules.
 */
public class FlexCumulativeRobustRuleTest {

    /**
     * Example of the AAAI 2027 review: C = r = 1, unit durations and heights.
     * A: start in [0,1], delay 2. B: start 3, delay 1.
     * Start 1 puts the delay phase of A on [2,4), which overlaps B at time 3; start 0 is feasible.
     */
    @Test
    public void testDelayPhaseFilteringOnLatestCompletion() {
        CPSolver cp = CPFactory.makeSolver();
        CPIntervalVar[] intervals = buildIntervals(cp, new int[]{1, 1}, 10);
        intervals[0].setStartMin(0);
        intervals[0].setStartMax(1);
        intervals[1].setStart(3);
        cp.post(new FlexCumulative(intervals, new int[]{1, 1}, new int[]{2, 1}, 1, 1));

        assertEquals(0, intervals[0].startMin());
        assertEquals(0, intervals[0].startMax());
    }

    /** Running example of the paper (C = 10, r = 1). */
    @Test
    public void testRunningExampleSinglePass() {
        int[] est = {0, 0, 2};
        int[] lst = {3, 8, 9};
        int[] p = {6, 3, 3};
        int[] d = {2, 6, 2};
        int[] h = {6, 5, 5};
        int[][] filtered = ruleOnePass(est, lst, p, d, h, 10, 1);
        assertArrayEquals(new int[]{0, 8, 8}, filtered[0]);
        assertArrayEquals(new int[]{2, 8, 9}, filtered[1]);
    }

    @Test
    public void testRandomInstancesMatchRuleFixpoint() {
        Random rnd = new Random(42);
        int tested = 0;
        for (int it = 0; it < 3000; it++) {
            int n = 2 + rnd.nextInt(4);
            int c = 1 + rnd.nextInt(4);
            int r = 1 + rnd.nextInt(3);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(9);
                lst[i] = est[i] + rnd.nextInt(6);
                p[i] = 1 + rnd.nextInt(4);
                d[i] = rnd.nextInt(6);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] expected = ruleFixpoint(est, lst, p, d, h, c, r);
            int[][] actual = propagate(est, lst, p, d, h, c, r);
            String msg = "C=" + c + " r=" + r + " est=" + Arrays.toString(est) + " lst=" + Arrays.toString(lst)
                    + " p=" + Arrays.toString(p) + " d=" + Arrays.toString(d) + " h=" + Arrays.toString(h);
            if (expected == null) {
                assertEquals(null, actual, "propagator should fail: " + msg);
                continue;
            }
            assertTrue(actual != null, "propagator should not fail: " + msg);
            assertArrayEquals(expected[0], actual[0], "start min: " + msg);
            assertArrayEquals(expected[1], actual[1], "start max: " + msg);
            tested++;
        }
        assertTrue(tested > 500);
    }

    @Test
    public void testRandomInstancesKeepAllRobustSchedules() {
        Random rnd = new Random(7);
        for (int it = 0; it < 1500; it++) {
            int n = 2 + rnd.nextInt(3);
            int c = 1 + rnd.nextInt(3);
            int r = 1 + rnd.nextInt(2);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(6);
                lst[i] = est[i] + rnd.nextInt(5);
                p[i] = 1 + rnd.nextInt(3);
                d[i] = rnd.nextInt(4);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] actual = propagate(est, lst, p, d, h, c, r);
            int[] s = new int[n];
            checkSchedules(0, s, est, lst, p, d, h, c, r, actual);
        }
    }

    /**
     * FlexCumulative2 never removes a robust schedule, is never weaker than FlexCumulative, and reaches
     * the same bounds as the dynamic robust sweep at the fixpoint.
     */
    @Test
    public void testRandomInstancesFlexCumulative2() {
        Random rnd = new Random(23);
        for (int it = 0; it < 1500; it++) {
            int n = 2 + rnd.nextInt(3);
            int c = 1 + rnd.nextInt(3);
            int r = 1 + rnd.nextInt(3);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(6);
                lst[i] = est[i] + rnd.nextInt(6);
                p[i] = 1 + rnd.nextInt(3);
                d[i] = rnd.nextInt(7);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] strengthened = propagateWith(2, est, lst, p, d, h, c, r);
            int[][] profile = propagateWith(0, est, lst, p, d, h, c, r);
            int[][] sweep = propagateSweep(est, lst, p, d, h, c, r);
            String msg = "C=" + c + " r=" + r + " est=" + Arrays.toString(est) + " lst=" + Arrays.toString(lst)
                    + " p=" + Arrays.toString(p) + " d=" + Arrays.toString(d) + " h=" + Arrays.toString(h);
            if (strengthened == null) {
                assertEquals(null, sweep, "sweep should fail too: " + msg);
            } else {
                assertTrue(profile != null, "FlexCumulative2 weaker than FlexCumulative: " + msg);
                for (int i = 0; i < n; i++) {
                    assertTrue(strengthened[0][i] >= profile[0][i] && strengthened[1][i] <= profile[1][i],
                            "FlexCumulative2 weaker than FlexCumulative: " + msg);
                }
                assertTrue(sweep != null, "sweep fails alone: " + msg);
                assertArrayEquals(sweep[0], strengthened[0], "start min vs sweep: " + msg);
                assertArrayEquals(sweep[1], strengthened[1], "start max vs sweep: " + msg);
            }
            int[] s = new int[n];
            checkSchedules(0, s, est, lst, p, d, h, c, r, strengthened);
        }
    }

    /** FlexCumulative2 reaches exactly the fixpoint of the rule extended to the own delayed compulsory part. */
    @Test
    public void testRandomInstancesFlexCumulative2MatchesExtendedRule() {
        Random rnd = new Random(31);
        int tested = 0;
        for (int it = 0; it < 4000; it++) {
            int n = 2 + rnd.nextInt(4);
            int c = 1 + rnd.nextInt(4);
            int r = 1 + rnd.nextInt(3);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(9);
                lst[i] = est[i] + rnd.nextInt(7);
                p[i] = 1 + rnd.nextInt(3);
                d[i] = rnd.nextInt(9);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] expected = ruleFixpoint(est, lst, p, d, h, c, r, true);
            int[][] actual = propagateWith(2, est, lst, p, d, h, c, r);
            String msg = "C=" + c + " r=" + r + " est=" + Arrays.toString(est) + " lst=" + Arrays.toString(lst)
                    + " p=" + Arrays.toString(p) + " d=" + Arrays.toString(d) + " h=" + Arrays.toString(h);
            if (expected == null) {
                assertEquals(null, actual, "FlexCumulative2 should fail: " + msg);
                continue;
            }
            assertTrue(actual != null, "FlexCumulative2 should not fail: " + msg);
            assertArrayEquals(expected[0], actual[0], "start min: " + msg);
            assertArrayEquals(expected[1], actual[1], "start max: " + msg);
            tested++;
        }
        assertTrue(tested > 500);
    }

    /** The dynamic robust sweep (RobustSweepMin + RobustSweepMax) never removes a robust schedule. */
    @Test
    public void testRandomInstancesSweepKeepsAllRobustSchedules() {
        Random rnd = new Random(11);
        for (int it = 0; it < 1500; it++) {
            int n = 2 + rnd.nextInt(3);
            int c = 1 + rnd.nextInt(3);
            int r = 1 + rnd.nextInt(3);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(6);
                lst[i] = est[i] + rnd.nextInt(6);
                p[i] = 1 + rnd.nextInt(3);
                d[i] = rnd.nextInt(7);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] actual = propagateSweep(est, lst, p, d, h, c, r);
            int[] s = new int[n];
            checkSchedules(0, s, est, lst, p, d, h, c, r, actual);
        }
    }

    // ----------------------------------------------------------------------------------------
    // Reference implementations
    // ----------------------------------------------------------------------------------------

    private static void checkSchedules(int k, int[] s, int[] est, int[] lst, int[] p, int[] d, int[] h,
                                       int c, int r, int[][] filtered) {
        if (k == s.length) {
            if (isRobust(s, p, d, h, c, r)) {
                assertTrue(filtered != null, "robust schedule " + Arrays.toString(s) + " removed by failure");
                for (int i = 0; i < s.length; i++) {
                    assertTrue(filtered[0][i] <= s[i] && s[i] <= filtered[1][i],
                            "robust schedule " + Arrays.toString(s) + " removed");
                }
            }
            return;
        }
        for (int v = est[k]; v <= lst[k]; v++) {
            s[k] = v;
            checkSchedules(k + 1, s, est, lst, p, d, h, c, r, filtered);
        }
    }

    /** Equation (2): feasibility for every set of at most r delayed tasks. */
    private static boolean isRobust(int[] s, int[] p, int[] d, int[] h, int c, int r) {
        int n = s.length;
        for (int t = 0; t < 40; t++) {
            int load = 0;
            int[] delayed = new int[n];
            int nd = 0;
            for (int i = 0; i < n; i++) {
                if (s[i] <= t && t < s[i] + p[i]) load += h[i];
                else if (s[i] + p[i] <= t && t < s[i] + p[i] + d[i]) delayed[nd++] = h[i];
            }
            if (load + topSum(Arrays.copyOf(delayed, nd), r) > c) return false;
        }
        return true;
    }

    private static int topSum(int[] values, int q) {
        int[] v = values.clone();
        Arrays.sort(v);
        int sum = 0;
        for (int k = 0; k < Math.min(q, v.length); k++) sum += v[v.length - 1 - k];
        return sum;
    }

    private static int[][] ruleFixpoint(int[] est0, int[] lst0, int[] p, int[] d, int[] h, int c, int r) {
        return ruleFixpoint(est0, lst0, p, d, h, c, r, false);
    }

    private static int[][] ruleFixpoint(int[] est0, int[] lst0, int[] p, int[] d, int[] h, int c, int r, boolean ownPart) {
        int[] est = est0.clone(), lst = lst0.clone();
        while (true) {
            int[][] next = ruleOnePass(est, lst, p, d, h, c, r, ownPart);
            if (next == null) return null;
            if (Arrays.equals(next[0], est) && Arrays.equals(next[1], lst)) return next;
            est = next[0];
            lst = next[1];
        }
    }

    /**
     * One application of the robust timetabling rule: a start value s of task i is forbidden by
     * a time t outside the own compulsory region [lst_i, dect_i) if t is in [s, s+p_i) and the
     * regular overload holds, or t is in [s+p_i, s+p_i+d_i) and the delayed overload holds.
     */
    private static int[][] ruleOnePass(int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r) {
        return ruleOnePass(est, lst, p, d, h, c, r, false);
    }

    /**
     * With ownPart, a time t of the own delayed compulsory part [max(lst_i, ect_i), dect_i) also forbids
     * the starts s with s + p_i > t (nominal phase at t) when P(t) + top_r(D(t) \ {i}) + h_i > C.
     */
    private static int[][] ruleOnePass(int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r, boolean ownPart) {
        int n = est.length;
        int horizon = 60;
        int[] regular = new int[horizon], topR = new int[horizon], topR1 = new int[horizon];
        for (int t = 0; t < horizon; t++) {
            int[] delayed = new int[n];
            int nd = 0;
            for (int j = 0; j < n; j++) {
                int ect = est[j] + p[j];
                if (lst[j] <= t && t < ect) regular[t] += h[j];
                if (Math.max(lst[j], ect) <= t && t < ect + d[j]) delayed[nd++] = h[j];
            }
            int[] dl = Arrays.copyOf(delayed, nd);
            topR[t] = topSum(dl, r);
            topR1[t] = topSum(dl, r - 1);
            if (regular[t] + topR[t] > c) return null;
        }
        int[] newEst = est.clone(), newLst = lst.clone();
        for (int i = 0; i < n; i++) {
            if (est[i] == lst[i]) continue;
            int first = Integer.MAX_VALUE, last = Integer.MIN_VALUE;
            for (int s = est[i]; s <= lst[i]; s++) {
                boolean forbidden = false;
                for (int t = s; t < s + p[i] + d[i] && !forbidden; t++) {
                    if (lst[i] <= t && t < est[i] + p[i] + d[i]) {
                        if (ownPart && Math.max(lst[i], est[i] + p[i]) <= t && t < s + p[i]) {
                            forbidden = regular[t] + topWithout(est, lst, p, d, h, r, t, i) + h[i] > c;
                        }
                        continue;
                    }
                    if (t < s + p[i]) forbidden = regular[t] + topR[t] + h[i] > c;
                    else forbidden = regular[t] + topR1[t] + h[i] > c;
                }
                if (!forbidden) {
                    first = Math.min(first, s);
                    last = Math.max(last, s);
                }
            }
            if (first > last) return null;
            newEst[i] = first;
            newLst[i] = last;
        }
        return new int[][]{newEst, newLst};
    }

    /** Sum of the r largest heights of the delayed compulsory parts covering t, without activity i. */
    private static int topWithout(int[] est, int[] lst, int[] p, int[] d, int[] h, int r, int t, int i) {
        int[] delayed = new int[est.length];
        int nd = 0;
        for (int j = 0; j < est.length; j++) {
            int ect = est[j] + p[j];
            if (j != i && Math.max(lst[j], ect) <= t && t < ect + d[j]) delayed[nd++] = h[j];
        }
        return topSum(Arrays.copyOf(delayed, nd), r);
    }

    private static int[][] propagate(int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r) {
        CPSolver cp = CPFactory.makeSolver();
        CPIntervalVar[] intervals = buildIntervals(cp, p, 100);
        try {
            for (int i = 0; i < est.length; i++) {
                intervals[i].setStartMin(est[i]);
                intervals[i].setStartMax(lst[i]);
            }
            cp.post(new FlexCumulative(intervals, h, d, c, r));
        } catch (InconsistencyException e) {
            return null;
        }
        int[][] res = new int[2][est.length];
        for (int i = 0; i < est.length; i++) {
            res[0][i] = intervals[i].startMin();
            res[1][i] = intervals[i].startMax();
        }
        return res;
    }

    private static int[][] propagateWith(int mode, int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r) {
        CPSolver cp = CPFactory.makeSolver();
        CPIntervalVar[] intervals = buildIntervals(cp, p, 100);
        try {
            for (int i = 0; i < est.length; i++) {
                intervals[i].setStartMin(est[i]);
                intervals[i].setStartMax(lst[i]);
            }
            cp.post(mode == 2 ? new FlexCumulative2(intervals, h, d, c, r) : new FlexCumulative(intervals, h, d, c, r));
        } catch (InconsistencyException e) {
            return null;
        }
        int[][] res = new int[2][est.length];
        for (int i = 0; i < est.length; i++) {
            res[0][i] = intervals[i].startMin();
            res[1][i] = intervals[i].startMax();
        }
        return res;
    }

    private static int[][] propagateSweep(int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r) {
        CPSolver cp = CPFactory.makeSolver();
        CPIntervalVar[] intervals = buildIntervals(cp, p, 100);
        try {
            for (int i = 0; i < est.length; i++) {
                intervals[i].setStartMin(est[i]);
                intervals[i].setStartMax(lst[i]);
            }
            cp.post(new RobustSweepMin(intervals, h, d, c, r));
            cp.post(new RobustSweepMax(intervals, h, d, c, r));
        } catch (InconsistencyException e) {
            return null;
        }
        int[][] res = new int[2][est.length];
        for (int i = 0; i < est.length; i++) {
            res[0][i] = intervals[i].startMin();
            res[1][i] = intervals[i].startMax();
        }
        return res;
    }

    private static CPIntervalVar[] buildIntervals(CPSolver cp, int[] processingTimes, int horizon) {
        CPIntervalVar[] intervals = new CPIntervalVar[processingTimes.length];
        for (int i = 0; i < processingTimes.length; i++) {
            intervals[i] = CPFactory.makeIntervalVar(cp);
            intervals[i].setLength(processingTimes[i]);
            intervals[i].setEndMax(horizon);
            intervals[i].setPresent();
        }
        return intervals;
    }
}
