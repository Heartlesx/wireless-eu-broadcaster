package com.wirelesseu.network;

import com.wirelesseu.hud.HudState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Carrier for the broadcaster HUD history. A snapshot replaces the client buffer when the HUD opens, an update
 * appends one one-second sample, and a close tells the client to drop the panel.
 */
public record HudPacket(ResourceLocation dimension, BlockPos pos, byte mode, long[] ticks, double[] inputs,
                        double[] outputs, String storedEu, String capacityEu) {
    public static final byte CLOSE = 0;
    public static final byte SNAPSHOT = 1;
    public static final byte UPDATE = 2;
    private static final int MAX_SAMPLES = 300;

    public static void encode(HudPacket packet, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeBlockPos(packet.pos);
        buffer.writeByte(packet.mode);
        int count = Math.min(MAX_SAMPLES,
                Math.min(packet.ticks.length, Math.min(packet.inputs.length, packet.outputs.length)));
        buffer.writeVarInt(count);
        for (int index = 0; index < count; index++) {
            buffer.writeLong(packet.ticks[index]);
            buffer.writeDouble(packet.inputs[index]);
            buffer.writeDouble(packet.outputs[index]);
        }
        buffer.writeUtf(packet.storedEu, 128);
        buffer.writeUtf(packet.capacityEu, 128);
    }

    public static HudPacket decode(FriendlyByteBuf buffer) {
        ResourceLocation dimension = buffer.readResourceLocation();
        BlockPos pos = buffer.readBlockPos();
        byte mode = buffer.readByte();
        int count = Math.max(0, Math.min(MAX_SAMPLES, buffer.readVarInt()));
        long[] ticks = new long[count];
        double[] inputs = new double[count];
        double[] outputs = new double[count];
        for (int index = 0; index < count; index++) {
            ticks[index] = buffer.readLong();
            inputs[index] = buffer.readDouble();
            outputs[index] = buffer.readDouble();
        }
        return new HudPacket(dimension, pos, mode, ticks, inputs, outputs, buffer.readUtf(128), buffer.readUtf(128));
    }

    public static void handle(HudPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> HudState.apply(packet));
        context.setPacketHandled(true);
    }
}
