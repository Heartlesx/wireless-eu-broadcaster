package com.wirelesseu.command;

import com.wirelesseu.hud.HudSessions;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessEuMachines;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Teleport helper used by the clickable coordinates in the broadcaster terminal chat messages. */
public final class WirelessEuCommand extends CommandBase {
    private static final long TICKET_LIFETIME_MILLIS = 5L * 60L * 1000L;
    /**
     * Coordinates the server itself handed to a player through a clickable chat message. Without a ticket the
     * teleport commands are refused, so a command typed by hand cannot reach an arbitrary broadcaster or machine.
     */
    private static final Map<UUID, List<Ticket>> TICKETS = new HashMap<>();

    @Override
    public String getName() {
        return "wireless_eu";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/wireless_eu ui open|close | goto_broadcaster <x> <y> <z> | goto_target <dimension> <x> <y> <z>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        if (args.length == 2 && ("ui".equals(args[0]) || "UI".equals(args[0]))) {
            if ("open".equals(args[1])) {
                HudSessions.OpenResult result = HudSessions.openFor(player);
                if (result == HudSessions.OpenResult.NOT_BOUND) {
                    throw new CommandException("chat.wireless_eu.hud_not_bound");
                }
                if (result == HudSessions.OpenResult.OFFLINE) {
                    throw new CommandException("chat.wireless_eu.hud_offline");
                }
                return;
            }
            if ("close".equals(args[1])) {
                HudSessions.close(player);
                return;
            }
        }
        if (args.length == 4 && "goto_broadcaster".equals(args[0])) {
            BlockPos pos = parseBlockPos(sender, args, 1, false);
            WorldServer world = player.getServerWorld();
            if (!hasTicket(player, world.provider.getDimension(), pos)) {
                throw new CommandException("chat.wireless_eu.teleport_no_ticket");
            }
            if (!world.isBlockLoaded(pos) || WirelessEuMachines.getMachine(world, pos) == null) {
                throw new CommandException("chat.wireless_eu.target_not_found");
            }
            teleport(player, world, pos);
            return;
        }
        if (args.length == 5 && "goto_target".equals(args[0])) {
            int dimension;
            try {
                dimension = Integer.parseInt(args[1]);
            } catch (NumberFormatException exception) {
                throw new WrongUsageException(getUsage(sender));
            }
            BlockPos pos = parseBlockPos(sender, args, 2, false);
            if (!hasTicket(player, dimension, pos)) {
                throw new CommandException("chat.wireless_eu.teleport_no_ticket");
            }
            WorldServer world = DimensionManager.getWorld(dimension);
            if (world == null || !world.isBlockLoaded(pos)) {
                throw new CommandException("chat.wireless_eu.target_unavailable");
            }
            // Targets are regular machines (a pump, a battery buffer, ...), not broadcasters, so this must use the
            // same predicate as the location message that produced the clickable coordinates.
            if (!WirelessEuBroadcasterMachine.isPotentialLinkTarget(world, pos)) {
                throw new CommandException("chat.wireless_eu.target_not_found");
            }
            teleport(player, world, pos);
            return;
        }
        throw new WrongUsageException(getUsage(sender));
    }

    /** Builds the clickable broadcaster coordinate and registers the ticket that makes it teleportable. */
    public static String teleportCommand(EntityPlayer player, BlockPos pos) {
        rememberTeleport(player, player.world.provider.getDimension(), pos);
        return "/wireless_eu goto_broadcaster " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /** Builds the clickable target coordinate and registers the ticket that makes it teleportable. */
    public static String teleportTargetCommand(EntityPlayer player, int dimension, BlockPos pos) {
        rememberTeleport(player, dimension, pos);
        return "/wireless_eu goto_target " + dimension + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void rememberTeleport(EntityPlayer player, int dimension, BlockPos pos) {
        if (!(player instanceof EntityPlayerMP)) {
            return;
        }
        long now = System.currentTimeMillis();
        List<Ticket> tickets = TICKETS.get(player.getUniqueID());
        if (tickets == null) {
            tickets = new ArrayList<>();
            TICKETS.put(player.getUniqueID(), tickets);
        }
        tickets.removeIf(ticket -> ticket.expiresAt < now);
        tickets.add(new Ticket(dimension, pos.toImmutable(), now + TICKET_LIFETIME_MILLIS));
    }

    private static boolean hasTicket(EntityPlayer player, int dimension, BlockPos pos) {
        List<Ticket> tickets = TICKETS.get(player.getUniqueID());
        if (tickets == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        tickets.removeIf(ticket -> ticket.expiresAt < now);
        for (Ticket ticket : tickets) {
            if (ticket.dimension == dimension && ticket.pos.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    private static void teleport(EntityPlayerMP player, WorldServer world, BlockPos pos) {
        if (player.dimension != world.provider.getDimension()) {
            player.changeDimension(world.provider.getDimension());
        }
        player.connection.setPlayerLocation(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D,
                player.rotationYaw, player.rotationPitch);
    }

    private static final class Ticket {
        private final int dimension;
        private final BlockPos pos;
        private final long expiresAt;

        private Ticket(int dimension, BlockPos pos, long expiresAt) {
            this.dimension = dimension;
            this.pos = pos;
            this.expiresAt = expiresAt;
        }
    }
}
