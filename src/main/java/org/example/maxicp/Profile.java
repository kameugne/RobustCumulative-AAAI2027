package org.example.maxicp;

/**
 * Linked-list container for timeline {@link Timepoint} nodes.
 *
 * <p>This lightweight structure is used by robust cumulative propagators to
 * build and traverse a discrete profile over event dates.
 */
public class Profile {
    public Timepoint first;

    /**
     * Creates an empty timeline profile.
     */
    public Profile()
    {
        first = null;
    }

    /**
     * Inserts a timepoint at the head of the linked timeline.
     *
     * @param tp timepoint to insert
     */
    public void add(Timepoint tp)
    {
        if(first == null)
        {
            first = tp;
        }
        else
        {
            tp.next = first;
            first.previous = tp;
            first= tp;
        }
    }
}