/*
 * MaxiCP is under MIT License
 * Copyright (c)  2024 UCLouvain
 */

package org.example.maxicp;

import org.maxicp.cp.engine.core.CPIntVar;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.cp.engine.core.CPVar;
import org.maxicp.search.Searches;
import org.maxicp.state.StateManager;
import org.maxicp.util.exception.InconsistencyException;

import java.util.*;
import java.util.function.Supplier;

/**
 * Generalized Failure-Directed Search (FDS) that handles both
 * {@link CPIntervalVar} and {@link CPIntVar} variables in a single search.
 * <p>
 * This extends the FDS idea (originally designed for interval variables in scheduling)
 * to also support integer variables. All variables can be passed at once, eliminating
 * the need for {@code Searches.and(...)} to combine separate searches.
 * <p>
 * The algorithm works with binary choices whose type depends on the variable:
 * <ul>
 *   <li><b>PRESENCE</b> (interval only): whether an optional interval is present or absent.</li>
 *   <li><b>START</b> (interval only): whether startOf(v) &le; t or startOf(v) &gt; t.</li>
 *   <li><b>LENGTH</b> (interval only): whether length(v) &le; l or length(v) &gt; l.</li>
 *   <li><b>INT_SPLIT</b> (integer only): whether x &le; mid or x &gt; mid (domain bisection).</li>
 * </ul>
 * <p>
 * Ratings are maintained per choice and updated with exponential decay as in
 * the original FDS paper. The choice with the lowest rating (most failure-prone)
 * is selected at each branching point.
 * <p>
 * Reference: Vilim, P., Laborie, P., Shaw, P. (2015).
 * Failure-directed Search for Constraint-based Scheduling.
 * CPAIOR 2015.
 *
 * @author MaxiCP
 */
public class GeneralizedFDS implements Supplier<Runnable[]> {

    // ------- Choice types -------

    /** Type of a binary choice. */
    private enum ChoiceType {
        /** Interval variable: present vs absent. */
        PRESENCE,
        /** Interval variable: start &le; splitValue vs start &gt; splitValue. */
        START,
        /** Interval variable: length &le; splitValue vs length &gt; splitValue. */
        LENGTH,
        /** Integer variable: x &le; splitValue vs x &gt; splitValue. */
        INT_SPLIT
    }

    /**
     * A binary choice that needs to be decided.
     * Each choice has a positive and negative branch with separate ratings.
     * <ul>
     *   <li>PRESENCE: positive = present, negative = absent</li>
     *   <li>START: positive = startOf(v) &le; splitValue, negative = startOf(v) &gt; splitValue</li>
     *   <li>LENGTH: positive = length(v) &le; splitValue, negative = length(v) &gt; splitValue</li>
     *   <li>INT_SPLIT: positive = x &le; splitValue, negative = x &gt; splitValue</li>
     * </ul>
     */
    private static final class Choice {
        final ChoiceType type;
        final int varIndex;
        final int splitValue; // used for START, LENGTH, and INT_SPLIT choices

        double ratingPos = 1.0; // rating for positive branch
        double ratingNeg = 1.0; // rating for negative branch

        Choice(ChoiceType type, int varIndex, int splitValue) {
            this.type = type;
            this.varIndex = varIndex;
            this.splitValue = splitValue;
        }

        /** Rating of the choice = sum of both branch ratings (lower is better). */
        double rating() {
            return ratingPos + ratingNeg;
        }

