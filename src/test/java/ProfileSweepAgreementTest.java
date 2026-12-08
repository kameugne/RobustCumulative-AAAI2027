import org.example.maxicp.FlexCumulative;
import org.example.maxicp.RobustSweepMax;
import org.example.maxicp.RobustSweepMin;
import org.junit.jupiter.api.Test;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.util.exception.InconsistencyException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Item (ii) of "Experimental check of the proofs" in the supplementary material: on 14,000 random instances
 * (4,000 with delays up to 4 and 10,000 with delays up to 10), Profile and Sweep reach the same bounds and
 * detect the same failures at the fixpoint, and neither removes an r-robust schedule. The robust schedules
 * are enumerated exhaustively.
 */
public class ProfileSweepAgreementTest {

    /** Parameters of one family of random instances. */
    private record Family(long seed, int count, int maxTasks, int maxCapacity, int maxR,
                          int maxSlack, int maxDuration, int maxDelay, int horizon) {
    }

    @Test
    public void testShortDelays() {
        check(new Family(2027, 4000, 4, 4, 3, 4, 4, 4, 60));
    }

    @Test
    public void testLongDelays() {
        check(new Family(1, 10000, 5, 5, 3, 7, 2, 10, 120));
    }

    private static void check(Family f) {
        Random rnd = new Random(f.seed);
        int identical = 0, removedByProfile = 0, removedBySweep = 0;
        for (int it = 0; it < f.count; it++) {
            int n = 2 + rnd.nextInt(f.maxTasks - 1);
            int c = 1 + rnd.nextInt(f.maxCapacity);
            int r = 1 + rnd.nextInt(f.maxR);
            int[] est = new int[n], lst = new int[n], p = new int[n], d = new int[n], h = new int[n];
            for (int i = 0; i < n; i++) {
                est[i] = rnd.nextInt(8);
                lst[i] = est[i] + rnd.nextInt(f.maxSlack + 1);
                p[i] = 1 + rnd.nextInt(f.maxDuration);
                d[i] = rnd.nextInt(f.maxDelay + 1);
                h[i] = 1 + rnd.nextInt(c);
            }
            int[][] profile = propagate(true, est, lst, p, d, h, c, r);
            int[][] sweep = propagate(false, est, lst, p, d, h, c, r);
            int[][] exact = exactProjection(est, lst, p, d, h, c, r, f.horizon);
            if (sameBounds(profile, sweep)) identical++;
            if (!contains(profile, exact)) removedByProfile++;
            if (!contains(sweep, exact)) removedBySweep++;
        }
        assertEquals(f.count, identical, "instances where Profile and Sweep reach the same fixpoint");
        assertEquals(0, removedByProfile, "instances where Profile removes a robust schedule");
        assertEquals(0, removedBySweep, "instances where Sweep removes a robust schedule");
    }

    /** Start bounds at the fixpoint, or null on failure. */
    private static int[][] propagate(boolean profile, int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r) {
        CPSolver cp = CPFactory.makeSolver();
        CPIntervalVar[] iv = new CPIntervalVar[est.length];
        try {
            for (int i = 0; i < est.length; i++) {
                iv[i] = CPFactory.makeIntervalVar(cp);
                iv[i].setLength(p[i]);
                iv[i].setEndMax(200);
                iv[i].setPresent();
                iv[i].setStartMin(est[i]);
                iv[i].setStartMax(lst[i]);
            }
            if (profile) {
                cp.post(new FlexCumulative(iv, h, d, c, r));
            } else {
                cp.post(new RobustSweepMin(iv, h, d, c, r));
                cp.post(new RobustSweepMax(iv, h, d, c, r));
            }
        } catch (InconsistencyException e) {
            return null;
        }
        int[][] b = new int[2][est.length];
        for (int i = 0; i < est.length; i++) {
            b[0][i] = iv[i].startMin();
            b[1][i] = iv[i].startMax();
        }
        return b;
    }

    /** True if the schedule s satisfies Equation (2) of the paper for every delay scenario. */
    private static boolean robust(int[] s, int[] p, int[] d, int[] h, int c, int r, int horizon) {
        for (int t = 0; t < horizon; t++) {
            int load = 0;
            List<Integer> delayed = new ArrayList<>();
            for (int i = 0; i < s.length; i++) {
                if (s[i] <= t && t < s[i] + p[i]) load += h[i];
                else if (s[i] + p[i] <= t && t < s[i] + p[i] + d[i]) delayed.add(h[i]);
            }
            delayed.sort(Collections.reverseOrder());
            for (int k = 0; k < Math.min(r, delayed.size()); k++) load += delayed.get(k);
            if (load > c) return false;
        }
        return true;
    }

    /** Tightest start bounds containing every robust schedule, or null if there is none. */
    private static int[][] exactProjection(int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r, int horizon) {
        int n = est.length;
        int[] lo = new int[n], hi = new int[n];
        Arrays.fill(lo, Integer.MAX_VALUE);
        Arrays.fill(hi, -1);
        boolean[] any = {false};
        enumerate(0, new int[n], est, lst, p, d, h, c, r, horizon, lo, hi, any);
        return any[0] ? new int[][]{lo, hi} : null;
    }

    private static void enumerate(int k, int[] s, int[] est, int[] lst, int[] p, int[] d, int[] h, int c, int r,
                                  int horizon, int[] lo, int[] hi, boolean[] any) {
        if (k == s.length) {
            if (robust(s, p, d, h, c, r, horizon)) {
                any[0] = true;
                for (int i = 0; i < s.length; i++) {
                    lo[i] = Math.min(lo[i], s[i]);
                    hi[i] = Math.max(hi[i], s[i]);
                }
            }
            return;
        }
        for (int v = est[k]; v <= lst[k]; v++) {
            s[k] = v;
            enumerate(k + 1, s, est, lst, p, d, h, c, r, horizon, lo, hi, any);
        }
    }

    private static boolean sameBounds(int[][] a, int[][] b) {
        if (a == null || b == null) return a == b;
        return Arrays.equals(a[0], b[0]) && Arrays.equals(a[1], b[1]);
    }

    /** True if the bounds inner lie within the bounds outer (a failure contains nothing). */
    private static boolean contains(int[][] outer, int[][] inner) {
        if (inner == null) return true;
        if (outer == null) return false;
        for (int i = 0; i < outer[0].length; i++) {
            if (inner[0][i] < outer[0][i] || inner[1][i] > outer[1][i]) return false;
        }
        return true;
    }
}
