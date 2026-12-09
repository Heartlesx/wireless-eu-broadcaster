package com.wirelesseu.client;

import com.wirelesseu.hud.HudState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Mouse;

/**
 * Chat-screen hooks for the HUD: the panel can only be dragged while the chat box is open, because that is the one
 * moment the game releases the cursor. Cancelling the input event keeps the click from reaching the chat box.
 */
public final class WirelessEuHudInput {
    private WirelessEuHudInput() {
    }

    @SubscribeEvent
    public static void onMouseInput(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (!(event.getGui() instanceof GuiChat) || !HudState.isOpen()) {
            return;
        }
        if (Mouse.getEventButton() != 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getMinecraft();
        if (Mouse.getEventButtonState()) {
            if (WirelessEuHudOverlay.beginDrag(WirelessEuHudOverlay.cursorGuiX(minecraft),
                    WirelessEuHudOverlay.cursorGuiY(minecraft))) {
                event.setCanceled(true);
            }
        } else if (WirelessEuHudOverlay.isDragging()) {
            WirelessEuHudOverlay.endDrag();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDisconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        HudState.reset();
    }
}
