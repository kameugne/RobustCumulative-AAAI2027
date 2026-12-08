package org.example.maxicp;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Scanner;

/**
 * Data container and parser for CAP benchmark instances.
 */
public class CAPInstance {
    public int nbTasks;
    public int nbCranes;
    public int[] processingTime;
    public int[] delayTimes;
    public int[] position;
    public int[] heights;
    public int[][] transitionTime;
    public int[][] precedence;
    public int horizon;
    public String name;

    /**
     * Creates an in-memory CAP instance.
     */
    public CAPInstance(String name, int nbTasks, int nbCranes, int[] processingTime, int[] delayTimes, int[] position, int[] heights, int horizon, int[][] transitionTime, int[][] precedence) {
        this.name = name;
        this.nbTasks = nbTasks;
        this.nbCranes = nbCranes;
        this.processingTime = processingTime;
        this.delayTimes = delayTimes;
        this.position = position;
        this.heights = heights;
        this.horizon = horizon;
        this.transitionTime = transitionTime;
        this.precedence = precedence;
    }

    /**
     * Loads a CAP instance from a text file.
     *
     * @param fileName path to the input instance file
     * @throws IOException if the file cannot be read
     */
    public CAPInstance(String fileName) throws IOException {
        name = fileName;
        Scanner s = new Scanner(new File(fileName)).useDelimiter("\\s+");
        while (!s.hasNextInt())
            s.nextLine();
        nbTasks = s.nextInt();
        nbCranes = s.nextInt();
        horizon = s.nextInt();
        processingTime = new int[nbTasks];
        delayTimes = new int[nbTasks];
        position = new int[nbTasks];
        heights = new int[nbTasks];
        transitionTime = new int[nbTasks][nbTasks];
        precedence = new int[nbTasks][nbTasks];
        for (int i = 0; i < nbTasks; i++) {
            for (int j = 0; j < nbTasks; j++) {
                precedence[i][j] = 0;
            }
        }
        for (int i = 0; i < nbTasks; i++) {
            processingTime[i] = s.nextInt();
            delayTimes[i] = s.nextInt();
            heights[i] = s.nextInt();
            position[i] = s.nextInt();
        }
        s.nextLine();
        while (!s.hasNextInt())
            s.nextLine();
        for (int i = 0; i < nbTasks; i++) {
            for (int j = 0; j < nbTasks; j++) {
                transitionTime[i][j] = s.nextInt();
            }
        }
        s.nextLine();
        while (!s.hasNextInt())
            s.nextLine();
        while (s.hasNextInt()) {
            int i = s.nextInt();
            int j = s.nextInt();
            precedence[i][j] = s.nextInt();
        }
    }
    @Override
    public String toString() {
        return name + " , " + nbTasks + " , " + nbCranes + " , " + horizon + " , " + Arrays.toString(processingTime) + " , " + Arrays.toString(delayTimes) + " , " + Arrays.toString(heights) + " , " + Arrays.toString(position) +  " , " + Arrays.toString(transitionTime[0]) + " , " + Arrays.toString(transitionTime[nbTasks-1]) + " , " + Arrays.toString(precedence[0]);
    }

    /**
     * Small manual entry point for quick parsing checks.
     */
    public static void main(String[] args) throws IOException {
        CAPInstance data = new CAPInstance("data/CAP/CAP_40_4_1.txt");
        System.out.println(data);
    }

}
