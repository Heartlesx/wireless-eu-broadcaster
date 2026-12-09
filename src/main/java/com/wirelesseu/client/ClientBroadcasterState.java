package com.wirelesseu.client;

import com.wirelesseu.network.BroadcasterState;
import com.wirelesseu.network.WirelessEuNetwork;
import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * Client mirror of the broadcaster snapshots pushed by the server. Keyed by dimension as well as position, because
 * the same coordinates exist in every dimension and the 1.20.1 build keys its cache the same way.
 */
public final class ClientBroadcasterState {
    private static final Map<String, BroadcasterState> STATES = new HashMap<>();
    private static final Map<String, WirelessEuNetwork.ConnectionRejection> REJECTIONS = new HashMap<>();

    private ClientBroadcasterState() {
    }

    private static String key(int dimension, BlockPos pos) {
        return dimension + ":" + pos.toLong();
    }

    public static BroadcasterState get(int dimension, BlockPos pos) {
        BroadcasterState state = STATES.get(key(dimension, pos));
        return state == null ? BroadcasterState.EMPTY : state;
    }

    public static void put(BroadcasterState state) {
        STATES.put(key(state.dimension, state.pos), state);
    }

    public static void putConnectionRejection(int dimension, BlockPos pos,
                                             WirelessEuNetwork.ConnectionRejection rejection) {
        REJECTIONS.put(key(dimension, pos), rejection);
    }

    public static WirelessEuNetwork.ConnectionRejection takeConnectionRejection(int dimension, BlockPos pos) {
        return REJECTIONS.remove(key(dimension, pos));
    }
}
