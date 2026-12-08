package org.example.maxicp;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Random;

/**
 * Instance generator for the Robust Cumulative Scheduling Problem (RCuSP).
 *
 * <p>Each generated instance follows the format described in
 * "A Declarative Paradigm for Robust Cumulative Scheduling":
 * <ul>
 *   <li>Line 1: {@code n  r} — number of tasks and robustness order.</li>
 *   <li>Line 2: {@code C} — cumulative resource capacity.</li>
 *   <li>Lines 3..n+2: {@code p_i  d_i  h_i} — processing time, maximum delay, and
 *       resource height for task {@code i}, sorted in <em>decreasing</em> order of height.</li>
 * </ul>
 *
 * <p>Task parameters are drawn uniformly at random:
 * <ul>
 *   <li>Processing time: {@code p_i ~ Uniform[P_MIN, P_MAX]} (default 5..10).</li>
 *   <li>Delay: strictly positive values on {@code [1, 50]} with exact per-instance
 *       average 10 for every instance size.</li>
 *   <li>Height: {@code h_i ~ Uniform[H_MIN, H_MAX]} (default 1..5),
 *       tasks then sorted by decreasing height.</li>
 * </ul>
 */
public class RCuSPInstanceGenerator {

    /** Default robustness order. */
    public static final int DEFAULT_R = 1;
    /** Default minimum processing time. */
    public static final int P_MIN = 5;
    /** Default maximum processing time. */
    public static final int P_MAX = 10;
    /** Default minimum height. */
    public static final int H_MIN = 1;
    /** Default maximum height. */
    public static final int H_MAX = 5;
    /** Default resource capacity. */
    public static final int DEFAULT_CAPACITY = 30;
    /** Minimum generated delay. */
    public static final int D_MIN = 1;
    /** Maximum generated delay. */
    public static final int D_MAX = 50;
    /** Exact average delay enforced for each generated instance. */
    public static final int TARGET_AVERAGE_DELAY = 10;

    private final int capacity;
    private final int pMin;
    private final int pMax;
    private final int hMin;
    private final int hMax;

    /**
     * Creates a generator with default parameters (capacity=30, p∈[5,10], h∈[1,5]).
     */
    public RCuSPInstanceGenerator() {
        this(DEFAULT_CAPACITY, P_MIN, P_MAX, H_MIN, H_MAX);
    }

    /**
     * Creates a generator with explicit parameters.
     *
     * @param capacity resource capacity C
     * @param pMin     minimum processing time (inclusive)
     * @param pMax     maximum processing time (inclusive)
     * @param hMin     minimum height (inclusive)
     * @param hMax     maximum height (inclusive)
     */
    public RCuSPInstanceGenerator(int capacity, int pMin, int pMax, int hMin, int hMax) {
        this.capacity = capacity;
        this.pMin = pMin;
        this.pMax = pMax;
        this.hMin = hMin;
        this.hMax = hMax;
    }

    /**
     * Generates one RCuSP instance in memory.
     *
     * @param n    robustness order
     * @param seed  random seed for reproducibility
     * @return a fully populated {@link RCuSPInstance}
     */
    public RCuSPInstance generate(int n, long seed) {
        Random rng = new Random(seed);

        int[] p = new int[n];
        int[] d = sampleDelays(n, rng);
        int[] h = new int[n];

        for (int i = 0; i < n; i++) {
            p[i] = pMin + rng.nextInt(pMax - pMin + 1);
            h[i] = hMin + rng.nextInt(hMax - hMin + 1);
        }

        // Sort by decreasing height (stable on equal heights for reproducibility).
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Integer.compare(h[b], h[a]));

