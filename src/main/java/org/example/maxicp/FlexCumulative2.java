package org.example.maxicp;

import org.maxicp.cp.engine.core.AbstractCPConstraint;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.util.exception.InconsistencyException;

import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * Global propagator for the robust cumulative constraint, strengthened version of {@link FlexCumulative}.
 *
 * <p>In addition to the filtering of {@link FlexCumulative}, the end-max of an activity i is filtered with
 * the timepoints of its own K-compulsory part [max(lst, ect), ect + delay), as in the robust sweep of
 * Derrien (2015, function hauteurOk). At such a time t, every completion e > t puts i in its nominal
 * phase at t and every completion e <= t in its delay phase. If the regular rule holds without the
 * contribution of i, i.e. P(t) + top_r(D(t) \ {i}) + h_i > C, then the completions e > t are forbidden
 * and lct_i <= t. (The delayed rule without i implies P(t) + top_r(D(t)) > C, which is already a failure
 * of the profile.) top_r(D(t) \ {i}) is obtained in O(1) from a fourth value stored at each timepoint,
 * the (r+1)-th largest delayed height.
 *
 * <p>Complexity of a propagation round: unchanged, O(n log n) for the profile and O(n^2) for the
 * filtering, since the extra test is O(1) on timepoints that the backward scan already visits.
 *
 * <p>This implementation builds a timeline profile from fixed and delayed parts, then performs
 * timetabling filtering on start minima and end maxima. Parameter {@code r} controls how many
 * simultaneous delayed activities are considered in the robust profile.
 */
public class FlexCumulative2 extends AbstractCPConstraint {
    private final CPIntervalVar[] intervals;
    private final int[] heights;
    private final int[] delayProcessingTime;
    private final int capacity;
    private final int r;
    private final int n;

    private Activity[] activities;
    private Event[] events;
    private Profile timeline;
    private int[] estCandidates;
    private int[] lctCandidates;
    private int nbEvents;

    /**
     * Builds the global robust cumulative propagator.
     *
     * @param intervals interval variables representing activities
     * @param heights resource usage of each activity
     * @param delayProcessingTime maximum delay of each activity
     * @param capacity cumulative resource capacity
     * @param r number of delayed activities considered in the robust profile
     */
    public FlexCumulative2(CPIntervalVar[] intervals, int[] heights, int[] delayProcessingTime, int capacity, int r) {
        super(intervals[0].getSolver());
        this.intervals = intervals;
        this.heights = heights;
        this.delayProcessingTime = delayProcessingTime;
        this.capacity = capacity;
        this.r = r;
        this.n = intervals.length;

        this.activities = new Activity[n];
        this.events = new Event[6 * n];
        this.timeline = new Profile();
        this.estCandidates = new int[n];
        this.lctCandidates = new int[n];
        this.nbEvents = 0;
    }

    /** Registers listeners and triggers an initial propagation. */
    public void post() {
        for (CPIntervalVar interval : this.intervals) {
            interval.propagateOnChange(this);
        }
        this.propagate();
    }

    /**
     * Returns the scheduling priority of this propagator.
     *
     * @return propagation priority level
     */
    public int priority() {
        return 1;
    }

    /** Runs one complete propagation round (profile build + bound filtering). */
    public void propagate() {
        rebuildActivities();
        initializeTimeline();

        FilteredBounds filtered = timetabling();
        applyFilteredBounds(filtered);
    }

    private void rebuildActivities() {
        for (int i = 0; i < n; i++) {
            activities[i] = new Activity(i, intervals[i], heights[i], delayProcessingTime[i]);
        }
    }

    private void applyFilteredBounds(FilteredBounds filtered) {
        for (int i = 0; i < n; i++) {
            if (filtered.est[i] > intervals[i].startMin()) {
                intervals[i].setStartMin(filtered.est[i]);
            }
            if (filtered.lct[i] < intervals[i].endMax()) {
                intervals[i].setEndMax(filtered.lct[i]);
            }
        }
    }

