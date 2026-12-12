package com.wirelesseu.client;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.hud.HudState;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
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
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath("wireless_eu", "textures/gui/hud_background.png");
    static final ResourceLocation DIGITS = ResourceLocation.fromNamespaceAndPath("wireless_eu", "textures/gui/hud_digits.png");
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
            drawPanel(graphics, layout);
        } finally {
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
        }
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

    private static void drawPanel(GuiGraphics graphics, HudLayout h) {
        int x = h.x;
        int y = h.y;
        texture(graphics, BACKGROUND, x, y, h.width, h.height, 0, 200, 132, 200, 0xFFFFFFFF,
                WirelessEuClientConfig.backgroundOpacity() / 100F);
        int minutes = WirelessEuClientConfig.windowMinutes();
        for (int i = 0; i < 3; i++) {
            int barX = x + h.signalLeft(i);
            graphics.fill(barX, y + h.px(12 - i * 2), barX + h.signalWidth(), y + h.px(15), COLOR_INPUT);
        }
        label(graphics, h, tr("title"), 20, 7, 88, COLOR_TITLE, false);
        label(graphics, h, tr("window", minutes), 110, 7, 82, COLOR_DIM, true);
        int left = x + h.px(8);
        int right = x + h.px(192);
        int top = y + h.px(65);
        int bottom = y + h.px(109);
        for (int row : GRID_ROWS) {
            int gridY = y + h.px(row);
            graphics.fill(left, gridY, right, gridY + 1, COLOR_SEPARATOR);
        }
        graphics.fill(x + h.px(100), y + h.px(26), x + h.px(100) + 1, y + h.px(52), COLOR_SEPARATOR);

        boolean online = HudState.isOnline();
        int total = HudState.sampleCount();
        int visible = Math.min(total, minutes * 60);
        boolean hasData = online && visible > 0;
        double input = hasData ? HudState.input(total - 1) : 0;
        double output = hasData ? HudState.output(total - 1) : 0;
        reading(graphics, h, 8, tr("in"), COLOR_INPUT, hasData, input, average(true, total, visible));
        reading(graphics, h, 108, tr("out"), COLOR_OUTPUT, hasData, output, average(false, total, visible));
        if (!online) {
            label(graphics, h, tr("offline"), 8, 82, 184, COLOR_DIM, false);
        } else if (visible > 0) {
            drawChart(graphics, h, left, right, top, bottom, total, visible);
        }

        double net = HudLayout.net(hasData, input, output);
        String sign = net > 0 ? "+" : net < 0 ? "-" : "";
        String rate = hasData ? sign + formatRate(Math.abs(net)) : "--";
        label(graphics, h, tr("net") + " " + rate, 8, 117, 86,
                net > 0 ? COLOR_INPUT : net < 0 ? COLOR_OUTPUT : COLOR_DIM, false);
        String stored = online ? WirelessEuBroadcasterMachine.formatCompactEu(HudState.storedEu()) + " / "
                + WirelessEuBroadcasterMachine.formatCompactEu(HudState.capacityEu()) : "-- / --";
        label(graphics, h, stored, 97, 117, 95, COLOR_VALUE, true);
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.wireless_eu.hud_" + key, args).getString();
    }

    private static void reading(GuiGraphics graphics, HudLayout h, int start, String name, int color,
                                boolean hasData, double now, double mean) {
        label(graphics, h, name, start, 32, 19, color, false);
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
                texture(graphics, DIGITS, x + pos, h.y + h.px(42) - height, Math.max(1, width), height,
                        index * 128, index == 10 ? 56 : 128, 192, 1408, color, 1F);
                offset = next;
            }
            suffix += Math.round(units * factor) + 1;
        }
        label(graphics, h, value.substring(count), suffix, 33, start + 84 - suffix, color, false);
        label(graphics, h, tr("avg") + " " + (hasData ? formatRate(mean) : "--"), origin, 45, 63, COLOR_DIM, false);
    }

    private static void label(GuiGraphics graphics, HudLayout h, String value, int left, int top, int limit,
                              int color, boolean alignRight) {
        int width = Minecraft.getInstance().font.width(value);
        float scale = Math.min(h.scale, (float) h.px(limit) / Math.max(1, width));
        int x = h.x + (alignRight ? h.px(left + limit) - Math.round(width * scale) : h.px(left));
        int y = h.y + h.px(top);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(scale, scale, 1F);
            graphics.drawString(Minecraft.getInstance().font, value, 0, 0, color, false);
        } finally {
            graphics.pose().popPose();
        }
    }

    static void texture(GuiGraphics graphics, ResourceLocation image, int x, int y, int width, int height,
                                int u, int sourceWidth, int sourceHeight, int atlasWidth, int color, float alpha) {
        float red = ((color >> 16) & 255) / 255F;
        float green = ((color >> 8) & 255) / 255F;
        float blue = (color & 255) / 255F;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(red, green, blue, alpha);
        try {
            graphics.blit(image, x, y, width, height, (float) u, 0F, sourceWidth, sourceHeight, atlasWidth, sourceHeight);
        } finally {
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            RenderSystem.disableBlend();
        }
    }

    private static void drawChart(GuiGraphics graphics, HudLayout h, int left, int right,
                                  int top, int bottom, int total, int visible) {
        double peak = 0.0D;
        for (int index = total - visible; index < total; index++) {
            peak = Math.max(peak, Math.max(HudState.input(index), HudState.output(index)));
        }
        double ceiling = niceCeiling(peak);
        label(graphics, h, formatRate(ceiling), 8, 58, 90, COLOR_DIM, false);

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
                    line(graphics, left + previousColumn, previousInputY, x, inputY, COLOR_INPUT);
                    line(graphics, left + previousColumn, previousOutputY, x, outputY, COLOR_OUTPUT);
                }
            }
            previousColumn = column;
            previousInputY = inputY;
            previousOutputY = outputY;
        }
        if (previousColumn >= 0) {
            int x = left + previousColumn;
            graphics.fill(x - 1, previousInputY - 1, x + 2, previousInputY + 2, COLOR_INPUT);
            graphics.fill(x - 1, previousOutputY - 1, x + 2, previousOutputY + 2, COLOR_OUTPUT);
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
        WirelessEuClientConfig.reload(config);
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
        Window window = Minecraft.getInstance().getWindow();
        loadPosition();
        HudLayout layout = new HudLayout(window.getGuiScaledWidth(), window.getGuiScaledHeight(),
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
        if (!WirelessEuClientConfig.reload(config)) {
            return;
        }
        WirelessEuClientConfig.setHudPosition(panelX, panelY);
        config.save();
    }
}
