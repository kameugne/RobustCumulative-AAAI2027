package org.example.maxicp;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Random;

/**
 * Instance generator for the Crane Assignment Problem (CAP).
 *
 * <p>Each generated instance follows the format described in
 * "A Declarative Paradigm for Robust Cumulative Scheduling":
 * <pre>
 *   Line 1        : {@code n  k}          — number of tasks and number of cranes.
 *   Line 2        : {@code horizon}        — scheduling horizon (upper-bound on makespan).
 *   Lines 3..n+2  : {@code p_i  d_i  h_i  pos_i}
 *                   processing time, maximum delay, height (always 1), position on the rail.
 *   Line n+3      : "Transition"
 *   Lines n+4..   : n×n transition-time matrix (one row per line).
 *   After matrix  : "Precedence"
 *   Remaining     : {@code i  j  1} — precedence pair (task i must finish before task j starts).
 * </pre>
 *
 * <h2>Generation rules</h2>
 * <ul>
 *   <li>Positions: drawn independently and uniformly from {@code [1, n]}.</li>
 *   <li>Processing times: {@code p_i ~ Uniform[P_MIN, P_MAX]}.</li>
 *   <li>Delays: {@code d_i ~ Uniform[0, floor(p_i * MAX_DELAY_RATIO)]}.</li>
 *   <li>Heights: all equal to 1 (each task occupies one crane slot).</li>
 *   <li>Transition time: {@code t[i][j] = floor(|pos_i − pos_j| / TRANSITION_DIVISOR)}.</li>
 *   <li>Precedences: consecutive pairs {@code (0,1), (2,3), …, (n−2, n−1)} — tasks are
 *       grouped into {@code n/2} precedence-linked pairs.</li>
 *   <li>Horizon: {@code sum(p_i + d_i)} — a tight sequential upper bound.</li>
 * </ul>
 */
public class CAPInstanceGenerator {

    private static final String SMALL = "small";
    private static final String MEDIUM = "medium";
    private static final String LARGE = "large";

    /** Minimum processing time (time units). */
    public static final int P_MIN = 1_000;
    /** Maximum processing time (time units). */
    public static final int P_MAX = 50_000;
    /** Maximum delay as a fraction of the processing time. */
    public static final double MAX_DELAY_RATIO = 1.0;
    /**
     * Divisor used to convert position distance into transition time:
     * {@code t[i][j] = floor(|pos_i − pos_j| / TRANSITION_DIVISOR)}.
     */
    public static final int TRANSITION_DIVISOR = 4;

    private final int pMin;
    private final int pMax;
    private final double maxDelayRatio;

    /**
     * Creates a generator with default parameters.
     */
    public CAPInstanceGenerator() {
        this(P_MIN, P_MAX, MAX_DELAY_RATIO);
    }

    /**
     * Creates a generator with explicit parameters.
     *
     * @param pMin          minimum processing time (inclusive)
     * @param pMax          maximum processing time (inclusive)
     * @param maxDelayRatio maximum delay as a fraction of {@code p_i} (e.g. {@code 0.25})
     */
    public CAPInstanceGenerator(int pMin, int pMax, double maxDelayRatio) {
        this.pMin = pMin;
        this.pMax = pMax;
        this.maxDelayRatio = maxDelayRatio;
    }

    /**
     * Generates one CAP instance in memory.
     *
     * <p>The number of tasks {@code n} must be even so that all tasks can be grouped
     * into precedence-linked pairs.
     *
     * @param n    number of tasks (must be even)
     * @param k    number of cranes (capacity)
     * @param seed random seed for reproducibility
     * @return a fully populated {@link CAPInstance}
     * @throws IllegalArgumentException if {@code n} is odd
     */
    public CAPInstance generate(int n, int k, long seed) {
        if (n % 2 != 0) {
            throw new IllegalArgumentException("n must be even for precedence pairing, got: " + n);
        }
        Random rng = new Random(seed);

        int[] processingTime = new int[n];
        int[] delayTimes     = new int[n];
        int[] heights        = new int[n];
        int[] position       = new int[n];

        // Draw task parameters.
        for (int i = 0; i < n; i++) {
            processingTime[i] = pMin + rng.nextInt(pMax - pMin + 1);
            int maxDelay = (int) Math.floor(processingTime[i] * maxDelayRatio);
            delayTimes[i] = maxDelay > 0 ? rng.nextInt(maxDelay + 1) : 0;
            heights[i]   = 1;                           // every task uses one crane
            position[i]  = 1 + rng.nextInt(n);          // uniform in [1, n]
        }

        // Transition matrix: t[i][j] = floor(|pos_i - pos_j| / TRANSITION_DIVISOR).
        int[][] transitionTime = new int[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                transitionTime[i][j] =
                        Math.abs(position[i] - position[j]) / TRANSITION_DIVISOR;
            }
        }

