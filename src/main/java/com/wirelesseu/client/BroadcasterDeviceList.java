package com.wirelesseu.client;

import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.client.ClientBroadcasterState.TargetView;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Selection follows device identity, never a filtered row number. */
final class BroadcasterDeviceList<T> {
    static final class Device {
        final TargetView view;
        final String name;
        final String location;
        final String searchable;
        final double distance;
        Device(TargetView view, String name, String location, String searchable, double distance) {
            this.view = view;
            this.name = name;
            this.location = location;
            this.searchable = searchable;
            this.distance = distance;
        }
        TargetView view() { return view; }
        String name() { return name; }
        String location() { return location; }
        double distance() { return distance; }
    }

    static List<TargetReference> filtered(Map<TargetReference, Device> devices, Set<TargetReference> connected, int tab,
            String q, Set<Integer> tierFilter, Set<TargetKind> kindFilter, Set<Integer> dimFilter,
            boolean reversed) {
        List<TargetReference> result = new ArrayList<TargetReference>();
        for (Map.Entry<TargetReference, Device> entry : devices.entrySet()) {
            TargetReference ref = entry.getKey();
            Device row = entry.getValue();
            if (tab != 0 && (tab == 2) != connected.contains(ref)) continue;
            if (!tierFilter.isEmpty() && !tierFilter.contains(row.view.tier())) continue;
            if (!kindFilter.isEmpty() && !kindFilter.contains(row.view.kind())) continue;
            if (!dimFilter.isEmpty() && !dimFilter.contains(ref.dimension)) continue;
            if (row.searchable.contains(q)) result.add(ref);
        }
        result.sort(Comparator.comparingDouble(ref -> {
            double distance = devices.get(ref).distance;
            return distance < 0 ? Double.POSITIVE_INFINITY : reversed ? -distance : distance;
        }));
        return result;
    }

    List<T> rows = java.util.Collections.emptyList();
    final Set<T> selected = new HashSet<>();
    int first;
    int hidden;
    private int anchor = -1;

    void replace(List<T> next) {
        rows = next;
        hidden = selected.size();
        for (T row : rows)
            if (selected.contains(row)) hidden--;
        first = 0;
        anchor = -1;
    }

    void scroll(int index, int page) { first = Math.max(0, Math.min(index, rows.size() - page)); }

    void select(int index, boolean ctrl, boolean shift) {
        if (ctrl && shift) return;
        T row = rows.get(index);
        if (ctrl) {
            if (!selected.add(row)) selected.remove(row);
        } else {
            selected.clear();
            hidden = 0;
            if (shift && anchor >= 0) {
                selected.addAll(rows.subList(Math.min(anchor, index), Math.max(anchor, index) + 1));
                return;
            }
            selected.add(row);
        }
        anchor = index;
    }

    void all() { selected.addAll(rows); }

    void clear() {
        selected.clear();
        hidden = 0;
        anchor = -1;
    }
}
