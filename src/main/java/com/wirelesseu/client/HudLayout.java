package com.wirelesseu.client;

/** GUI-space bounds shared by rendering, dragging and mouse hit tests. */
final class HudLayout {
    final float scale;
    final int x, y, width, height;

    HudLayout(int screenWidth, int screenHeight, int percent, int savedX, int savedY) {
        scale = Math.min(percent / 100F, Math.min(screenWidth / 200F, screenHeight / 132F));
        width = px(200);
        height = px(132);
        int maxX = screenWidth - width;
        int maxY = screenHeight - height;
        x = Math.max(0, Math.min(savedX < 0 ? maxX - 10 : savedX, maxX));
        y = Math.max(0, Math.min(savedY < 0 ? (int) (screenHeight * 0.45F) : savedY, maxY));
    }

    int px(int units) {
        return Math.round(units * scale);
    }

    int signalWidth() {
        return Math.max(1, px(2));
    }

    int signalLeft(int index) {
        // Round the bar and gap separately so adjoining edges never collapse at 75%.
        return px(8) + index * (signalWidth() + Math.max(1, px(1)));
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    static double net(boolean hasData, double input, double output) {
        return hasData ? input - output : Double.NaN;
    }
}