        /**
         * Check if this choice is resolved (already decided by propagation).
         */
        boolean isResolved(CPVar var) {
            if (var instanceof CPIntervalVar iv) {
                return switch (type) {
                    case PRESENCE -> iv.isPresent() || iv.isAbsent();
                    case START -> {
                        if (iv.isAbsent()) yield true;
                        if (iv.isPresent()) {
                            yield iv.startMax() <= splitValue || iv.startMin() > splitValue;
                        }
                        yield false;
                    }
                    case LENGTH -> {
                        if (iv.isAbsent()) yield true;
                        if (iv.isPresent()) {
                            yield iv.lengthMax() <= splitValue || iv.lengthMin() > splitValue;
                        }
                        yield false;
                    }
                    case INT_SPLIT -> throw new IllegalStateException("INT_SPLIT on interval var");
                };
            } else if (var instanceof CPIntVar intVar) {
                assert type == ChoiceType.INT_SPLIT;
                // resolved if the entire domain is on one side of the split
                return intVar.max() <= splitValue || intVar.min() > splitValue;
            }
            throw new IllegalStateException("Unknown variable type: " + var.getClass());
        }

        /**
         * Check if this choice is waiting (cannot be applied yet).
         * Start and length choices wait until the interval variable's presence is decided.
         * Integer variable choices are never waiting.
         */
        boolean isWaiting(CPVar var) {
            if (var instanceof CPIntervalVar iv) {
                return switch (type) {
                    case PRESENCE -> false;
                    case START, LENGTH -> iv.isOptional();
                    case INT_SPLIT -> throw new IllegalStateException("INT_SPLIT on interval var");
                };
            }
            // CPIntVar choices are never waiting
            return false;
        }

        /**
         * Apply the positive branch.
         */
        void applyPositive(CPVar var, CPSolver cp) {
            if (var instanceof CPIntervalVar iv) {
                switch (type) {
                    case PRESENCE -> iv.setPresent();
                    case START -> iv.setStartMax(splitValue);
                    case LENGTH -> iv.setLengthMax(splitValue);
                    case INT_SPLIT -> throw new IllegalStateException("INT_SPLIT on interval var");
                }
            } else if (var instanceof CPIntVar intVar) {
                assert type == ChoiceType.INT_SPLIT;
                intVar.removeAbove(splitValue);
            } else {
                throw new IllegalStateException("Unknown variable type: " + var.getClass());
            }
            cp.fixPoint();
        }

        /**
         * Apply the negative branch.
         */
        void applyNegative(CPVar var, CPSolver cp) {
            if (var instanceof CPIntervalVar iv) {
                switch (type) {
                    case PRESENCE -> iv.setAbsent();
                    case START -> iv.setStartMin(splitValue + 1);
                    case LENGTH -> iv.setLengthMin(splitValue + 1);
                    case INT_SPLIT -> throw new IllegalStateException("INT_SPLIT on interval var");
                }
            } else if (var instanceof CPIntVar intVar) {
                assert type == ChoiceType.INT_SPLIT;
                intVar.removeBelow(splitValue + 1);
            } else {
                throw new IllegalStateException("Unknown variable type: " + var.getClass());
            }
            cp.fixPoint();
        }

        @Override
        public String toString() {
            return switch (type) {
                case PRESENCE -> "Presence(var=" + varIndex + ")";
                case START -> "Start(var=" + varIndex + ",t=" + splitValue + ")";
                case LENGTH -> "Length(var=" + varIndex + ",l=" + splitValue + ")";
                case INT_SPLIT -> "IntSplit(var=" + varIndex + ",mid=" + splitValue + ")";
            };
        }
    }

    // ------- FDS fields -------

    private final CPVar[] vars;
    private final CPSolver cp;

    /** Decay factor for rating updates (typical values: 0.9 to 0.99). */
    private final double alpha;

    /** Average rating per depth level, used for normalization. */
    private final Map<Integer, double[]> avgRatingByDepth; // [0]=avg, [1]=count

    /** All choices generated for this search. */
    private final List<Choice> allChoices;

    /** State manager for depth tracking. */
    private final StateManager sm;
    private final int baseLevel;

    /**
     * Creates a Generalized Failure-Directed Search for the given variables.
     * Variables can be a mix of {@link CPIntervalVar} and {@link CPIntVar}.
     *
     * @param vars the variables to decide
     */
    public GeneralizedFDS(CPVar... vars) {
        this(0.95, vars);
    }

