package com.wirelesseu.client;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/** Coordinates in the terminal's 360 x 302 reference frame. */
final class BroadcasterGuiRenderer {
    static final int WHITE = 0xFFF3F3F3, GREY = 0xFFBDBFC2, DIM = 0xFF888C90, RULE = 0xFF494B4C;
    static final int IN = 0xFF55E8E1, OUT = 0xFFFFBF57, GOOD = 0xFF86DFA5, BAD = 0xFFFF918A;
    private static final ResourceLocation PANEL = new ResourceLocation("wireless_eu", "textures/gui/broadcaster_panel.png");
    private static final ResourceLocation ICONS = new ResourceLocation("wireless_eu", "textures/gui/broadcaster_icons.png");
    private final FontRenderer font;
    private final Minecraft g;

    BroadcasterGuiRenderer(FontRenderer font, Minecraft graphics) {
        this.font = font;
        g = graphics;
    }

    void panel() {
        WirelessEuHudOverlay.texture(g, PANEL, 0, 34, 360, 267, 0, 720, 534, 720, WHITE, 1);
    }

    void icon(int id, int x, int y, int color) {
        WirelessEuHudOverlay.texture(g, ICONS, x, y, 14, 14, id * 48, 48, 48, 480, color, 1);
    }

    void box(int x, int y, int w, int h, int bg, int border) {
        Gui.drawRect(x + 2, y, x + w - 2, y + 1, border);
        Gui.drawRect(x + 2, y + h - 1, x + w - 2, y + h, border);
        Gui.drawRect(x, y + 2, x + 1, y + h - 2, border);
        Gui.drawRect(x + w - 1, y + 2, x + w, y + h - 2, border);
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        for (int dx : new int[]{1, w - 2}) {
            Gui.drawRect(x + dx, y + 1, x + dx + 1, y + 2, border);
            Gui.drawRect(x + dx, y + h - 2, x + dx + 1, y + h - 1, border);
        }
    }

    void text(String s, int x, int y, int w, int color) { label(s, x, y, w, color, 0); }
    void right(String s, int x, int y, int w, int color) { label(s, x - w, y, w, color, 2); }
    void center(String s, int x, int y, int w, int color) { label(s, x - w / 2, y, w, color, 1); }

    private void label(String s, int x, int y, int w, int color, int align) {
        if (font.getStringWidth(s) > w) s = font.trimStringToWidth(s, Math.max(0, w - font.getStringWidth("…"))) + "…";
        font.drawString(s, x + (w - font.getStringWidth(s)) * align / 2, y, color, false);
    }

    void reading(String value, int x, int color) {
        int end = 0;
        int units = 0;
        while (end < value.length()) {
            char c = value.charAt(end);
            if (c != '.' && (c < '0' || c > '9')) break;
            units += c == '.' ? 4 : 9;
            end++;
        }
        int h = Math.min(29, 90 * 14 / Math.max(1, units));
        int start = x - units * h / 28, advance = 0;
        for (int j = 0; j < end; j++) {
            char c = value.charAt(j);
            int id = c == '.' ? 10 : c - '0';
            int next = advance + (id == 10 ? 4 : 9);
            WirelessEuHudOverlay.texture(g, WirelessEuHudOverlay.DIGITS, start + advance * h / 14,
                    113 - h / 2, next * h / 14 - advance * h / 14, h, id * 128, id == 10 ? 56 : 128,
                    192, 1408, color, 1);
            advance = next;
        }
        center((value.substring(end) + " EU/t").trim(), x, 137, 98, GREY);
    }
}
