package com.wirelesseu.client;

import com.wirelesseu.hud.HudState;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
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
    private static final ResourceLocation BACKGROUND = new ResourceLocation("wireless_eu", "textures/gui/hud_background.png");
    static final ResourceLocation DIGITS = new ResourceLocation("wireless_eu", "textures/gui/hud_digits.png");
    private static final int[] GRID_ROWS = {20, 56, 79, 94, 110};
    private static final int COLOR_SEPARATOR = 0x28C0DCDC;
    private static final int COLOR_TITLE = 0xFFE3EBE7;
    private static final int COLOR_DIM = 0xFFC1D0D1;
    private static final int COLOR_VALUE = 0xFFEFF8FF;
    private static final int COLOR_INPUT = 0xFF64EFDC;
    private static final int COLOR_OUTPUT = 0xFFFFB969;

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
            panelX = Math.max(0, (int) cursorGuiX(minecraft) - dragOffsetX);
            panelY = Math.max(0, (int) cursorGuiY(minecraft) - dragOffsetY);
        }
        HudLayout layout = new HudLayout(screenWidth, screenHeight, WirelessEuClientConfig.scale(), panelX, panelY);
        if (dragging) {
            panelX = layout.x;
            panelY = layout.y;
        }
        boolean blend = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        try {
            drawPanel(minecraft, layout);
        } finally {
            GlStateManager.color(1F, 1F, 1F, 1F);
            if (blend) {
                GlStateManager.enableBlend();
            } else {
                GlStateManager.disableBlend();
            }
        }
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

    private static void drawPanel(Minecraft minecraft, HudLayout h) {
        int x = h.x;
        int y = h.y;
        texture(minecraft, BACKGROUND, x, y, h.width, h.height, 0, 200, 132, 200, 0xFFFFFFFF,
                WirelessEuClientConfig.backgroundOpacity() / 100F);
        int minutes = WirelessEuClientConfig.windowMinutes();
        for (int i = 0; i < 3; i++) {
            int barX = x + h.signalLeft(i);
            fill(barX, y + h.px(12 - i * 2), barX + h.signalWidth(), y + h.px(15), COLOR_INPUT);
        }
        label(minecraft, h, tr("title"), 20, 7, 88, COLOR_TITLE, false);
        label(minecraft, h, tr("window", minutes), 110, 7, 82, COLOR_DIM, true);
        int left = x + h.px(8);
        int right = x + h.px(192);
        int top = y + h.px(65);
        int bottom = y + h.px(109);
        for (int row : GRID_ROWS) {
            int gridY = y + h.px(row);
            fill(left, gridY, right, gridY + 1, COLOR_SEPARATOR);
        }
        fill(x + h.px(100), y + h.px(26), x + h.px(100) + 1, y + h.px(52), COLOR_SEPARATOR);

        boolean online = HudState.isOnline();
        int total = HudState.sampleCount();
        int visible = Math.min(total, minutes * 60);
        boolean hasData = online && visible > 0;
        double input = hasData ? HudState.input(total - 1) : 0;
        double output = hasData ? HudState.output(total - 1) : 0;
        reading(minecraft, h, 8, tr("in"), COLOR_INPUT, hasData, input, average(true, total, visible));
        reading(minecraft, h, 108, tr("out"), COLOR_OUTPUT, hasData, output, average(false, total, visible));
        if (!online) {
            label(minecraft, h, tr("offline"), 8, 82, 184, COLOR_DIM, false);
        } else if (visible > 0) {
            drawChart(minecraft, h, left, right, top, bottom, total, visible);
        }

        double net = HudLayout.net(hasData, input, output);
        String sign = net > 0 ? "+" : net < 0 ? "-" : "";
        String rate = hasData ? sign + formatRate(Math.abs(net)) : "--";
        label(minecraft, h, tr("net") + " " + rate, 8, 117, 86,
                net > 0 ? COLOR_INPUT : net < 0 ? COLOR_OUTPUT : COLOR_DIM, false);
        String stored = online ? WirelessEuBroadcasterMachine.formatCompactEu(HudState.storedEu()) + " / "
                + WirelessEuBroadcasterMachine.formatCompactEu(HudState.capacityEu()) : "-- / --";
        label(minecraft, h, stored, 97, 117, 95, COLOR_VALUE, true);
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gui.wireless_eu.hud_" + key, args);
    }

    private static void reading(Minecraft minecraft, HudLayout h, int start, String name, int color,
                                boolean hasData, double now, double mean) {
        label(minecraft, h, name, start, 32, 19, color, false);
        String value = hasData ? formatRate(now) : "--";
        int count = 0;
        int units = 0;
        while (count < value.length()) {
            char ch = value.charAt(count);
            if (ch != '.' && (ch < '0' || ch > '9')) break;
            units += ch == '.' ? 4 : 9;
            count++;
        }
        int origin = start + 21;
        int x = h.x + h.px(origin);
        int suffix = origin;
        if (count > 0) {
            float factor = Math.min(1F, 41F / units);
            int height = Math.max(1, Math.round(h.px(14) * factor));
            int offset = 0;
            for (int i = 0; i < count; i++) {
                char ch = value.charAt(i);
                int index = ch == '.' ? 10 : ch - '0';
                int next = offset + (index == 10 ? 4 : 9);
                int pos = Math.round(offset * factor * h.scale);
                int width = Math.round(next * factor * h.scale) - pos;
                texture(minecraft, DIGITS, x + pos, h.y + h.px(42) - height, Math.max(1, width), height,
                        index * 128, index == 10 ? 56 : 128, 192, 1408, color, 1F);
                offset = next;
            }
            suffix += Math.round(units * factor) + 1;
        }
        label(minecraft, h, value.substring(count), suffix, 33, start + 84 - suffix, color, false);
        label(minecraft, h, tr("avg") + " " + (hasData ? formatRate(mean) : "--"), origin, 45, 63, COLOR_DIM, false);
    }

    private static void label(Minecraft minecraft, HudLayout h, String value, int left, int top, int limit,
                              int color, boolean alignRight) {
        int width = minecraft.fontRenderer.getStringWidth(value);
        float scale = Math.min(h.scale, (float) h.px(limit) / Math.max(1, width));
        int x = h.x + (alignRight ? h.px(left + limit) - Math.round(width * scale) : h.px(left));
        int y = h.y + h.px(top);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate((float) x, (float) y, 0F);
            GlStateManager.scale(scale, scale, 1F);
            minecraft.fontRenderer.drawString(value, 0, 0, color);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    static void texture(Minecraft minecraft, ResourceLocation image, int x, int y, int width, int height,
                                int u, int sourceWidth, int sourceHeight, int atlasWidth, int color, float alpha) {
        float red = ((color >> 16) & 255) / 255F;
        float green = ((color >> 8) & 255) / 255F;
        float blue = (color & 255) / 255F;
        minecraft.getTextureManager().bindTexture(image);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        // The legacy GUI alpha test rejects alpha <= 0.1.
        GlStateManager.color(red, green, blue, Math.max(alpha, 26F / 255F));
        try {
            Gui.drawScaledCustomSizeModalRect(x, y, u, 0, sourceWidth, sourceHeight, width, height, atlasWidth, sourceHeight);
        } finally {
            GlStateManager.color(1F, 1F, 1F, 1F);
            GlStateManager.disableBlend();
        }
    }

    private static void drawChart(Minecraft minecraft, HudLayout h, int left, int right,
                                  int top, int bottom, int total, int visible) {
        double peak = 0.0D;
        for (int index = total - visible; index < total; index++) {
            peak = Math.max(peak, Math.max(HudState.input(index), HudState.output(index)));
        }
        double ceiling = niceCeiling(peak);
        label(minecraft, h, formatRate(ceiling), 8, 58, 90, COLOR_DIM, false);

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
            // A gap can fall inside a single column at lower zoom. Keep only its newest segment.
            long delta = HudState.tick(index) - columnLastTick[column];
            if (columnCount[column] == 0 || delta <= 0 || delta > 40) {
                columnCount[column] = 0;
                columnInput[column] = 0;
                columnOutput[column] = 0;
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
        if (previousColumn >= 0) {
            int x = left + previousColumn;
            fill(x - 1, previousInputY - 1, x + 2, previousInputY + 2, COLOR_INPUT);
            fill(x - 1, previousOutputY - 1, x + 2, previousOutputY + 2, COLOR_OUTPUT);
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

    private static String formatRate(double euPerTick) {
        if (euPerTick <= 0.0D) {
            return "0/t";
        }
        if (euPerTick < 1000.0D) {
            return BigDecimal.valueOf(euPerTick).setScale(2, java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString() + "/t";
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

    public static void onSnapshot() {
        dragging = false;
        WirelessEuClientConfig.reload();
        positionLoaded = false;
    }

    private static void loadPosition() {
        if (positionLoaded) {
            return;
        }
        panelX = WirelessEuClientConfig.hudX();
        panelY = WirelessEuClientConfig.hudY();
        positionLoaded = true;
    }

    static boolean beginDrag(double mouseX, double mouseY) {
        if (!HudState.isOpen()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        loadPosition();
        HudLayout layout = new HudLayout(scaledWidth(minecraft), scaledHeight(minecraft),
                WirelessEuClientConfig.scale(), panelX, panelY);
        if (!layout.contains(mouseX, mouseY)) {
            return false;
        }
        panelX = layout.x;
        panelY = layout.y;
        dragging = true;
        dragOffsetX = (int) mouseX - layout.x;
        dragOffsetY = (int) mouseY - layout.y;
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
        // Merge a drag into the latest disk settings, not an old in-memory copy.
        if (!WirelessEuClientConfig.reload()) {
            return;
        }
        WirelessEuClientConfig.setHudPosition(panelX, panelY);
    }
}
