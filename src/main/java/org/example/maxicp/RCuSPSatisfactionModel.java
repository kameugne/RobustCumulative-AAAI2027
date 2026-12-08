package org.example.maxicp;

import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.modeling.algebra.integer.IntExpression;
import org.maxicp.search.DFSearch;
import org.maxicp.search.SearchStatistics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

import static org.maxicp.cp.CPFactory.makeIntervalVar;
import static org.maxicp.modeling.Factory.*;

/**
 * Satisfaction model used to compare propagators on an RCuSP instance.
 *
 * <p>Depending on {@code propagator}, the model posts:
 * <ul>
 *     <li>{@code 0}: sweep-based propagators ({@link RobustSweepMin} and {@link RobustSweepMax})</li>
 *     <li>{@code 1}: profile-based propagator ({@link FlexCumulative})</li>
 * </ul>
 */
public class RCuSPSatisfactionModel {
    private static final double DEFAULT_TIMEOUT_SECONDS = Double.POSITIVE_INFINITY;
    final RCuSPInstance data;
    final int factor;
    // Multiplies the delays only (the durations are multiplied by factor); equals factor by default.
    final int delayFactor;
    // Sub-directory of results/ receiving the JSON files.
    final String outputSubdir;
    final int r;
    public int makespan;
    public final int[] solution;
    public final double elapsedTime;
    public final int failures;
    public final double timeout;
    public final boolean feasibleSolution;
    public final boolean optimalProven;
    public final String status;
    public final String errorMessage;
    private static final int SWEEP = 0;
    private static final int PROFILE = 1;
    private static final int WeakDecomp = 2;
    private String prop;
    private int propagator;

    /**
     * Creates and solves a satisfaction model for one RCuSP instance.
     *
     * @param data parsed instance data
     * @param propagator propagator selector (0: sweep min/max, 1: weak decomposition, 2: profile)
     * @param r robustness order (number of delayed tasks considered)
     */
    public RCuSPSatisfactionModel(RCuSPInstance data, int factor, int propagator, int r) {
        this(data, factor, propagator, r, DEFAULT_TIMEOUT_SECONDS);
    }

    /**
     * Creates and solves a satisfaction model for one RCuSP instance.
     *
     * @param data parsed instance data
     * @param propagator propagator selector (0: sweep min/max, 1: weak decomposition, 2: profile)
     * @param r robustness order (number of delayed tasks considered)
     * @param timeout time limit in seconds (must be strictly positive, use {@link Double#POSITIVE_INFINITY} for no limit)
     */
    public RCuSPSatisfactionModel(RCuSPInstance data, int factor, int propagator, int r, double timeout) {
        this(data, factor, factor, propagator, r, timeout, "RCuSP");
    }