    private FilteredBounds timetabling() {
        initializeCandidates();

        for (int i = 0; i < n; i++) {
            if (!activities[i].isUnscheduled()) {
                continue;
            }
            filterEst(i);
            filterLct(i);
        }
        return new FilteredBounds(estCandidates, lctCandidates);
    }

    private void initializeCandidates() {
        for (int i = 0; i < n; i++) {
            estCandidates[i] = activities[i].getEst();
            lctCandidates[i] = activities[i].getLct();
        }
    }

    /**
     * Forward scan over the window [est*, est* + p + delay) of the current candidate est*.
     * A timepoint is in the regular zone if it lies in [est*, est* + p), in the delayed zone otherwise.
     * Both overloads forbid every start up to the timepoint, hence est* moves to the next timepoint.
     */
    private void filterEst(int taskId) {
        Activity activity = activities[taskId];
        int est = activity.getEst();

        Timepoint current = activity.getEstTimepoint();
        while (current.next != null && current.time < est + activity.getP() + activity.getDP()
                && est <= activity.getLst()) {
            if (!isInOwnCompulsoryRegion(activity, current.time)) {
                boolean overloaded = current.time < est + activity.getP()
                        ? isOverloadRegular(current, activity)
                        : isOverloadDelayed(current, activity);
                if (overloaded) {
                    est = current.next.time;
                }
            }
            current = current.next;
        }
        estCandidates[taskId] = est;
    }

    /**
     * Backward scan over the window [lct* - p, lct* + delay) of the current candidate lct*.
     * A regular overload at t forbids completions in (t, t + p], hence lct* = t; a delayed overload
     * forbids completions in (t - delay, t] (the delay phase must end by t), hence lct* = t - delay.
     */
    private void filterLct(int taskId) {
        Activity activity = activities[taskId];
        int lct = activity.getLct();

        Timepoint current = activity.getLctDelayedTimepoint().previous;
        while (current != null && current.next.time > lct - activity.getP()
                && lct - activity.getP() >= activity.getEst()) {
            if (!isInOwnCompulsoryRegion(activity, current.time)) {
                if (current.time < lct && isOverloadRegular(current, activity)) {
                    lct = current.time;
                }
                if (current.time >= lct && isOverloadDelayed(current, activity)) {
                    lct = current.time - activity.getDP();
                }
            } else if (isInOwnDelayedCompulsoryPart(activity, current.time)
                    && current.time < lct && isOverloadRegularWithoutSelf(current, activity)) {
                // Completions after t would put the activity in its nominal phase at t.
                lct = current.time;
            }
            current = current.previous;
        }
        lctCandidates[taskId] = lct;
    }

    /** Own K-compulsory part [max(lst, ect), dect), where the profile counts the activity as delayed. */
    private boolean isInOwnDelayedCompulsoryPart(Activity activity, int time) {
        return Math.max(activity.getLst(), activity.getEct()) <= time && time < activity.getDEct();
    }

    /**
     * Regular rule at a timepoint of the own K-compulsory part, without the contribution of the activity:
     * P + top_r(D \ {i}) + h_i > C. If i may be among the r largest (fewer than r delayed activities, or
     * h_i at least the smallest of them), top_r(D \ {i}) = P' - h_i + (r+1)-th largest height; otherwise
     * top_r(D \ {i}) = P'. With ties, both expressions coincide.
     */
    private boolean isOverloadRegularWithoutSelf(Timepoint timepoint, Activity activity) {
        int topWithoutSelf = timepoint.nbDelayedConsidered < r || activity.getH() >= timepoint.minDelayedHeight
                ? timepoint.delayedProfile - activity.getH() + timepoint.nextDelayedHeight
                : timepoint.delayedProfile;
        return activity.getH() + timepoint.regularProfile + topWithoutSelf > capacity;
    }

