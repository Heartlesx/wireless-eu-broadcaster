package com.wirelesseu.client;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.hud.HudState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Chat-screen hooks for the HUD panel: while chat is open the cursor is free, so the panel is drawn on top of the
 * screen there and clicks that land on it are swallowed instead of reaching the chat input.
 */
@Mod.EventBusSubscriber(modid = WirelessEuMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WirelessEuHudInput {
    private WirelessEuHudInput() {
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        HudState.reset();
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof ChatScreen && HudState.isOpen()) {
            WirelessEuHudOverlay.drawOverScreen(event.getGuiGraphics());
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!HudState.isOpen() || event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT
                || !(minecraft.screen instanceof ChatScreen)) {
            // In-world the cursor is grabbed, so a click cannot be aimed at the panel; only chat frees it.
            return;
        }
        double mouseX = WirelessEuHudOverlay.cursorGuiX(minecraft);
        double mouseY = WirelessEuHudOverlay.cursorGuiY(minecraft);
        if (event.getAction() == GLFW.GLFW_PRESS) {
            if (WirelessEuHudOverlay.beginDrag(mouseX, mouseY)) {
                event.setCanceled(true);
            }
        } else if (event.getAction() == GLFW.GLFW_RELEASE && WirelessEuHudOverlay.isDragging()) {
            WirelessEuHudOverlay.endDrag();
            event.setCanceled(true);
        }
    }
}
