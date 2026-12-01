package com.wirelesseu.client;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessEuMachines;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.math.BigInteger;

/** Shows the EU carried by a picked-up broadcaster item. */
@Mod.EventBusSubscriber(modid = WirelessEuMod.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WirelessEuTooltipEvents {
    private WirelessEuTooltipEvents() {
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!isBroadcasterItem(stack)) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains("BigEnergyStored", Tag.TAG_STRING)) {
            return;
        }
        BigInteger stored;
        try {
            stored = new BigInteger(tag.getString("BigEnergyStored"));
        } catch (NumberFormatException ignored) {
            return;
        }
        if (stored.signum() <= 0) {
            return;
        }
        event.getToolTip().add(Component.translatable("tooltip.wireless_eu.stored_eu",
                WirelessEuBroadcasterMachine.formatCompactEu(stored)).withStyle(ChatFormatting.GRAY));
    }

    private static boolean isBroadcasterItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (MachineDefinition definition : WirelessEuMachines.BROADCASTERS) {
            if (definition != null && stack.is(definition.getItem())) {
                return true;
            }
        }
        return false;
    }
}
