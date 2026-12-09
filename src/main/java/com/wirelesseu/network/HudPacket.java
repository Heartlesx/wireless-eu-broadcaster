package com.wirelesseu.network;

import com.wirelesseu.hud.HudState;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;

/**
 * Carrier for the broadcaster HUD history. A snapshot replaces the client buffer when the HUD opens, an update
 * appends one one-second sample, and a close tells the client to drop the panel.
 */
public final class HudPacket implements IMessage {
    public static final byte CLOSE = 0;
    public static final byte SNAPSHOT = 1;
    public static final byte UPDATE = 2;
    private static final int MAX_SAMPLES = 300;

    private int dimension;
    private BlockPos pos = BlockPos.ORIGIN;
    private byte mode;
    private long[] ticks = new long[0];
    private double[] inputs = new double[0];
    private double[] outputs = new double[0];
    private String storedEu = "0";
    private String capacityEu = "0";

    public HudPacket() {
    }

    public HudPacket(int dimension, BlockPos pos, byte mode, long[] ticks, double[] inputs, double[] outputs,
                     String storedEu, String capacityEu) {
        this.dimension = dimension;
        this.pos = pos;
        this.mode = mode;
        this.ticks = ticks;
        this.inputs = inputs;
        this.outputs = outputs;
        this.storedEu = storedEu;
        this.capacityEu = capacityEu;
    }

    public int dimension() {
        return dimension;
    }

    public BlockPos pos() {
        return pos;
    }

    public byte mode() {
        return mode;
    }

    public long[] ticks() {
        return ticks;
    }

    public double[] inputs() {
        return inputs;
    }

    public double[] outputs() {
        return outputs;
    }

    public String storedEu() {
        return storedEu;
    }

    public String capacityEu() {
        return capacityEu;
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        dimension = buffer.readInt();
        pos = BlockPos.fromLong(buffer.readLong());
        mode = buffer.readByte();
        int count = Math.max(0, Math.min(MAX_SAMPLES, buffer.readInt()));
        ticks = new long[count];
        inputs = new double[count];
        outputs = new double[count];
        for (int index = 0; index < count; index++) {
            ticks[index] = buffer.readLong();
            inputs[index] = buffer.readDouble();
            outputs[index] = buffer.readDouble();
        }
        storedEu = ByteBufUtils.readUTF8String(buffer);
        capacityEu = ByteBufUtils.readUTF8String(buffer);
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(dimension);
        buffer.writeLong(pos.toLong());
        buffer.writeByte(mode);
        int count = Math.min(MAX_SAMPLES, Math.min(ticks.length, Math.min(inputs.length, outputs.length)));
        buffer.writeInt(count);
        for (int index = 0; index < count; index++) {
            buffer.writeLong(ticks[index]);
            buffer.writeDouble(inputs[index]);
            buffer.writeDouble(outputs[index]);
        }
        ByteBufUtils.writeUTF8String(buffer, storedEu);
        ByteBufUtils.writeUTF8String(buffer, capacityEu);
    }

    public static final class Handler implements IMessageHandler<HudPacket, IMessage> {
        @Override
        public IMessage onMessage(final HudPacket message, MessageContext ctx) {
            if (ctx.side == Side.CLIENT) {
                Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                    @Override
                    public void run() {
                        HudState.apply(message);
                    }
                });
            }
            return null;
        }
    }
}
