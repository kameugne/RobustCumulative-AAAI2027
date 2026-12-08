package org.example.maxicp;

import org.maxicp.cp.engine.constraints.IsLessOrEqual;
import org.maxicp.cp.engine.core.*;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Set;

import static org.maxicp.cp.CPFactory.*;

public class WeakDecomposition extends AbstractCPConstraint {
    private final CPIntervalVar[] intervals;
    private final int[] heights;
    private final int[] delayProcessingTime;
    private final int capacity;
    private final int r;
    private final int n;
    private Activity[] activities;
    private CPSolver cp;
    CPBoolVar[][] A;
    CPIntVar[][] B;
    CPIntVar[] starts;


    public WeakDecomposition(CPIntervalVar[] intervals, int[] heights, int[] delayProcessingTime, int capacity, int r) {
        super(intervals[0].getSolver());
        this.cp = intervals[0].getSolver();
        this.intervals = intervals;
        this.heights = heights;
        this.delayProcessingTime = delayProcessingTime;
        this.capacity = capacity;
        this.r = r;
        this.n = intervals.length;
        this.activities = new Activity[n];
        for (int i = 0; i < n; i++) {
            activities[i] = new Activity(i, intervals[i], heights[i], delayProcessingTime[i]);
        }
        Arrays.sort(activities, Comparator.comparing(Activity::getH).reversed());
        this.A = new CPBoolVar[n][n];
        this.B = new CPIntVar[n][n];
        this.starts = new CPIntVar[n];
        for (int i = 0; i < n; i++) {
            starts[i] = start(activities[i].getInterval());
            for (int j = 0; j < n; j++) {
                A[i][j] = makeBoolVar(cp);
                B[i][j] = makeIntVar(cp, Set.of(0, activities[i].getH()));
            }
        }
    }

    public void post() {
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                CPBoolVar mc1 = makeBoolVar(cp);
                CPBoolVar mc2 = makeBoolVar(cp);
                CPBoolVar mc3 = makeBoolVar(cp);

                cp.post(new IsLessOrEqual(mc1, sum(new CPIntVar[]{starts[i], minus(starts[j])}), -activities[i].getP()));
                cp.post(new IsLessOrEqual(mc2, sum(new CPIntVar[]{starts[j], minus(starts[i])}), activities[i].getP() + activities[i].getDP() - 1));
                cp.post(new IsLessOrEqual(mc3, minus(sum(new CPIntVar[]{mc1, mc2})), -2));
                cp.post(implies(mc3, A[i][j]));
                cp.post(implies(A[i][j], mc3));
            }
        }



        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                CPBoolVar mc1 = makeBoolVar(cp);
                CPBoolVar mc2 = makeBoolVar(cp);
                CPBoolVar mc3 = makeBoolVar(cp);
                CPBoolVar mc4 = makeBoolVar(cp);
                CPBoolVar mc5 = makeBoolVar(cp);
                CPBoolVar mc6 = makeBoolVar(cp);
                CPBoolVar mc7 = makeBoolVar(cp);

                cp.post(new IsLessOrEqual(mc1, sum(new CPIntVar[]{starts[i], minus(starts[j])}), 0));
                cp.post(new IsLessOrEqual(mc2, sum(new CPIntVar[]{starts[j], minus(starts[i])}), activities[i].getP() - 1));
                cp.post(new IsLessOrEqual(mc3, minus(sum(new CPIntVar[]{mc1, mc2})), -2));
                CPIntVar[] partialSum = new CPIntVar[i+1];
                for (int k = 0; k < partialSum.length; k++) {
                    partialSum[k] = A[k][j];
                }
                cp.post(new IsLessOrEqual(mc4, sum(partialSum), r));
                cp.post(new IsLessOrEqual(mc5, minus(sum(new CPIntVar[]{mc4, A[i][j]})), -2));
                cp.post(new IsLessOrEqual(mc6, minus(sum(new CPIntVar[]{mc5, mc3})), -1));
                cp.post(new IsLessOrEqual(mc7, minus(B[i][j]), -1));

                cp.post(implies(mc6, mc7));
                cp.post(implies(mc7, mc6));
            }
        }

        for (int j = 0; j < n; j++) {
            CPIntVar[] partialSum = new CPIntVar[n];
            for (int k = 0; k < partialSum.length; k++) {
                partialSum[k] = B[k][j];
            }
            cp.post(le(sum(partialSum), capacity));
        }

        for (int i = 0; i < n; i++) {
            cp.post(eq(A[i][i], 0));
            cp.post(eq(B[i][i], activities[i].getH()));
        }
    }


}
