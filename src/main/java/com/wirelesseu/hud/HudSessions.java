package com.wirelesseu.hud;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.wirelesseu.item.EnergyBindingCardItem;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.network.WirelessEuNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side registry of which broadcaster each player is currently watching, so close/logout can unsubscribe.
 * The player's intent to keep the HUD open is persisted separately in {@link HudPreferences}, so it survives
 * leaving and re-entering the world.
 */
public final class HudSessions {
    private static final int RETRY_INTERVAL_TICKS = 20;
    private static final int RETRY_WINDOW_TICKS = 20 * 60;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** Players whose persisted HUD intent has not been restored yet, mapped to the game time we give up at. */
    private static final Map<UUID, Long> PENDING = new HashMap<>();
    /**
     * Where a player unbound a card while the panel was watching that broadcaster. The panel stays paused there
     * until a new {@code ui open}, so rebinding the same machine can remind the player instead of staying silent.
     */
    private static final Map<UUID, Session> DETACHED = new HashMap<>();

    private HudSessions() {
    }

    public enum OpenResult {
        OK,
        NOT_BOUND,
        OFFLINE
    }

    /** Resolves the broadcaster from the player's only bound card and subscribes, exactly like the open command. */
    public static OpenResult openFor(ServerPlayer player) {
        ItemStack card = findFirstBoundCard(player);
        EnergyBindingCardItem.Binding binding = card == null ? null : EnergyBindingCardItem.getBinding(card);
        if (binding == null) {
            return OpenResult.NOT_BOUND;
        }
        ServerLevel level = EnergyBindingCardItem.getBoundLevel(player, binding);
        if (level == null || !level.hasChunkAt(binding.pos())) {
            return OpenResult.OFFLINE;
        }
        MetaMachine machine = MetaMachine.getMachine(level, binding.pos());
        if (!(machine instanceof WirelessEuBroadcasterMachine broadcaster)) {
            return OpenResult.OFFLINE;
        }
        open(player, broadcaster);
        WirelessEuNetwork.sendHudSnapshot(player, broadcaster);
        return OpenResult.OK;
    }

    public static void open(ServerPlayer player, WirelessEuBroadcasterMachine machine) {
        Session previous = SESSIONS.put(player.getUUID(),
                new Session(machine.getLevel().dimension().location(), machine.getPos()));
        if (previous != null) {
            WirelessEuBroadcasterMachine old = resolve(player, previous);
            if (old != null) {
                old.removeHudViewer(player);
            }
        }
        machine.addHudViewer(player);
        HudPreferences.get(player).setEnabled(player.getUUID(), true);
        PENDING.remove(player.getUUID());
        DETACHED.remove(player.getUUID());
    }

