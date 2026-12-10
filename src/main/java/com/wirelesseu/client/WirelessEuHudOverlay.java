package com.wirelesseu.client;

import com.wirelesseu.hud.HudState;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.input.Mouse;

import java.math.BigDecimal;

/**
 * Draggable HUD panel that plots the bound broadcaster's input and output over the recent window.
 *
 * The panel is drawn on the chat overlay layer, which Forge fires after the chat box is painted, so it stays on top
 * of chat while the player can still use the cursor. Every other screen hides it.
 */
public final class WirelessEuHudOverlay {
    private static final int PANEL_WIDTH = 200;
    private static final int PANEL_HEIGHT = 132;
    private static final int COLOR_PANEL = 0xE0101010;
    private static final int COLOR_BORDER = 0xFF3A3A3A;
    private static final int COLOR_SEPARATOR = 0xFF2A2A2A;
    private static final int COLOR_CHART = 0xFF0B0B0B;
    private static final int COLOR_BASELINE = 0xFF333333;
    private static final int COLOR_TITLE = 0xE0E0E0;
    private static final int COLOR_DIM = 0x8A8A8A;
    private static final int COLOR_VALUE = 0xFFFFFF;
    private static final int COLOR_INPUT = 0xFF7ED099;
    private static final int COLOR_OUTPUT = 0xFFE07070;
    private static final int COLOR_INPUT_CHIP = 0xFF5A9E7A;
    private static final int COLOR_OUTPUT_CHIP = 0xFFB05A5A;

    private static int panelX = -1;
    private static int panelY = -1;
    private static boolean positionLoaded;
    private static boolean dragging;
    private static int dragOffsetX;
    private static int dragOffsetY;