    /**
     * Creates a Generalized Failure-Directed Search for the given variables.
     * Variables can be a mix of {@link CPIntervalVar} and {@link CPIntVar}.
     *
     * @param alpha decay factor for rating updates (typical: 0.9 to 0.99)
     * @param vars  the variables to decide
     */
    public GeneralizedFDS(double alpha, CPVar... vars) {
        this.vars = vars;
        this.cp = getSolverFrom(vars[0]);
        this.sm = cp.getStateManager();
        this.alpha = alpha;
        this.baseLevel = sm.getLevel();
        this.avgRatingByDepth = new HashMap<>();
        this.allChoices = new ArrayList<>();

        generateInitialChoices();
    }

    /**
     * Extract the CPSolver from a CPVar (works for both CPIntVar and CPIntervalVar).
     */
    private static CPSolver getSolverFrom(CPVar var) {
        if (var instanceof CPIntervalVar iv) return iv.getSolver();
        if (var instanceof CPIntVar intVar) return intVar.getSolver();
        throw new IllegalArgumentException("Unknown variable type: " + var.getClass());
    }

    /**
     * Generate the initial set of choices.
     * <p>
     * For each {@link CPIntervalVar}, we generate:
     * <ul>
     *   <li>A presence choice if it is optional.</li>
     *   <li>Start time choices by binary splitting the current start domain.</li>
     *   <li>Length choices by binary splitting the current length domain (if not fixed).</li>
     * </ul>
     * For each {@link CPIntVar}, we generate:
     * <ul>
     *   <li>INT_SPLIT choices by binary splitting the current [min, max] domain.</li>
     * </ul>
     * We limit the number of choices to O(log(domainSize)) per variable.
     */
    private void generateInitialChoices() {
        for (int i = 0; i < vars.length; i++) {
            CPVar var = vars[i];
            if (var instanceof CPIntervalVar iv) {
                // Presence choice for optional variables
                if (iv.isOptional()) {
                    allChoices.add(new Choice(ChoiceType.PRESENCE, i, 0));
                }
                // Start time choices via binary splitting
                addBinarySplitChoices(ChoiceType.START, i, iv.startMin(), iv.startMax());
                // Length choices via binary splitting (if not fixed)
                if (iv.lengthMin() < iv.lengthMax()) {
                    addBinarySplitChoices(ChoiceType.LENGTH, i, iv.lengthMin(), iv.lengthMax());
                }
            } else if (var instanceof CPIntVar intVar) {
                // Integer domain splitting choices
                if (!intVar.isFixed()) {
                    addBinarySplitChoices(ChoiceType.INT_SPLIT, i, intVar.min(), intVar.max());
                }
            }
        }
    }

    /**
     * Maximum number of initial choices per variable per type.
     * Limits to O(log(domainSize)) levels of the binary splitting tree.
     * Additional choices are generated lazily via {@link #generateAdditionalChoices()}.
     */
    private static final int MAX_INITIAL_CHOICES_PER_VAR = 30;

