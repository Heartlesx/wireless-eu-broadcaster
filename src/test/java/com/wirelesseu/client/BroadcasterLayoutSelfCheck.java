package com.wirelesseu.client;

public final class BroadcasterLayoutSelfCheck {
    public static void main(String[] args) {
        for (int[] size : new int[][]{{1366,768},{1600,900},{1920,1080},{2560,1440},{3440,1440},{3840,2160},{854,480},{480,320}}) {
            for (int gui = 1; gui <= 6; gui++) {
                int w = size[0] / gui, h = size[1] / gui;
                if (w < 320 || h < 240) continue;
                for (int percent = 75; percent <= 150; percent += 5) {
                    BroadcasterLayout a = BroadcasterLayout.fit(w, h, gui, percent);
                    if (a.x() < 0 || a.y() < 0 || a.x() + a.scale() * 360 > w || a.y() + a.scale() * 302 > h
                            || a.rows() * a.rowHeight() > 140 || a.rows() < 4) throw new AssertionError(a);
                    if (a.localX(a.x() + a.scale() * 335) != 335 || a.localY(a.y() + a.scale() * 279) != 279)
                        throw new AssertionError("hit testing " + a);
                }
            }
        }
    }
}
