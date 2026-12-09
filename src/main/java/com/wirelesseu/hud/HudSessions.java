package com.wirelesseu.hud;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.item.EnergyBindingCardItem;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessEuMachines;
import com.wirelesseu.network.WirelessEuNetwork;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.List;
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

    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(HudSessions.class);
    }

    /** Resolves the broadcaster from the player's only bound card and subscribes, exactly like the open command. */
    public static OpenResult openFor(EntityPlayerMP player) {
        ItemStack card = findFirstBoundCard(player);
        EnergyBindingCardItem.Binding binding = card == null ? null : EnergyBindingCardItem.getBinding(card);
        if (binding == null) {
            return OpenResult.NOT_BOUND;
        }
        World world = DimensionManager.getWorld(binding.dimension);
        if (world == null || !world.isBlockLoaded(binding.pos)) {
            return OpenResult.OFFLINE;
        }
        WirelessEuBroadcasterMachine machine = WirelessEuMachines.getMachine(world, binding.pos);
        if (machine == null) {
            return OpenResult.OFFLINE;
        }
        open(player, machine);
        WirelessEuNetwork.sendHudSnapshot(player, machine);
        return OpenResult.OK;
    }

    public static void open(EntityPlayerMP player, WirelessEuBroadcasterMachine machine) {
        Session previous = SESSIONS.put(player.getUniqueID(),
                new Session(machine.getWorld().provider.getDimension(), machine.getPos()));
        if (previous != null) {
            WirelessEuBroadcasterMachine old = resolve(previous);
            if (old != null) {
                old.removeHudViewer(player);
            }
        }
        machine.addHudViewer(player);
        HudPreferences.get(player).setEnabled(player.getUniqueID(), true);
        PENDING.remove(player.getUniqueID());
        DETACHED.remove(player.getUniqueID());
    }

    public static void close(EntityPlayerMP player) {
        HudPreferences.get(player).setEnabled(player.getUniqueID(), false);
        PENDING.remove(player.getUniqueID());
        DETACHED.remove(player.getUniqueID());
        Session session = SESSIONS.remove(player.getUniqueID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
        WirelessEuNetwork.sendHudClose(player,
                session == null ? player.world.provider.getDimension() : session.dimension,
                session == null ? player.getPosition() : session.pos);
    }

    /**
     * Called when a player unbinds a card. If the panel is currently watching the broadcaster that card pointed at,
     * the stream stops but the panel and the saved intent stay: the client turns "offline" after 2.5 seconds without
     * samples, and a later {@code ui open} with another card restores it. Rebinding the same broadcaster also needs
     * a fresh {@code ui open}, matching the "panel is locked to one machine" rule.
     */
    public static void detachOnUnbind(EntityPlayer player, EnergyBindingCardItem.Binding binding) {
        if (!(player instanceof EntityPlayerMP) || binding == null) {
            return;
        }
        EntityPlayerMP serverPlayer = (EntityPlayerMP) player;
        Session session = SESSIONS.get(serverPlayer.getUniqueID());
        if (session == null || session.dimension != binding.dimension || !session.pos.equals(binding.pos)) {
            return;
        }
        SESSIONS.remove(serverPlayer.getUniqueID());
        DETACHED.put(serverPlayer.getUniqueID(), session);
        WirelessEuBroadcasterMachine machine = resolve(session);
        if (machine != null) {
            machine.removeHudViewer(serverPlayer);
        }
        serverPlayer.sendMessage(new TextComponentTranslation("chat.wireless_eu.hud_detached_on_unbind"));
    }

    /** True when this player's panel is open on some machine other than the one being described. */
    public static boolean isWatchingOther(EntityPlayer player, int dimension, BlockPos pos) {
        if (!(player instanceof EntityPlayerMP)) {
            return false;
        }
        Session session = SESSIONS.get(player.getUniqueID());
        return session != null && (session.dimension != dimension || !session.pos.equals(pos));
    }

    /** True when this player unbound a card while watching exactly this broadcaster, so the panel is paused here. */
    public static boolean isDetachedAt(EntityPlayer player, int dimension, BlockPos pos) {
        if (!(player instanceof EntityPlayerMP)) {
            return false;
        }
        Session session = DETACHED.get(player.getUniqueID());
        return session != null && session.dimension == dimension && session.pos.equals(pos);
    }

    /** True when the panel is paused on a different broadcaster after an unbind. */
    public static boolean isDetachedElsewhere(EntityPlayer player, int dimension, BlockPos pos) {
        if (!(player instanceof EntityPlayerMP)) {
            return false;
        }
        Session session = DETACHED.get(player.getUniqueID());
        return session != null && (session.dimension != dimension || !session.pos.equals(pos));
    }

    /** True when the panel is attached somewhere other than this broadcaster, either live or paused by an unbind. */
    public static boolean isAttachedElsewhere(EntityPlayer player, int dimension, BlockPos pos) {
        return isWatchingOther(player, dimension, pos) || isDetachedElsewhere(player, dimension, pos);
    }

    /** Re-attaches viewers after a broadcaster's chunk reloads, since the machine instance is recreated. */
    public static void restore(WirelessEuBroadcasterMachine machine) {
        if (machine.getWorld() == null || machine.getWorld().isRemote) {
            return;
        }
        int dimension = machine.getWorld().provider.getDimension();
        BlockPos pos = machine.getPos();
        for (Map.Entry<UUID, Session> entry : SESSIONS.entrySet()) {
            Session session = entry.getValue();
            if (session.dimension != dimension || !session.pos.equals(pos)) {
                continue;
            }
            EntityPlayerMP player = findPlayer(machine.getWorld(), entry.getKey());
            if (player != null) {
                machine.addHudViewer(player);
            }
        }
        for (EntityPlayerMP player : onlinePlayers(machine.getWorld())) {
            if (SESSIONS.containsKey(player.getUniqueID())) {
                continue;
            }
            if (HudPreferences.get(player).isEnabled(player.getUniqueID())) {
                openFor(player);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        if (!HudPreferences.get(player).isEnabled(player.getUniqueID())) {
            return;
        }
        if (openFor(player) != OpenResult.OK) {
            PENDING.put(player.getUniqueID(), player.world.getTotalWorldTime() + RETRY_WINDOW_TICKS);
        }
    }

    /** Retries the restore while the target chunk is still loading, then gives up but keeps the intent. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()
                || event.player.ticksExisted % RETRY_INTERVAL_TICKS != 0
                || !(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        Long deadline = PENDING.get(player.getUniqueID());
        if (deadline == null) {
            return;
        }
        if (player.world.getTotalWorldTime() > deadline) {
            PENDING.remove(player.getUniqueID());
            return;
        }
        if (openFor(player) == OpenResult.OK) {
            PENDING.remove(player.getUniqueID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        PENDING.remove(player.getUniqueID());
        DETACHED.remove(player.getUniqueID());
        Session session = SESSIONS.remove(player.getUniqueID());
        if (session != null) {
            WirelessEuBroadcasterMachine machine = resolve(session);
            if (machine != null) {
                machine.removeHudViewer(player);
            }
        }
    }

    private static ItemStack findFirstBoundCard(EntityPlayerMP player) {
        for (ItemStack stack : player.inventory.mainInventory) {
            if (isBoundCard(stack)) {
                return stack;
            }
        }
        for (ItemStack stack : player.inventory.offHandInventory) {
            if (isBoundCard(stack)) {
                return stack;
            }
        }
        return null;
    }

    private static boolean isBoundCard(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof EnergyBindingCardItem
                && EnergyBindingCardItem.getBinding(stack) != null;
    }

    private static WirelessEuBroadcasterMachine resolve(Session session) {
        World world = DimensionManager.getWorld(session.dimension);
        if (world == null || !world.isBlockLoaded(session.pos)) {
            return null;
        }
        return WirelessEuMachines.getMachine(world, session.pos);
    }

    private static EntityPlayerMP findPlayer(World world, UUID uuid) {
        if (world.getMinecraftServer() == null) {
            return null;
        }
        return world.getMinecraftServer().getPlayerList().getPlayerByUUID(uuid);
    }

    private static List<EntityPlayerMP> onlinePlayers(World world) {
        if (world.getMinecraftServer() == null) {
            return java.util.Collections.emptyList();
        }
        return world.getMinecraftServer().getPlayerList().getPlayers();
    }

    public static final class Session {
        public final int dimension;
        public final BlockPos pos;

        Session(int dimension, BlockPos pos) {
            this.dimension = dimension;
            this.pos = pos;
        }
    }
}
