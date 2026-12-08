package org.example.maxicp;

import org.maxicp.cp.CPFactory;
import org.maxicp.cp.engine.constraints.IsLessOrEqual;
import org.maxicp.cp.engine.core.*;
import org.maxicp.modeling.algebra.integer.IntExpression;
import org.maxicp.search.DFSLinearizer;
import org.maxicp.search.Objective;
import org.maxicp.search.DFSearch;
import org.maxicp.search.SearchStatistics;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.function.Supplier;

import static org.maxicp.cp.CPFactory.*;
import static org.maxicp.search.Searches.*;

/**
 * Builds and solves an optimization model for a CAP instance.
 *
 * <p>The model combines interval variables, precedence constraints, crane-movement constraints,
 * and robust cumulative propagation to minimize the final completion time.
 */
public class CAPOptimizationModel {
    final CAPInstance data;
    final int factor;
    public int makespan;
    public int[] solution;
    public double elapsedTime;
    public int failures;
    public final double timeout;
    public boolean status;
    int r;
    // Number of replays of the recorded tree by each propagator.
    final int rounds;
    private static final int SWEEP = 0;
    private static final int PROFILE = 1;
    private static final int WeakDecomp = 2;

    //private int propagator;
    private String prop;

    /**
     * Creates and solves the CAP optimization model for one instance.
     *
     * @param data parsed CAP instance data
     * @param timeout search time limit in seconds
     * @param r robustness order (number of delayed tasks considered)
     */

    public CAPOptimizationModel(CAPInstance data, double timeout, int r) {
        this(data, 1, timeout, r, 1);
    }

    public CAPOptimizationModel(CAPInstance data, int factor, double timeout, int r) {
        this(data, factor, timeout, r, 1);
    }

