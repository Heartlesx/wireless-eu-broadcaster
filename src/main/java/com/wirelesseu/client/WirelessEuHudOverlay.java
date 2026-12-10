package com.wirelesseu.client;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.hud.HudState;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.math.BigDecimal;

/**
 * Draggable HUD panel that plots the bound broadcaster's input and output over the recent window.
 *
 * The panel is hidden while any screen is open, so the inventory and machine GUIs stay readable.
 */
@Mod.EventBusSubscriber(modid = WirelessEuMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WirelessEuHudOverlay implements IGuiOverlay {
    private static final int PANEL_WIDTH = 200;
    private static final int PANEL_HEIGHT = 132;
    private static final int COLOR_PANEL = 0xE0101010;
    private static final int COLOR_BORDER = 0xFF3A3A3A;
    private static final int COLOR_SEPARATOR = 0xFF2A2A2A;
    private static final int COLOR_CHART = 0xFF0B0B0B;
    private static final int COLOR_BASELINE = 0xFF333333;
    private static final int COLOR_TITLE = 0xFFE0E0E0;
    private static final int COLOR_DIM = 0xFF8A8A8A;
    private static final int COLOR_VALUE = 0xFFFFFFFF;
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
    private static ModConfig config;

    @SubscribeEvent
    public static void registerOverlay(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("wireless_eu_hud", new WirelessEuHudOverlay());
    }

    @SubscribeEvent
    public static void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == WirelessEuClientConfig.SPEC) {
            config = event.getConfig();
        }
    }

    /**
     * Called from the chat-screen render hook, where the cursor is free and the panel can be dragged.
     */
    static void drawOverScreen(GuiGraphics graphics) {
        Minecraft minecraft = Minecraft.getInstance();
        draw(graphics, minecraft, minecraft.getWindow().getGuiScaledWidth(),
                minecraft.getWindow().getGuiScaledHeight());
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen screen = minecraft.screen;
        if (!HudState.isOpen()) {
            dragging = false;
            return;
        }
        if (screen != null) {
            // Chat is rendered by onScreenRender on top of the screen; every other screen hides the panel.
            if (!(screen instanceof ChatScreen)) {
                dragging = false;
            }
            return;
        }
        if (dragging) {
            // In-world the mouse is grabbed, so a drag started in chat cannot be steered here.
            dragging = false;
        }
        draw(graphics, minecraft, screenWidth, screenHeight);
    }

    private static void draw(GuiGraphics graphics, Minecraft minecraft, int screenWidth, int screenHeight) {
        loadPosition();
        if (dragging) {
            panelX = clamp((int) cursorGuiX(minecraft) - dragOffsetX, screenWidth - PANEL_WIDTH);
            panelY = clamp((int) cursorGuiY(minecraft) - dragOffsetY, screenHeight - PANEL_HEIGHT);
        }
        drawPanel(graphics, minecraft.font, panelXAt(screenWidth), panelYAt(screenHeight));
    }

    /** MouseHandler reports physical pixels; the panel works in GUI-scaled units. */
    static double cursorGuiX(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        return minecraft.mouseHandler.xpos() * (double) window.getGuiScaledWidth() / (double) window.getScreenWidth();
    }

    static double cursorGuiY(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        return minecraft.mouseHandler.ypos() * (double) window.getGuiScaledHeight() / (double) window.getScreenHeight();
    }

    private static void drawPanel(GuiGraphics graphics, Font font, int x, int y) {
        graphics.fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, COLOR_PANEL);
        frame(graphics, x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, COLOR_BORDER);

        Component title = Component.translatable("gui.wireless_eu.hud_title");
        graphics.drawString(font, title, x + 6, y + 6, COLOR_TITLE, false);
        int minutes = WirelessEuClientConfig.windowMinutes();
        Component window = Component.translatable("gui.wireless_eu.hud_window", minutes);
        graphics.drawString(font, window, x + PANEL_WIDTH - 6 - font.width(window), y + 6, COLOR_DIM, false);
        graphics.fill(x + 6, y + 18, x + PANEL_WIDTH - 6, y + 19, COLOR_SEPARATOR);

        boolean online = HudState.isOnline();
        int total = HudState.sampleCount();
        int visible = Math.min(total, minutes * 60);
        boolean hasData = online && visible > 0;
        String averageLabel = Component.translatable("gui.wireless_eu.hud_avg").getString();

        double inputNow = hasData ? HudState.input(total - 1) : 0.0D;
        double outputNow = hasData ? HudState.output(total - 1) : 0.0D;

        graphics.fill(x + 6, y + 23, x + 10, y + 27, COLOR_INPUT_CHIP);
        graphics.drawString(font, Component.translatable("gui.wireless_eu.hud_in"), x + 13, y + 22, COLOR_DIM, false);
        graphics.drawString(font, hasData ? formatRate(inputNow) : "--", x + 34, y + 22, COLOR_VALUE, false);
        graphics.drawString(font, formatAverage(averageLabel, hasData, average(true, total, visible)),
                x + 92, y + 22, COLOR_DIM, false);

        graphics.fill(x + 6, y + 35, x + 10, y + 39, COLOR_OUTPUT_CHIP);
        graphics.drawString(font, Component.translatable("gui.wireless_eu.hud_out"), x + 13, y + 34, COLOR_DIM, false);
        graphics.drawString(font, hasData ? formatRate(outputNow) : "--", x + 34, y + 34, COLOR_VALUE, false);
        graphics.drawString(font, formatAverage(averageLabel, hasData, average(false, total, visible)),
                x + 92, y + 34, COLOR_DIM, false);

        int chartX = x + 6;
        int chartY = y + 46;
        int chartWidth = PANEL_WIDTH - 12;
        int chartHeight = 64;
        graphics.fill(chartX, chartY, chartX + chartWidth, chartY + chartHeight, COLOR_CHART);
        frame(graphics, chartX, chartY, chartX + chartWidth, chartY + chartHeight, COLOR_BORDER);
        int left = chartX + 2;
        int right = chartX + chartWidth - 2;
        int top = chartY + 16;
        int bottom = chartY + chartHeight - 4;
        graphics.fill(left, bottom, right, bottom + 1, COLOR_BASELINE);

        if (!online) {
            Component offline = Component.translatable("gui.wireless_eu.hud_offline");
            graphics.drawString(font, offline, chartX + (chartWidth - font.width(offline)) / 2,
                    chartY + (chartHeight - 8) / 2, COLOR_DIM, false);
        } else if (visible > 0) {
            drawChart(graphics, font, chartX, chartY, left, right, top, bottom, total, visible);
        }

        graphics.drawString(font, Component.translatable("gui.wireless_eu.hud_total"), x + 6, y + 116,
                COLOR_DIM, false);
        String totalText = online
                ? WirelessEuBroadcasterMachine.formatCompactEu(HudState.storedEu()) + " / "
                + WirelessEuBroadcasterMachine.formatCompactEu(HudState.capacityEu())
                : "-- / --";
        graphics.drawString(font, totalText, x + 42, y + 116, COLOR_VALUE, false);
    }

    private static void drawChart(GuiGraphics graphics, Font font, int chartX, int chartY, int left, int right,
                                  int top, int bottom, int total, int visible) {
        double peak = 0.0D;
        for (int index = total - visible; index < total; index++) {
            peak = Math.max(peak, Math.max(HudState.input(index), HudState.output(index)));
        }
        double ceiling = niceCeiling(peak);
        graphics.drawString(font, formatRate(ceiling), chartX + 4, chartY + 3, COLOR_DIM, false);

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
                    line(graphics, left + previousColumn, previousInputY, x, inputY, COLOR_INPUT);
                    line(graphics, left + previousColumn, previousOutputY, x, outputY, COLOR_OUTPUT);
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

    private static void line(GuiGraphics graphics, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int stepX = x0 < x1 ? 1 : -1;
        int stepY = y0 < y1 ? 1 : -1;
        int error = dx + dy;
        while (true) {
            graphics.fill(x0, y0, x0 + 1, y0 + 1, color);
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

    private static void frame(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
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
        Window window = Minecraft.getInstance().getWindow();
        int x = panelXAt(window.getGuiScaledWidth());
        int y = panelYAt(window.getGuiScaledHeight());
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
        if (config != null) {
            config.save();
        }
    }
}
