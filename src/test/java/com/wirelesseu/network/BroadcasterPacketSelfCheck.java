package com.wirelesseu.network;

import com.wirelesseu.network.WirelessEuNetwork.*;
import net.minecraft.util.math.BlockPos;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.math.BigInteger;
import java.util.Collections;
import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.machine.WirelessTarget;

public final class BroadcasterPacketSelfCheck {
    public static void main(String[] args) {
        BlockPos origin = new BlockPos(-250000, 80, 150000);
        List<TargetReference> targets = new ArrayList<>();
        for (int i = 0; i < 4096; i++) targets.add(new TargetReference(i % 2 == 0 ? -1 : 785,
                origin.add(i % 256 - 128, 0, i / 256 - 8)));
        ByteBuf buf = Unpooled.buffer();
        try {
            WirelessTarget target = new WirelessTarget(origin, "lathe", TargetKind.SINGLEBLOCK_MACHINE, 1, 32, 2);
            BigInteger power = BigInteger.ONE.shiftLeft(95);
            StateMessage snapshot = new StateMessage();
            snapshot.state = new BroadcasterState(-8, origin, true, power, power, 32, power, power, power, power,
                    Collections.nCopies(4097, target), Collections.singletonList(target), Collections.emptyList(),
                    Collections.emptySet(), Collections.emptyList());
            snapshot.state.outputPerSecond = power;
            snapshot.state.scanned = 4097;
            snapshot.state.menuId = 54;
            for (boolean full : new boolean[]{true, false}) {
                snapshot.state.full = full;
                snapshot.toBytes(buf);
                System.out.println("State full=" + full + ": " + buf.readableBytes() + " bytes");
                StateMessage received = new StateMessage();
                received.fromBytes(buf);
                BroadcasterState state = received.state;
                if (state.full != full || state.menuId != 54 || state.scanned != 4097 || buf.isReadable()
                        || state.scanResults.size() != (full ? 4096 : 0) || !power.equals(state.outputPerSecond)
                        || state.isConnected(new TargetReference(-8, origin)) != full) throw new AssertionError();
                buf.clear();
            }
            new ActionMessage(54, -8, origin, ServerAction.DISCONNECT_SELECTED, targets).toBytes(buf);
            System.out.println("4096 targets: " + buf.readableBytes() + " bytes");
            if (buf.readableBytes() >= 32767) throw new AssertionError();
            ActionMessage copy = new ActionMessage();
            copy.fromBytes(buf);
            if (copy.id != 54 || copy.dim != -8 || !origin.equals(copy.pos) || !targets.equals(copy.selectedTargets)
                    || copy.action != ServerAction.DISCONNECT_SELECTED || buf.isReadable()) throw new AssertionError();
            buf.clear();
            Reply history = new Reply();
            history.pos = origin;
            for (int i = 0; i < 300; i++) history.points.add(new Reading(i * 20L, i, 2 * i));
            history.toBytes(buf);
            Reply decoded = new Reply();
            decoded.fromBytes(buf);
            if (decoded.points.size() != 300 || decoded.points.get(299).output != 598 || buf.isReadable())
                throw new AssertionError();
        } finally {
            buf.release();
        }
    }
}
