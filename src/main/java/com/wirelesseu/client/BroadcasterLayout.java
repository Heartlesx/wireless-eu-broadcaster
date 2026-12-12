package com.wirelesseu.client;

record BroadcasterLayout(int x, int y, double scale, int rows) {
    static BroadcasterLayout fit(int width, int height, double gui, int percent) {
        double pixels = height * gui;
        double target = Math.min(height * .71, (height * .39 + 210 / gui)) / 302;
        double limit = Math.min((width - 8) / 360.0, (height - 8) / 302.0);
        double scale = Math.min(limit, Math.max(1.42 / gui, target * percent / 100));
        return new BroadcasterLayout((int) ((width - 360 * scale) / 2), (int) ((height - 302 * scale) / 2),
                scale, pixels < 900 || scale * gui < 1.8 ? 4 : 5);
    }

    int rowHeight() { return 140 / rows; }
    int localX(double px) { return (int) Math.floor((px - x) / scale + 1e-6); }
    int localY(double py) { return (int) Math.floor((py - y) / scale + 1e-6); }
}
