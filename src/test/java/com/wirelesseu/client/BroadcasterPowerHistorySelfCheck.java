package com.wirelesseu.client;

public final class BroadcasterPowerHistorySelfCheck {
    public static void main(String[] args) {
        BroadcasterPowerHistory h = new BroadcasterPowerHistory();
        h.add(100, 8, 7);
        h.add(140, 6, 1);
        h.add(140, 6, 1);
        if (h.size() != 2 || h.mean(2) != 3 || h.peak(2) != 5 || h.continuous(1)) throw new AssertionError();
        h.add(6400, 1, 4);
        if (h.size() != 1 || h.peak(2) != -3) throw new AssertionError();
        for (int i = 1; i <= 400; i++) h.add(6400 + i * 20, i, i + 1);
        if (h.size() != 300 || !h.continuous(1) || h.mean(2) != -1 || h.peak(0) != 400) throw new AssertionError();
    }
}
