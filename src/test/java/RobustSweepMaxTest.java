import org.example.maxicp.FlexCumulative;
import org.example.maxicp.RobustSweepMax;
import org.example.maxicp.RobustSweepMin;
import org.junit.jupiter.api.Test;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.util.exception.InconsistencyException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

/**
 * Unit tests for the {@link RobustSweepMax} propagator.
 */
public class RobustSweepMaxTest {

    @Test
    public void testConsistencyOnRegularProfile() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(2);
        intervals[1].setLength(5);
        intervals[1].setPresent();
        intervals[1].setEndMax(8);

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testBasicLctFiltering() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(10);
        intervals[0].setLength(5);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setEndMax(15);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        cp.post(cst);
        assertEquals(10, intervals[1].endMax());
    }

    @Test
    public void testFilteringWithDelayedPart() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(10);
        intervals[0].setLength(2);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[1].setEndMax(12);

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 3};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        cp.post(cst);
        assertEquals(7, intervals[1].endMax()); // delay phase [e, e + 3) must end by 10: exact bound
    }

    @Test
    public void testBackwardInconsistenceDetectionDueToRegularTasks() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;

        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(2);
        intervals[1].setStartMax(2);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testBackwardInconsistenceDetectionWithHighHeightRegularTask() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 2;
        int n = 1;
        int r = 1;

        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        int[] heights = new int[] {3};
        int[] dp = new int[] {0};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testBackwardConsistentRegularTasksWithoutOverlap() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;

        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(5);
        intervals[1].setStartMax(5);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        RobustSweepMax cst = new RobustSweepMax(intervals, heights, dp, c, r);
        cp.post(cst);
        assertEquals(10, intervals[1].endMax());
    }

    @Test
    public void testSweepMaxAloneOnTwoTaskState() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 4;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[2];

        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setPresent();
        intervals[0].setLength(5);
        intervals[0].setStartMin(2);
        intervals[0].setStartMax(9);
        intervals[0].setEndMax(14);

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setPresent();
        intervals[1].setLength(3);
        intervals[1].setStartMin(3);
        intervals[1].setStartMax(10);
        intervals[1].setEndMax(13);

        int[] heights = new int[]{4, 1};
        int[] dp = new int[]{4, 2};
        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));

        assertEquals(14, intervals[0].endMax());
        assertEquals(9, intervals[1].endMax());
    }



    @Test
    public void testSweepMaxDelayPhaseUnitTasks() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[2];

        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setPresent();
        intervals[0].setLength(1);
        intervals[0].setStart(1);

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setPresent();
        intervals[1].setLength(1);
        intervals[1].setStartMin(0);
        intervals[1].setEndMax(3);

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{1, 0};
        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));

        assertEquals(2, intervals[0].endMax());
        assertEquals(1, intervals[1].endMax());
    }

    @Test
    public void testSweepMaxExactBoundWithLargeDelays() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 8;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[2];

        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setPresent();
        intervals[0].setLength(7);
        intervals[0].setStartMin(5);
        intervals[0].setEndMax(18);

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setPresent();
        intervals[1].setLength(7);
        intervals[1].setStartMin(0);
        intervals[1].setEndMax(21);

        int[] heights = new int[]{5, 6};
        int[] dp = new int[]{3, 4};
        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));

        assertEquals(18, intervals[0].endMax());
        assertEquals(7, intervals[1].endMax()); // exact bound (enumeration)
    }

    @Test
    public void testSweepMaxBasicCase() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(10);
        intervals[0].setLength(5);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setEndMax(15);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));
        assertEquals(10, intervals[1].endMax());
    }

    @Test
    public void testSweepMaxWithDelay() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(10);
        intervals[0].setLength(2);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[1].setEndMax(12);

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 3};

        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));
        assertEquals(7, intervals[1].endMax()); // delay phase [e, e + 3) must end by 10: exact bound
    }

    @Test
    public void testSweepPairMatchesProfileOnTwoTaskState() {
        // RobustSweepMax alone filters only the completions. With RobustSweepMin, Sweep reaches the bounds of Profile.
        CPSolver cp = CPFactory.makeSolver();
        int c = 4;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[2];

        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setPresent();
        intervals[0].setLength(5);
        intervals[0].setStartMin(2);
        intervals[0].setStartMax(9);
        intervals[0].setEndMax(14);

        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setPresent();
        intervals[1].setLength(3);
        intervals[1].setStartMin(3);
        intervals[1].setStartMax(10);
        intervals[1].setEndMax(13);

        int[] heights = new int[]{4, 1};
        int[] dp = new int[]{4, 2};

        cp.post(new RobustSweepMax(intervals, heights, dp, c, r));

        // Verify RobustSweepMax filtering
        int sweepMaxEnd0 = intervals[0].endMax();
        int sweepMaxEnd1 = intervals[1].endMax();

        // Now test with FlexCumulative on fresh intervals with same setup
        CPSolver cp2 = CPFactory.makeSolver();
        CPIntervalVar[] intervals2 = new CPIntervalVar[2];

        intervals2[0] = CPFactory.makeIntervalVar(cp2);
        intervals2[0].setPresent();
        intervals2[0].setLength(5);
        intervals2[0].setStartMin(2);
        intervals2[0].setStartMax(9);
        intervals2[0].setEndMax(14);

        intervals2[1] = CPFactory.makeIntervalVar(cp2);
        intervals2[1].setPresent();
        intervals2[1].setLength(3);
        intervals2[1].setStartMin(3);
        intervals2[1].setStartMax(10);
        intervals2[1].setEndMax(13);

        cp2.post(new FlexCumulative(intervals2, heights, dp, c, r));

        int flexEnd0 = intervals2[0].endMax();
        int flexEnd1 = intervals2[1].endMax();

        // RobustSweepMax alone reaches 9 for task 1. Profile, which also filters the starts, reaches the exact bound 7.
        assertEquals(sweepMaxEnd0, flexEnd0);
        assertEquals(9, sweepMaxEnd1);
        assertEquals(7, flexEnd1);

        // The pair reaches the same bounds as Profile.
        cp.post(new RobustSweepMin(intervals, heights, dp, c, r));
        for (int i = 0; i < 2; i++) {
            assertEquals(intervals2[i].startMin(), intervals[i].startMin());
            assertEquals(intervals2[i].endMax(), intervals[i].endMax());
        }
    }
}