    public static void close(ServerPlayer player) {
        HudPreferences.get(player).setEnabled(player.getUUID(), false);
        PENDING.remove(player.getUUID());
        DETACHED.remove(player.getUUID());
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(player, session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
        WirelessEuNetwork.sendHudClose(player, session == null ? player.blockPosition() : session.pos());
    }

    /**
     * Called when a player unbinds a card. If the panel is currently watching the broadcaster that card pointed at,
     * the stream stops but the panel and the saved intent stay: the client turns "offline" after 2.5 seconds without
     * samples, and a later {@code ui open} with another card restores it. Rebinding the same broadcaster also needs
     * a fresh {@code ui open}, matching the "panel is locked to one machine" rule.
     */
    public static void detachOnUnbind(Player player, EnergyBindingCardItem.Binding binding) {
        if (!(player instanceof ServerPlayer serverPlayer) || binding == null) {
            return;
        }
        Session session = SESSIONS.get(serverPlayer.getUUID());
        if (session == null || !session.dimension().equals(binding.dimension())
                || !session.pos().equals(binding.pos())) {
            return;
        }
        SESSIONS.remove(serverPlayer.getUUID());
        DETACHED.put(serverPlayer.getUUID(), session);
        WirelessEuBroadcasterMachine machine = resolve(serverPlayer, session);
        if (machine != null) {
            machine.removeHudViewer(serverPlayer);
        }
        serverPlayer.sendSystemMessage(Component.translatable("chat.wireless_eu.hud_detached_on_unbind"));
    }

    /** True when this player's panel is open on some machine other than the one being described. */
    public static boolean isWatchingOther(ServerPlayer player, ResourceLocation dimension, BlockPos pos) {
        Session session = SESSIONS.get(player.getUUID());
        return session != null && (!session.dimension().equals(dimension) || !session.pos().equals(pos));
    }

    /** True when this player unbound a card while watching exactly this broadcaster, so the panel is paused here. */
    public static boolean isDetachedAt(ServerPlayer player, ResourceLocation dimension, BlockPos pos) {
        Session session = DETACHED.get(player.getUUID());
        return session != null && session.dimension().equals(dimension) && session.pos().equals(pos);
    }

    /** True when the panel is paused on a different broadcaster after an unbind. */
    public static boolean isDetachedElsewhere(ServerPlayer player, ResourceLocation dimension, BlockPos pos) {
        Session session = DETACHED.get(player.getUUID());
        return session != null && (!session.dimension().equals(dimension) || !session.pos().equals(pos));
    }

    /** True when the panel is attached somewhere other than this broadcaster, either live or paused by an unbind. */
    public static boolean isAttachedElsewhere(ServerPlayer player, ResourceLocation dimension, BlockPos pos) {
        return isWatchingOther(player, dimension, pos) || isDetachedElsewhere(player, dimension, pos);
    }

    /** Re-attaches viewers after a broadcaster's chunk reloads, since the machine instance is recreated. */
    public static void restore(WirelessEuBroadcasterMachine machine) {
        if (!(machine.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ResourceLocation dimension = level.dimension().location();
        BlockPos pos = machine.getPos();
        for (Map.Entry<UUID, Session> entry : SESSIONS.entrySet()) {
            Session session = entry.getValue();
            if (!session.dimension().equals(dimension) || !session.pos().equals(pos)) {
                continue;
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                machine.addHudViewer(player);
            }
        }
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (SESSIONS.containsKey(player.getUUID())) {
                continue;
            }
            if (HudPreferences.get(player).isEnabled(player.getUUID())) {
                openFor(player);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!HudPreferences.get(player).isEnabled(player.getUUID())) {
            return;
        }
        if (openFor(player) != OpenResult.OK) {
            PENDING.put(player.getUUID(), player.level().getGameTime() + RETRY_WINDOW_TICKS);
        }
    }

    /** Retries the restore while the target chunk is still loading, then gives up but keeps the intent. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()
                || event.player.tickCount % RETRY_INTERVAL_TICKS != 0
                || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        Long deadline = PENDING.get(player.getUUID());
        if (deadline == null) {
            return;
        }
        if (player.level().getGameTime() > deadline) {
            PENDING.remove(player.getUUID());
            return;
        }
        if (openFor(player) == OpenResult.OK) {
            PENDING.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PENDING.remove(player.getUUID());
        DETACHED.remove(player.getUUID());
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(player, session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
    }

    private static ItemStack findFirstBoundCard(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof EnergyBindingCardItem && EnergyBindingCardItem.getBinding(stack) != null) {
                return stack;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.getItem() instanceof EnergyBindingCardItem && EnergyBindingCardItem.getBinding(stack) != null) {
                return stack;
            }
        }
        return null;
    }

    private static WirelessEuBroadcasterMachine resolve(ServerPlayer player, Session session) {
        ServerLevel level = player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                session.dimension()));
        if (level == null || !level.hasChunkAt(session.pos())) {
            return null;
        }
        MetaMachine machine = MetaMachine.getMachine(level, session.pos());
        return machine instanceof WirelessEuBroadcasterMachine broadcaster ? broadcaster : null;
    }

    public record Session(ResourceLocation dimension, BlockPos pos) {
    }
}