    /** The profile already contains the activity on [lst, dect): these timepoints are skipped. */
    private boolean isInOwnCompulsoryRegion(Activity activity, int time) {
        return activity.getLst() <= time && time < activity.getDEct();
    }

    private boolean isOverloadRegular(Timepoint timepoint, Activity activity) {
        return activity.getH() + timepoint.regularProfile + timepoint.delayedProfile > capacity;
    }

    private boolean isOverloadDelayed(Timepoint timepoint, Activity activity) {
        if (timepoint.nbDelayedConsidered < r) {
            return isOverloadRegular(timepoint, activity);
        }

        int minDelayedHeight = timepoint.minDelayedHeight;
        return activity.getH() > minDelayedHeight
                && activity.getH() - minDelayedHeight + timepoint.regularProfile + timepoint.delayedProfile > capacity;
    }

    private void initializeTimeline() {
        resetTimelineState();
        collectEvents();
        Arrays.sort(events, 0, nbEvents, Comparator.comparing(Event::getTime));
        buildTimeline();
        computeProfilesAndCheckFeasibility();
    }

    private void resetTimelineState() {
        timeline = new Profile();
        events = new Event[6 * n];
        nbEvents = 0;
    }

    private void collectEvents() {
        for (int i = 0; i < n; i++) {
            Activity activity = activities[i];
            addEvent(activity, EventType.START_MIN);
            addEvent(activity, EventType.END_D_MAX);
            addEvent(activity, EventType.START_MAX);
            if (activity.hasFixedPart()) {
                addEvent(activity, EventType.END_MIN);
                addEvent(activity, EventType.END_D_MIN);
            } else if (activity.hasOnlyDelayedFixedPart()) {
                addEvent(activity, EventType.START_MAX);
                addEvent(activity, EventType.END_D_MIN);
            }
        }
    }

    private void addEvent(Activity activity, EventType type) {
        events[nbEvents++] = new Event(activity, type);
    }

    private void buildTimeline() {
        if (nbEvents == 0) {
            return;
        }

        timeline.add(new Timepoint(events[0].getTime()));
        Timepoint cursor = timeline.first;

        for (int i = 0; i < nbEvents; i++) {
            Event event = events[i];
            cursor = moveCursorToTime(cursor, event.getTime());
            applyEvent(event, cursor);
        }
    }

    private Timepoint moveCursorToTime(Timepoint cursor, int time) {
        if (time > cursor.time) {
            cursor.insertAfter(new Timepoint(time));
            return cursor.next;
        }
        return cursor;
    }

    private void applyEvent(Event event, Timepoint timepoint) {
        Activity task = event.getTask();
        switch (event.getType()) {
            case START_MIN:
                task.setEstTimepoint(timepoint);
                break;
            case END_D_MAX:
                task.setLctDelayedTimepoint(timepoint);
                break;
            case START_MAX:
                if (task.hasFixedPart()) {
                    timepoint.increments += task.getH();
                } else if (task.hasOnlyDelayedFixedPart() && task.getLst() < task.getDEct()) {
                    timepoint.open.set(task.getId());
                }
                break;
            case END_MIN:
                if (task.hasFixedPart()) {
                    timepoint.increments -= task.getH();
                    timepoint.open.set(task.getId());
                }
                break;
            case END_D_MIN:
                timepoint.close.set(task.getId());
                break;
            default:
                throw new IllegalStateException("Unknown event type: " + event.getType());
        }
    }