    /** Same as {@link #CAPOptimizationModel(CAPInstance, int, double, int)}, with {@code rounds} replays per propagator. */
    public CAPOptimizationModel(CAPInstance data, int factor, double timeout, int r, int rounds) {
        this.data = data;
        this.rounds = Math.max(1, rounds);
        this.factor = factor;
        this.timeout = timeout;
        this.r = r;
        this.solution = new int[data.nbTasks];
        //this.propagator = propagator;

        CPSolver cp = CPFactory.makeSolver();

        CPIntervalVar[] intervals = new CPIntervalVar[data.nbTasks];
        CPIntVar[] ends = new CPIntVar[data.nbTasks];
        CPIntVar[] starts = new CPIntVar[data.nbTasks];
        CPIntVar[] cranes = CPFactory.makeIntVarArray(cp, data.nbTasks, 0, data.nbCranes-1);

        for (int i = 0; i < data.nbTasks; i++) {
            CPIntervalVar interval = makeIntervalVar(cp);
            interval.setLength(factor * data.processingTime[i]);
            interval.setEndMax(factor * data.horizon);
            interval.setPresent();
            starts[i] = start(interval);
            ends[i] = end(interval);
            intervals[i] = interval;
        }
        CPIntVar[] delayEnds = makeIntVarArray(data.nbTasks, i -> plus(ends[i], factor * data.delayTimes[i]));
        for (int i = 0; i < data.nbTasks; i++) {
            for (int j = 0; j < data.nbTasks; j++) {
                if (data.precedence[i][j] == 1) {
                    cp.post(lt(delayEnds[i],starts[j]));
                }
            }
        }

        for (int i = 0; i < data.nbTasks; i++) {
            for (int j = 0; j < data.nbTasks; j++) {
                if (i != j && data.position[i] < data.position[j]) {
                    CPBoolVar mc1 = makeBoolVar(cp);
                    CPBoolVar mc2 = makeBoolVar(cp);
                    CPBoolVar mc3 = makeBoolVar(cp);
                    CPBoolVar mc4 = makeBoolVar(cp);

                    cp.post(new IsLessOrEqual(mc1, sum(new CPIntVar[]{starts[i], minus(ends[j])}), (data.transitionTime[i][j] + factor * data.delayTimes[j] - 1)));
                    cp.post(new IsLessOrEqual(mc2, sum(new CPIntVar[]{starts[j], minus(ends[i])}), (data.transitionTime[i][j] + factor * data.delayTimes[i] - 1)));
                    cp.post(new IsLessOrEqual(mc3, minus(sum(new CPIntVar[]{mc1, mc2})), -2));
                    cp.post(new IsLessOrEqual(mc4, sum(new CPIntVar[]{cranes[i], minus(cranes[j])}), -1));
                    cp.post(implies(mc3, mc4));
                }
            }
        }

        for (int i = 0; i < data.nbTasks; i++) {
            for (int j = 0; j < data.nbTasks; j++) {
                if (i < j && Math.abs(data.position[i] - data.position[j]) <= 2) {
                    CPBoolVar mc5 = makeBoolVar(cp);
                    CPBoolVar mc6 = makeBoolVar(cp);

                    cp.post(new IsLessOrEqual(mc5, minus(sum(new CPIntVar[]{starts[i], minus(ends[j])})), -factor * data.delayTimes[i] - 1));
                    cp.post(new IsLessOrEqual(mc6, sum(new CPIntVar[]{minus(starts[j]), ends[i]}), factor * data.delayTimes[i] - 1));
                    cp.post(or(new CPBoolVar[]{mc5, mc6}));
                }
            }
        }

        CPIntVar totalSpanTime = max(delayEnds);
        Objective obj = new MinimizeObjectiveSum(totalSpanTime);

        CPVar[] allVariables = new CPVar[intervals.length + cranes.length];
        System.arraycopy(intervals, 0, allVariables, 0, intervals.length);
        System.arraycopy(cranes, 0, allVariables, intervals.length, cranes.length);

        DFSLinearizer linearizer = new DFSLinearizer();

        DFSearch dfs = makeDfs(cp, new GeneralizedFDS(allVariables));

        dfs.onSolution(() -> {
            makespan = totalSpanTime.min();
            for (int i = 0; i < data.nbTasks; i++) {
                solution[i] = intervals[i].startMin();
            }
        });

        long begin = System.currentTimeMillis();
        SearchStatistics stats = dfs.optimizeSubjectTo(obj, linearizer, s -> (System.currentTimeMillis() - begin) / 1000.0 > timeout, () -> {
            cp.post(new RobustSweepMax(intervals, data.heights, factorDelayTimes(), data.nbCranes, r));
            cp.post(new RobustSweepMin(intervals, data.heights, factorDelayTimes(), data.nbCranes, r));
            this.prop = "Sweep";
        });
        elapsedTime = (System.currentTimeMillis() - begin) / 1000.0;
        failures = stats.numberOfFailures();
        if (stats.isCompleted())
            status = true;
        else status = false;

        boolean feasibleSolution = stats.numberOfSolutions() > 0;
        boolean optimalProven = stats.isCompleted();
        String runStatus;
        if (feasibleSolution) {
            runStatus = optimalProven ? "optimal" : "feasible";
        } else if (elapsedTime >= timeout) {
            runStatus = "timeout";
        } else {
            runStatus = "infeasible";
        }

        double searchTime = elapsedTime;
        int searchFailures = failures;
        int searchMakespan = makespan;
        int[] searchSolution = solution.clone();

        // Both propagators replay the recorded tree, so that neither runtime includes the search heuristic
        // and the recording of the tree. Profile replays first in each round (Sweep's code is already
        // compiled by the search); the minimum time of each propagator is reported.
        double[] profileTimes = new double[rounds];
        double[] sweepTimes = new double[rounds];
        int profileFailures = 0;
        int sweepReplayFailures = 0;
        for (int k = 0; k < rounds; k++) {
            obj.relax();
            System.gc();
            long b1 = System.currentTimeMillis();
            SearchStatistics stats2 = dfs.replaySubjectTo(linearizer, allVariables, () ->
                    cp.post(new FlexCumulative2(intervals, data.heights, factorDelayTimes(), data.nbCranes, r)), obj);
            profileTimes[k] = (System.currentTimeMillis() - b1) / 1000.0;
            profileFailures = stats2.numberOfFailures();

            obj.relax();
            System.gc();
            long b2 = System.currentTimeMillis();
            SearchStatistics stats3 = dfs.replaySubjectTo(linearizer, allVariables, () -> {
                cp.post(new RobustSweepMax(intervals, data.heights, factorDelayTimes(), data.nbCranes, r));
                cp.post(new RobustSweepMin(intervals, data.heights, factorDelayTimes(), data.nbCranes, r));
            }, obj);
            sweepTimes[k] = (System.currentTimeMillis() - b2) / 1000.0;
            sweepReplayFailures = stats3.numberOfFailures();
        }
        String replayFields = "  \"search_time_seconds\": " + searchTime + ",\n"
                + "  \"replay_rounds\": " + rounds + ",\n"
                + "  \"replay_profile_seconds\": " + Arrays.toString(profileTimes) + ",\n"
                + "  \"replay_sweep_seconds\": " + Arrays.toString(sweepTimes) + ",\n"
                + "  \"replay_sweep_failures\": " + sweepReplayFailures + ",\n";

        // Both files report the status and the solution of the search; Profile inherits them since it
        // processes the tree recorded by Sweep.
        makespan = searchMakespan;
        solution = searchSolution;

        prop = "Sweep";
        elapsedTime = Arrays.stream(sweepTimes).min().getAsDouble();
        failures = searchFailures;
        writeResultJson(runStatus, feasibleSolution, optimalProven, null, replayFields);
        System.out.println(data.name + " | " + makespan + " | search " + searchTime + " | replay " + elapsedTime + " | " + failures + " | " + r + " | " + prop + " | " + status + " | " + Arrays.toString(solution));

        prop = "Profile";
        elapsedTime = Arrays.stream(profileTimes).min().getAsDouble();
        failures = profileFailures;
        writeResultJson(runStatus, feasibleSolution, optimalProven, null, replayFields);
        System.out.println(data.name + " | " + makespan + " | " + elapsedTime + " | " + failures + " | " + r + " | " + prop + " | " + status + " | " + Arrays.toString(solution));
    }