    private WirelessEuHudOverlay() {
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.CHAT) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        GuiScreen screen = minecraft.currentScreen;
        if (!HudState.isOpen()) {
            dragging = false;
            return;
        }
        if (screen != null && !(screen instanceof GuiChat)) {
            // Every other screen hides the panel so containers and machine GUIs stay readable.
            dragging = false;
            return;
        }
        if (screen == null && dragging) {
            // In-world the mouse is grabbed, so a drag started in chat cannot be steered here.
            dragging = false;
        }
        draw(minecraft, scaledWidth(minecraft), scaledHeight(minecraft));
    }

    private static void draw(Minecraft minecraft, int screenWidth, int screenHeight) {
        loadPosition();
        if (dragging) {
            panelX = clamp((int) cursorGuiX(minecraft) - dragOffsetX, screenWidth - PANEL_WIDTH);
            panelY = clamp((int) cursorGuiY(minecraft) - dragOffsetY, screenHeight - PANEL_HEIGHT);
        }
        drawPanel(minecraft, panelXAt(screenWidth), panelYAt(screenHeight));
    }

    private static int scaledWidth(Minecraft minecraft) {
        return new ScaledResolution(minecraft).getScaledWidth();
    }

    private static int scaledHeight(Minecraft minecraft) {
        return new ScaledResolution(minecraft).getScaledHeight();
    }

    /** Mouse reports physical pixels; the panel works in GUI-scaled units. */
    static double cursorGuiX(Minecraft minecraft) {
        ScaledResolution resolution = new ScaledResolution(minecraft);
        return Mouse.getX() * (double) resolution.getScaledWidth() / (double) minecraft.displayWidth;
    }

    static double cursorGuiY(Minecraft minecraft) {
        ScaledResolution resolution = new ScaledResolution(minecraft);
        return resolution.getScaledHeight()
                - Mouse.getY() * (double) resolution.getScaledHeight() / (double) minecraft.displayHeight - 1.0D;
    }

    private static void drawPanel(Minecraft minecraft, int x, int y) {
        fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, COLOR_PANEL);
        frame(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, COLOR_BORDER);

        String title = I18n.format("gui.wireless_eu.hud_title");
        text(minecraft, title, x + 6, y + 6, COLOR_TITLE);
        int minutes = WirelessEuClientConfig.windowMinutes();
        String window = I18n.format("gui.wireless_eu.hud_window", minutes);
        text(minecraft, window, x + PANEL_WIDTH - 6 - width(minecraft, window), y + 6, COLOR_DIM);
        fill(x + 6, y + 18, x + PANEL_WIDTH - 6, y + 19, COLOR_SEPARATOR);

        boolean online = HudState.isOnline();
        int total = HudState.sampleCount();
        int visible = Math.min(total, minutes * 60);
        boolean hasData = online && visible > 0;
        String averageLabel = I18n.format("gui.wireless_eu.hud_avg");

        double inputNow = hasData ? HudState.input(total - 1) : 0.0D;
        double outputNow = hasData ? HudState.output(total - 1) : 0.0D;

        fill(x + 6, y + 23, x + 10, y + 27, COLOR_INPUT_CHIP);
        text(minecraft, I18n.format("gui.wireless_eu.hud_in"), x + 13, y + 22, COLOR_DIM);
        text(minecraft, hasData ? formatRate(inputNow) : "--", x + 34, y + 22, COLOR_VALUE);
        text(minecraft, formatAverage(averageLabel, hasData, average(true, total, visible)),
                x + 92, y + 22, COLOR_DIM);

        fill(x + 6, y + 35, x + 10, y + 39, COLOR_OUTPUT_CHIP);
        text(minecraft, I18n.format("gui.wireless_eu.hud_out"), x + 13, y + 34, COLOR_DIM);
        text(minecraft, hasData ? formatRate(outputNow) : "--", x + 34, y + 34, COLOR_VALUE);
        text(minecraft, formatAverage(averageLabel, hasData, average(false, total, visible)),
                x + 92, y + 34, COLOR_DIM);

        int chartX = x + 6;
        int chartY = y + 46;
        int chartWidth = PANEL_WIDTH - 12;
        int chartHeight = 64;
        fill(chartX, chartY, chartX + chartWidth, chartY + chartHeight, COLOR_CHART);
        frame(chartX, chartY, chartX + chartWidth, chartY + chartHeight, COLOR_BORDER);
        int left = chartX + 2;
        int right = chartX + chartWidth - 2;
        int top = chartY + 16;
        int bottom = chartY + chartHeight - 4;
        fill(left, bottom, right, bottom + 1, COLOR_BASELINE);

        if (!online) {
            String offline = I18n.format("gui.wireless_eu.hud_offline");
            text(minecraft, offline, chartX + (chartWidth - width(minecraft, offline)) / 2,
                    chartY + (chartHeight - 8) / 2, COLOR_DIM);
        } else if (visible > 0) {
            drawChart(minecraft, chartX, chartY, left, right, top, bottom, total, visible);
        }

        text(minecraft, I18n.format("gui.wireless_eu.hud_total"), x + 6, y + 116, COLOR_DIM);
        String totalText = online
                ? WirelessEuBroadcasterMachine.formatCompactEu(HudState.storedEu()) + " / "
                + WirelessEuBroadcasterMachine.formatCompactEu(HudState.capacityEu())
                : "-- / --";
        text(minecraft, totalText, x + 42, y + 116, COLOR_VALUE);
    }

    private static void drawChart(Minecraft minecraft, int chartX, int chartY, int left, int right,
                                  int top, int bottom, int total, int visible) {
        double peak = 0.0D;
        for (int index = total - visible; index < total; index++) {
            peak = Math.max(peak, Math.max(HudState.input(index), HudState.output(index)));
        }
        double ceiling = niceCeiling(peak);
        text(minecraft, formatRate(ceiling), chartX + 4, chartY + 3, COLOR_DIM);

        int plotWidth = Math.max(1, right - left - 1);
        int columns = plotWidth + 1;
        int start = total - visible;
        // Collapse samples into screen columns: with 300 points across ~184px several samples share a column,
        // and drawing each of them separately turns the line into a comb of 1px spikes.
        double[] columnInput = new double[columns];
        double[] columnOutput = new double[columns];
        int[] columnCount = new int[columns];
        long[] columnFirstTick = new long[columns];
        long[] columnLastTick = new long[columns];
        for (int offset = 0; offset < visible; offset++) {
            int index = start + offset;
            int column = visible <= 1 ? 0 : (int) Math.round((double) offset * plotWidth / (visible - 1));
            if (columnCount[column] == 0) {
                columnFirstTick[column] = HudState.tick(index);
            }
            columnLastTick[column] = HudState.tick(index);
            columnInput[column] += HudState.input(index);
            columnOutput[column] += HudState.output(index);
            columnCount[column]++;
        }

        int previousColumn = -1;
        int previousInputY = 0;
        int previousOutputY = 0;
        for (int column = 0; column < columns; column++) {
            if (columnCount[column] == 0) {
                continue;
            }
            int x = left + column;
            int inputY = mapY(columnInput[column] / columnCount[column], ceiling, top, bottom);
            int outputY = mapY(columnOutput[column] / columnCount[column], ceiling, top, bottom);
            if (previousColumn >= 0) {
                long tickDelta = columnFirstTick[column] - columnLastTick[previousColumn];
                if (tickDelta > 0L && tickDelta <= 40L) {
                    line(left + previousColumn, previousInputY, x, inputY, COLOR_INPUT);
                    line(left + previousColumn, previousOutputY, x, outputY, COLOR_OUTPUT);
                }
            }
            previousColumn = column;
            previousInputY = inputY;
            previousOutputY = outputY;
        }
    }

    private static int mapY(double value, double ceiling, int top, int bottom) {
        int y = bottom - (int) Math.round(value / ceiling * (bottom - top));
        return Math.max(top, Math.min(bottom, y));
    }

    private static void line(int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int stepX = x0 < x1 ? 1 : -1;
        int stepY = y0 < y1 ? 1 : -1;
        int error = dx + dy;
        while (true) {
            Gui.drawRect(x0, y0, x0 + 1, y0 + 1, color);
            if (x0 == x1 && y0 == y1) {
                return;
            }
            int doubled = 2 * error;
            if (doubled >= dy) {
                error += dy;
                x0 += stepX;
            }
            if (doubled <= dx) {
                error += dx;
                y0 += stepY;
            }
        }
    }

    private static void fill(int left, int top, int right, int bottom, int color) {
        Gui.drawRect(left, top, right, bottom, color);
    }

    private static void frame(int left, int top, int right, int bottom, int color) {
        fill(left, top, right, top + 1, color);
        fill(left, bottom - 1, right, bottom, color);
        fill(left, top, left + 1, bottom, color);
        fill(right - 1, top, right, bottom, color);
    }

    private static void text(Minecraft minecraft, String value, int x, int y, int color) {
        minecraft.fontRenderer.drawString(value, x, y, color);
    }

    private static int width(Minecraft minecraft, String value) {
        return minecraft.fontRenderer.getStringWidth(value);
    }

    private static String formatAverage(String label, boolean hasData, double value) {
        return "(" + label + " " + (hasData ? formatRate(value) : "--") + ")";
    }

    private static String formatRate(double euPerTick) {
        if (euPerTick <= 0.0D) {
            return "0/t";
        }
        return WirelessEuBroadcasterMachine.formatCompactEu(
                BigDecimal.valueOf(euPerTick).toBigInteger()) + "/t";
    }

    private static double average(boolean input, int total, int visible) {
        if (visible <= 0) {
            return 0.0D;
        }
        double sum = 0.0D;
        for (int index = total - visible; index < total; index++) {
            sum += input ? HudState.input(index) : HudState.output(index);
        }
        return sum / visible;
    }

    private static double niceCeiling(double value) {
        if (value <= 0.0D) {
            return 1.0D;
        }
        double magnitude = Math.pow(10.0D, Math.floor(Math.log10(value)));
        double step = magnitude / 2.0D;
        return Math.ceil(value / step) * step;
    }

    private static void loadPosition() {
        if (positionLoaded) {
            return;
        }
        panelX = WirelessEuClientConfig.hudX();
        panelY = WirelessEuClientConfig.hudY();
        positionLoaded = true;
    }

    /** The saved position stays authoritative; a transiently small window only changes where it is drawn. */
    private static int panelXAt(int screenWidth) {
        int configured = panelX < 0 ? screenWidth - PANEL_WIDTH - 10 : panelX;
        return clamp(configured, screenWidth - PANEL_WIDTH);
    }

    private static int panelYAt(int screenHeight) {
        int configured = panelY < 0 ? (int) (screenHeight * 0.45F) : panelY;
        return clamp(configured, screenHeight - PANEL_HEIGHT);
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(value, Math.max(0, max)));
    }

    static boolean beginDrag(double mouseX, double mouseY) {
        if (!HudState.isOpen()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        int x = panelXAt(scaledWidth(minecraft));
        int y = panelYAt(scaledHeight(minecraft));
        if (mouseX < x || mouseX > x + PANEL_WIDTH
                || mouseY < y || mouseY > y + PANEL_HEIGHT) {
            return false;
        }
        dragging = true;
        dragOffsetX = (int) mouseX - x;
        dragOffsetY = (int) mouseY - y;
        return true;
    }

    static boolean isDragging() {
        return dragging;
    }

    static void endDrag() {
        if (!dragging) {
            return;
        }
        dragging = false;
        WirelessEuClientConfig.setHudPosition(panelX, panelY);
    }
}