    /**
     * Same as {@link #RCuSPSatisfactionModel(RCuSPInstance, int, int, int, double)}, with durations
     * multiplied by {@code factor} and delays by {@code delayFactor}, and JSON files written to
     * results/{@code outputSubdir}.
     */
    public RCuSPSatisfactionModel(RCuSPInstance data, int factor, int delayFactor, int propagator, int r,
                                  double timeout, String outputSubdir) {
        if (Double.isNaN(timeout) || timeout <= 0.0) {
            throw new IllegalArgumentException("timeout must be strictly positive");
        }
        this.data = data;
        this.factor = factor;
        this.delayFactor = delayFactor;
        this.outputSubdir = outputSubdir;
        this.timeout = timeout;
        this.r = r;
        this.propagator = propagator;
        this.solution = new int[data.numberOfTasks];
        double elapsed = 0.0;
        int failureCount = 0;
        boolean hasFeasibleSolution = false;
        boolean isOptimalProven = false;
        String runStatus = "error";
        String runErrorMessage = null;

        try {
            CPSolver cp = CPFactory.makeSolver();
            CPIntervalVar[] intervals = new CPIntervalVar[data.numberOfTasks];
            for (int i = 0; i < data.numberOfTasks; i++) {
                CPIntervalVar interval = makeIntervalVar(cp);
                interval.setLength(factor * data.processingTimes[i]);
                interval.setPresent();
                intervals[i] = interval;
            }

            switch (propagator) {
                case SWEEP:
                    cp.post(new RobustSweepMax(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                    cp.post(new RobustSweepMin(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                    this.prop = "Sweep";
                    break;
                case PROFILE:
                    cp.post(new FlexCumulative2(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                    this.prop = "Profile";
                    break;
                case WeakDecomp:
                    cp.post(new WeakDecomposition(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                    this.prop = "WeakDecomp";
                    break;
                default:
                    throw new IllegalArgumentException("Unknown propagator: " + propagator + " (expected 0, 1, or 2)");
            }

            IntExpression totalSpanTime = max(Arrays.stream(intervals).map(task -> endOr(task, 0)).toArray(IntExpression[]::new));
            DFSearch dfs = CPFactory.makeDfs(cp, new StaticOrderGreedySearch(intervals));

            dfs.onSolution(() -> {
                makespan = totalSpanTime.min();
                for (int i = 0; i < data.numberOfTasks; i++) {
                    solution[i] = intervals[i].startMin();
                }
            });

            long begin = System.currentTimeMillis();
            SearchStatistics stats = dfs.solve(s -> (System.currentTimeMillis() - begin) / 1000.0 > timeout || s.numberOfSolutions() >= 1);
            elapsed = (System.currentTimeMillis() - begin) / 1000.0;
            failureCount = stats.numberOfFailures();
            hasFeasibleSolution = stats.numberOfSolutions() > 0;
            isOptimalProven = stats.isCompleted();

            if (hasFeasibleSolution) {
                runStatus = isOptimalProven ? "optimal" : "feasible";
            } else if (elapsed >= this.timeout) {
                runStatus = "timeout";
            } else {
                runStatus = "infeasible";
            }
        } catch (OutOfMemoryError oom) {
            runStatus = "heap-space";
            runErrorMessage = toErrorMessage(oom);
            if (this.prop == null) this.prop = fallbackPropagatorName(propagator);
            System.gc();
        } catch (RuntimeException e) {
            runStatus = "error";
            runErrorMessage = toErrorMessage(e);
            if (this.prop == null) this.prop = fallbackPropagatorName(propagator);
        } catch (Error e) {
            runStatus = "error";
            runErrorMessage = toErrorMessage(e);
            if (this.prop == null) this.prop = fallbackPropagatorName(propagator);
        } catch (Exception e) {
            runStatus = "error";
            runErrorMessage = toErrorMessage(e);
            if (this.prop == null) this.prop = fallbackPropagatorName(propagator);
        }

        this.elapsedTime = elapsed;
        this.failures = failureCount;
        this.feasibleSolution = hasFeasibleSolution;
        this.optimalProven = isOptimalProven;
        this.status = runStatus;
        this.errorMessage = runErrorMessage;

        writeResultJson();
        System.out.println(data.name + " | " + makespan + " | " + elapsedTime + " | " + failures + " | " + r + " | " + prop + " | " + Arrays.toString(solution));
    }

    private int[] factorDelayTimes() {
        int[] factorDelayTimes = new int[data.numberOfTasks];
        for (int i = 0; i < data.numberOfTasks; i++) {
            factorDelayTimes[i] = delayFactor * data.delayTimes[i];
        }
        return factorDelayTimes;
    }

    /**
     * Serializes one run outcome to the canonical JSON output format.
     */
    private void writeResultJson() {
        try {
            Path outputDir = Paths.get("results", outputSubdir);
            Files.createDirectories(outputDir);

            String instanceFileName = Paths.get(data.name).getFileName().toString();
            String jsonFileName = toJsonFileName(instanceFileName, prop, r, factor, delayFactor);
            Path outputFile = outputDir.resolve(jsonFileName);

            String objectiveValue = feasibleSolution ? Integer.toString(makespan) : "null";
            String json = "{\n"
                    + "  \"instance\": \"" + escapeJson(data.name) + "\",\n"
                    + "  \"propagator\": \"" + escapeJson(prop) + "\",\n"
                    + "  \"order\": " + r + ",\n"
                    + "  \"factor\": " + factor + ",\n"
                    + "  \"delay_factor\": " + delayFactor + ",\n"
                    + "  \"timeout\": " + timeout + ",\n"
                    + "  \"status\": \"" + escapeJson(status) + "\",\n"
                    + "  \"objective\": " + objectiveValue + ",\n"
                    + "  \"optimal_proven\": " + optimalProven + ",\n"
                    + "  \"feasible_solution\": " + feasibleSolution + ",\n"
                    + "  \"time_seconds\": " + elapsedTime + ",\n"
                    + "  \"failures\": " + failures + ",\n"
                    + "  \"start_time_of_task\": " + toJsonIntArray(solution) + ",\n"
                    + "  \"error_message\": " + (errorMessage == null ? "null" : "\"" + escapeJson(errorMessage) + "\"") + "\n"
                    + "}\n";

            Files.writeString(outputFile, json);
        } catch (OutOfMemoryError oom) {
            System.err.println("Failed to write JSON result file: Java heap space");
            System.gc();
        } catch (IOException ioException) {
            System.err.println("Failed to write JSON result file: " + ioException.getMessage());
        }
    }

    private static String toJsonFileName(String instanceFileName, String propagatorName, int r, int factor, int delayFactor) {
        int dot = instanceFileName.lastIndexOf('.');
        String stem = dot > 0 ? instanceFileName.substring(0, dot) : instanceFileName;
        String delaySuffix = delayFactor == factor ? "" : "_df" + delayFactor;
        return stem + "__" + normalizePropagatorName(propagatorName) + "_" + r  + "_" + factor + delaySuffix + ".json";
    }

    private static String fallbackPropagatorName(int propagator) {
        return propagator == SWEEP ? "Sweep" : (propagator == PROFILE ? "Profile" : (propagator == WeakDecomp ? "WeakDecomp" : "Unknown"));
    }

    private static String toErrorMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) {
            return throwable.getClass().getSimpleName();
        }
        return throwable.getClass().getSimpleName() + ": " + message;
    }

    private static String normalizePropagatorName(String propagatorName) {
        if (propagatorName == null || propagatorName.isBlank()) {
            return "unknown";
        }
        return propagatorName
                .toLowerCase()
                .replace(" ", "-")
                .replace("_", "-");
    }

    private static String toJsonIntArray(int[] values) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(values[i]);
        }
        sb.append(']');
        return sb.toString();
    }

    private static String escapeJson(String text) {
        if (text == null) {
            return "";
        }
        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * Command-line entry point.
     *
     * @param args [instancePath] [factor] [propagator] [r] [timeoutSeconds] [delayFactor] [outputSubdir]
     * @throws Exception if instance loading fails
     */
    public static void main(String[] args) {
        try {
            if (args.length < 1) {
                throw new IllegalStateException("No instance provided in parameters");
            }
            final String filename = args[0];
            int factor = args.length > 1 ? Integer.parseInt(args[1]) : 1;
            int propagator = args.length > 2 ? Integer.parseInt(args[2]) : SWEEP;
            int r = args.length > 3 ? Integer.parseInt(args[3]) : 1;
            double timeout = args.length > 4 ? Double.parseDouble(args[4]) : DEFAULT_TIMEOUT_SECONDS;
            int delayFactor = args.length > 5 ? Integer.parseInt(args[5]) : factor;
            String outputSubdir = args.length > 6 ? args[6] : "RCuSP";
            RCuSPInstance instance = new RCuSPInstance(filename);
            new RCuSPSatisfactionModel(instance, factor, delayFactor, propagator, r, timeout, outputSubdir);
        } catch (OutOfMemoryError oom) {
            System.err.println("RCuSPSatisfactionModel failed: " + toErrorMessage(oom));
            System.gc();
        } catch (Exception e) {
            System.err.println("RCuSPSatisfactionModel failed: " + toErrorMessage(e));
        }
    }
}