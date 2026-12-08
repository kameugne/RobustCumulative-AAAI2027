package org.example.maxicp;

/**
 * Node of the timeline used by robust timetabling.
 *
 * <p>Each node stores regular and delayed profile values together with the linked-list
 * structures needed to scan temporal events efficiently.
 */
public class Timepoint {
    // Linked-list pointers.
    public Timepoint next;
    public Timepoint previous;

    // Timestamp represented by this node.
    public int time;

    // Robust timetabling state at this timestamp.
    public int regularProfile;
    public int delayedProfile;
    public int increments;
    // Ids of the activities whose delayed compulsory part opens (resp. closes) at this timestamp.
    public int[] open;
    public int nbOpen;
    public int[] close;
    public int nbClose;
    // Top-r delayed activities: number considered and smallest height among them.
    public int nbDelayedConsidered;
    public int minDelayedHeight;
    // (r+1)-th largest delayed height (0 if none), used by FlexCumulative.
    public int nextDelayedHeight;

    /**
     * Creates a timeline node for a specific date.
     *
     * @param ptime timestamp represented by this node
     */
    public Timepoint(int ptime)
    {
        next = null;
        previous = null;
        time = ptime;
        regularProfile = 0;
        delayedProfile = 0;
        increments = 0;
        open = EMPTY;
        nbOpen = 0;
        close = EMPTY;
        nbClose = 0;
        nbDelayedConsidered = 0;
        minDelayedHeight = 0;
        nextDelayedHeight = 0;
    }

    private static final int[] EMPTY = new int[0];

    /** Records that the delayed compulsory part of activity {@code id} opens at this timestamp. */
    public void addOpen(int id) {
        if (nbOpen == open.length) {
            open = java.util.Arrays.copyOf(open, Math.max(2, 2 * nbOpen));
        }
        open[nbOpen++] = id;
    }

    /** Records that the delayed compulsory part of activity {@code id} closes at this timestamp. */
    public void addClose(int id) {
        if (nbClose == close.length) {
            close = java.util.Arrays.copyOf(close, Math.max(2, 2 * nbClose));
        }
        close[nbClose++] = id;
    }

    /**
     * Inserts {@code tp} immediately after this node in the linked timeline.
     *
     * @param tp node to insert
     */
    public void insertAfter(Timepoint tp)
    {
        tp.previous = this;
        tp.next = this.next;
        if(next != null)
        {
            next.previous = tp;
        }
        next = tp;
    }
    @Override
    public String toString() {
        Integer nextTime = this.next == null ? null : this.next.time;
        return "Timepoint : (t = " + this.time + ", next = " + nextTime + ")";
    }
}
