package com.wirelesseu.network;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.client.ClientBroadcasterState;
import com.wirelesseu.gui.WirelessEuContainer;
import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessEuMachines;
import com.wirelesseu.machine.WirelessRemoteTarget;
import com.wirelesseu.machine.WirelessTarget;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import com.wirelesseu.hud.HudHistory;
import com.wirelesseu.client.WirelessBroadcasterScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.network.PacketBuffer;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.ArrayList;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Terminal channel: periodic state, optional device lists, action feedback and on-demand history.
 * This mirrors the 1.20.1 screen protocol without a menu container payload channel.
 */
public final class WirelessEuNetwork {
    // FML checks matching mod versions; this describes the wire format only.
    public static final String PROTOCOL_VERSION = "13";
    public static final int MAX_TARGETS = 4096;

    private static final SimpleNetworkWrapper CHANNEL =
            NetworkRegistry.INSTANCE.newSimpleChannel(WirelessEuMod.MOD_ID);
    private static int nextPacketId;

    private WirelessEuNetwork() {
    }

    public static void register() {
        CHANNEL.registerMessage(StateHandler.class, StateMessage.class, nextPacketId++, Side.CLIENT);
        CHANNEL.registerMessage(ReplyHandler.class, Reply.class, nextPacketId++, Side.CLIENT);
        CHANNEL.registerMessage(ActionHandler.class, ActionMessage.class, nextPacketId++, Side.SERVER);
        CHANNEL.registerMessage(HudPacket.Handler.class, HudPacket.class, nextPacketId++, Side.CLIENT);
    }

    public static void sendHudSnapshot(EntityPlayerMP player, WirelessEuBroadcasterMachine broadcaster) {
        int count = broadcaster.getHudHistory().count();
        long[] ticks = new long[count];
        double[] inputs = new double[count];
        double[] outputs = new double[count];
        for (int index = 0; index < count; index++) {
            ticks[index] = broadcaster.getHudHistory().tick(index);
            inputs[index] = broadcaster.getHudHistory().input(index);
            outputs[index] = broadcaster.getHudHistory().output(index);
        }
        CHANNEL.sendTo(new HudPacket(broadcaster.getWorld().provider.getDimension(), broadcaster.getPos(),
                HudPacket.SNAPSHOT, ticks, inputs, outputs,
                broadcaster.getStoredEu().toString(), broadcaster.getCapacityEu().toString()), player);
    }

    public static void sendHudUpdate(EntityPlayerMP player, WirelessEuBroadcasterMachine broadcaster, long tick,
                                     double inputEuPerTick, double outputEuPerTick) {
        CHANNEL.sendTo(new HudPacket(broadcaster.getWorld().provider.getDimension(), broadcaster.getPos(),
                HudPacket.UPDATE, new long[]{tick}, new double[]{inputEuPerTick}, new double[]{outputEuPerTick},
                broadcaster.getStoredEu().toString(), broadcaster.getCapacityEu().toString()), player);
    }

    public static void sendHudClose(EntityPlayerMP player, int dimension, BlockPos pos) {
        CHANNEL.sendTo(new HudPacket(dimension, pos, HudPacket.CLOSE, new long[0], new double[0], new double[0],
                "0", "0"), player);
    }

    public static void sendState(EntityPlayerMP player, WirelessEuBroadcasterMachine broadcaster) {
        if (!(player.openContainer instanceof WirelessEuContainer)) return;
        CHANNEL.sendTo(new StateMessage(broadcaster, player), player);
    }

    public static void sendConnectionRejected(EntityPlayerMP player, BlockPos pos, ConnectionRejection rejection) {
        String key;
        switch (rejection) {
            case OUTPUT_FULL: key = "connection_rejected_full"; break;
            case INCREASE_OUTPUT_LIMIT: key = "connection_rejected_increase"; break;
            case BROADCASTER_LIMIT: key = "connection_rejected_broadcaster_limit"; break;
            default: key = "migration_wireless_upgrade_required";
        }
        feedback(player, pos, true, "gui.wireless_eu." + key, 0, 0);
    }

