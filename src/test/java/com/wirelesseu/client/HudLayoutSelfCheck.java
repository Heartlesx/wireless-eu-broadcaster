package com.wirelesseu.client;

public final class HudLayoutSelfCheck {
    public static void main(String[] args) throws java.io.IOException {
        checkTexture("hud_background", 200, 132);
        checkTexture("hud_digits", 1408, 192);
        for (int scale = 75; scale <= 150; scale++) {
            HudLayout layout = new HudLayout(427, 241, scale, 999, 999);
            int barWidth = layout.signalWidth();
            int gap = layout.signalLeft(1) - layout.signalLeft(0) - barWidth;
            check(barWidth >= 1 && gap >= 1);
            check(layout.signalLeft(2) - layout.signalLeft(1) == barWidth + gap);
            check(layout.signalLeft(2) + barWidth < layout.px(20));
            check(layout.px(12) < layout.px(15) && layout.px(10) < layout.px(12) && layout.px(8) < layout.px(10));
            check(layout.width == scale * 2 && layout.height == Math.round(1.32F * scale));
            check(layout.x + layout.width == 427 && layout.y + layout.height == 241);
            check(layout.contains(layout.x, layout.y) && layout.contains(426.9, 240.9));
            check(!layout.contains(layout.x - 1, 240) && !layout.contains(427, 240));
            check(!layout.contains(426, layout.y - 1) && !layout.contains(426, 241));
        }
        HudLayout small = new HudLayout(120, 60, 150, 123, 456);
        check(small.width <= 120 && small.height <= 60 && small.y == 0);
        check(new HudLayout(400, 300, 100, -1, -1).x == 190);
        check(HudLayout.net(true, 61080, 30560) == 30520);
        check(HudLayout.net(true, 10, 15) == -5);
        check(HudLayout.net(true, 5, 5) == 0);
        check(Double.isNaN(HudLayout.net(false, 5, 0)));
    }

    private static void checkTexture(String name, int width, int height) throws java.io.IOException {
        String path = "/assets/wireless_eu/textures/gui/" + name + ".png";
        try (java.io.InputStream stream = HudLayoutSelfCheck.class.getResourceAsStream(path)) {
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(stream);
            if (name.equals("hud_digits")) {
                for (int digit = 0; digit < 11; digit++) {
                    int edges = 0;
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < 128; x++) {
                            int alpha = image.getRGB(digit * 128 + x, y) >>> 24;
                            if (x < 3 || x >= 125 || y < 3 || y >= 189) check(alpha == 0);
                            if (alpha > 0 && alpha < 255) edges++;
                        }
                    }
                    check(edges > 50);
                }
                check(HudLayoutSelfCheck.class.getResource(path + ".mcmeta") != null);
            }
            check(image.getWidth() == width && image.getHeight() == height);
        }
    }

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError();
    }
}
