import org.example.maxicp.FlexCumulative;
import org.example.maxicp.RobustSweepMax;
import org.example.maxicp.RobustSweepMin;
import org.junit.jupiter.api.Test;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;

import org.maxicp.util.exception.InconsistencyException;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

/**
 * Sweep (RobustSweepMin and RobustSweepMax) and Profile (FlexCumulative) on small states. The pair reaches
 * the same bounds as Profile. A single Sweep direction filters only one bound, so it can be weaker.
 */
public class SweepVsProfileTest {

    @Test
    public void testRcuspPartialStateSweepAndProfileBothAdjust() {
        int c = 1;
        int r = 1;
        int[] p = new int[]{1, 1};
        int[] d = new int[]{1, 0};
        int[] h = new int[]{1, 1};
        int horizon = 3;

        CPSolver sweepCp = CPFactory.makeSolver();
        CPIntervalVar[] sweepIntervals = buildIntervals(sweepCp, p, horizon);
        sweepIntervals[0].setStartMin(1);
        sweepIntervals[0].setStartMax(1);
        sweepCp.post(new RobustSweepMin(sweepIntervals, h, d, c, r));
        sweepCp.post(new RobustSweepMax(sweepIntervals, h, d, c, r));

        CPSolver profileCp = CPFactory.makeSolver();
        CPIntervalVar[] profileIntervals = buildIntervals(profileCp, p, horizon);
        profileIntervals[0].setStartMin(1);
        profileIntervals[0].setStartMax(1);
        profileCp.post(new FlexCumulative(profileIntervals, h, d, c, r));

        assertEquals(1, sweepIntervals[1].endMax(), "Sweep should adjust task 1 endMax on this state");
        assertEquals(1, profileIntervals[1].endMax(), "Profile should adjust task 1 endMax on this state");
    }

    @Test
    public void testRcuspDiscussionExampleLargeDelaysPartialState() {
        int c = 8;
        int r = 1;
        int[] p = new int[]{7, 7};
        int[] d = new int[]{3, 4};
        int[] h = new int[]{5, 6};
        int horizon = 21;

        CPSolver sweepCp = CPFactory.makeSolver();
        CPIntervalVar[] sweepIntervals = buildIntervals(sweepCp, p, horizon);
        sweepIntervals[0].setStartMin(5);
        sweepIntervals[0].setStartMax(11);
        sweepCp.post(new RobustSweepMin(sweepIntervals, h, d, c, r));
        sweepCp.post(new RobustSweepMax(sweepIntervals, h, d, c, r));

        CPSolver profileCp = CPFactory.makeSolver();
        CPIntervalVar[] profileIntervals = buildIntervals(profileCp, p, horizon);
        profileIntervals[0].setStartMin(5);
        profileIntervals[0].setStartMax(11);
        profileCp.post(new FlexCumulative(profileIntervals, h, d, c, r));

        assertEquals(11, sweepIntervals[0].startMin(), "Sweep should adjust task 0 startMin on this state");
        assertEquals(7, sweepIntervals[1].endMax(), "Sweep should reach the exact task 1 endMax on this state");
        assertEquals(11, profileIntervals[0].startMin(), "Profile should adjust task 0 startMin on this state");
        assertEquals(7, profileIntervals[1].endMax(), "Profile should reach the exact task 1 endMax on this state");
    }

    /**
     * Regular compulsory part and delayed load: C=1, r=1, n=2.
     *   T0: p=1, h=1, d=1, start in [1,4]
     *   T1: p=3, h=1, d=0, endMax=5 (start in [0,2])
     *
     * T1 has a regular fixed part [2,3). After SweepMin pushes T0.startMin to 3,
     * T0 gains a delayed fixed part in [4,5) (height 1 = capacity).
     * At t=4: regularLoad=0, delayedLoad=1 (T0), h_T1=1 → total=2 > C=1 → endMax(T1)=4.
     * Both propagators reach this bound.
     */
    @Test
    public void testRcuspFixedPartWithDelayedLoad() {
        int c = 1, r = 1;
        int[] p = {1, 3};
        int[] h = {1, 1};
        int[] d = {1, 0};
        int horizon = 11;

        // --- Sweep ---
        CPSolver sweepCp = CPFactory.makeSolver();
        CPIntervalVar[] sw = buildIntervals(sweepCp, p, horizon);
        sw[0].setStartMin(1); sw[0].setStartMax(4);
        sw[1].setEndMax(5);
        sweepCp.post(new RobustSweepMin(sw, h, d, c, r));
        sweepCp.post(new RobustSweepMax(sw, h, d, c, r));

        // --- Profile ---
        CPSolver profCp = CPFactory.makeSolver();
        CPIntervalVar[] pr = buildIntervals(profCp, p, horizon);
        pr[0].setStartMin(1); pr[0].setStartMax(4);
        pr[1].setEndMax(5);
        profCp.post(new FlexCumulative(pr, h, d, c, r));

        // Both should push T0.startMin to 3 (T1 fixed part [2,3) blocks T0)
        assertEquals(3, sw[0].startMin(), "Sweep: T0 startMin should be 3");
        assertEquals(3, pr[0].startMin(), "Profile: T0 startMin should be 3");

        // After T0.startMin=3, T0's delayed fixed part [4,5) + T1 height=1 > C=1 at t=4
        // → T1.endMax must be reduced to 4
        assertEquals(4, sw[1].endMax(), "Sweep: T1 endMax should be 4 (delayed load from T0 at t=4)");
        assertEquals(4, pr[1].endMax(), "Profile: T1 endMax should be 4");
    }

