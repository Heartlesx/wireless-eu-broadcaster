package com.wirelesseu.client;

import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.client.ClientBroadcasterState.TargetView;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;
import net.minecraft.util.math.BlockPos;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.stream.IntStream;

public final class BroadcasterDeviceListSelfCheck {
    public static void main(String[] args) {
        int world = 0;
        int moon = 765;
        LinkedHashMap<TargetReference, BroadcasterDeviceList.Device> devices = new LinkedHashMap<TargetReference, BroadcasterDeviceList.Device>();
        TargetKind kind = TargetKind.SINGLEBLOCK_MACHINE;
        TargetReference near = new TargetReference(world, BlockPos.ORIGIN);
        TargetReference far = new TargetReference(world, new BlockPos(19, 0, 0));
        TargetReference remote = new TargetReference(moon, BlockPos.ORIGIN);
        for (TargetReference ref : Arrays.asList(remote, far, near)) {
            TargetView v = new TargetView(ref, "lathe", kind, ref == far ? 2 : 1, 1);
            devices.put(ref,
                    new BroadcasterDeviceList.Device(
                            v, "lathe", "", "lathe machine", ref == remote ? -1 : ref.pos.getX()));
        }
        Set<TargetReference> linked = new HashSet<>(Arrays.asList(remote, near));
        if (!BroadcasterDeviceList.filtered(devices, linked, 0, "", Collections.emptySet(), Collections.emptySet(), Collections.emptySet(), true)
                        .equals(Arrays.asList(far, near, remote)))
            throw new AssertionError("remote last");
        if (!BroadcasterDeviceList
                        .filtered(devices, linked, 1, "lathe", new HashSet<>(Arrays.asList(1, 2)), new HashSet<>(Arrays.asList(kind)), new HashSet<>(Arrays.asList(world)), false)
                        .equals(Arrays.asList(far)))
            throw new AssertionError("filter intersection");
        if (!BroadcasterDeviceList.filtered(devices, linked, 2, "machine", new HashSet<>(Arrays.asList(1)), Collections.emptySet(), Collections.emptySet(), false)
                        .equals(Arrays.asList(near, remote)))
            throw new AssertionError("same coordinates in different dimensions");
        for (int n : new int[] {0, 5, 50, 500, 1000, 4096, 5000}) {
            BroadcasterDeviceList<Integer> list = new BroadcasterDeviceList<Integer>();
            List<Integer> items = IntStream.range(0, n).boxed().collect(java.util.stream.Collectors.toList());
            list.replace(items);
            list.scroll(n, 5);
            if (list.first != Math.max(0, n - 5)) throw new AssertionError();
            if (n == 0) continue;
            list.select(1, false, false);
            list.select(3, false, true);
            list.select(0, true, false);
            list.replace(Arrays.asList(0, 4));
            if (list.hidden != 3 || list.first != 0) throw new AssertionError();
            list.all();
            if (list.hidden != 3 || list.selected.size() != 5) throw new AssertionError();
            list.replace(items);
            list.all();
            if (list.selected.size() != n || list.hidden != 0) throw new AssertionError();
            list.clear();
            if (!list.selected.isEmpty()) throw new AssertionError();
        }
    }
}
