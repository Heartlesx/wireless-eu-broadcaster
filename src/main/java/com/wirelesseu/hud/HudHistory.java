package com.wirelesseu.hud;

/**
 * One sample per second of a broadcaster's input and output, kept as a ring buffer so the last five minutes are
 * always available for the snapshot sent when the panel opens.
 */
public final class HudHistory {
    public static final int MAX_SAMPLES = 300;

    private final long[] ticks = new long[MAX_SAMPLES];
    private final double[] inputEuPerTick = new double[MAX_SAMPLES];
    private final double[] outputEuPerTick = new double[MAX_SAMPLES];
    private int head;
    private int count;

    public void push(long tick, double input, double output) {
        ticks[head] = tick;
        inputEuPerTick[head] = input;
        outputEuPerTick[head] = output;
        head = (head + 1) % MAX_SAMPLES;
        if (count < MAX_SAMPLES) {
            count++;
        }
    }

    public int count() {
        return count;
    }

    public long tick(int orderedIndex) {
        return ticks[index(orderedIndex)];
    }

    public double input(int orderedIndex) {
        return inputEuPerTick[index(orderedIndex)];
    }

    public double output(int orderedIndex) {
        return outputEuPerTick[index(orderedIndex)];
    }

    private int index(int orderedIndex) {
        return Math.floorMod(head - count + orderedIndex, MAX_SAMPLES);
    }
}
