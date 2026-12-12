package com.wirelesseu.network;

import com.wirelesseu.network.WirelessEuNetwork.ActionPacket;
import com.wirelesseu.network.WirelessEuNetwork.ServerAction;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.machine.WirelessTarget;
import com.wirelesseu.network.WirelessEuNetwork.StatePacket;
import com.wirelesseu.network.WirelessEuNetwork.HistoryRequest;
import com.wirelesseu.network.WirelessEuNetwork.HistoryReply;
import com.wirelesseu.network.WirelessEuNetwork.Reading;

public final class BroadcasterPacketSelfCheck {
    public static void main(String[] args) {
        var origin = new BlockPos(-12345, 70, 12345);
        var world = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var moon = ResourceLocation.fromNamespaceAndPath("example", "moon");
        var targets = new ArrayList<TargetReference>();
        for (int i = 0; i < 4096; i++) targets.add(new TargetReference(world, origin.offset(i % 64 - 32, -50, i / 64)));
        targets.set(100, new TargetReference(moon, new BlockPos(123456, -50, -123456)));
        var p = new ActionPacket(15, origin, ServerAction.DISCONNECT_SELECTED, targets);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ActionPacket.encode(p, buf);
            System.out.println("4096 targets, mixed dimensions: " + buf.readableBytes() + " bytes");
            if (!p.fits() || !p.equals(ActionPacket.decode(buf)) || buf.isReadable()) throw new AssertionError();
            for (int i = 0; i < targets.size(); i += 2) targets.set(i, new TargetReference(moon, targets.get(i).pos()));
            if (p.fits()) throw new AssertionError("oversize action");
            buf.clear();
            var history = new ArrayList<Reading>();
            for (int i = 0; i < 300; i++) history.add(new Reading(i * 20, i * 1.5, i * 2.5));
            var reply = new HistoryReply(new HistoryRequest(15, world, origin, -1), history);
            HistoryReply.encode(reply, buf);
            if (!HistoryReply.decode(buf).equals(reply) || buf.isReadable()) throw new AssertionError("history");
            var scan = new ArrayList<WirelessTarget>();
            String exact = "900719925474099312345";
            for (int count : new int[] {0, 5, 50, 500, 1000, 4096, 5000}) {
                while (scan.size() < count)
                    scan.add(new WirelessTarget(origin.offset(scan.size(), 0, 0), "machine.lathe",
                            TargetKind.SINGLEBLOCK_MACHINE, 1, 32, 1));
                for (boolean full : new boolean[] {true, false}) {
                    buf.clear();
                    var state = new StatePacket(15, 1, 6000, exact, count, 0, full, world, origin, true, exact, exact,
                            32, exact, "0", "-2", "0", scan, List.of(), List.of(), List.of());
                    StatePacket.encode(state, buf);
                    int bytes = buf.readableBytes();
                    var read = StatePacket.decode(buf);
                    if (read.scanned() != count || read.scanResults().size() != (full ? Math.min(count, 4096) : 0)
                            || !read.output().equals(exact) || buf.isReadable())
                        throw new AssertionError("state");
                    System.out.println("Devices=" + count + " full=" + full + " bytes=" + bytes);
                }
            }
        } finally {
            buf.release();
        }
    }
}