    private int[] factorDelayTimes() {
        int[] factorDelayTimes = new int[data.nbTasks];
        for (int i = 0; i < data.nbTasks; i++) {
            factorDelayTimes[i] = factor * data.delayTimes[i];
        }
        return factorDelayTimes;
    }


    /**
     * Serializes one run outcome to the canonical JSON output format.
     */
    private void writeResultJson(String runStatus, boolean feasibleSolution, boolean optimalProven, String errorMessage, String extraFields) {
        try {
            Path outputDir = resolveOutputDir();
            Files.createDirectories(outputDir);

            String instanceFileName = Paths.get(data.name).getFileName().toString();
            String jsonFileName = toJsonFileName(instanceFileName, prop, r, factor);
            Path outputFile = outputDir.resolve(jsonFileName);

            String objectiveValue = feasibleSolution ? Integer.toString(makespan) : "null";
            String json = "{\n"
                    + "  \"instance\": \"" + escapeJson(data.name) + "\",\n"
                    + "  \"propagator\": \"" + escapeJson(prop) + "\",\n"
                    + "  \"factor\": " + factor + ",\n"
                    + "  \"r\": " + r + ",\n"
                    + "  \"timeout\": " + timeout + ",\n"
                    + "  \"status\": \"" + escapeJson(runStatus) + "\",\n"
                    + "  \"objective\": " + objectiveValue + ",\n"
                    + "  \"optimal_proven\": " + optimalProven + ",\n"
                    + "  \"feasible_solution\": " + feasibleSolution + ",\n"
                    + "  \"time_seconds\": " + elapsedTime + ",\n"
                    + "  \"failures\": " + failures + ",\n"
                    + extraFields
                    + "  \"start_time_of_task\": " + toJsonIntArray(solution) + ",\n"
                    + "  \"error_message\": " + (errorMessage == null ? "null" : "\"" + escapeJson(errorMessage) + "\"") + "\n"
                    + "}\n";

            Files.writeString(outputFile, json);
        } catch (IOException ioException) {
            System.err.println("Failed to write JSON result file: " + ioException.getMessage());
        }
    }

    /**
     * Resolves the output folder based on whether the instance comes from grouped CAP data.
     */
    private Path resolveOutputDir() {
        // The campaign script redirects the outputs with -Dcap.results=<dir>.
        String override = System.getProperty("cap.results");
        if (override != null && !override.isBlank()) {
            return Paths.get(override);
        }
        String group = detectGroupFromInstancePath(data.name, "CAP_grouped");
        if (group != null) {
            return Paths.get("results", "CAP_grouped", group);
        }
        return Paths.get("results", "CAP");
    }

    /**
     * Infers the grouped sub-folder (small/medium/large) from an instance path.
     */
    private static String detectGroupFromInstancePath(String instancePath, String groupedFolderName) {
        if (instancePath == null) {
            return null;
        }
        String normalized = instancePath.replace('\\', '/');
        String marker = "/" + groupedFolderName + "/";
        int idx = normalized.indexOf(marker);
        if (idx < 0) {
            return null;
        }
        String suffix = normalized.substring(idx + marker.length());
        if (suffix.startsWith("small/")) {
            return "small";
        }
        if (suffix.startsWith("medium/")) {
            return "medium";
        }
        if (suffix.startsWith("large/")) {
            return "large";
        }
        return null;
    }

    private static String toJsonFileName(String instanceFileName, String propagatorName, int r, int factor) {
        int dot = instanceFileName.lastIndexOf('.');
        String stem = dot > 0 ? instanceFileName.substring(0, dot) : instanceFileName;
        return stem + "__" + normalizePropagatorName(propagatorName) + "_r" + r + "_f" + factor + ".json";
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
     * @param args [instancePath] [factor] [timeLimitSeconds] [r] [rounds]
     * @throws Exception if instance loading fails
     */
    public static void main(String[] args) throws Exception{
        if (args.length < 1) {
            throw new IllegalStateException("No instance provided in parameters");
        }
        final String filename = args[0];
        int factor = args.length > 1 ? Integer.parseInt(args[1]) : 1;
        double searchTime = args.length > 2 ? Double.parseDouble(args[2]) : Integer.MAX_VALUE;
        int r = args.length > 3 ? Integer.parseInt(args[3]) : 1;
        int rounds = args.length > 4 ? Integer.parseInt(args[4]) : 1;
        CAPInstance instance = new CAPInstance(filename);
        CAPOptimizationModel model = new CAPOptimizationModel(instance, factor, searchTime, r, rounds);
    }
}