        // Precedences: consecutive pairs (2k, 2k+1).
        int nbPrecedences = n / 2;
        int[][] precedence = new int[n][n];
        for (int pair = 0; pair < nbPrecedences; pair++) {
            precedence[2 * pair][2 * pair + 1] = 1;
        }

        // Horizon: tight sequential upper bound = sum(p_i + d_i).
        long horizon = 0;
        for (int i = 0; i < n; i++) {
            horizon += processingTime[i] + delayTimes[i];
        }

        String name = String.format("CAP_%d_%d_%d", n, k, seed);
        return new CAPInstance(name, n, k, processingTime, delayTimes,
                position, heights, (int) horizon, transitionTime, precedence);
    }

    /**
     * Writes a single CAP instance to a file.
     *
     * @param instance the instance to serialise
     * @param file     target file (created or overwritten)
     * @throws IOException if the file cannot be written
     */
    public static void writeToFile(CAPInstance instance, File file) throws IOException {
        file.getParentFile().mkdirs();
        try (PrintWriter pw = new PrintWriter(new FileWriter(file))) {
            pw.printf("%d %d%n", instance.nbTasks, instance.nbCranes);
            pw.printf("%d%n", instance.horizon);

            for (int i = 0; i < instance.nbTasks; i++) {
                pw.printf("%d %d %d %d%n",
                        instance.processingTime[i],
                        instance.delayTimes[i],
                        instance.heights[i],
                        instance.position[i]);
            }

            pw.println("Transition");
            for (int i = 0; i < instance.nbTasks; i++) {
                StringBuilder sb = new StringBuilder();
                for (int j = 0; j < instance.nbTasks; j++) {
                    if (j > 0) sb.append(' ');
                    sb.append(instance.transitionTime[i][j]);
                }
                pw.println(sb);
            }

            pw.println("Precedence");
            for (int i = 0; i < instance.nbTasks; i++) {
                for (int j = 0; j < instance.nbTasks; j++) {
                    if (instance.precedence[i][j] == 1) {
                        pw.printf("%d %d 1%n", i, j);
                    }
                }
            }
        }
    }







    /**
     * Generates a batch of CAP instances directly to the output directory (flat structure, no categories).
     *
     * <p>File names follow the convention {@code CAP_{n}_{k}_{instance}.txt}.
     *
     * @param outputDir   destination directory (created if absent)
     * @param nValues     array of task-count values to generate
     * @param kValues     array of crane counts to combine with each n
     * @param nbInstances number of instances per {@code (n, k)} combination
     * @param baseSeed    base random seed
     * @throws IOException if any file cannot be written
     */
    public void generateBatchFlat(File outputDir,
                                  int[] nValues,
                                  int[] kValues,
                                  int nbInstances,
                                  long baseSeed) throws IOException {
        outputDir.mkdirs();
        int total = 0;
        for (int n : nValues) {
            for (int k : kValues) {
                for (int inst = 1; inst <= nbInstances; inst++) {
                    long seed = baseSeed + (long) inst;
                    CAPInstance instance = generate(n, k, seed);
                    String fileName = String.format("CAP_%d_%d_%d.txt", n, k, inst);
                    writeToFile(instance, new File(outputDir, fileName));
                    total++;
                }
            }
        }
        System.out.printf("Generated %d CAP instances in %s (flat)%n", total, outputDir.getPath());
    }

    /**
     * Command-line entry point.
     *
     * <p>Usage: {@code CAPInstanceGenerator [outputDir] [nbInstances]}
     * <ul>
     *   <li>{@code outputDir}   — destination directory (default: {@code data/CAP})</li>
     *   <li>{@code nbInstances} — number of instances per (n,k) combination (default: 30)</li>
     *   <li>output layout       — flat structure without small/medium/large subdirectories</li>
     * </ul>
     *
     * @param args command-line arguments
     * @throws IOException if any file cannot be written
     */
    public static void main(String[] args) throws IOException {
        String outputDir   = args.length > 0 ? args[0] : "data/CAP";
        int    nbInstances = args.length > 1 ? Integer.parseInt(args[1]) : 10;

        // n values: multiples of 2 so every task has a precedence partner.
        int[] nValues = {12,14,16,18,20,22};
        int[] kValues = {2};

        CAPInstanceGenerator generator = new CAPInstanceGenerator();
        generator.generateBatchFlat(new File(outputDir), nValues, kValues, nbInstances, 42L);
    }
}

