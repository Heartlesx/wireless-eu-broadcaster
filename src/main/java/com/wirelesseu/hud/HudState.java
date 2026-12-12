package com.wirelesseu.hud;

import com.wirelesseu.client.WirelessEuHudOverlay;
import com.wirelesseu.network.HudPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.math.BigInteger;

/** Client-side buffer backing the HUD panel: one sample per second, oldest first. */
public final class HudState {
    private static final int MAX_SAMPLES = 300;
    private static final long OFFLINE_AFTER_MILLIS = 2500L;
    private static final long[] TICKS = new long[MAX_SAMPLES];
    private static final double[] INPUTS = new double[MAX_SAMPLES];
    private static final double[] OUTPUTS = new double[MAX_SAMPLES];
    private static boolean open;
    private static BlockPos pos = BlockPos.ZERO;
    private static int head;
    private static int count;
    private static BigInteger storedEu = BigInteger.ZERO;
    private static BigInteger capacityEu = BigInteger.ZERO;
    private static long lastPacketAt;

    private HudState() {
    }

    public static void apply(HudPacket packet) {
        if (packet.mode() == HudPacket.CLOSE) {
            open = false;
            return;
        }
        if (packet.mode() == HudPacket.SNAPSHOT) {
            WirelessEuHudOverlay.onSnapshot();
            open = true;
            pos = packet.pos();
            head = 0;
            count = 0;
            for (int index = 0; index < packet.ticks().length; index++) {
                push(packet.ticks()[index], packet.inputs()[index], packet.outputs()[index]);
            }
        } else if (packet.mode() == HudPacket.UPDATE) {
            if (!open || !pos.equals(packet.pos())) {
                return;
            }
            for (int index = 0; index < packet.ticks().length; index++) {
                push(packet.ticks()[index], packet.inputs()[index], packet.outputs()[index]);
            }
        } else {
            return;
        }
        storedEu = parse(packet.storedEu());
        capacityEu = parse(packet.capacityEu());
        lastPacketAt = System.currentTimeMillis();
    }

    private static void push(long tick, double input, double output) {
        TICKS[head] = tick;
        INPUTS[head] = input;
        OUTPUTS[head] = output;
        head = (head + 1) % MAX_SAMPLES;
        if (count < MAX_SAMPLES) {
            count++;
        }
    }

    private static BigInteger parse(String value) {
        try {
            return new BigInteger(value);
        } catch (NumberFormatException exception) {
            return BigInteger.ZERO;
        }
    }

    public static boolean isOpen() {
        return open;
    }

    /** Called when leaving a world, so a later session never shows the previous server's samples. */
    public static void reset() {
        open = false;
        count = 0;
        head = 0;
        pos = BlockPos.ZERO;
        storedEu = BigInteger.ZERO;
        capacityEu = BigInteger.ZERO;
    }

    public static boolean isOnline() {
        return open && System.currentTimeMillis() - lastPacketAt <= OFFLINE_AFTER_MILLIS;
    }

    public static int sampleCount() {
        return count;
    }

    public static long tick(int orderedIndex) {
        return TICKS[index(orderedIndex)];
    }

    public static double input(int orderedIndex) {
        return INPUTS[index(orderedIndex)];
    }

    public static double output(int orderedIndex) {
        return OUTPUTS[index(orderedIndex)];
    }

    public static BigInteger storedEu() {
        return storedEu;
    }

    public static BigInteger capacityEu() {
        return capacityEu;
    }

    private static int index(int orderedIndex) {
        return Math.floorMod(head - count + orderedIndex, MAX_SAMPLES);
    }
}
