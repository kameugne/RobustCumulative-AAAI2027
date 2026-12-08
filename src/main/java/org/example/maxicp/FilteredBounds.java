package org.example.maxicp;

import java.util.Arrays;

/**
 * Immutable-style container for filtered activity bounds.
 *
 * <p>{@code est} stores filtered earliest start times and {@code lct} stores
 * filtered latest completion times returned by a propagation pass.
 */
public class FilteredBounds {
    /** Filtered earliest start candidates by activity index. */
    public final int[] est;
    /** Filtered latest completion candidates by activity index. */
    public final int[] lct;

    /**
     * Builds a pair of filtered bounds for start minima and end maxima.
     *
     * @param est filtered start-min candidates per activity
     * @param lct filtered end-max candidates per activity
     */
    public FilteredBounds(int[] est, int[] lct) {
        this.est = Arrays.copyOf(est, est.length);
        this.lct = Arrays.copyOf(lct, lct.length);
    }
    @Override
    public String toString() { return  "(" + Arrays.toString(est) + " , " + Arrays.toString(lct) + ")";}
}
