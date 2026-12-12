package com.wirelesseu.network;

import com.wirelesseu.WirelessEuMod;
import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessRemoteTarget;
import com.wirelesseu.machine.WirelessTarget;
import com.wirelesseu.menu.WirelessBroadcasterMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import io.netty.buffer.Unpooled;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public final class WirelessEuNetwork {
    public record HigherBroadcasterInfo(BlockPos pos, int tier, long distanceSquared) {}
    public record TargetReference(ResourceLocation dimension, BlockPos pos) {}
    private static final String PROTOCOL_VERSION = "12";
    public static final int MAX_TARGETS = 4096;
    private static final int MAX_HIGHER_BROADCASTERS = 64;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(WirelessEuMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);
    private static int nextPacketId;

    private WirelessEuNetwork() {
    }

    public static void register() {
        CHANNEL.registerMessage(nextPacketId++, HistoryRequest.class, HistoryRequest::encode, HistoryRequest::decode,
                HistoryRequest::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, HistoryReply.class, HistoryReply::encode, HistoryReply::decode,
                HistoryReply::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, ActionPacket.class, ActionPacket::encode, ActionPacket::decode,
                ActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(nextPacketId++, StatePacket.class, StatePacket::encode, StatePacket::decode,
                StatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, Feedback.class, Feedback::encode,
                Feedback::decode, Feedback::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(nextPacketId++, HudPacket.class, HudPacket::encode, HudPacket::decode,
                HudPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static boolean sendAction(int id, BlockPos pos, ServerAction action,
                                  Collection<TargetReference> selectedTargets) {
        if (selectedTargets.size() > MAX_TARGETS) return false;
        var packet = new ActionPacket(id, pos, action, List.copyOf(selectedTargets));
        if (!packet.fits()) return false;
        CHANNEL.sendToServer(packet);
        return true;
    }

    public static void sendState(ServerPlayer player, WirelessEuBroadcasterMachine broadcaster) {
        if (!(player.containerMenu instanceof WirelessBroadcasterMenu menu) || menu.getMachine() != broadcaster) return;
        var scanned = broadcaster.getScanResults();
        var local = broadcaster.getConnections();
        var remote = broadcaster.getRemoteConnections();
        int last = broadcaster.getHudSampleCount() - 1;
        StatePacket packet = new StatePacket(
                menu.containerId, broadcaster.getTier(), last < 0 ? -1 : broadcaster.getHudSampleTick(last),
                broadcaster.getLastOutput().toString(), scanned.size(), local.size() + remote.size(),
                menu.updateTargets(scanned, local, remote),
                broadcaster.getLevel().dimension().location(),
                broadcaster.getPos(),
                broadcaster.isOwner(player),
                broadcaster.getStoredEu().toString(),
                broadcaster.getCapacityEu().toString(),
                broadcaster.getVoltage(),
                broadcaster.getInputPerSecond().toString(),
                broadcaster.getFillTimeSeconds().toString(),
                broadcaster.getDepletionTimeSeconds().toString(),
                broadcaster.getConnectedLoadEuPerTick().toString(),
                scanned, local, remote,
                broadcaster.getHigherBroadcasters(player));
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void feedback(ServerPlayer player, boolean error, String key, Object... args) {
        if (player.containerMenu instanceof WirelessBroadcasterMenu menu) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Feedback(menu.containerId,
                    player.level().dimension().location(), menu.getPos(), error, Component.translatable(key, args)));
        }
    }

    public static void sendHudSnapshot(ServerPlayer player, WirelessEuBroadcasterMachine broadcaster) {
        int count = broadcaster.getHudSampleCount();
        long[] ticks = new long[count];
        double[] inputs = new double[count];
        double[] outputs = new double[count];
        for (int index = 0; index < count; index++) {
            ticks[index] = broadcaster.getHudSampleTick(index);
            inputs[index] = broadcaster.getHudSampleInput(index);
            outputs[index] = broadcaster.getHudSampleOutput(index);
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new HudPacket(broadcaster.getLevel().dimension().location(), broadcaster.getPos(),
                        HudPacket.SNAPSHOT, ticks, inputs, outputs,
                        broadcaster.getStoredEu().toString(), broadcaster.getCapacityEu().toString()));
    }

    public static void sendHudUpdate(ServerPlayer player, WirelessEuBroadcasterMachine broadcaster, long tick,
                                     double inputEuPerTick, double outputEuPerTick) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new HudPacket(broadcaster.getLevel().dimension().location(), broadcaster.getPos(),
                        HudPacket.UPDATE, new long[]{tick}, new double[]{inputEuPerTick},
                        new double[]{outputEuPerTick}, broadcaster.getStoredEu().toString(),
                        broadcaster.getCapacityEu().toString()));
    }

    public static void sendHudClose(ServerPlayer player, BlockPos pos) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new HudPacket(player.serverLevel().dimension().location(), pos, HudPacket.CLOSE,
                        new long[0], new double[0], new double[0], "0", "0"));
    }

    private static boolean currentMenu(int id, ResourceLocation dimension, BlockPos pos) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        return player != null && player.containerMenu instanceof WirelessBroadcasterMenu menu
                && menu.containerId == id && menu.getPos().equals(pos)
                && player.level().dimension().location().equals(dimension);
    }

    // One catch-up per entry. Subsequent samples ride on the existing menu telemetry.
    public static void requestHistory(int id, ResourceLocation dimension, BlockPos pos, long after) {
        CHANNEL.sendToServer(new HistoryRequest(id, dimension, pos, after));
    }

    record HistoryRequest(int id, ResourceLocation dimension, BlockPos pos, long after) {
        static void encode(HistoryRequest p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.id);
            buf.writeResourceLocation(p.dimension);
            buf.writeBlockPos(p.pos);
            buf.writeLong(p.after);
        }

        static HistoryRequest decode(FriendlyByteBuf buf) {
            return new HistoryRequest(buf.readVarInt(), buf.readResourceLocation(), buf.readBlockPos(), buf.readLong());
        }

        static void handle(HistoryRequest p, Supplier<NetworkEvent.Context> supplier) {
            var context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null || !(player.containerMenu instanceof WirelessBroadcasterMenu menu)
                        || menu.containerId != p.id || !menu.stillValid(player) || !menu.getPos().equals(p.pos)
                        || !player.level().dimension().location().equals(p.dimension)) return;
                var machine = menu.getMachine();
                List<Reading> data = new ArrayList<>();
                for (int i = 0; i < machine.getHudSampleCount(); i++) {
                    long tick = machine.getHudSampleTick(i);
                    if (tick > p.after) data.add(new Reading(tick, machine.getHudSampleInput(i), machine.getHudSampleOutput(i)));
                }
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new HistoryReply(p, data));
            });
            context.setPacketHandled(true);
        }
    }

    public record Reading(long tick, double input, double output) {}

    record HistoryReply(HistoryRequest request, List<Reading> data) {
        static void encode(HistoryReply p, FriendlyByteBuf buf) {
            HistoryRequest.encode(p.request, buf);
            buf.writeVarInt(p.data.size());
            for (Reading r : p.data) {
                buf.writeLong(r.tick);
                buf.writeDouble(r.input);
                buf.writeDouble(r.output);
            }
        }

        static HistoryReply decode(FriendlyByteBuf buf) {
            var request = HistoryRequest.decode(buf);
            int n = buf.readVarInt();
            if (n < 0 || n > 300) throw new IllegalArgumentException("Invalid history size");
            List<Reading> data = new ArrayList<>(n);
            for (int i = 0; i < n; i++) data.add(new Reading(buf.readLong(), buf.readDouble(), buf.readDouble()));
            return new HistoryReply(request, data);
        }

        static void handle(HistoryReply packet, Supplier<NetworkEvent.Context> supplier) {
            var context = supplier.get();
            context.enqueueWork(() -> {
                var p = packet.request;
                if (currentMenu(p.id, p.dimension, p.pos) && net.minecraft.client.Minecraft.getInstance().screen
                        instanceof com.wirelesseu.client.WirelessBroadcasterScreen screen) screen.history(packet.data);
            });
            context.setPacketHandled(true);
        }
    }

    public enum ServerAction {
        SCAN,
        CONNECT_SELECTED,
        DISCONNECT_SELECTED,
        LOCATE_TARGET,
        MIGRATE_TO_HIGHER,
        LOCATE_BROADCASTER
    }

    record ActionPacket(int id, BlockPos pos, ServerAction action, List<TargetReference> selectedTargets) {
        // Forge 1.20.1 serverbound payload: 32767 bytes including the channel discriminator.
        boolean fits() {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                encode(this, buffer);
                return buffer.readableBytes() <= 32766;
            } finally {
                buffer.release();
            }
        }

        static void encode(ActionPacket packet, FriendlyByteBuf buffer) {
            buffer.writeVarInt(packet.id);
            buffer.writeBlockPos(packet.pos);
            buffer.writeVarInt(packet.action.ordinal());
            buffer.writeVarInt(packet.selectedTargets.size());
            // Nearby targets use one flag byte and three signed offsets. No coordinate truncation for remote links.
            ResourceLocation previous = null;
            for (TargetReference target : packet.selectedTargets) {
                BlockPos offset = target.pos().subtract(packet.pos);
                boolean wide = offset.getX() != (short) offset.getX() || offset.getY() != (short) offset.getY()
                        || offset.getZ() != (short) offset.getZ();
                boolean changed = !target.dimension().equals(previous);
                buffer.writeByte((changed ? 1 : 0) | (wide ? 2 : 0));
                if (changed) buffer.writeResourceLocation(target.dimension());
                previous = target.dimension();
                if (wide) buffer.writeBlockPos(target.pos());
                else buffer.writeShort(offset.getX()).writeShort(offset.getY()).writeShort(offset.getZ());
            }
        }

        static ActionPacket decode(FriendlyByteBuf buffer) {
            int id = buffer.readVarInt();
            BlockPos pos = buffer.readBlockPos();
            int ordinal = buffer.readVarInt();
            if (ordinal < 0 || ordinal >= ServerAction.values().length) throw new IllegalArgumentException("Invalid action");
            ServerAction action = ServerAction.values()[ordinal];
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_TARGETS) throw new IllegalArgumentException("Invalid target count");
            List<TargetReference> selectedTargets = new ArrayList<>(count);
            ResourceLocation dimension = null;
            for (int index = 0; index < count; index++) {
                int flags = buffer.readUnsignedByte();
                if ((flags & 1) != 0) dimension = buffer.readResourceLocation();
                if (dimension == null || flags > 3) throw new IllegalArgumentException("Invalid target flags");
                BlockPos target = (flags & 2) != 0 ? buffer.readBlockPos()
                        : pos.offset(buffer.readShort(), buffer.readShort(), buffer.readShort());
                selectedTargets.add(new TargetReference(dimension, target));
            }
            return new ActionPacket(id, pos, action, selectedTargets);
        }

        private static void handle(ActionPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null || !(player.containerMenu instanceof WirelessBroadcasterMenu menu)
                        || menu.containerId != packet.id || !menu.stillValid(player) || !menu.getPos().equals(packet.pos)) {
                    return;
                }
                WirelessEuBroadcasterMachine machine = menu.getMachine();
                if (machine != null) {
                    machine.handleAction(player, packet.action, packet.selectedTargets);
                }
            });
            context.setPacketHandled(true);
        }
    }

    record StatePacket(int menuId, int tier, long tick, String output, int scanned, int connected,
                               boolean targetsChanged, ResourceLocation dimension, BlockPos pos, boolean canConfigure,
                               String storedEu, String capacityEu,
                               long voltage, String inputEuPerSecond, String fillTimeSeconds,
                               String depletionTimeSeconds, String connectedLoadEuPerTick,
                               List<WirelessTarget> scanResults, List<WirelessTarget> connections,
                               List<WirelessRemoteTarget> remoteConnections,
                               List<HigherBroadcasterInfo> higherBroadcasters) {
        static void encode(StatePacket packet, FriendlyByteBuf buffer) {
            buffer.writeVarInt(packet.menuId);
            buffer.writeVarInt(packet.tier);
            buffer.writeLong(packet.tick);
            buffer.writeUtf(packet.output, 128);
            buffer.writeVarInt(packet.scanned);
            buffer.writeVarInt(packet.connected);
            buffer.writeBoolean(packet.targetsChanged);
            buffer.writeResourceLocation(packet.dimension);
            buffer.writeBlockPos(packet.pos);
            buffer.writeBoolean(packet.canConfigure);
            buffer.writeUtf(packet.storedEu, 128);
            buffer.writeUtf(packet.capacityEu, 128);
            buffer.writeLong(packet.voltage);
            buffer.writeUtf(packet.inputEuPerSecond, 128);
            buffer.writeUtf(packet.fillTimeSeconds, 128);
            buffer.writeUtf(packet.depletionTimeSeconds, 128);
            buffer.writeUtf(packet.connectedLoadEuPerTick, 128);
            if (packet.targetsChanged) {
                writeTargets(buffer, packet.scanResults);
                writeTargets(buffer, packet.connections);
                writeRemoteTargets(buffer, packet.remoteConnections);
            }
            buffer.writeVarInt(Math.min(MAX_HIGHER_BROADCASTERS, packet.higherBroadcasters.size()));
            for (int index = 0; index < packet.higherBroadcasters.size() && index < MAX_HIGHER_BROADCASTERS;
                 index++) {
                HigherBroadcasterInfo info = packet.higherBroadcasters.get(index);
                buffer.writeBlockPos(info.pos());
                buffer.writeVarInt(info.tier());
                buffer.writeLong(info.distanceSquared());
            }
        }

        static StatePacket decode(FriendlyByteBuf buffer) {
            int menuId = buffer.readVarInt();
            int tier = buffer.readVarInt();
            long tick = buffer.readLong();
            String output = buffer.readUtf(128);
            int scanned = buffer.readVarInt();
            int connected = buffer.readVarInt();
            boolean changed = buffer.readBoolean();
            ResourceLocation dimension = buffer.readResourceLocation();
            BlockPos pos = buffer.readBlockPos();
            boolean canConfigure = buffer.readBoolean();
            String storedEu = buffer.readUtf(128);
            String capacityEu = buffer.readUtf(128);
            long voltage = buffer.readLong();
            String inputEuPerSecond = buffer.readUtf(128);
            String fillTimeSeconds = buffer.readUtf(128);
            String depletionTimeSeconds = buffer.readUtf(128);
            String connectedLoadEuPerTick = buffer.readUtf(128);
            return new StatePacket(menuId, tier, tick, output, scanned, connected, changed, dimension, pos, canConfigure, storedEu, capacityEu, voltage,
                    inputEuPerSecond, fillTimeSeconds, depletionTimeSeconds, connectedLoadEuPerTick,
                    changed ? readTargets(buffer) : List.of(), changed ? readTargets(buffer) : List.of(),
                    changed ? readRemoteTargets(buffer) : List.of(), readHigherBroadcasters(buffer));
        }

        private static void handle(StatePacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                if (!currentMenu(packet.menuId, packet.dimension, packet.pos)) return;
                var old = ClientBroadcasterState.get(packet.dimension, packet.pos);
                Set<TargetReference> connectedTargets = new HashSet<>();
                for (WirelessTarget target : packet.connections) {
                    connectedTargets.add(new TargetReference(packet.dimension, target.pos()));
                }
                for (WirelessRemoteTarget target : packet.remoteConnections) {
                    connectedTargets.add(new TargetReference(target.dimension(), target.pos()));
                }
                ClientBroadcasterState.put(new ClientBroadcasterState.State(packet.dimension, packet.pos,
                        packet.canConfigure, packet.menuId, packet.tier, packet.tick, parse(packet.output),
                        packet.scanned, packet.connected,
                        parse(packet.storedEu), parse(packet.capacityEu), packet.voltage,
                        parse(packet.inputEuPerSecond), parse(packet.fillTimeSeconds),
                        parse(packet.depletionTimeSeconds), parse(packet.connectedLoadEuPerTick),
                        packet.targetsChanged ? List.copyOf(packet.scanResults) : old.scanResults(),
                        packet.targetsChanged ? List.copyOf(packet.connections) : old.connections(),
                        packet.targetsChanged ? List.copyOf(packet.remoteConnections) : old.remoteConnections(),
                        packet.targetsChanged ? Set.copyOf(connectedTargets) : old.connectedTargets(),
                        List.copyOf(packet.higherBroadcasters)));
            });
            context.setPacketHandled(true);
        }

        private static BigInteger parse(String value) {
            try {
                return new BigInteger(value);
            } catch (NumberFormatException exception) {
                return BigInteger.ZERO;
            }
        }

        private static List<HigherBroadcasterInfo> readHigherBroadcasters(FriendlyByteBuf buffer) {
            int count = Math.min(MAX_HIGHER_BROADCASTERS, buffer.readVarInt());
            List<HigherBroadcasterInfo> result = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                result.add(new HigherBroadcasterInfo(buffer.readBlockPos(), buffer.readVarInt(), buffer.readLong()));
            }
            return result;
        }

        private static void writeTargets(FriendlyByteBuf buffer, List<WirelessTarget> targets) {
            int count = Math.min(MAX_TARGETS, targets.size());
            buffer.writeVarInt(count);
            for (int index = 0; index < count; index++) {
                WirelessTarget target = targets.get(index);
                buffer.writeLong(target.pos().asLong());
                buffer.writeUtf(target.name(), 256);
                buffer.writeVarInt(target.kind().ordinal());
                buffer.writeVarInt(target.tier());
                buffer.writeLong(target.voltage());
                buffer.writeLong(target.amperage());
            }
        }

        private static List<WirelessTarget> readTargets(FriendlyByteBuf buffer) {
            int count = Math.min(MAX_TARGETS, buffer.readVarInt());
            List<WirelessTarget> targets = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                BlockPos pos = BlockPos.of(buffer.readLong());
                String name = buffer.readUtf(256);
                int kindOrdinal = buffer.readVarInt();
                TargetKind kind = TargetKind.values()[Math.max(0, Math.min(TargetKind.values().length - 1, kindOrdinal))];
                int tier = Math.max(0, buffer.readVarInt());
                long voltage = Math.max(1L, buffer.readLong());
                long amperage = Math.max(1L, buffer.readLong());
                targets.add(new WirelessTarget(pos, name, kind, tier, voltage, amperage));
            }
            return targets;
        }

        private static void writeRemoteTargets(FriendlyByteBuf buffer, List<WirelessRemoteTarget> targets) {
            int count = Math.min(MAX_TARGETS, targets.size());
            buffer.writeVarInt(count);
            for (int index = 0; index < count; index++) {
                WirelessRemoteTarget target = targets.get(index);
                buffer.writeResourceLocation(target.dimension());
                buffer.writeBlockPos(target.pos());
                buffer.writeUtf(target.name(), 256);
                buffer.writeVarInt(target.kind().ordinal());
                buffer.writeVarInt(target.tier());
                buffer.writeLong(target.voltage());
                buffer.writeLong(target.amperage());
            }
        }

        private static List<WirelessRemoteTarget> readRemoteTargets(FriendlyByteBuf buffer) {
            int count = Math.min(MAX_TARGETS, buffer.readVarInt());
            List<WirelessRemoteTarget> targets = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                ResourceLocation dimension = buffer.readResourceLocation();
                BlockPos pos = buffer.readBlockPos();
                String name = buffer.readUtf(256);
                int kindOrdinal = buffer.readVarInt();
                TargetKind kind = TargetKind.values()[Math.max(0, Math.min(TargetKind.values().length - 1, kindOrdinal))];
                int tier = Math.max(0, buffer.readVarInt());
                long voltage = Math.max(1L, buffer.readLong());
                long amperage = Math.max(1L, buffer.readLong());
                targets.add(new WirelessRemoteTarget(dimension, pos, name, kind, tier, voltage, amperage));
            }
            return targets;
        }
    }

    private record Feedback(int id, ResourceLocation dimension, BlockPos pos, boolean error, Component text) {
        static void encode(Feedback packet, FriendlyByteBuf buf) {
            buf.writeVarInt(packet.id);
            buf.writeResourceLocation(packet.dimension);
            buf.writeBlockPos(packet.pos);
            buf.writeBoolean(packet.error);
            buf.writeComponent(packet.text);
        }

        static Feedback decode(FriendlyByteBuf buf) {
            return new Feedback(buf.readVarInt(), buf.readResourceLocation(), buf.readBlockPos(),
                    buf.readBoolean(), buf.readComponent());
        }

        static void handle(Feedback packet, Supplier<NetworkEvent.Context> supplier) {
            var context = supplier.get();
            context.enqueueWork(() -> {
                if (currentMenu(packet.id, packet.dimension, packet.pos) && net.minecraft.client.Minecraft.getInstance().screen
                        instanceof com.wirelesseu.client.WirelessBroadcasterScreen screen) {
                    screen.result(packet.error, packet.text.getString());
                }
            });
            context.setPacketHandled(true);
        }
    }
}