    public static void feedback(EntityPlayerMP player, BlockPos pos, boolean error, String key, int n, int total) {
        Reply reply = new Reply(player, pos);
        reply.error = error;
        reply.key = key;
        reply.n = n;
        reply.total = total;
        CHANNEL.sendTo(reply, player);
    }

    public static boolean sendAction(int id, BlockPos pos, ServerAction action, List<TargetReference> targets) {
        if (targets.size() > MAX_TARGETS) return false;
        ActionMessage message = new ActionMessage(id, Minecraft.getMinecraft().player.dimension, pos, action, targets);
        ByteBuf check = Unpooled.buffer();
        try {
            message.toBytes(check);
            if (check.readableBytes() + 1 > 32767) return false;
        } finally {
            check.release();
        }
        CHANNEL.sendToServer(message);
        return true;
    }

    public static void requestHistory(int id, int dim, BlockPos pos, long after) {
        ActionMessage message = new ActionMessage(id, dim, pos, ServerAction.HISTORY, Collections.emptyList());
        message.after = after;
        CHANNEL.sendToServer(message);
    }

    public enum ServerAction {
        HISTORY,
        SCAN,
        CONNECT_SELECTED,
        DISCONNECT_SELECTED,
        LOCATE_TARGET,
        MIGRATE_TO_HIGHER,
        LOCATE_BROADCASTER
    }

    public enum ConnectionRejection {
        INCREASE_OUTPUT_LIMIT,
        OUTPUT_FULL,
        BROADCASTER_LIMIT,
        MIGRATION_WIRELESS_UPGRADE_REQUIRED
    }

    /** Dimension plus position, because the same coordinates can exist in several dimensions. */
    public static final class TargetReference {
        public final int dimension;
        public final BlockPos pos;

