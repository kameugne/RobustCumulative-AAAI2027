package org.example.maxicp;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data container and parser for RCuSP benchmark instances.
 */
public class RCuSPInstance {
    public String name;
    public int capacity;
    public int numberOfTasks;
    public int order;
    public int[] heights;
    public int[] processingTimes;
    public int[] delayTimes;
    int processingTimesSum;

    /**
     * Creates an in-memory RCuSP instance.
     */
    public RCuSPInstance(String name, int capacity, int numberOfTasks, int order, int[] processingTimes, int[] delayTimes,  int[] heights) {
        this.name = name;
        this.capacity = capacity;
        this.numberOfTasks = numberOfTasks;
        this.order = order;
        this.processingTimes = processingTimes;
        this.delayTimes = delayTimes;
        this.heights = heights;
    }

    /**
     * Loads an RCuSP instance from a text file.
     *
     * <p>Supports both benchmark layouts used in this repository:
     * <ul>
     *   <li>{@code n r C} followed by {@code n} triples {@code p_i d_i h_i}</li>
     *   <li>{@code n} then {@code C} followed by {@code n} triples {@code p_i d_i h_i};
     *       in that case {@code r} is inferred from the filename when available</li>
     * </ul>
     *
     * @param fileName path to the input instance file
     * @throws IOException if the file cannot be read
     */
    public RCuSPInstance(String fileName) throws IOException {
        name = fileName;
        List<Integer> values = new ArrayList<>();
        try (Scanner s = new Scanner(new File(fileName)).useDelimiter("\\s+")) {
            while (s.hasNext()) {
                if (s.hasNextInt()) {
                    values.add(s.nextInt());
                } else {
                    s.next();
                }
            }
        }

        if (values.size() < 2) {
            throw new IOException("Invalid RCuSP instance format: " + fileName);
        }

        numberOfTasks = values.get(0);
        int expectedLegacyTokenCount = 3 * numberOfTasks + 3;
        int expectedCurrentTokenCount = 3 * numberOfTasks + 2;
        int dataStartIndex;

        if (values.size() == expectedLegacyTokenCount) {
            order = values.get(1);
            capacity = values.get(2);
            dataStartIndex = 3;
        } else if (values.size() == expectedCurrentTokenCount) {
            order = inferOrder(fileName);
            capacity = values.get(1);
            dataStartIndex = 2;
        } else {
            throw new IOException("Unexpected RCuSP token count in " + fileName
                    + ": expected " + expectedLegacyTokenCount + " or " + expectedCurrentTokenCount
                    + " integers, found " + values.size());
        }

        processingTimes = new int[numberOfTasks];
        delayTimes = new int[numberOfTasks];
        heights = new int[numberOfTasks];
        processingTimesSum = 0;
        for (int i = 0; i < numberOfTasks; i++) {
            int offset = dataStartIndex + 3 * i;
            processingTimes[i] = values.get(offset);
            delayTimes[i] = values.get(offset + 1);
            heights[i] = values.get(offset + 2);
            processingTimesSum += processingTimes[i] + delayTimes[i];
        }
    }

    private static int inferOrder(String fileName) {
        Matcher matcher = Pattern.compile("RCuSP_\\d+_(\\d+)_\\d+\\.txt$").matcher(new File(fileName).getName());
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return 1;
    }
    /**
     * Returns a coarse upper bound horizon used by the models.
     *
     * @return sum of processing and delay times over all activities
     */
    public int horizon() { return processingTimesSum;}
    @Override
    public String toString() {return name + " , " + numberOfTasks + " , "  + order + " , " + capacity + " , " + Arrays.toString(heights) + " , " + Arrays.toString(delayTimes) + " , " + Arrays.toString(processingTimes);}
}