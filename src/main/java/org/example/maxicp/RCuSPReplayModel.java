package org.example.maxicp;

import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.core.CPIntVar;
import org.maxicp.cp.engine.core.CPIntervalVar;
import org.maxicp.cp.engine.core.CPSolver;
import org.maxicp.cp.engine.core.MinimizeObjectiveSum;
import org.maxicp.modeling.algebra.integer.IntExpression;
import org.maxicp.search.DFSLinearizer;
import org.maxicp.search.DFSearch;
import org.maxicp.search.Objective;
import org.maxicp.search.SearchStatistics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

import static org.maxicp.cp.CPFactory.end;
import static org.maxicp.cp.CPFactory.makeIntervalVar;
import static org.maxicp.modeling.Factory.endOr;
import static org.maxicp.modeling.Factory.max;

/**
 * Satisfaction model used to compare propagators on an RCuSP instance.
 *
 * <p>Depending on {@code propagator}, the model posts:
 * <ul>
 *     <li>{@code 0}: sweep-based propagators ({@link RobustSweepMin} and {@link RobustSweepMax})</li>
 *     <li>{@code 1}: profile-based propagator ({@link FlexCumulative})</li>
 * </ul>
 */
public class RCuSPReplayModel {
    private static final double DEFAULT_TIMEOUT_SECONDS = Double.POSITIVE_INFINITY;
    final RCuSPInstance data;
    final int factor;
    // Multiplies the delays only (the durations are multiplied by factor); equals factor by default.
    final int delayFactor;
    // Sub-directory of results/ receiving the JSON files.
    final String outputSubdir;
    // Number of replays of the recorded tree by each propagator.
    final int rounds;
    final int r;
    public int makespan;
    public final int[] solution;
    public double elapsedTime;
    public int failures;
    public final double timeout;
    public final boolean feasibleSolution;
    public final String status;
    public final String errorMessage;
    private static final int SWEEP = 0;
    private static final int PROFILE = 1;
    private static final int WEAK_DECOMP = 2;
    private String prop;

    /**
     * Creates and solves a satisfaction model for one RCuSP instance.
     *
     * @param data parsed instance data
     * @param r robustness order (number of delayed tasks considered)
     */
    public RCuSPReplayModel(RCuSPInstance data, int factor, int r) {
        this(data, factor, r, DEFAULT_TIMEOUT_SECONDS);
    }

    /**
     * Creates and solves a satisfaction model for one RCuSP instance.
     *
     * @param data parsed instance data
     * @param r robustness order (number of delayed tasks considered)
     * @param timeout time limit in seconds (must be strictly positive, use {@link Double#POSITIVE_INFINITY} for no limit)
     */
    public RCuSPReplayModel(RCuSPInstance data, int factor,  int r, double timeout) {
        this(data, factor, factor, r, timeout, "RCuSP", 1);
    }

