package com.wirelesseu.client;

import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.machine.WirelessTarget;
import com.wirelesseu.machine.WirelessRemoteTarget;
import com.wirelesseu.network.BroadcasterState;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;
import net.minecraft.util.math.BlockPos;
import net.minecraft.client.Minecraft;

/** A client has only one open terminal. Never merge deltas from another window. */
public final class ClientBroadcasterState {
    private static BroadcasterState current = BroadcasterState.EMPTY;

    private ClientBroadcasterState() {}

    public static WirelessBroadcasterScreen screen(int id, int dim, BlockPos pos) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || !(mc.currentScreen instanceof WirelessBroadcasterScreen)) return null;
        WirelessBroadcasterScreen gui = (WirelessBroadcasterScreen) mc.currentScreen;
        return gui.matches(id, dim, pos) ? gui : null;
    }

    static BroadcasterState get(int dim, BlockPos pos) {
        return current.dimension == dim && current.pos.equals(pos) ? current : BroadcasterState.EMPTY;
    }

    public static void put(BroadcasterState next) {
        if (screen(next.menuId, next.dimension, next.pos) == null) return;
        if (!next.full) {
            BroadcasterState prev = get(next.dimension, next.pos);
            if (prev.menuId != next.menuId) return;
            next.scanResults = prev.scanResults;
            next.connections = prev.connections;
            next.remoteConnections = prev.remoteConnections;
            next.connectedTargets = prev.connectedTargets;
        }
        current = next;
    }

    static void clear() {
        current = BroadcasterState.EMPTY;
    }

    static final class TargetView {
        private final TargetReference reference;
        private final String name;
        private final TargetKind kind;
        private final int tier;
        private final long amperage;

        TargetView(TargetReference reference, String name, TargetKind kind, int tier, long amperage) {
            this.reference = reference;
            this.name = name;
            this.kind = kind;
            this.tier = tier;
            this.amperage = amperage;
        }

        TargetReference reference() { return reference; }
        String name() { return name; }
        TargetKind kind() { return kind; }
        int tier() { return tier; }
        long amperage() { return amperage; }

        static TargetView local(int dim, WirelessTarget t) {
            return new TargetView(new TargetReference(dim, t.pos), t.name, t.kind, t.tier, t.amperage);
        }

        static TargetView remote(WirelessRemoteTarget t) {
            return new TargetView(new TargetReference(t.dimension, t.pos), t.name, t.kind, t.tier, t.amperage);
        }
    }
}
