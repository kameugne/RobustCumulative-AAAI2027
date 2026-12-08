package org.example.maxicp;

import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.search.Searches;

import java.util.function.Supplier;

/**
 * Static search heuristic that branches on activities in declaration order.
 *
 * <p>At each branch, the first non-fixed activity is selected. The left branch assigns
 * its start to the current minimum, and the right branch increases its start minimum.
 */
public class StaticOrderGreedySearch implements Supplier<Runnable[]> {
    private final CPIntervalVar[] intervals;

    /**
     * Creates the branching heuristic.
     *
     * @param intervals interval variables in static branching order
     */
    public StaticOrderGreedySearch(CPIntervalVar[] intervals) {
        this.intervals = intervals;
    }

    @Override
    public Runnable[] get() {
        CPIntervalVar interval = null;
        for (int i = 0; i < intervals.length; i++) {
            if (!intervals[i].isFixed()) {
                interval = intervals[i];
                break;
            }
        }
        if (interval == null) {
            return Searches.EMPTY;
        } else {
            CPIntervalVar selected = interval;
            int v = interval.startMin();
            Runnable left = () -> {
                selected.setStart(v);
                selected.getSolver().fixPoint();
            };
            Runnable right = () -> {
                selected.setStartMin(v + 1);
                selected.getSolver().fixPoint();
            };
            return Searches.branch(left, right);
        }
    }
}
