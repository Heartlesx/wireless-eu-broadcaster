package com.wirelesseu.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class BroadcasterPowerHistory {
    private static final class Sample {
        final long tick;
        final double input;
        final double output;
        Sample(long tick, double input, double output) {
            this.tick = tick;
            this.input = input;
            this.output = output;
        }

    }
    private final List<Sample> points = new ArrayList<>(300);
    private final double[] sums = new double[3];
    private final double[] peaks = new double[3];
    private boolean dirty;

    int size() { return points.size(); }
    long last() { return points.isEmpty() ? -1 : tick(size() - 1); }
    long tick(int i) { return points.get(i).tick; }
    boolean continuous(int i) { return tick(i) - tick(i - 1) == 20; }
    double value(int i, int column) {
        Sample s = points.get(i);
        return column == 0 ? s.input : column == 1 ? s.output : s.input - s.output;
    }

    void add(long tick, double in, double out) {
        if (tick <= last()) return;
        while (!points.isEmpty() && (tick - tick(0) >= 6000 || size() >= 300)) points.remove(0);
        points.add(new Sample(tick, in, out));
        dirty = true;
    }

    private void update() {
        if (!dirty) return;
        Arrays.fill(sums, 0);
        Arrays.fill(peaks, Double.NEGATIVE_INFINITY);
        for (int i = 0; i < size(); i++) {
            for (int col = 0; col < 3; col++) {
                double v = value(i, col);
                peaks[col] = Math.max(peaks[col], v);
                sums[col] += v;
            }
        }
        dirty = false;
    }

    double mean(int col) { update(); return sums[col] / size(); }
    double peak(int col) { update(); return peaks[col]; }
}
