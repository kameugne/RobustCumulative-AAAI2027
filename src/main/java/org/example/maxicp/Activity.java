package org.example.maxicp;

import org.maxicp.cp.engine.core.CPIntervalVar;

/**
 * Represents one activity handled by robust cumulative propagators.
 *
 * <p>This wrapper stores the MaxiCP interval variable together with activity parameters
 * used by robust filtering: resource height and maximum delay.
 */
public class Activity {
    private final int id;
    private final CPIntervalVar interval;
    private final int height;
    private final int delay;

    // Timeline anchors computed during profile construction.
    private Timepoint estTimepoint;
    private Timepoint lctDelayedTimepoint;

    /**
     * Creates one propagated activity wrapper.
     *
     * @param id internal activity index
     * @param interval underlying interval variable
     * @param height resource consumption
     * @param delay maximum delay
     */
    public Activity(int id, CPIntervalVar interval, int height, int delay) {
        this.id = id;
        this.interval = interval;
        this.height = height;
        this.delay = delay;
    }

    public int getId() { return id; }

    public CPIntervalVar getInterval() {
        return interval;
    }

    public boolean isUnscheduled() { return interval.endMin() < interval.endMax(); }

    public int getHeight() { return height; }


    public boolean hasFixedPart() { return interval.startMax() < interval.endMin(); }

    public boolean hasOnlyDelayedFixedPart() { return !this.hasFixedPart() && interval.startMax() < interval.endMin() + delay; }

    public int getEst() { return interval.startMin(); }

    public int getLct() { return interval.endMax(); }
    public int getDLct() { return interval.endMax() + delay; }
    public int getEct() { return interval.endMin(); }
    public int getDEct() { return interval.endMin() + delay; }

    public int getLst() { return interval.startMax(); }

    public int getP() { return interval.lengthMin(); }
    public int getDP() { return delay; }

    public int getH() { return height; }

    public Timepoint getEstTimepoint() {
        return estTimepoint;
    }

    public void setEstTimepoint(Timepoint estTimepoint) {
        this.estTimepoint = estTimepoint;
    }

    public Timepoint getLctDelayedTimepoint() {
        return lctDelayedTimepoint;
    }

    public void setLctDelayedTimepoint(Timepoint lctDelayedTimepoint) {
        this.lctDelayedTimepoint = lctDelayedTimepoint;
    }

    @Override
    public String toString() { return "(" + this.id + " " + this.interval + " " + this.height + " " + this.delay + ")"; }
}