    /** RobustSweepMin alone filters only the starts. Profile filters both bounds, so it tightens est_0 further. */
    @Test
    public void testRcuspSweepMinAloneAndProfileOnSmallState() {
        int c = 4;
        int r = 1;
        int[] p = new int[]{5, 3};
        int[] h = new int[]{4, 1};
        int[] d = new int[]{4, 2};
        int horizon = 20;

        CPSolver sweepCp = CPFactory.makeSolver();
        CPIntervalVar[] sweepIntervals = buildIntervals(sweepCp, p, horizon);
        sweepIntervals[0].setStartMin(2);
        sweepIntervals[0].setStartMax(9);
        sweepIntervals[0].setEndMax(14);
        sweepIntervals[1].setStartMin(3);
        sweepIntervals[1].setStartMax(10);
        sweepIntervals[1].setEndMax(13);
        sweepCp.post(new RobustSweepMin(sweepIntervals, h, d, c, r));

        CPSolver profileCp = CPFactory.makeSolver();
        CPIntervalVar[] profileIntervals = buildIntervals(profileCp, p, horizon);
        profileIntervals[0].setStartMin(2);
        profileIntervals[0].setStartMax(9);
        profileIntervals[0].setEndMax(14);
        profileIntervals[1].setStartMin(3);
        profileIntervals[1].setStartMax(10);
        profileIntervals[1].setEndMax(13);
        profileCp.post(new FlexCumulative(profileIntervals, h, d, c, r));

        assertEquals(2, sweepIntervals[0].startMin(), "SweepMin leaves task 0 startMin unchanged");
        assertEquals(8, profileIntervals[0].startMin(), "Profile tightens task 0 startMin");
        assertEquals(3, sweepIntervals[1].startMin(), "SweepMin leaves task 1 startMin unchanged");
        assertEquals(3, profileIntervals[1].startMin(), "Profile keeps task 1 startMin");
    }

    /** RobustSweepMax alone filters only the completions. Profile filters both bounds, so it tightens est_0 too. */
    @Test
    public void testRcuspSweepMaxAloneAndProfileOnSmallState() {
        int c = 8;
        int r = 1;
        int[] p = new int[]{7, 7};
        int[] h = new int[]{5, 6};
        int[] d = new int[]{3, 4};
        int horizon = 21;

        CPSolver sweepCp = CPFactory.makeSolver();
        CPIntervalVar[] sweepIntervals = buildIntervals(sweepCp, p, horizon);
        sweepIntervals[0].setStartMin(5);
        sweepIntervals[0].setEndMax(18);
        sweepIntervals[1].setStartMin(0);
        sweepIntervals[1].setEndMax(21);
        sweepCp.post(new RobustSweepMax(sweepIntervals, h, d, c, r));

        CPSolver profileCp = CPFactory.makeSolver();
        CPIntervalVar[] profileIntervals = buildIntervals(profileCp, p, horizon);
        profileIntervals[0].setStartMin(5);
        profileIntervals[0].setEndMax(18);
        profileIntervals[1].setStartMin(0);
        profileIntervals[1].setEndMax(21);
        profileCp.post(new FlexCumulative(profileIntervals, h, d, c, r));

        assertEquals(5, sweepIntervals[0].startMin(), "SweepMax leaves task 0 startMin unchanged");
        assertEquals(11, profileIntervals[0].startMin(), "Profile tightens task 0 startMin");
        assertEquals(7, sweepIntervals[1].endMax(), "SweepMax reaches the exact task 1 endMax");
        assertEquals(7, profileIntervals[1].endMax(), "Profile reaches the same task 1 endMax");
    }

    @Test
    public void testRcuspSweepPairAndProfileDetectInfeasibility() {
        int c = 6;
        int r = 1;
        int[] p = new int[]{2, 1, 3};
        int[] h = new int[]{1, 6, 3};
        int[] d = new int[]{4, 4, 3};
        int horizon = 20;

        CPSolver pairCp = CPFactory.makeSolver();
        CPIntervalVar[] pairIntervals = buildIntervals(pairCp, p, horizon);
        pairIntervals[0].setStart(5);
        pairIntervals[1].setStartMin(8);
        pairIntervals[1].setStartMax(13);
        pairIntervals[1].setEndMax(17);
        pairIntervals[2].setStartMin(9);
        pairIntervals[2].setStartMax(13);
        pairIntervals[2].setEndMax(18);
        // This state has no robust schedule (checked by enumeration): both propagators detect it.
        assertThrowsExactly(InconsistencyException.class, () -> {
            pairCp.post(new RobustSweepMax(pairIntervals, h, d, c, r));
            pairCp.post(new RobustSweepMin(pairIntervals, h, d, c, r));
        });

        CPSolver profileCp = CPFactory.makeSolver();
        CPIntervalVar[] profileIntervals = buildIntervals(profileCp, p, horizon);
        profileIntervals[0].setStart(5);
        profileIntervals[1].setStartMin(8);
        profileIntervals[1].setStartMax(13);
        profileIntervals[1].setEndMax(17);
        profileIntervals[2].setStartMin(9);
        profileIntervals[2].setStartMax(13);
        profileIntervals[2].setEndMax(18);
        assertThrowsExactly(InconsistencyException.class,
                () -> profileCp.post(new FlexCumulative(profileIntervals, h, d, c, r)));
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
