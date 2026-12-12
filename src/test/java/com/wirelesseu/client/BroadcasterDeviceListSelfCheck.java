package com.wirelesseu.client;

import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.network.ClientBroadcasterState.TargetView;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.stream.IntStream;

public final class BroadcasterDeviceListSelfCheck {
    public static void main(String[] args) {
        var world = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var moon = ResourceLocation.fromNamespaceAndPath("example", "moon");
        var devices = new LinkedHashMap<TargetReference, BroadcasterDeviceList.Device>();
        var kind = TargetKind.SINGLEBLOCK_MACHINE;
        var near = new TargetReference(world, BlockPos.ZERO);
        var far = new TargetReference(world, new BlockPos(19, 0, 0));
        var remote = new TargetReference(moon, BlockPos.ZERO);
        for (var ref : List.of(remote, far, near)) {
            var v = new TargetView(ref, "lathe", kind, ref == far ? 2 : 1, 32, 1, ref == remote);
            devices.put(ref,
                    new BroadcasterDeviceList.Device(
                            v, "lathe", "", "lathe machine", ref == remote ? -1 : ref.pos().getX()));
        }
        var linked = Set.of(remote, near);
        if (!BroadcasterDeviceList.filtered(devices, linked, 0, "", Set.of(), Set.of(), Set.of(), true)
                        .equals(List.of(far, near, remote)))
            throw new AssertionError("remote last");
        if (!BroadcasterDeviceList
                        .filtered(devices, linked, 1, "lathe", Set.of(1, 2), Set.of(kind), Set.of(world), false)
                        .equals(List.of(far)))
            throw new AssertionError("filter intersection");
        if (!BroadcasterDeviceList.filtered(devices, linked, 2, "machine", Set.of(1), Set.of(), Set.of(), false)
                        .equals(List.of(near, remote)))
            throw new AssertionError("same coordinates in different dimensions");
        for (int n : new int[] {0, 5, 50, 500, 1000, 4096, 5000}) {
            var list = new BroadcasterDeviceList<Integer>();
            var items = IntStream.range(0, n).boxed().toList();
            list.replace(items);
            list.scroll(n, 5);
            if (list.first != Math.max(0, n - 5)) throw new AssertionError();
            if (n == 0) continue;
            list.select(1, false, false);
            list.select(3, false, true);
            list.select(0, true, false);
            list.replace(List.of(0, 4));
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
