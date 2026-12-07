package com.wirelesseu.hud;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.network.WirelessEuNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-side registry of which broadcaster each player is currently watching, so close/logout can unsubscribe. */
public final class HudSessions {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private HudSessions() {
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
    }

    public static void close(ServerPlayer player) {
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(player, session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
        WirelessEuNetwork.sendHudClose(player, session == null ? player.blockPosition() : session.pos());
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
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Session session = SESSIONS.remove(player.getUUID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(player, session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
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