    /**
     * Add binary split choices for the range [lo, hi] using BFS-order traversal.
     * Only the first few levels of the binary splitting tree are generated
     * (up to {@link #MAX_INITIAL_CHOICES_PER_VAR} choices), ensuring O(log(domainSize))
     * choices per variable. More choices are generated on demand when needed.
     */
    private void addBinarySplitChoices(ChoiceType type, int varIndex, int lo, int hi) {
        if (lo >= hi) return;
        int count = 0;
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{lo, hi});
        while (!queue.isEmpty() && count < MAX_INITIAL_CHOICES_PER_VAR) {
            int[] range = queue.poll();
            int l = range[0], h = range[1];
            if (l >= h) continue;
            int mid = l + (h - l) / 2;
            allChoices.add(new Choice(type, varIndex, mid));
            count++;
            queue.add(new int[]{l, mid});
            queue.add(new int[]{mid + 1, h});
        }
    }

    /**
     * Get current depth relative to the base level when FDS was created.
     */
    private int currentDepth() {
        return Math.max(0, sm.getLevel() - baseLevel);
    }

    /**
     * Get the average rating structure for a given depth.
     * Returns a double[2] where [0] = running average, [1] = count.
     */
    private double[] getAvgRating(int depth) {
        return avgRatingByDepth.computeIfAbsent(depth, k -> new double[]{1.0, 0.0});
    }

    /**
     * Compute the search space size estimate R for all variables.
     * R = product(domainSize_after / domainSize_before) over all variables.
     * Returns a value between 0 and 1.
     */
    private double computeSearchSpaceReduction(long[] domainSizesBefore) {
        double ratio = 1.0;
        for (int i = 0; i < vars.length; i++) {
            long before = domainSizesBefore[i];
            if (before > 0) {
                long after = domainSize(vars[i]);
                ratio *= (double) after / (double) before;
            }
        }
        return Math.min(ratio, 1.0);
    }

    /**
     * Estimate domain size for a variable.
     * Dispatches to the appropriate estimation depending on the variable type.
     */
    private long domainSize(CPVar var) {
        if (var instanceof CPIntervalVar iv) {
            if (iv.isAbsent()) return 1;
            long startRange = Math.max(1, (long) iv.startMax() - iv.startMin() + 1);
            long lengthRange = Math.max(1, (long) iv.lengthMax() - iv.lengthMin() + 1);
            if (iv.isOptional()) startRange++; // +1 for the absent possibility
            return startRange * lengthRange;
        } else if (var instanceof CPIntVar intVar) {
            return Math.max(1, intVar.size());
        }
        return 1;
    }

    /**
     * Snapshot domain sizes for all variables (before a branch).
     */
    private long[] snapshotDomainSizes() {
        long[] sizes = new long[vars.length];
        for (int i = 0; i < vars.length; i++) {
            sizes[i] = domainSize(vars[i]);
        }
        return sizes;
    }

    /**
     * Update the rating of a branch after exploring it.
     * Implements formulas (2) and (3) from the paper:
     * <pre>
     *   localRating = 0              if the branch fails immediately
     *                 1 + R          otherwise
     *   rating_+/- = alpha * rating_+/- + (1 - alpha) * localRating / avgRating[d]
     * </pre>
     *
     * @param choice     the choice whose branch was explored
     * @param isPositive true if the positive branch was explored
     * @param failed     true if the branch failed immediately
     * @param R          the search space reduction ratio (used if branch did not fail)
     */
    private void updateRating(Choice choice, boolean isPositive, boolean failed, double R) {
        double localRating = failed ? 0.0 : 1.0 + R;

        int d = currentDepth();
        double[] avg = getAvgRating(d);
        double avgVal = avg[0] > 0 ? avg[0] : 1.0;
        double normalizedRating = localRating / avgVal;

        // Update the branch rating with exponential decay
        if (isPositive) {
            choice.ratingPos = alpha * choice.ratingPos + (1.0 - alpha) * normalizedRating;
        } else {
            choice.ratingNeg = alpha * choice.ratingNeg + (1.0 - alpha) * normalizedRating;
        }

        // Update average rating for this depth (incremental mean)
        avg[1] += 1.0;
        avg[0] += (localRating - avg[0]) / avg[1];
    }

    /**
     * Check if all variables are fixed.
     */
    private boolean allFixed() {
        for (CPVar var : vars) {
            if (!var.isFixed()) return false;
        }
        return true;
    }

    /**
     * The FDS branching strategy, implementing the {@code Supplier<Runnable[]>} interface.
     * <p>
     * This method implements the core FDS algorithm from Algorithm 1 in the paper,
     * generalized to handle both interval and integer variables.
     * At each branching point:
     * <ol>
     *   <li>Select the applicable choice with the best (lowest) rating.</li>
     *   <li>Skip waiting and resolved choices.</li>
     *   <li>Return two branches: the better-rated branch first (heading into conflict).</li>
     * </ol>
     * If all initial choices are resolved but variables remain unfixed,
     * additional choices are generated dynamically.
     *
     * @return array of branching closures, or EMPTY if all variables are fixed
     */
    @Override
    public Runnable[] get() {
        if (allFixed()) {
            return Searches.EMPTY;
        }

        // Pick: find the best applicable choice (lowest rating)
        Choice bestChoice = null;
        double bestRating = Double.MAX_VALUE;

        for (Choice c : allChoices) {
            CPVar var = vars[c.varIndex];
            if (c.isWaiting(var) || c.isResolved(var)) {
                continue;
            }
            double r = c.rating();
            if (r < bestRating) {
                bestRating = r;
                bestChoice = c;
            }
        }

        if (bestChoice == null) {
            // No applicable choice found — generate more if needed
            if (!allFixed()) {
                int before = allChoices.size();
                generateAdditionalChoices();
                if (allChoices.size() > before) {
                    return get(); // retry with newly generated choices
                }
            }
            return Searches.EMPTY;
        }

        final Choice chosen = bestChoice;
        final CPVar var = vars[chosen.varIndex];

        // Determine which branch to explore first (better rating = lower value -> heads into conflict)
        boolean positiveFirst = chosen.ratingPos <= chosen.ratingNeg;

        if (positiveFirst) {
            return Searches.branch(
                    makeBranch(chosen, var, true),
                    makeBranch(chosen, var, false)
            );
        } else {
            return Searches.branch(
                    makeBranch(chosen, var, false),
                    makeBranch(chosen, var, true)
            );
        }
    }

    /**
     * Create a branching closure for one side of a choice.
     * The closure applies the branch, updates the rating, and re-throws any failure.
     *
     * @param choice     the choice to branch on
     * @param var        the variable for this choice
     * @param isPositive true for positive branch, false for negative
     * @return a Runnable that applies the branch
     */
    private Runnable makeBranch(Choice choice, CPVar var, boolean isPositive) {
        return () -> {
            long[] domBefore = snapshotDomainSizes();
            try {
                if (isPositive) {
                    choice.applyPositive(var, cp);
                } else {
                    choice.applyNegative(var, cp);
                }
            } catch (InconsistencyException e) {
                updateRating(choice, isPositive, true, 0);
                throw e;
            }
            double R = computeSearchSpaceReduction(domBefore);
            updateRating(choice, isPositive, false, R);
        };
    }

    /**
     * Generate additional choices for variables that are not yet fixed.
     * This is called when all initial choices are resolved but some variables remain unfixed
     * (as described in Section 6.1 of the paper).
     */
    private void generateAdditionalChoices() {
        for (int i = 0; i < vars.length; i++) {
            CPVar var = vars[i];
            if (var.isFixed()) continue;

            if (var instanceof CPIntervalVar iv) {
                if (iv.isAbsent()) continue;

                // Presence choice for still-optional variables
                if (iv.isOptional()) {
                    allChoices.add(new Choice(ChoiceType.PRESENCE, i, 0));
                    continue; // presence must be decided first
                }

                // Start time choices for the remaining start domain
                if (iv.startMin() < iv.startMax()) {
                    int mid = iv.startMin() + (iv.startMax() - iv.startMin()) / 2;
                    allChoices.add(new Choice(ChoiceType.START, i, mid));
                }

                // Length choices for the remaining length domain
                if (iv.lengthMin() < iv.lengthMax()) {
                    int mid = iv.lengthMin() + (iv.lengthMax() - iv.lengthMin()) / 2;
                    allChoices.add(new Choice(ChoiceType.LENGTH, i, mid));
                }
            } else if (var instanceof CPIntVar intVar) {
                // Integer domain splitting for the remaining domain
                if (intVar.min() < intVar.max()) {
                    int mid = intVar.min() + (intVar.max() - intVar.min()) / 2;
                    allChoices.add(new Choice(ChoiceType.INT_SPLIT, i, mid));
                }
            }
        }
    }
}

