package org.example.maxicp;

import java.util.TreeSet;

/**
 * Set L of activities whose delayed (K-)compulsory part covers the current sweep segment. L is the set
 * D(t) of the paper, and the heights of its members are the delayed loads that compete for the top r.
 *
 * <p>Generalises the structure L of the robust sweep of Derrien (PhD thesis, 2015, Section 5.2.4),
 * where only {@code max(L)} (and {@code max2(L)} to exclude the activity being filtered) is needed
 * for r = 1. For an arbitrary order r, the r largest heights are kept in {@code top}, the others in
 * {@code rest}, so that the sum of the q largest heights, q in {r, r-1}, possibly excluding one
 * activity, is obtained in O(1). Insertions and removals cost O(log n).
 */
final class TopRSet {
    private final int r;
    private final int[] heights;
    private final TreeSet<Integer> top;
    private final TreeSet<Integer> rest;
    private final boolean[] inTop;
    private final boolean[] inSet;
    private int sumTop;

    TopRSet(int r, int[] heights) {
        this.r = r;
        this.heights = heights;
        // Largest height first, ties broken by index.
        java.util.Comparator<Integer> byHeightDesc = (a, b) -> heights[a] != heights[b]
                ? Integer.compare(heights[b], heights[a]) : Integer.compare(a, b);
        this.top = new TreeSet<>(byHeightDesc);
        this.rest = new TreeSet<>(byHeightDesc);
        this.inTop = new boolean[heights.length];
        this.inSet = new boolean[heights.length];
        this.sumTop = 0;
    }

    boolean contains(int a) {
        return inSet[a];
    }

    void add(int a) {
        if (inSet[a]) {
            return;
        }
        inSet[a] = true;
        if (r <= 0) {
            rest.add(a);
            return;
        }
        top.add(a);
        inTop[a] = true;
        sumTop += heights[a];
        if (top.size() > r) {
            int smallest = top.pollLast();
            inTop[smallest] = false;
            sumTop -= heights[smallest];
            rest.add(smallest);
        }
    }

    void remove(int a) {
        if (!inSet[a]) {
            return;
        }
        inSet[a] = false;
        if (inTop[a]) {
            top.remove(a);
            inTop[a] = false;
            sumTop -= heights[a];
            if (!rest.isEmpty()) {
                int largest = rest.pollFirst();
                top.add(largest);
                inTop[largest] = true;
                sumTop += heights[largest];
            }
        } else {
            rest.remove(a);
        }
    }

    /** Sum of the r largest heights of L. */
    int topR() {
        return sumTop;
    }

    /** Sum of the r-1 largest heights of L. */
    int topRMinus1() {
        return top.size() == r && r > 0 ? sumTop - heights[top.last()] : sumTop;
    }

    /** Sum of the r largest heights of L \ {a}. */
    int topRExcluding(int a) {
        if (!inTop[a]) {
            return sumTop;
        }
        return sumTop - heights[a] + (rest.isEmpty() ? 0 : heights[rest.first()]);
    }

    /** Sum of the r-1 largest heights of L \ {a}. */
    int topRMinus1Excluding(int a) {
        if (!inTop[a]) {
            return topRMinus1();
        }
        return sumTop - heights[a];
    }

    /** Activities currently among the r largest of L (at most r of them). */
    Iterable<Integer> topMembers() {
        return top;
    }
}
