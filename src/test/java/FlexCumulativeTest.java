import org.example.maxicp.FlexCumulative;
import org.example.maxicp.RobustSweepMax;
import org.junit.jupiter.api.Test;
import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.util.exception.InconsistencyException;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

/**
 * Unit tests for the {@link org.example.maxicp.FlexCumulative} propagator.
 */
public class FlexCumulativeTest {
    @Test
    public void testConsistencyOnRegularProfile() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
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

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }


    @Test
    public void testConsistencyOnDelayedProfile() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(2);
        intervals[1].setLength(3);
        intervals[1].setPresent();
        intervals[1].setEndMax(8);

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{2, 2};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }
    @Test
    public void testConsistencyOnRegularDelayedProfile() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(5);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[1].setEndMax(8);

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{2, 2};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testBasicEstFiltering() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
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
        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 0};
        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(5, intervals[1].startMin());
    }
    @Test
    public void testBasicLctFiltering() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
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
        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 0};
        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(10, intervals[1].endMax());
    }

    @Test
    public void testShrinkEstLctFiltering() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 6;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(3);
        intervals[0].setLength(1);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStart(5);
        intervals[1].setLength(1);
        intervals[1].setPresent();
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStart(8);
        intervals[2].setLength(1);
        intervals[2].setPresent();
        intervals[3] = CPFactory.makeIntervalVar(cp);
        intervals[3].setStart(10);
        intervals[3].setLength(1);
        intervals[3].setPresent();
        intervals[4] = CPFactory.makeIntervalVar(cp);
        intervals[4].setStartMin(3);
        intervals[4].setLength(2);
        intervals[4].setPresent();
        intervals[5] = CPFactory.makeIntervalVar(cp);
        intervals[5].setEndMax(11);
        intervals[5].setLength(2);
        intervals[5].setPresent();
        int[] heights = new int[]{1, 1, 1, 1, 1, 1};
        int[] dp = new int[]{0, 0, 0, 0, 0, 0};
        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(6, intervals[4].startMin());
        assertEquals(8, intervals[5].endMax());
    }


    @Test
    public void testFilteringEstFromDelayedFixedPart() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 3;
        int n = 3;
        int r = 2;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStartMin(0);
        intervals[0].setLength(3);
        intervals[0].setEndMax(6);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(3);
        intervals[1].setEndMax(6);
        intervals[1].setPresent();
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(2);
        intervals[2].setLength(2);
        intervals[2].setPresent();
        intervals[2].setEndMax(10);

        int[] heights = new int[]{1, 1, 2};
        int[] dp = new int[]{2, 2, 2};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(5, intervals[2].startMin());
    }

    @Test
    public void testFilteringEstFromDelayedFixedPart1() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 2;
        int n = 3;
        int r = 2;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStartMin(0);
        intervals[0].setLength(3);
        intervals[0].setEndMax(6);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setLength(3);
        intervals[1].setEndMax(6);
        intervals[1].setPresent();
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(1);
        intervals[2].setLength(2);
        intervals[2].setPresent();
        intervals[2].setEndMax(10);

        int[] heights = new int[]{1, 1, 2};
        int[] dp = new int[]{2, 2, 2};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(5, intervals[2].startMin());
    }


    @Test
    public void testFiltering1() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 2;
        int n = 3;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(5);
        intervals[0].setLength(1);
        intervals[0].setPresent();
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStart(7);
        intervals[1].setLength(2);
        intervals[1].setPresent();
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(5);
        intervals[2].setStartMax(9);
        intervals[2].setLength(2);
        intervals[2].setPresent();
        intervals[2].setEndMin(6);
        intervals[2].setEndMax(9);

        int[] heights = new int[]{1, 1, 1};
        int[] dp = new int[]{2, 2, 5};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
    }

    @Test
    public void testFiltering2() {
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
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


        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 3};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        assertEquals(6, intervals[1].startMin());
    }

    @Test
    public void testInconsistenceDetectionDueToRegularTasks() {
        // Test 1: Two regular tasks with fixed parts that fully overlap
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: fixed part [0, 5)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);      // EST = 0
        intervals[0].setLength(5);     // Duration = 5
        intervals[0].setPresent();     // LST = 0, ECT = 5

        // Task 2: fixed part [2, 7) that overlaps task 1
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(2);   // EST = 2
        intervals[1].setStartMax(2);   // LST = 2 (forces a fixed part)
        intervals[1].setLength(5);     // Duration = 5
        intervals[1].setPresent();     // ECT = 7

        int[] heights = new int[]{1, 1};  // Each task uses 1 capacity unit
        int[] dp = new int[]{0, 0};       // No delay

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must throw InconsistencyException because 1 + 1 > 1 on [2, 5)
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testInconsistenceDetectionWithThreeRegularTasks() {
        // Test: Three overlapping regular tasks
        CPSolver cp = CPFactory.makeSolver();
        int C = 2;
        int n = 3;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: [0, 3)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(3);
        intervals[0].setPresent();

        // Task 2: [1, 4)
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(1);
        intervals[1].setStartMax(1);   // LST = 1
        intervals[1].setLength(3);
        intervals[1].setPresent();

        // Task 3: [2, 5) - This task causes inconsistency
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(2);
        intervals[2].setStartMax(2);   // LST = 2
        intervals[2].setLength(3);
        intervals[2].setPresent();

        int[] heights = new int[]{1, 1, 1};  // Each task uses 1 capacity unit
        int[] dp = new int[]{0, 0, 0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must throw InconsistencyException because [2, 3): 1+1+1 > 2
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testInconsistenceDetectionWithHighHeightRegularTask() {
        // Test: Single regular task with height > capacity
        CPSolver cp = CPFactory.makeSolver();
        int C = 2;
        int n = 1;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        int[] heights = new int[]{3};  // Height 3 > capacity 2
        int[] dp = new int[]{0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testConsistentRegularTasksWithoutOverlap() {
        // Test: Two regular non-overlapping tasks - should be consistent
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: [0, 5)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        // Task 2: [5, 10)
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(5);
        intervals[1].setStartMax(5);   // LST = 5
        intervals[1].setLength(5);
        intervals[1].setPresent();

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must not throw an exception because there is no overlap
        cp.post(cst);
        assertEquals(5, intervals[1].startMin());
    }

    @Test
    public void testInconsistenceDetectionMixedRegularAndDelayedTasks() {
        // Test: Mix of regular and delayed tasks causing inconsistency
        CPSolver cp = CPFactory.makeSolver();
        int C = 2;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: regular task [0, 5)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(5);
        intervals[0].setPresent();

        // Task 2: delayed task - fixed part [5, 5), delayed part [5, 8)
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(5);
        intervals[1].setStartMax(5);   // LST = 5
        intervals[1].setLength(1);     // Minimum duration
        intervals[1].setPresent();

        int[] heights = new int[]{2, 2};
        int[] dp = new int[]{0, 2};     // Second task has delay 2

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must not cause inconsistency here because there is no real overlap
        cp.post(cst);
    }

    @Test
    public void testInconsistenceWithPartiallyFixedTasks() {
        // Test: Tasks with partially overlapping fixed parts
        CPSolver cp = CPFactory.makeSolver();
        int C = 1;
        int n = 2;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: fixed part [2, 8)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStartMin(2);
        intervals[0].setStartMax(2);   // LST = 2
        intervals[0].setLength(6);
        intervals[0].setPresent();

        // Task 2: fixed part [5, 11)
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(5);
        intervals[1].setStartMax(5);   // LST = 5
        intervals[1].setLength(6);
        intervals[1].setPresent();

        int[] heights = new int[]{1, 1};
        int[] dp = new int[]{0, 0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must throw exception because [5, 8): 1 + 1 > 1
        assertThrowsExactly(InconsistencyException.class, () -> cp.post(cst));
    }

    @Test
    public void testNoInconsistenceWithLargeCapacity() {
        // Test: Sufficient capacity for all regular tasks
        CPSolver cp = CPFactory.makeSolver();
        int C = 10;  // Large capacity
        int n = 3;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1: [0, 3)
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStart(0);
        intervals[0].setLength(3);
        intervals[0].setPresent();

        // Task 2: [1, 4)
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(1);
        intervals[1].setStartMax(1);
        intervals[1].setLength(3);
        intervals[1].setPresent();

        // Task 3: [2, 5)
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(2);
        intervals[2].setStartMax(2);
        intervals[2].setLength(3);
        intervals[2].setPresent();

        int[] heights = new int[]{2, 2, 2};  // Each task uses 2 capacity units
        int[] dp = new int[]{0, 0, 0};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        // Must not throw exception because 2 + 2 + 2 = 6 <= 10
        cp.post(cst);
    }

    @Test
    public void testBoundFileteringOfPaper() {
        // Test: Tasks with partially overlapping fixed parts
        CPSolver cp = CPFactory.makeSolver();
        int C = 10;
        int n = 3;
        int r = 1;
        CPIntervalVar[] intervals = new CPIntervalVar[n];

        // Task 1:
        intervals[0] = CPFactory.makeIntervalVar(cp);
        intervals[0].setStartMin(0);
        intervals[0].setEndMax(9);
        intervals[0].setLength(6);
        intervals[0].setPresent();

        // Task 2:
        intervals[1] = CPFactory.makeIntervalVar(cp);
        intervals[1].setStartMin(0);
        intervals[1].setEndMax(11);
        intervals[1].setLength(3);
        intervals[1].setPresent();

        // Task 3:
        intervals[2] = CPFactory.makeIntervalVar(cp);
        intervals[2].setStartMin(2);
        intervals[2].setEndMax(12);
        intervals[2].setLength(3);
        intervals[2].setPresent();

        int[] heights = new int[]{6, 5, 5};
        int[] dp = new int[]{2, 6, 2};

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, C, r);
        cp.post(cst);
        // At the fixpoint the bounds are exact (checked by enumerating all robust schedules);
        // a single pass gives endMax 8 for task 1, as in the running example of the paper.
        assertEquals(8, intervals[1].startMin());
        assertEquals(8, intervals[2].startMin());
        assertEquals(6, intervals[0].endMax());
    }

    @Test
    public void testDivergenceInstanceR1MatchesSweepStrength() {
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

        FlexCumulative cst = new FlexCumulative(intervals, heights, dp, c, r);
        cp.post(cst);


        assertEquals(8, intervals[0].startMin());
        assertEquals(3, intervals[1].startMin());
        assertEquals(14, intervals[0].endMax());
        // Delay-phase filtering: exact bound (RobustSweepMax only reaches 9)
        assertEquals(7, intervals[1].endMax());
    }


    @Test
    public void testDivergenceSweepProfil() {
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
        cp.post(new FlexCumulative(intervals, heights, dp, c, r));

        assertEquals(2, intervals[0].endMax());
        assertEquals(1, intervals[1].endMax());
    }

    @Test
    public void testDivergenceSweepProfil1() {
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
        cp.post(new FlexCumulative(intervals, heights, dp, c, r));

        assertEquals(18, intervals[0].endMax());
        // Delay-phase filtering: exact bound (RobustSweepMax only reaches 11)
        assertEquals(7, intervals[1].endMax());

        assertEquals(11, intervals[0].startMin());
        assertEquals(0, intervals[1].startMin());
    }

}
