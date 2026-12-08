package org.example.maxicp;

import java.util.BitSet;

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
    public BitSet open;
    public BitSet close;
    // Top-r delayed activities: number considered and smallest height among them.
    public int nbDelayedConsidered;
    public int minDelayedHeight;
    // (r+1)-th largest delayed height (0 if none), used by FlexCumulative2.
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
        open = new BitSet();
        close = new BitSet();
        nbDelayedConsidered = 0;
        minDelayedHeight = 0;
        nextDelayedHeight = 0;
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