    /**
     * Same as {@link #RCuSPReplayModel(RCuSPInstance, int, int, double)}, with durations multiplied by
     * {@code factor} and delays by {@code delayFactor}, JSON files written to results/{@code outputSubdir}, and
     * the recorded tree replayed {@code rounds} times by each propagator.
     */
    public RCuSPReplayModel(RCuSPInstance data, int factor, int delayFactor, int r, double timeout, String outputSubdir, int rounds) {
        if (Double.isNaN(timeout) || timeout <= 0.0) {
            throw new IllegalArgumentException("timeout must be strictly positive");
        }
        this.data = data;
        this.factor = factor;
        this.delayFactor = delayFactor;
        this.outputSubdir = outputSubdir;
        this.rounds = Math.max(1, rounds);
        this.timeout = timeout;
        this.r = r;
        this.solution = new int[data.numberOfTasks];

        double sweepElapsed = 0.0;
        int sweepFailures = 0;
        boolean sweepFeasible = false;
        String sweepStatus = "error";
        String sweepError = null;
        int sweepMakespan = 0;
        int[] sweepSolution = new int[data.numberOfTasks];

        double profileElapsed = 0.0;
        int profileFailures = 0;
        boolean profileFeasible = false;
        String profileStatus = "error";
        String profileError = null;

        try {
            CPSolver cp = CPFactory.makeSolver();
            CPIntervalVar[] intervals = new CPIntervalVar[data.numberOfTasks];
            for (int i = 0; i < data.numberOfTasks; i++) {
                CPIntervalVar interval = makeIntervalVar(cp);
                interval.setLength(factor * data.processingTimes[i]);
                interval.setPresent();
                intervals[i] = interval;
            }

            DFSLinearizer linearizer = new DFSLinearizer();
            CPIntVar maxEnds = CPFactory.makespan(intervals);
            Objective obj = new MinimizeObjectiveSum(maxEnds);
            DFSearch dfs = CPFactory.makeDfs(cp, new GeneralizedFDS(intervals));

            dfs.onSolution(() -> {
                makespan = maxEnds.min();
                for (int i = 0; i < data.numberOfTasks; i++) {
                    solution[i] = intervals[i].startMin();
                }
            });

            long begin = System.currentTimeMillis();
            try {
                SearchStatistics stats = dfs.optimizeSubjectTo(obj, linearizer, s -> (System.currentTimeMillis() - begin) / 1000.0 > timeout || s.numberOfSolutions() >= 1, () -> {
                    cp.post(new RobustSweepMax(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                    cp.post(new RobustSweepMin(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                });
                sweepElapsed = (System.currentTimeMillis() - begin) / 1000.0;
                sweepFailures = stats.numberOfFailures();
                sweepFeasible = stats.numberOfSolutions() > 0;
                sweepStatus = statusFromSearch(sweepFeasible, sweepElapsed, this.timeout);
                sweepMakespan = makespan;
                System.arraycopy(solution, 0, sweepSolution, 0, solution.length);
            } catch (OutOfMemoryError oom) {
                sweepElapsed = (System.currentTimeMillis() - begin) / 1000.0;
                sweepStatus = "heap-space";
                sweepError = toErrorMessage(oom);
                System.gc();
            } catch (RuntimeException e) {
                sweepElapsed = (System.currentTimeMillis() - begin) / 1000.0;
                sweepStatus = "error";
                sweepError = toErrorMessage(e);
            }

            // Both propagators replay the recorded tree, so that neither runtime includes the search
            // heuristic and the recording of the tree. Profile replays first in each round (Sweep's code
            // is already compiled by the search); the minimum time of each propagator is reported.
            double[] profileTimes = new double[rounds];
            double[] sweepTimes = new double[rounds];
            int sweepReplayFailures = -1;
            if (isErrorStatus(sweepStatus)) {
                profileError = "no recorded tree: the search with Sweep failed";
            } else {
                try {
                    for (int k = 0; k < rounds; k++) {
                        obj.relax();
                        System.gc();
                        long b1 = System.currentTimeMillis();
                        SearchStatistics stats2 = dfs.replaySubjectTo(linearizer, intervals, () ->
                                cp.post(new FlexCumulative2(intervals, data.heights, factorDelayTimes(), data.capacity, r)), obj);
                        profileTimes[k] = (System.currentTimeMillis() - b1) / 1000.0;
                        profileFailures = stats2.numberOfFailures();
                        profileFeasible = stats2.numberOfSolutions() > 0;

                        obj.relax();
                        System.gc();
                        long b2 = System.currentTimeMillis();
                        SearchStatistics stats3 = dfs.replaySubjectTo(linearizer, intervals, () -> {
                            cp.post(new RobustSweepMax(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                            cp.post(new RobustSweepMin(intervals, data.heights, factorDelayTimes(), data.capacity, r));
                        }, obj);
                        sweepTimes[k] = (System.currentTimeMillis() - b2) / 1000.0;
                        sweepReplayFailures = stats3.numberOfFailures();
                    }
                    profileElapsed = Arrays.stream(profileTimes).min().getAsDouble();
                    // Profile processes the tree recorded by Sweep: it inherits the status of the search.
                    profileStatus = sweepStatus;
                } catch (OutOfMemoryError oom) {
                    profileStatus = "heap-space";
                    profileError = toErrorMessage(oom);
                    System.gc();
                } catch (RuntimeException e) {
                    profileStatus = "error";
                    profileError = toErrorMessage(e);
                }
            }
            String replayFields = "  \"search_time_seconds\": " + sweepElapsed + ",\n"
                    + "  \"replay_rounds\": " + rounds + ",\n"
                    + "  \"replay_profile_seconds\": " + Arrays.toString(profileTimes) + ",\n"
                    + "  \"replay_sweep_seconds\": " + Arrays.toString(sweepTimes) + ",\n"
                    + "  \"replay_sweep_failures\": " + sweepReplayFailures + ",\n";
            double sweepReported = isErrorStatus(profileStatus) ? sweepElapsed : Arrays.stream(sweepTimes).min().getAsDouble();

            // The replays overwrite the solution of the search: both files report the solution of the search.
            // profileFailures keeps the replay count: it measures the filtering strength of Profile.
            makespan = sweepMakespan;
            System.arraycopy(sweepSolution, 0, solution, 0, solution.length);

            writeResultJson("Sweep", sweepFeasible, sweepStatus, sweepError, sweepReported, sweepFailures, replayFields);
            System.out.println(data.name + " | " + makespan + " | search " + sweepElapsed + " | replay " + sweepReported + " | " + sweepFailures + " | " + r + " | Sweep | " + Arrays.toString(solution));

            writeResultJson("Profile", profileFeasible, profileStatus, profileError, profileElapsed, profileFailures, replayFields);
            System.out.println(data.name + " | " + makespan + " | " + profileElapsed + " | " + profileFailures + " | " + r + " | Profile | " + Arrays.toString(solution));
        } catch (OutOfMemoryError oom) {
            String err = toErrorMessage(oom);
            writeResultJson("Sweep", false, "heap-space", err, 0.0, 0, "");
            writeResultJson("Profile", false, "heap-space", err, 0.0, 0, "");
            sweepStatus = "heap-space";
            sweepError = err;
            System.gc();
        } catch (RuntimeException e) {
            String err = toErrorMessage(e);
            writeResultJson("Sweep", false, "error", err, 0.0, 0, "");
            writeResultJson("Profile", false, "error", err, 0.0, 0, "");
            sweepStatus = "error";
            sweepError = err;
        }

        this.prop = "Sweep";
        this.elapsedTime = sweepElapsed;
        this.failures = sweepFailures;
        this.feasibleSolution = sweepFeasible;
        this.status = sweepStatus;
        this.errorMessage = sweepError;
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
    private void writeResultJson(String propagatorName, boolean runFeasibleSolution, String runStatus, String runErrorMessage, double runElapsedTime, int runFailures, String extraFields) {
        try {
            Path outputDir = Paths.get("results", outputSubdir);
            Files.createDirectories(outputDir);

            String instanceFileName = Paths.get(data.name).getFileName().toString();
            String jsonFileName = toJsonFileName(instanceFileName, propagatorName, r, factor, delayFactor);
            Path outputFile = outputDir.resolve(jsonFileName);

            String objectiveValue = runFeasibleSolution ? Integer.toString(makespan) : "null";
            String json = "{\n"
                    + "  \"instance\": \"" + escapeJson(data.name) + "\",\n"
                    + "  \"propagator\": \"" + escapeJson(propagatorName) + "\",\n"
                    + "  \"factor\": " + factor + ",\n"
                    + "  \"delay_factor\": " + delayFactor + ",\n"
                    + "  \"r\": " + r + ",\n"
                    + "  \"order\": " + r + ",\n"
                    + "  \"timeout\": " + timeout + ",\n"
                    + "  \"status\": \"" + escapeJson(runStatus) + "\",\n"
                    + "  \"objective\": " + objectiveValue + ",\n"
                    + "  \"feasible_solution\": " + runFeasibleSolution + ",\n"
                    + "  \"time_seconds\": " + runElapsedTime + ",\n"
                    + "  \"failures\": " + runFailures + ",\n"
                    + extraFields
                    + "  \"start_time_of_task\": " + toJsonIntArray(solution) + ",\n"
                    + "  \"error_message\": " + (runErrorMessage == null ? "null" : "\"" + escapeJson(runErrorMessage) + "\"") + "\n"
                    + "}\n";

            Files.writeString(outputFile, json);
        } catch (OutOfMemoryError oom) {
            System.err.println("Failed to write JSON result file: Java heap space");
            System.gc();
        } catch (IOException ioException) {
            System.err.println("Failed to write JSON result file: " + ioException.getMessage());
        }
    }

    private static String statusFromSearch(boolean feasibleSolution, double elapsed, double timeout) {
        if (feasibleSolution) {
            return "feasible";
        }
        if (elapsed >= timeout) {
            return "timeout";
        }
        return "infeasible";
    }

    private static String toErrorMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) {
            return throwable.getClass().getSimpleName();
        }
        return throwable.getClass().getSimpleName() + ": " + message;
    }

    private static boolean isErrorStatus(String runStatus) {
        return "error".equals(runStatus) || "heap-space".equals(runStatus);
    }

    private static String toJsonFileName(String instanceFileName, String propagatorName, int r, int factor, int delayFactor) {
        int dot = instanceFileName.lastIndexOf('.');
        String stem = dot > 0 ? instanceFileName.substring(0, dot) : instanceFileName;
        String delaySuffix = delayFactor == factor ? "" : "_df" + delayFactor;
        return stem + "__" + normalizePropagatorName(propagatorName) + "_r" + r + "_f" + factor + delaySuffix + ".json";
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
     * @param args [instancePath] [factor] [r] [timeoutSeconds] [delayFactor] [outputSubdir] [rounds]
     * @throws Exception if instance loading fails
     */
    public static void main(String[] args) {
        try {
            if (args.length < 1) {
                throw new IllegalStateException("No instance provided in parameters");
            }
            final String filename = args[0];
            int factor = args.length > 1 ? Integer.parseInt(args[1]) : 1;
            int r = args.length > 2 ? Integer.parseInt(args[2]) : 1;
            double timeout = args.length > 3 ? Double.parseDouble(args[3]) : DEFAULT_TIMEOUT_SECONDS;
            int delayFactor = args.length > 4 ? Integer.parseInt(args[4]) : factor;
            String outputSubdir = args.length > 5 ? args[5] : "RCuSP";
            int rounds = args.length > 6 ? Integer.parseInt(args[6]) : 1;
            RCuSPInstance instance = new RCuSPInstance(filename);
            new RCuSPReplayModel(instance, factor, delayFactor, r, timeout, outputSubdir, rounds);
        } catch (OutOfMemoryError oom) {
            System.err.println("RCuSPReplayModel failed: " + toErrorMessage(oom));
            System.gc();
        } catch (Exception e) {
            System.err.println("RCuSPReplayModel failed: " + toErrorMessage(e));
        }
    }
}