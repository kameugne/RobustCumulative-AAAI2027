import org.example.maxicp.FlexCumulative;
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
 * Unit tests for the {@link RobustSweepMin} propagator.
 */
public class RobustSweepMinTest {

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

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testBasicEstFiltering() {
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
        intervals[1].setStartMin(0);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        cp.post(cst);
        System.out.println(Arrays.toString(intervals));
        assertEquals(5, intervals[1].startMin());
    }

    @Test
    public void testFilteringWithDelayedPart() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(4);
        intervals[0].setLength(2);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[1].setEndMax(1000);

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 3};

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        cp.post(cst);
        assertEquals(6, intervals[1].startMin());
    }

    @Test
    public void testForwardInconsistenceDetectionDueToRegularTasks() {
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

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testForwardInconsistenceDetectionWithHighHeightRegularTask() {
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

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testForwardConsistentRegularTasksWithoutOverlap() {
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

        RobustSweepMin cst = new RobustSweepMin(intervals, heights, dp, c, r);
        cp.post(cst);
        assertEquals(5, intervals[1].startMin());
    }

    @Test
    public void testDivergenceInstanceR1StartMinFilteringWithSweepPair() {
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

        cp.post(new RobustSweepMin(intervals, heights, dp, c, r));

        assertEquals(2, intervals[0].startMin());
        assertEquals(3, intervals[1].startMin());
    }

    @Test
    public void testFlexCumulativeVsSweepMinBasicCase() {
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
        intervals[1].setStartMin(0);
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 0};

        // RobustSweepMin should infer startMin for intervals[1]
        cp.post(new RobustSweepMin(intervals, heights, dp, c, r));
        assertEquals(5, intervals[1].startMin());
    }

    @Test
    public void testFlexCumulativeVsSweepMinWithDelay() {
        CPSolver cp = CPFactory.makeSolver();
        int c = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(4);
        intervals[0].setLength(2);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[1].setEndMax(1000);

        int[] heights = new int[] {1, 1};
        int[] dp = new int[] {0, 3};

        cp.post(new RobustSweepMin(intervals, heights, dp, c, r));
        assertEquals(6, intervals[1].startMin());
    }

    @Test
    public void testFlexCumulativeVsSweepMinDivergenceCase() {
        // Test case where FlexCumulative and RobustSweepMin may produce different filtering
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

        cp.post(new RobustSweepMin(intervals, heights, dp, c, r));

        // Verify RobustSweepMin filtering
        int sweepMinStart0 = intervals[0].startMin();
        int sweepMinStart1 = intervals[1].startMin();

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

        int flexStart0 = intervals2[0].startMin();
        int flexStart1 = intervals2[1].startMin();

        // Verify both propagators filter validly (may diverge intentionally)
        // RobustSweepMin bounds
        assertEquals(2, sweepMinStart0);
        assertEquals(3, sweepMinStart1);
        
        // FlexCumulative produces different bounds (valid divergence case)
        assertEquals(8, flexStart0);
        assertEquals(3, flexStart1);
    }
}