        public TargetReference(int dimension, BlockPos pos) {
            this.dimension = dimension;
            this.pos = pos;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof TargetReference)) {
                return false;
            }
            TargetReference reference = (TargetReference) other;
            return dimension == reference.dimension && pos.equals(reference.pos);
        }

        @Override
        public int hashCode() {
            return 31 * dimension + pos.hashCode();
        }
    }

    public static final class HigherBroadcasterInfo {
        public final BlockPos pos;
        public final int tier;
        public final long distanceSquared;

        public HigherBroadcasterInfo(BlockPos pos, int tier, long distanceSquared) {
            this.pos = pos;
            this.tier = tier;
            this.distanceSquared = distanceSquared;
        }
    }

    public static final class StateMessage implements IMessage {
        BroadcasterState state;

        public StateMessage() {
        }

        StateMessage(WirelessEuBroadcasterMachine broadcaster, EntityPlayerMP player) {
            this.state = new BroadcasterState(broadcaster.getWorld().provider.getDimension(), broadcaster.getPos(),
                    broadcaster.isOwner(player),
                    broadcaster.getStoredEu(), broadcaster.getCapacityEu(), broadcaster.getVoltage(),
                    broadcaster.getInputPerSecond(), broadcaster.getFillTimeSeconds(),
                    broadcaster.getDepletionTimeSeconds(), broadcaster.getConnectedLoadEuPerTick(),
                    new ArrayList<>(broadcaster.getScanResults()), broadcaster.getConnections(), broadcaster.getRemoteConnections(),
                    Collections.emptySet(), broadcaster.getHigherBroadcasters(player));
            state.menuId = player.openContainer.windowId;
            state.tier = broadcaster.getTierValue();
            state.outputPerSecond = broadcaster.getLastOutput();
            HudHistory history = broadcaster.getHudHistory();
            state.sampleTick = history.count() == 0 ? -1 : history.tick(history.count() - 1);
            state.scanned = state.scanResults.size();
            state.connected = state.connections.size() + state.remoteConnections.size();
            state.full = ((WirelessEuContainer) player.openContainer).updateTargets(state);
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            int dimension = buf.readInt();
            BlockPos pos = BlockPos.fromLong(buf.readLong());
            boolean canConfigure = buf.readBoolean();
            BigInteger storedEu = new BigInteger(ByteBufUtils.readUTF8String(buf));
            BigInteger capacityEu = new BigInteger(ByteBufUtils.readUTF8String(buf));
            long voltage = buf.readLong();
            BigInteger inputEuPerSecond = new BigInteger(ByteBufUtils.readUTF8String(buf));
            BigInteger fillTimeSeconds = new BigInteger(ByteBufUtils.readUTF8String(buf));
            BigInteger depletionTimeSeconds = new BigInteger(ByteBufUtils.readUTF8String(buf));
            BigInteger connectedLoadEuPerTick = new BigInteger(ByteBufUtils.readUTF8String(buf));
            boolean full = buf.readBoolean();
            List<WirelessTarget> scanResults = full ? readTargets(buf) : Collections.emptyList();
            List<WirelessTarget> connections = full ? readTargets(buf) : Collections.emptyList();
            List<WirelessRemoteTarget> remoteConnections = full ? readRemoteTargets(buf) : Collections.emptyList();
            List<HigherBroadcasterInfo> higherBroadcasters = readHigherBroadcasters(buf);
            Set<TargetReference> connectedTargets = new HashSet<>();
            for (WirelessTarget target : connections) {
                connectedTargets.add(new TargetReference(dimension, target.pos));
            }
            for (WirelessRemoteTarget target : remoteConnections) {
                connectedTargets.add(new TargetReference(target.dimension, target.pos));
            }
            this.state = new BroadcasterState(dimension, pos, canConfigure, storedEu, capacityEu,
                    voltage, inputEuPerSecond, fillTimeSeconds, depletionTimeSeconds, connectedLoadEuPerTick,
                    scanResults, connections, remoteConnections, connectedTargets, higherBroadcasters);
            state.full = full;
            state.menuId = buf.readInt();
            state.tier = buf.readInt();
            state.sampleTick = buf.readLong();
            state.outputPerSecond = new BigInteger(ByteBufUtils.readUTF8String(buf));
            state.scanned = buf.readInt();
            state.connected = buf.readInt();
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(state.dimension);
            buf.writeLong(state.pos.toLong());
            buf.writeBoolean(state.canConfigure);
            ByteBufUtils.writeUTF8String(buf, state.storedEu.toString());
            ByteBufUtils.writeUTF8String(buf, state.capacityEu.toString());
            buf.writeLong(state.voltage);
            ByteBufUtils.writeUTF8String(buf, state.inputEuPerSecond.toString());
            ByteBufUtils.writeUTF8String(buf, state.fillTimeSeconds.toString());
            ByteBufUtils.writeUTF8String(buf, state.depletionTimeSeconds.toString());
            ByteBufUtils.writeUTF8String(buf, state.connectedLoadEuPerTick.toString());
            buf.writeBoolean(state.full);
            if (state.full) {
                writeTargets(buf, limited(state.scanResults, MAX_TARGETS));
                writeTargets(buf, limited(state.connections, MAX_TARGETS));
                writeRemoteTargets(buf, limited(state.remoteConnections, MAX_TARGETS));
            }
            writeHigherBroadcasters(buf, limited(state.higherBroadcasters, 64));
            buf.writeInt(state.menuId);
            buf.writeInt(state.tier);
            buf.writeLong(state.sampleTick);
            ByteBufUtils.writeUTF8String(buf, state.outputPerSecond.toString());
            buf.writeInt(state.scanned);
            buf.writeInt(state.connected);
        }

        private static <T> List<T> limited(List<T> values, int max) {
            return values.size() > max ? values.subList(0, max) : values;
        }

        private static void writeTargets(ByteBuf buf, List<WirelessTarget> targets) {
            buf.writeInt(targets.size());
            for (WirelessTarget target : targets) {
                buf.writeLong(target.pos.toLong());
                ByteBufUtils.writeUTF8String(buf, target.name);
                buf.writeByte(target.kind.ordinal());
                buf.writeInt(target.tier);
                buf.writeLong(target.voltage);
                buf.writeLong(target.amperage);
            }
        }

        private static List<WirelessTarget> readTargets(ByteBuf buf) {
            int count = Math.min(4096, buf.readInt());
            List<WirelessTarget> targets = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                BlockPos pos = BlockPos.fromLong(buf.readLong());
                String name = ByteBufUtils.readUTF8String(buf);
                TargetKind kind = kindFromByte(buf.readByte());
                int tier = Math.max(0, buf.readInt());
                long voltage = Math.max(1L, buf.readLong());
                long amperage = Math.max(1L, buf.readLong());
                targets.add(new WirelessTarget(pos, name, kind, tier, voltage, amperage));
            }
            return targets;
        }

        private static void writeRemoteTargets(ByteBuf buf, List<WirelessRemoteTarget> targets) {
            buf.writeInt(targets.size());
            for (WirelessRemoteTarget target : targets) {
                buf.writeInt(target.dimension);
                buf.writeLong(target.pos.toLong());
                ByteBufUtils.writeUTF8String(buf, target.name);
                buf.writeByte(target.kind.ordinal());
                buf.writeInt(target.tier);
                buf.writeLong(target.voltage);
                buf.writeLong(target.amperage);
            }
        }

        private static List<WirelessRemoteTarget> readRemoteTargets(ByteBuf buf) {
            int count = Math.min(4096, buf.readInt());
            List<WirelessRemoteTarget> targets = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                int dimension = buf.readInt();
                BlockPos pos = BlockPos.fromLong(buf.readLong());
                String name = ByteBufUtils.readUTF8String(buf);
                TargetKind kind = kindFromByte(buf.readByte());
                int tier = Math.max(0, buf.readInt());
                long voltage = Math.max(1L, buf.readLong());
                long amperage = Math.max(1L, buf.readLong());
                targets.add(new WirelessRemoteTarget(dimension, pos, name, kind, tier, voltage, amperage));
            }
            return targets;
        }

        private static void writeHigherBroadcasters(ByteBuf buf, List<HigherBroadcasterInfo> broadcasters) {
            buf.writeInt(broadcasters.size());
            for (HigherBroadcasterInfo info : broadcasters) {
                buf.writeLong(info.pos.toLong());
                buf.writeInt(info.tier);
                buf.writeLong(info.distanceSquared);
            }
        }

        private static List<HigherBroadcasterInfo> readHigherBroadcasters(ByteBuf buf) {
            int count = Math.min(64, buf.readInt());
            List<HigherBroadcasterInfo> broadcasters = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                broadcasters.add(new HigherBroadcasterInfo(BlockPos.fromLong(buf.readLong()), buf.readInt(),
                        buf.readLong()));
            }
            return broadcasters;
        }

        private static TargetKind kindFromByte(byte ordinal) {
            int clamped = Math.max(0, Math.min(TargetKind.values().length - 1, ordinal));
            return TargetKind.values()[clamped];
        }
    }

    public static final class StateHandler implements IMessageHandler<StateMessage, IMessage> {
        @Override
        public IMessage onMessage(final StateMessage message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) {
                final BroadcasterState state = message.state;
                Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                    @Override
                    public void run() {
                        ClientBroadcasterState.put(state);
                    }
                });
            }
            return null;
        }
    }

    public static final class Reading {
        public final long tick;
        public final double input, output;

        Reading(long tick, double input, double output) {
            this.tick = tick;
            this.input = input;
            this.output = output;
        }
    }

    public static final class Reply implements IMessage {
        int id, dim, n, total;
        BlockPos pos;
        String key = "";
        boolean error;
        final List<Reading> points = new ArrayList<>();

        public Reply() {}

        Reply(EntityPlayerMP player, BlockPos pos) {
            id = player.openContainer.windowId;
            dim = player.dimension;
            this.pos = pos;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            id = buf.readInt();
            dim = buf.readInt();
            pos = BlockPos.fromLong(buf.readLong());
            key = ByteBufUtils.readUTF8String(buf);
            if (key.isEmpty()) {
                int count = buf.readUnsignedShort();
                if (count > 300) throw new IllegalArgumentException("history length");
                for (int i = 0; i < count; i++) points.add(new Reading(buf.readLong(), buf.readDouble(), buf.readDouble()));
            } else {
                error = buf.readBoolean();
                n = buf.readInt();
                total = buf.readInt();
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(id).writeInt(dim).writeLong(pos.toLong());
            ByteBufUtils.writeUTF8String(buf, key);
            if (key.isEmpty()) {
                buf.writeShort(points.size());
                for (Reading p : points) buf.writeLong(p.tick).writeDouble(p.input).writeDouble(p.output);
            } else buf.writeBoolean(error).writeInt(n).writeInt(total);
        }
    }

    public static final class ReplyHandler implements IMessageHandler<Reply, IMessage> {
        @Override
        public IMessage onMessage(Reply reply, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(() -> {
                WirelessBroadcasterScreen gui = ClientBroadcasterState.screen(reply.id, reply.dim, reply.pos);
                if (gui == null) return;
                if (reply.key.isEmpty()) gui.history(reply.points);
                else gui.result(reply.error, I18n.format(reply.key, reply.n, reply.total));
            });
            return null;
        }
    }

    public static final class ActionMessage implements IMessage {
        int id, dim;
        long after;
        BlockPos pos;
        ServerAction action;
        List<TargetReference> selectedTargets;

        public ActionMessage() {}

        ActionMessage(int id, int dim, BlockPos pos, ServerAction action, List<TargetReference> targets) {
            this.id = id;
            this.dim = dim;
            this.pos = pos;
            this.action = action;
            this.selectedTargets = new ArrayList<>(targets);
        }

        private static int encode(int n) { return (n << 1) ^ (n >> 31); }
        private static int decode(int n) { return (n >>> 1) ^ -(n & 1); }

        @Override
        public void fromBytes(ByteBuf buf) {
            PacketBuffer in = new PacketBuffer(buf);
            id = in.readInt();
            dim = in.readInt();
            pos = BlockPos.fromLong(in.readLong());
            action = ServerAction.values()[in.readUnsignedByte()];
            after = in.readLong();
            int count = in.readUnsignedShort();
            if (count > MAX_TARGETS) throw new IllegalArgumentException("target count");
            selectedTargets = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int dimension = decode(in.readVarInt());
                selectedTargets.add(new TargetReference(dimension, pos.add(decode(in.readVarInt()),
                        decode(in.readVarInt()), decode(in.readVarInt()))));
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            PacketBuffer out = new PacketBuffer(buf);
            out.writeInt(id).writeInt(dim).writeLong(pos.toLong()).writeByte(action.ordinal()).writeLong(after)
                    .writeShort(selectedTargets.size());
            for (TargetReference ref : selectedTargets) {
                out.writeVarInt(encode(ref.dimension));
                out.writeVarInt(encode(ref.pos.getX() - pos.getX()));
                out.writeVarInt(encode(ref.pos.getY() - pos.getY()));
                out.writeVarInt(encode(ref.pos.getZ() - pos.getZ()));
            }
        }
    }

    public static final class ActionHandler implements IMessageHandler<ActionMessage, IMessage> {
        @Override
        public IMessage onMessage(final ActionMessage message, MessageContext ctx) {
            if (ctx.side != Side.SERVER) {
                return null;
            }
            final EntityPlayerMP player = ctx.getServerHandler().player;
            final BlockPos pos = message.pos;
            final ServerAction action = message.action;
            final List<TargetReference> selectedTargets = message.selectedTargets;
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    if (!(player.openContainer instanceof WirelessEuContainer) || player.dimension != message.dim
                            || player.openContainer.windowId != message.id || !player.openContainer.canInteractWith(player)) {
                        return;
                    }
                    if (!((WirelessEuContainer) player.openContainer).getPos().equals(pos)) {
                        return;
                    }
                    WirelessEuBroadcasterMachine machine = WirelessEuMachines.getMachine(player.world, pos);
                    if (machine == null) {
                        return;
                    }
                    if (action == ServerAction.HISTORY) {
                        Reply reply = new Reply(player, pos);
                        HudHistory h = machine.getHudHistory();
                        for (int i = 0; i < h.count(); i++) {
                            if (h.tick(i) > message.after) reply.points.add(new Reading(h.tick(i), h.input(i), h.output(i)));
                        }
                        CHANNEL.sendTo(reply, player);
                        return;
                    }
                    machine.handleAction(player, action, selectedTargets);
                }
            });
            return null;
        }
    }
}