        int[] sortedP = new int[n];
        int[] sortedD = new int[n];
        int[] sortedH = new int[n];
        for (int i = 0; i < n; i++) {
            sortedP[i] = p[idx[i]];
            sortedD[i] = d[idx[i]];
            sortedH[i] = h[idx[i]];
        }
        String name = String.format("RCuSP_n%d_r%d_seed%d", n, DEFAULT_R, seed);
        return new RCuSPInstance(name, capacity, n, DEFAULT_R, sortedP, sortedD, sortedH);
    }

    /**
     * Delay-ratio family: the delay of each task is proportional to its duration,
     * {@code d_i = max(1, round(rho * p_i * U[0.5, 1.5]))}, so that the ratio between delays and
     * durations, which drives the number of events of the dynamic sweep, is controlled by {@code rho}.
     * Durations and heights are drawn as in {@link #generate(int, long)}.
     *
     * @param n    number of tasks
     * @param seed random seed
     * @param rho  average ratio between the delay and the duration of a task
     * @return the generated instance, tasks sorted by decreasing height
     */
    public RCuSPInstance generateDelayRatio(int n, long seed, double rho) {
        Random rng = new Random(seed);
        int[] p = new int[n];
        int[] d = new int[n];
        int[] h = new int[n];
        for (int i = 0; i < n; i++) {
            p[i] = pMin + rng.nextInt(pMax - pMin + 1);
            d[i] = Math.max(1, (int) Math.round(rho * p[i] * (0.5 + rng.nextDouble())));
            h[i] = hMin + rng.nextInt(hMax - hMin + 1);
        }
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Integer.compare(h[b], h[a]));
        int[] sortedP = new int[n];
        int[] sortedD = new int[n];
        int[] sortedH = new int[n];
        for (int i = 0; i < n; i++) {
            sortedP[i] = p[idx[i]];
            sortedD[i] = d[idx[i]];
            sortedH[i] = h[idx[i]];
        }
        String name = String.format("RCuSP_DR_n%d_rho%s_seed%d", n, formatRatio(rho), seed);
        return new RCuSPInstance(name, capacity, n, DEFAULT_R, sortedP, sortedD, sortedH);
    }

    /**
     * Generates the delay-ratio benchmark: one file {@code RCuSPDR_{rho}_{n}_{instance}.txt} per
     * (rho, n, instance). The same seed is used for every rho, so that only the delays differ.
     */
    public void generateBatchDelayRatio(File outputDir, int[] nValues, double[] rhos, int nbInstances,
                                        long baseSeed) throws IOException {
        outputDir.mkdirs();
        int count = 0;
        for (double rho : rhos) {
            for (int n : nValues) {
                for (int inst = 1; inst <= nbInstances; inst++) {
                    RCuSPInstance instance = generateDelayRatio(n, baseSeed + 1000L * n + inst, rho);
                    String fileName = String.format("RCuSPDR_%s_%d_%d.txt", formatRatio(rho), n, inst);
                    writeToFile(instance, new File(outputDir, fileName));
                    count++;
                }
            }
        }
        System.out.printf("Generated %d delay-ratio RCuSP instances in %s (rho in %s, n in %s, p in [%d,%d])%n",
                count, outputDir.getPath(), Arrays.toString(rhos), Arrays.toString(nValues), pMin, pMax);
    }

    private static String formatRatio(double rho) {
        return rho == Math.rint(rho) ? Integer.toString((int) rho) : Double.toString(rho).replace('.', 'p');
    }

    private static int[] sampleDelays(int n, Random rng) {
        int[] delays = new int[n];
        if (n == 0) {
            return delays;
        }

        int remainingSum = n * TARGET_AVERAGE_DELAY;
        for (int i = 0; i < n; i++) {
            int remainingTasks = n - i - 1;
            int minFeasible = Math.max(D_MIN, remainingSum - remainingTasks * D_MAX);
            int maxFeasible = Math.min(D_MAX, remainingSum - remainingTasks * D_MIN);
            if (minFeasible > maxFeasible) {
                throw new IllegalStateException("Unable to sample delays within ["
                        + D_MIN + ", " + D_MAX + "] and average " + TARGET_AVERAGE_DELAY);
            }

            delays[i] = minFeasible + rng.nextInt(maxFeasible - minFeasible + 1);
            remainingSum -= delays[i];
        }

        return delays;
    }

    /**
     * Writes a single RCuSP instance to a file.
     *
     * @param instance the instance to serialise
     * @param file     target file (created or overwritten)
     * @throws IOException if the file cannot be written
     */
    public static void writeToFile(RCuSPInstance instance, File file) throws IOException {
        file.getParentFile().mkdirs();
        try (PrintWriter pw = new PrintWriter(new FileWriter(file))) {
            pw.printf("%d%n", instance.numberOfTasks);
            pw.printf("%d%n", instance.capacity);
            for (int i = 0; i < instance.numberOfTasks; i++) {
                pw.printf("%d %d %d%n",
                        instance.processingTimes[i],
                        instance.delayTimes[i],
                        instance.heights[i]);
            }
        }
    }


    /**
     * Generates a batch of instances and writes them to {@code outputDir}.
     *
     * <p>File naming follows the convention {@code RCuSP_{n}_{r}_{instance}.txt}.
     * Uses the default robustness order (r={@value #DEFAULT_R}).
     *
     * @param outputDir     destination directory (created if absent)
     * @param nValues       array of task-count values to generate
     * @param nbInstances   number of instances per n
     * @param baseSeed      base random seed; each instance uses {@code baseSeed + instanceIndex}
     * @throws IOException if any file cannot be written
     */
    public void generateBatch(File outputDir,
                              int[] nValues,
                              int nbInstances,
                              long baseSeed) throws IOException {
        outputDir.mkdirs();
        for (int n : nValues) {
            for (int inst = 1; inst <= nbInstances; inst++) {
                long seed = baseSeed + (long) inst;
                RCuSPInstance instance = generate(n, seed);
                String fileName = String.format("RCuSP_%d_%d_%d.txt", n, DEFAULT_R, inst);
                writeToFile(instance, new File(outputDir, fileName));
            }
        }
        System.out.printf("Generated %d RCuSP instances in %s%n",
                nValues.length * nbInstances, outputDir.getPath());
    }

    /**
     * Generates a batch of RCuSP benchmark instances without size distinction.
     * Uses the default robustness order (r={@value #DEFAULT_R}).
     *
     * @param outputDir destination root directory
     * @param nValues task counts for instances to generate
     * @param nbInstances number of instances per n
     * @param baseSeed base random seed
     * @throws IOException if any file cannot be written
     */
    public void generateBatchUniform(File outputDir,
                                     int[] nValues,
                                     int nbInstances,
                                     long baseSeed) throws IOException {
        outputDir.mkdirs();
        long currentSeed = baseSeed;

        for (int n : nValues) {
            for (int inst = 1; inst <= nbInstances; inst++) {
                RCuSPInstance instance = generate(n, currentSeed);
                String fileName = String.format("RCuSP_%d_%d_%d.txt", n, DEFAULT_R, inst);
                writeToFile(instance, new File(outputDir, fileName));
                currentSeed++;
            }
        }

        System.out.printf("Generated %d RCuSP instances in %s (n∈%s, r=%d, %d per n)%n",
                nValues.length * nbInstances,
                outputDir.getPath(),
                Arrays.toString(nValues),
                DEFAULT_R,
                nbInstances);
    }

    /**
     * Command-line entry point.
     *
     * <p>Usage: {@code RCuSPInstanceGenerator [outputDir] [nValuesCSV] [nbInstances]}
     * <ul>
     *   <li>{@code outputDir}    — destination directory (default: {@code data/RCuSP_gen})</li>
     *   <li>{@code nValuesCSV}   — comma-separated task counts (default: 10,20,30,40,50,60,70,80,90,100)</li>
     *   <li>{@code nbInstances}  — instances per n (default: 10)</li>
     * </ul>
     *
     * @param args command-line arguments
     * @throws IOException if any file cannot be written
     */
    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equals("--delay-ratio")) {
            // --delay-ratio outputDir nValuesCSV rhoCSV nbInstances pMin pMax
            String dir = args.length > 1 ? args[1] : "data/RCuSP_DR";
            int[] ns = Arrays.stream((args.length > 2 ? args[2] : "200,400,800,1600").split(","))
                    .map(String::trim).mapToInt(Integer::parseInt).toArray();
            double[] rhos = Arrays.stream((args.length > 3 ? args[3] : "1,4,16,64").split(","))
                    .map(String::trim).mapToDouble(Double::parseDouble).toArray();
            int nb = args.length > 4 ? Integer.parseInt(args[4]) : 5;
            int pLo = args.length > 5 ? Integer.parseInt(args[5]) : 1;
            int pHi = args.length > 6 ? Integer.parseInt(args[6]) : 5;
            new RCuSPInstanceGenerator(DEFAULT_CAPACITY, pLo, pHi, H_MIN, H_MAX)
                    .generateBatchDelayRatio(new File(dir), ns, rhos, nb, 2027L);
            return;
        }
        String outputDir = args.length > 0 ? args[0] : "data/RCuSP";
        String nValuesCSV = args.length > 1 ? args[1] : "200,400,800,1600,3200,4800,6400,9600,12800";
        int nbInstances = args.length > 2 ? Integer.parseInt(args[2]) : 5;

        int[] nValues = Arrays.stream(nValuesCSV.split(","))
                .map(String::trim)
                .mapToInt(Integer::parseInt)
                .toArray();

        RCuSPInstanceGenerator generator = new RCuSPInstanceGenerator();
        generator.generateBatchUniform(new File(outputDir), nValues, nbInstances, 42L);
    }
}