    /**
     * Left-to-right sweep computing the regular profile and the top-r delayed profile.
     *
     * <p>The r largest active delayed activities are kept in a min-heap {@code top}, the other active
     * delayed activities in a max-heap {@code rest}. Each activity is inserted once and removed once
     * (lazy deletion), so the sweep performs O(n) heap operations, i.e. O(n log n) overall. Each
     * timepoint only stores the delayed load, the number of delayed activities considered and the
     * smallest height among them, which is all the filtering needs.
     */
    private void computeProfilesAndCheckFeasibility() {
        PriorityQueue<Activity> top = new PriorityQueue<>(Comparator.comparingInt(Activity::getH));
        PriorityQueue<Activity> rest = new PriorityQueue<>(Comparator.comparingInt(Activity::getH).reversed());
        boolean[] active = new boolean[n];
        boolean[] inTop = new boolean[n];
        int topSize = 0;
        int restSize = 0;
        int delayedProfile = 0;
        int regularProfile = 0;

        Timepoint cursor = timeline.first;
        while (cursor != null) {
            regularProfile += cursor.increments;
            cursor.regularProfile = regularProfile;

            // Opened before closed: an empty delayed part (delay 0) opens and closes at the same time.
            for (int i = cursor.open.nextSetBit(0); i >= 0; i = cursor.open.nextSetBit(i + 1)) {
                active[i] = true;
                inTop[i] = false;
                rest.offer(activities[i]);
                restSize++;
            }
            for (int i = cursor.close.nextSetBit(0); i >= 0; i = cursor.close.nextSetBit(i + 1)) {
                if (!active[i]) {
                    continue;
                }
                active[i] = false;
                if (inTop[i]) {
                    topSize--;
                    delayedProfile -= activities[i].getH();
                } else {
                    restSize--;
                }
            }

            discardInactive(top, active);
            discardInactive(rest, active);
            while (topSize < r && restSize > 0) {
                Activity moved = rest.poll();
                restSize--;
                top.offer(moved);
                inTop[moved.getId()] = true;
                topSize++;
                delayedProfile += moved.getH();
                discardInactive(rest, active);
            }
            while (restSize > 0 && topSize > 0 && rest.peek().getH() > top.peek().getH()) {
                Activity up = rest.poll();
                Activity down = top.poll();
                top.offer(up);
                rest.offer(down);
                inTop[up.getId()] = true;
                inTop[down.getId()] = false;
                delayedProfile += up.getH() - down.getH();
                discardInactive(top, active);
                discardInactive(rest, active);
            }

            cursor.delayedProfile = delayedProfile;
            cursor.nextDelayedHeight = restSize > 0 ? rest.peek().getH() : 0;
            cursor.nbDelayedConsidered = topSize;
            cursor.minDelayedHeight = topSize > 0 ? top.peek().getH() : 0;

            if (cursor.regularProfile + cursor.delayedProfile > capacity) {
                throw new InconsistencyException();
            }
            cursor = cursor.next;
        }
    }

    private static void discardInactive(PriorityQueue<Activity> heap, boolean[] active) {
        while (!heap.isEmpty() && !active[heap.peek().getId()]) {
            heap.poll();
        }
    }

    /**
     * Event kinds used to build the timeline profile.
     */
    public enum EventType {
        START_MIN,
        START_MAX,
        END_MIN,
        END_D_MIN,
        END_D_MAX
    }

    /**
     * Primitive timeline event associated with one activity.
     */
    public class Event {
        private final Activity task;
        private final EventType type;

        /**
         * Creates a timeline event tied to one activity and one event type.
         *
         * @param task activity associated with the event
         * @param type event kind
         */
        public Event(Activity task, EventType type) {
            this.task = task;
            this.type = type;
        }

        public int getTaskIdx() {
            return this.task.getId();
        }

        public Activity getTask() {
            return this.task;
        }

        public EventType getType() {
            return this.type;
        }

        public int getTime() {
            Activity tsk = this.getTask();
            switch (this.getType()) {
                case START_MIN:
                    return tsk.getEst();
                case START_MAX:
                    return tsk.getLst();
                case END_MIN:
                    return tsk.getEct();
                case END_D_MIN:
                    return tsk.getDEct();
                case END_D_MAX:
                    return tsk.getDLct();
                default:
                    return -1;
            }
        }


        public String toString() {
            return "(index : " + this.task.getId() + "  Time : " + this.getTime() + " Type : " + this.type + ")";
        }
    }
}
