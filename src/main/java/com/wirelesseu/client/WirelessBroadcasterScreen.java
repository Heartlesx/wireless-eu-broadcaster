package com.wirelesseu.client;

import com.wirelesseu.client.BroadcasterDeviceList.Device;
import com.wirelesseu.machine.TargetKind;
import com.wirelesseu.menu.WirelessBroadcasterMenu;
import com.wirelesseu.network.ClientBroadcasterState;
import com.wirelesseu.network.ClientBroadcasterState.State;
import com.wirelesseu.network.ClientBroadcasterState.TargetView;
import com.wirelesseu.network.WirelessEuNetwork;
import com.wirelesseu.network.WirelessEuNetwork.HigherBroadcasterInfo;
import com.wirelesseu.network.WirelessEuNetwork.Reading;
import com.wirelesseu.network.WirelessEuNetwork.ServerAction;
import com.wirelesseu.network.WirelessEuNetwork.TargetReference;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

import static com.wirelesseu.client.BroadcasterGuiRenderer.*;
import static com.wirelesseu.machine.WirelessEuBroadcasterMachine.*;
import static com.wirelesseu.network.WirelessEuNetwork.ServerAction.*;

public final class WirelessBroadcasterScreen extends AbstractContainerScreen<WirelessBroadcasterMenu> {
    private enum Dialog { NONE, FILTER, DIMENSIONS, MIGRATE, CONFIRM, DISCONNECT, ERROR }
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(int px, int py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }
    private static final String[] NAV = {"overview", "devices", "stats", "range", "settings"};
    private static final String[] TABS = {"all", "available", "connected"};
    private static final String[] POWER = {"in", "out", "net"};
    private static final String[] METRICS = {"now", "average", "peak"};
    private final List<Hit> hits = new ArrayList<>();
    private final BroadcasterPowerHistory series = new BroadcasterPowerHistory();
    private final BroadcasterDeviceList<TargetReference> list = new BroadcasterDeviceList<>();
    private final Map<TargetReference, Device> devices = new LinkedHashMap<>();
    private final Map<ResourceLocation, Integer> dimensions = new LinkedHashMap<>();
    private final Set<Integer> tiers = new TreeSet<>();
    private final Set<TargetKind> kinds = new TreeSet<>();
    private final Set<Integer> tierFilter = new HashSet<>();
    private final Set<TargetKind> kindFilter = new HashSet<>();
    private final Set<ResourceLocation> dimFilter = new HashSet<>();
    private final List<ResourceLocation> dimRows = new ArrayList<>();
    private final List<TargetReference> connect = new ArrayList<>(), disconnect = new ArrayList<>();
    private List<TargetReference> pending = List.of();
    private State state = State.EMPTY;
    private final BigDecimal[] rates = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    private final String[] labels = {"0", "0", "0"};
    private BroadcasterLayout layout;
    private EditBox search, dimSearch;
    private Dialog dialog = Dialog.NONE;
    private HigherBroadcasterInfo destination;
    private int page, tab, mx, my, dimFirst, filterFirst, filterHeight, hiddenDisconnect;
    private int drag = -1, thumbTop, thumbHeight;
    private boolean reversed, showInput = true, showOutput = true, awaitingHistory;
    private String error, toast, tip, frozen, hovered, detail;
    private long toastUntil, hoverSince;
    private BroadcasterGuiRenderer ui;
    private GuiGraphics g;

    public WirelessBroadcasterScreen(WirelessBroadcasterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private static String tr(String key, Object... args) { return I18n.get("gui.wireless_eu." + key, args); }

    @Override
    protected void init() {
        layout = BroadcasterLayout.fit(
                width, height, minecraft.getWindow().getGuiScale(), WirelessEuClientConfig.TERMINAL_SCALE.get());
        imageWidth = (int) (360 * layout.scale());
        imageHeight = (int) (302 * layout.scale());
        super.init();
        if (search == null) {
            search = field(34, 94, 213, "search");
            search.setResponder(s -> filter());
            dimSearch = field(111, 63, 196, "search_dim");
            dimSearch.setResponder(s -> filterDimensions());
        }
        list.scroll(list.first, layout.rows());
        drag = -1;
        hits.clear();
    }

    private EditBox field(int x, int y, int w, String key) {
        Component label = Component.literal(tr(key));
        var field = new EditBox(font, x, y, w, 11, label);
        field.setMaxLength(128);
        field.setBordered(false);
        field.setHint(label);
        return field;
    }

    private void scale(int percent) {
        var setting = WirelessEuClientConfig.TERMINAL_SCALE;
        setting.set(Math.max(75, Math.min(150, percent)));
        setting.save();
        init();
    }

    private ResourceLocation dimension() { return minecraft.player.level().dimension().location(); }

    private static String dimName(ResourceLocation dim) {
        String path = dim.toLanguageKey();
        String key = "gui.wireless_eu.dimension." + path;
        if (I18n.exists(key)) return I18n.get(key);
        key = "dimension." + path;
        return I18n.exists(key) ? I18n.get(key) : dim.toString();
    }

    private void page(int index) {
        if (index == 3) {
            WirelessEuRangePreview.toggle(menu.getPos());
            return;
        }
        if (page == index) return;
        page = index;
        if (index == 2) {
            awaitingHistory = true;
            WirelessEuNetwork.requestHistory(menu.containerId, dimension(), menu.getPos(), series.last());
        }
    }

    public void history(List<Reading> data) {
        if (page != 2) return;
        for (var p : data) series.add(p.tick(), p.input(), p.output());
        awaitingHistory = false;
        sample();
    }

    private void sample() {
        if (page == 2 && !awaitingHistory && state.sampleTick() >= 0)
            series.add(state.sampleTick(), state.inputEuPerSecond().doubleValue() / 20,
                    state.outputPerSecond().doubleValue() / 20);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        search.tick();
        dimSearch.tick();
        var next = ClientBroadcasterState.get(dimension(), menu.getPos());
        if (next != state && next.menuId() == menu.containerId) {
            boolean changed = next.scanResults() != state.scanResults() || next.connections() != state.connections()
                    || next.remoteConnections() != state.remoteConnections();
            state = next;
            rates[0] = new BigDecimal(state.inputEuPerSecond()).divide(BigDecimal.valueOf(20));
            rates[1] = new BigDecimal(state.outputPerSecond()).divide(BigDecimal.valueOf(20));
            rates[2] = rates[0].subtract(rates[1]);
            for (int i = 0; i < rates.length; i++) {
                BigDecimal rate = rates[i].abs().stripTrailingZeros();
                labels[i] = rate.compareTo(BigDecimal.valueOf(1000)) < 0
                        ? rate.toPlainString()
                        : formatCompactEu(rate.toBigInteger()).replace("K", "k");
            }
            if (changed) rebuild();
            sample();
        }
    }

    @Override
    public void removed() {
        if (minecraft.player != null) ClientBroadcasterState.clear(dimension(), menu.getPos());
        super.removed();
    }

    private void fail(String message) {
        error = message;
        dialog = Dialog.ERROR;
        hits.clear();
        drag = -1;
        toast = null;
    }

    private void add(TargetView v) {
        TargetReference ref = v.reference();
        String name = I18n.get(v.name());
        String location = dimName(ref.dimension()) + "  " + ref.pos().toShortString();
        String key = (v.name() + " " + name + " " + tierName(v.tier()) + " " + v.kind() + " " + location + " "
                + ref.dimension() + " " + kindName(v.kind()))
                             .toLowerCase(Locale.ROOT);
        double distance = ref.dimension().equals(dimension()) ? Math.sqrt(ref.pos().distSqr(menu.getPos())) : -1;
        devices.put(ref, new Device(v, name, location, key, distance));
    }

    private String kindName(TargetKind k) { return tr("kind." + k.name().toLowerCase(Locale.ROOT)); }

    private void rebuild() {
        devices.clear();
        dimensions.clear();
        tiers.clear();
        kinds.clear();
        for (var target : state.scanResults()) add(TargetView.local(state.dimension(), target));
        for (var target : state.connections()) add(TargetView.local(state.dimension(), target));
        for (var target : state.remoteConnections()) add(TargetView.remote(target));
        for (Device row : devices.values()) {
            dimensions.merge(row.view().reference().dimension(), 1, Integer::sum);
            tiers.add(row.view().tier());
            kinds.add(row.view().kind());
        }
        tierFilter.retainAll(tiers);
        kindFilter.retainAll(kinds);
        dimFilter.retainAll(dimensions.keySet());
        list.selected.retainAll(devices.keySet());
        int first = list.first;
        filter();
        list.scroll(first, layout.rows());
        filterDimensions();
        hits.clear();
    }

    private void filter() {
        String q = search.getValue().strip().toLowerCase(Locale.ROOT);
        hits.clear();
        list.replace(BroadcasterDeviceList.filtered(
                devices, state.connectedTargets(), tab, q, tierFilter, kindFilter, dimFilter, reversed));
        selection();
    }

    private void selection() {
        connect.clear();
        disconnect.clear();
        for (var ref : list.selected) (state.isConnected(ref) ? disconnect : connect).add(ref);
    }

    private void filterDimensions() {
        dimFirst = 0;
        hits.clear();
        dimRows.clear();
        String q = dimSearch.getValue().strip().toLowerCase(Locale.ROOT);
        for (var dim : dimensions.keySet()) {
            if ((dimName(dim) + " " + dim).toLowerCase(Locale.ROOT).contains(q)) dimRows.add(dim);
        }
    }

    private void send(ServerAction action, List<TargetReference> targets) {
        if (targets.size() > WirelessEuNetwork.MAX_TARGETS) {
            fail(tr("limit", WirelessEuNetwork.MAX_TARGETS));
            return;
        }
        if (!WirelessEuNetwork.sendAction(menu.containerId, menu.getPos(), action, targets)) {
            fail(tr("packet_limit"));
            return;
        }
        if (action == CONNECT_SELECTED || action == DISCONNECT_SELECTED) {
            list.clear();
            selection();
        }
    }

    public void result(boolean rejected, String message) {
        if (rejected)
            fail(message);
        else {
            toast = message;
            toastUntil = Util.getMillis() + 2600;
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        // This slotless menu draws its own layers in one shared coordinate system.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        g = graphics;
        ui = new BroadcasterGuiRenderer(font, g);
        mx = layout.localX(mouseX);
        my = layout.localY(mouseY);
        hits.clear();
        tip = detail = null;
        g.pose().pushPose();
        g.pose().translate(layout.x(), layout.y(), 0);
        g.pose().scale((float) layout.scale(), (float) layout.scale(), 1);
        ui.panel();
        navigation();
        switch (page) {
            case 0 -> overview();
            case 1 -> devices(partial);
            case 2 -> statistics();
            case 4 -> settings();
        }
        if (dialog != Dialog.NONE) {
            hits.clear();
            tip = detail = null;
            g.fill(0, 0, 360, 302, 0x99000000);
            dialog(partial);
        } else if (toast != null && Util.getMillis() < toastUntil) {
            ui.box(58, 221, 244, 24, 0xFF101010, GREY);
            ui.center(toast, 180, 229, 232, GOOD);
        }
        if (detail == null) hovered = null;
        g.pose().popPose();
        if (tip != null)
            g.renderTooltip(font, font.split(Component.literal(tip), Math.min(285, width - 32)), mouseX, mouseY);
        g = null;
        ui = null;
    }

    private boolean over(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void button(int x, int y, int w, String label, boolean active, boolean enabled, Runnable run) {
        boolean hover = over(x, y, w, 17);
        ui.box(x, y, w, 17, active ? 0xFF383838 : 0xCE090909, !enabled ? RULE : hover || active ? WHITE : DIM);
        ui.center(label, x + w / 2, y + 5, w - 5, enabled ? WHITE : DIM);
        if (hover && font.width(label) > w - 5) tip = label;
        if (hover && !enabled && !state.canConfigure() && page == 1 && dialog == Dialog.NONE) tip = tr("only_owner");
        if (enabled) hits.add(new Hit(x, y, w, 17, run));
    }

    private void navigation() {
        int[] positions = {5, 70, 135, 225, 290};
        for (int i = 0; i < NAV.length; i++) {
            int x = positions[i], index = i;
            boolean active = page == i || (i == 3 && WirelessEuRangePreview.isEnabled(menu.getPos()));
            int color = active || over(x, 2, 61, 26) ? WHITE : GREY;
            ui.box(x, 2, 61, 26, active ? 0xF03F3F3F : 0xC0000000, color);
            ui.icon(i, x + 5, 8, color);
            ui.center(tr(NAV[i]), x + 39, 11, 39, color);
            hits.add(new Hit(x, 2, 61, 26, () -> page(index)));
        }
        String name = tr("terminal", tierName(state.tier()));
        if (page == 1 && state.canConfigure())
            ui.center(name, 180, 47, 250, WHITE);
        else {
            ui.icon(9, 12, 44, WHITE);
            ui.text(name, 30, 47, 118, WHITE);
            if (!state.canConfigure()) ui.text(tr("read_only"), 149, 47, 52, GREY);
            ui.right(dimName(dimension()) + "  /  " + menu.getPos().toShortString(), 346, 47, 143, GREY);
        }
        g.fill(14, 274, 346, 275, DIM);
        ui.icon(9, 12, 280, GREY);
        ui.text(page == 0 ? tr("connected") + "  " + state.connected() : tr("stored") + "  " + stored(), 30, 283, 171,
                WHITE);
        ui.right(tr("load") + "  " + formatAmperageLoad(state.connectedLoadEuPerTick(), state.voltage()), 345, 283, 142,
                WHITE);
        if (page != 0 && over(10, 276, 180, 22)) precise("stored", () -> formatEu(state.storedEu()) + " EU");
    }

    private String stored() { return formatCompactEu(state.storedEu()).replace("K", "k") + " EU"; }

    private static String compact(double n) {
        if (Math.abs(n) < 1000)
            return BigDecimal.valueOf(n).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return formatCompactEu(BigDecimal.valueOf(n).toBigInteger()).replace("K", "k");
    }

    private void precise(String key, Supplier<String> text) {
        detail = key;
        if (!key.equals(hovered)) {
            hovered = key;
            hoverSince = Util.getMillis();
            frozen = null;
        }
        if (Util.getMillis() - hoverSince >= 500) {
            if (frozen == null) frozen = text.get();
            tip = frozen;
        }
    }

    private void overview() {
        g.fill(12, 65, 348, 66, RULE);
        int net = rates[2].signum();
        int netColor = net > 0 ? GOOD : net < 0 ? BAD : GREY;
        for (int j = 0; j < 3; j++) {
            int x = 65 + j * 115, color = j == 0 ? IN : j == 1 ? OUT : netColor;
            ui.center(tr(POWER[j]) + (j == 2 && net != 0 ? net > 0 ? " +" : " −" : ""), x, 80, 104, color);
            ui.reading(labels[j], x, color);
            if (over(x - 52, 76, 104, 72)) {
                int column = j;
                precise(POWER[j],
                        ()
                                -> rates[column].stripTrailingZeros().toPlainString() + " EU/t"
                                + (column == 0 ? "  "
                                                        + formatInputEquivalent(
                                                                state.inputEuPerSecond().divide(BigInteger.valueOf(20)))
                                               : ""));
            }
        }
        ui.text(tr("stored"), 14, 165, 115, GREY);
        ui.right(stored(), 346, 165, 207, WHITE);
        if (over(14, 157, 332, 24)) precise("stored", () -> formatEu(state.storedEu()) + " EU");
        boolean draining = net < 0;
        String fill = formatDuration(state.fillTimeSeconds()), empty = formatDuration(state.depletionTimeSeconds());
        pair(13, 198, tr(draining ? "time_to_empty" : "time_to_full"), draining ? empty : fill);
        if (over(12, 190, 165, 22))
            precise("time", () -> tr("time_to_full") + ": " + fill + "\n" + tr("time_to_empty") + ": " + empty);
        pair(192, 198, tr("status"), tr(net > 0 ? "positive" : net < 0 ? "negative" : "balanced"));
        pair(13, 225, tr("scanned_label"), String.valueOf(state.scanned()));
        pair(192, 225, tr("available"), partialList() ? "—" : String.valueOf(devices.size() - state.connected()));
        pair(13, 252, tr("tier"), tierName(state.tier()));
        pair(192, 252, tr("permission"), tr(state.canConfigure() ? "placer" : "read_only"));
        for (int y : new int[] {215, 242}) {
            g.fill(13, y, 168, y + 1, RULE);
            g.fill(192, y, 347, y + 1, RULE);
        }
    }

    private void pair(int x, int y, String label, String value) {
        ui.text(label, x, y, 74, GREY);
        ui.right(value, x + 155, y, 80, WHITE);
    }

    private boolean partialList() {
        return state.scanned() > state.scanResults().size() || state.connected() > state.connectedTargets().size();
    }

    private void devices(float partial) {
        for (int i = 0; i < 3; i++) {
            int x = 15 + i * 63, index = i;
            int n = i == 0   ? devices.size()
                    : i == 1 ? devices.size() - state.connectedTargets().size()
                             : state.connectedTargets().size();
            String label = tr(TABS[i]) + " " + n;
            ui.text(label, x, 70, 61, tab == i ? WHITE : GREY);
            if (tab == i) g.fill(x, 82, x + Math.min(60, font.width(label)), 83, WHITE);
            if (over(x, 65, 61, 18)) tip = label;
            hits.add(new Hit(x, 65, 61, 18, () -> {
                tab = index;
                filter();
            }));
        }
        button(223, 65, 56, tr("filter"), !tierFilter.isEmpty() || !kindFilter.isEmpty() || !dimFilter.isEmpty(), true,
                () -> {
                    filterFirst = 0;
                    dialog = Dialog.FILTER;
                });
        button(286, 65, 58, tr("scan"), false, state.canConfigure(), () -> send(SCAN, List.of()));
        ui.box(15, 89, 237, 18, 0xDD050505, search.isFocused() ? WHITE : DIM);
        ui.icon(8, 17, 91, GREY);
        search.render(g, mx, my, partial);
        button(258, 89, 86, tr(reversed ? "far" : "near"), false, true, () -> {
            reversed = !reversed;
            filter();
        });
        int count = list.rows.size();
        int end = Math.min(count, list.first + layout.rows());
        if (count == 0) ui.center(tr(devices.isEmpty() && state.canConfigure() ? "empty" : "no_match"), 180, 170, 311, GREY);
        for (int i = list.first; i < end; i++) device(i);
        if (count > layout.rows()) {
            thumbHeight = Math.max(16, 140 * layout.rows() / count);
            thumbTop = 110 + (140 - thumbHeight) * list.first / (count - layout.rows());
            g.fill(342, 110, 344, 250, RULE);
            g.fill(341, thumbTop, 345, thumbTop + thumbHeight, over(338, 110, 11, 140) ? WHITE : GREY);
        }
        String summary =
                tr("selected", list.selected.size()) + (list.hidden > 0 ? " " + tr("hidden", list.hidden) : "");
        if (list.hidden > 0) {
            ui.text(tr("selected", list.selected.size()), 15, 253, 66, WHITE);
            ui.text(tr("hidden", list.hidden), 15, 264, 66, OUT);
        } else
            ui.text(summary, 15, 258, 66, WHITE);
        if (over(15, 253, 66, 17)) tip = summary;
        button(83, 253, 47, tr("select_all", count), false, count > 0 && state.canConfigure(), () -> {
            list.all();
            selection();
        });
        String position = (count == 0 ? "0" : (list.first + 1) + "–" + end) + "/" + count;
        ui.center(position, 166, 258, 68, GREY);
        if (partialList()) {
            ui.text("!", 4, 94, 10, OUT);

            if (over(3, 88, 249, 21)) tip = tr("truncated", state.scanned(), state.connected());
        }
        if (tab != 2)
            button(202, 253, tab == 0 ? 68 : 142, tr("link", connect.size()), false,
                    state.canConfigure() && !connect.isEmpty(), () -> send(CONNECT_SELECTED, connect));
        if (tab != 1)
            button(tab == 0 ? 276 : 202, 253, tab == 0 ? 68 : 142, tr("unlink", disconnect.size()), false,
                    state.canConfigure() && !disconnect.isEmpty(), this::confirmDisconnect);
    }

    private void confirmDisconnect() {
        if (disconnect.size() == 1) {
            send(DISCONNECT_SELECTED, disconnect);
            return;
        }
        pending = List.copyOf(disconnect);
        hiddenDisconnect = pending.size();
        for (var ref : list.rows)
            if (list.selected.contains(ref) && state.isConnected(ref)) hiddenDisconnect--;
        dialog = Dialog.DISCONNECT;
    }

    private void device(int index) {
        TargetReference ref = list.rows.get(index);
        Device row = devices.get(ref);
        TargetView v = row.view();
        int h = layout.rowHeight(), y = 110 + (index - list.first) * h, cy = y + h / 2;
        boolean connected = state.isConnected(ref);
        if (list.selected.contains(ref)) {
            g.fill(15, y, 337, y + h - 1, 0xEF24464A);
            g.fill(15, y, 17, y + h - 1, IN);
        } else if (over(15, y, 322, h))
            g.fill(15, y, 337, y + h - 1, 0xFF373737);
        g.fill(15, y + h - 1, 337, y + h, RULE);
        ui.icon(connected ? 6 : 7, 20, cy - 7, connected ? GOOD : GREY);
        ui.text(row.name(), 40, cy - 10, 178, WHITE);
        ui.text(row.location(), 40, cy + 2, 178, GREY);
        String rating = tierName(v.tier()) + "  " + v.amperage() + "A";
        ui.right(rating, 263, cy - 4, 43, WHITE);
        ui.right(row.distance() < 0 ? tr("remote") : Math.round(row.distance()) + " m", 308, cy - 4, 43, GREY);
        ui.icon(5, 316, cy - 7, over(311, y, 26, h) ? WHITE : GREY);
        if (over(15, y, 295, h))
            precise("row" + index,
                    ()
                            -> row.name() + "  " + rating + "\n" + row.location() + "\n" + ref.dimension() + "  "
                            + kindName(v.kind()));
        if (over(311, y, 26, h)) tip = tr("locate");
        hits.add(new Hit(311, y, 26, h, () -> send(LOCATE_TARGET, List.of(ref))));
        if (state.canConfigure())
            hits.add(new Hit(15, y, 296, h, () -> {
                list.select(index, hasControlDown(), hasShiftDown());
                selection();
            }));
    }

    private void statistics() {
        int n = series.size();
        double max = 1;
        for (int j = 0; j < 2; j++) {
            boolean visible = j == 0 ? showInput : showOutput;
            int x = 16 + 116 * j, col = visible ? (j == 0 ? IN : OUT) : DIM;
            if (visible && n > 0) max = Math.max(max, series.peak(j));
            g.fill(x, 78, x + 10, 80, col);
            ui.text(tr(POWER[j]) + "  " + (n == 0 ? "—" : compact(series.value(n - 1, j)) + " EU/t"), x + 14, 75, 98,
                    col);
            boolean input = j == 0;
            hits.add(new Hit(x, 69, 111, 20, () -> {
                if (input && showOutput) showInput = !showInput;
                if (!input && showInput) showOutput = !showOutput;
            }));
        }
        ui.right(tr("hud_window", 5), 344, 75, 90, GREY);
        double step = Math.pow(10, Math.floor(Math.log10(max / 4)));
        max = Math.ceil(max / (4 * step)) * step * 4;
        for (int j = 0; j <= 4; j++) {
            int y = 178 - j * 21;
            g.fill(46, y, 343, y + 1, RULE);
            ui.right(compact(max * j / 4), 42, y - 4, 40, GREY);
        }
        for (int j = 0; j <= 5; j++) {
            int x = 46 + j * 59;
            g.fill(x, 94, x + 1, 179, RULE);
            ui.center(j == 5 ? tr("now") : "−" + (5 - j) + "m", x, 185, 36, GREY);
        }
        if (n == 0) ui.center(tr("no_data"), 194, 130, 220, WHITE);
        final double ceiling = max;
        g.drawManaged(() -> drawLines(n, ceiling));
        table(n);
    }

    private void drawLines(int n, double max) {
        for (int col = 0; col < 2; col++) {
            if (col == 0 ? !showInput : !showOutput) continue;
            int lastX = 0, lastY = 0;
            for (int i = 0; i < n; i++) {
                int x = 341 - (int) ((series.last() - series.tick(i)) * 295 / 6000);
                int y = 178 - (int) Math.round(84 * series.value(i, col) / max);
                int color = col == 0 ? IN : OUT;
                if (i > 0 && series.continuous(i)) {
                    int steps = Math.max(1, x - lastX);
                    for (int a = 1; a <= steps; a++) {
                        int y0 = lastY + (y - lastY) * (a - 1) / steps, y1 = lastY + (y - lastY) * a / steps;
                        g.fill(lastX + a - 1, Math.min(y0, y1), lastX + a, Math.max(y0, y1) + 1, color);
                    }
                } else
                    g.fill(x, y, x + 1, y + 1, color);
                lastX = x;
                lastY = y;
            }
        }
    }

    private void table(int n) {
        ui.text("EU/t", 16, 205, 65, GREY);
        g.fill(16, 217, 344, 218, RULE);
        for (int j = 0; j < 3; j++) {
            int x = 147 + 98 * j;
            ui.right(tr(POWER[j]), x, 205, 82, j == 0 ? IN : j == 1 ? OUT : GOOD);
            ui.text(tr(METRICS[j]), 16, 222 + j * 17, 61, GREY);
            if (n > 0) {
                ui.right(compact(series.value(n - 1, j)), x, 222, 82, WHITE);
                ui.right(compact(series.mean(j)), x, 239, 82, WHITE);
                ui.right(compact(series.peak(j)), x, 256, 82, WHITE);
            }
        }
    }

    private void settings() {
        g.fill(15, 65, 345, 66, RULE);
        ui.text(tr("management"), 16, 79, 260, WHITE);
        ui.text(tr("permission"), 16, 101, 130, GREY);
        ui.right(tr(state.canConfigure() ? "placer" : "read_only"), 343, 101, 155, GOOD);
        boolean enabled = state.canConfigure() && !state.higherBroadcasters().isEmpty();
        ui.text(tr("migrate"), 16, 126, 174, enabled ? WHITE : DIM);
        ui.right(tr(!state.canConfigure()  ? "only_owner"
                                 : enabled ? "choose"
                                           : "no_higher"),
                344, 126, 151, enabled ? WHITE : DIM);
        if (enabled) hits.add(new Hit(16, 118, 328, 26, () -> dialog = Dialog.MIGRATE));
        g.fill(15, 151, 345, 152, RULE);
        ui.text(tr("interface"), 16, 167, 150, WHITE);
        ui.right(tr("local"), 344, 167, 143, GREY);
        int scale = WirelessEuClientConfig.TERMINAL_SCALE.get();
        ui.text(tr("scale"), 16, 192, 200, WHITE);
        button(245, 188, 22, "−", false, scale > 75, () -> scale(scale - 5));
        ui.center(scale + "%", 294, 193, 47, WHITE);
        button(321, 188, 22, "+", false, scale < 150, () -> scale(scale + 5));
        ui.text(tr("limits"), 16, 219, 208, GREY);
        button(232, 214, 111, tr("reset_scale"), false, true, () -> scale(100));
        ui.text(tr("independent"), 16, 248, 328, GREY);
    }

    private void modal(String key, int h, boolean close) {
        int y = 165 - h / 2;
        ui.box(31, y, 298, h, 0xFC090909, GREY);
        ui.text(tr(key), 44, y + 12, 245, WHITE);
        g.fill(44, y + 29, 316, y + 30, RULE);
        if (close)
            button(297, y + 7, 19, "×", false, true, () -> {
                if (dialog == Dialog.FILTER) filter();
                dialog = Dialog.NONE;
            });
    }

    private void dialog(float partial) {
        switch (dialog) {
            case FILTER, DIMENSIONS -> filters(partial);
            case MIGRATE -> {
                modal("migration_targets", 226, true);
                for (int i = 0; i < Math.min(5, state.higherBroadcasters().size()); i++) {
                    var item = state.higherBroadcasters().get(i);
                    int y = 86 + 36 * i;
                    if (over(42, y, 273, 35)) g.fill(42, y, 315, y + 35, 0xFF303030);
                    ui.text(tr("terminal", tierName(item.tier())), 48, y + 5, 192, WHITE);
                    ui.text(dimName(dimension()) + "  " + item.pos().toShortString(), 48, y + 19, 204, GREY);
                    ui.right(Math.round(Math.sqrt(item.distanceSquared())) + " m   >", 310, y + 12, 55, WHITE);
                    hits.add(new Hit(42, y, 273, 35, () -> {
                        destination = item;
                        dialog = Dialog.CONFIRM;
                    }));
                }
            }
            case CONFIRM -> {
                modal("migration_confirm", 149, true);
                var ref = new TargetReference(dimension(), destination.pos());
                ui.center(tr("terminal", tierName(state.tier())) + " → " + tr("terminal", tierName(destination.tier())),
                        180, 133, 265, WHITE);
                button(46, 155, 268, tr("locate") + "   " + destination.pos().toShortString(), false, true,
                        () -> send(LOCATE_BROADCASTER, List.of(ref)));
                button(46, 207, 82, tr("back"), false, true, () -> dialog = Dialog.MIGRATE);
                button(207, 207, 107, tr("confirm_migrate"), false, state.canConfigure(), () -> {
                    dialog = Dialog.NONE;
                    send(MIGRATE_TO_HIGHER, List.of(ref));
                });
            }
            case DISCONNECT -> {
                modal("confirm_unlink", 132, true);
                ui.text(tr("will_stop", pending.size()), 47, 145, 268, BAD);
                ui.text(tr("outside", hiddenDisconnect), 47, 168, 268, GREY);
                button(47, 198, 78, tr("cancel"), false, true, () -> dialog = Dialog.NONE);
                button(204, 198, 109, tr("unlink", pending.size()), false, state.canConfigure(), () -> {
                    dialog = Dialog.NONE;
                    send(DISCONNECT_SELECTED, pending);
                });
            }
            case ERROR -> {
                modal("rejected", 132, false);
                g.drawWordWrap(font, Component.literal(error), 47, 145, 265, WHITE);
                button(137, 199, 86, tr("ok"), false, true, () -> dialog = Dialog.NONE);
            }
        }
    }

    private static <T> void toggle(Set<T> set, T item) {
        if (!set.add(item)) set.remove(item);
    }

    private void filters(float partial) {
        modal("filter", 238, true);
        int line = 0, x = 116;
        ui.text(tr("tier"), 43, 87, 70, GREY);
        for (int t : tiers) {
            if (x + 36 > 317) {
                line++;
                x = 116;
            }
            if (line >= filterFirst && line < filterFirst + 3) {
                button(x, 82 + (line - filterFirst) * 20, 36, tierName(t), tierFilter.contains(t), true,
                        () -> toggle(tierFilter, t));
            }
            x += 40;
        }
        filterHeight = Math.max(0, line - 2);
        filterFirst = Math.min(filterFirst, filterHeight);
        if (filterHeight > 0) {
            ui.text((filterFirst + 1) + "–" + (filterFirst + 3) + " / " + (line + 1), 43, 104, 68, GREY);
            button(43, 122, 28, "↑", false, filterFirst > 0, () -> filterFirst--);
            button(77, 122, 28, "↓", false, filterFirst < filterHeight, () -> filterFirst++);
        }
        ui.text(tr("kind"), 43, 152, 70, GREY);
        x = 116;
        for (TargetKind kind : kinds) {
            button(x, 147, 64, kindName(kind), kindFilter.contains(kind), true, () -> toggle(kindFilter, kind));
            x += 68;
        }
        ui.text(tr("dimension"), 43, 195, 70, GREY);
        int totalWidth = 0;
        for (var dim : dimensions.keySet()) {
            totalWidth += Math.max(48, font.width(dimName(dim)) + 18) + 4;
            if (totalWidth > 204) break;
        }
        if (dimensions.isEmpty())
            ui.text("—", 116, 195, 90, GREY);
        else if (totalWidth <= 204) {
            x = 116;
            for (var dim : dimensions.keySet()) {
                int w = Math.max(48, font.width(dimName(dim)) + 18);
                button(x, 190, w, dimName(dim), dimFilter.contains(dim), true, () -> toggle(dimFilter, dim));
                if (over(x, 190, w, 17)) tip = dimName(dim) + "\n" + dim;
                x += w + 4;
            }
        } else {
            String label = dimFilter.isEmpty() ? tr("all_dim") : tr("dim_count", dimFilter.size());
            if (!dimFilter.isEmpty()) {
                String names = dimFilter.stream()
                                       .limit(2)
                                       .map(WirelessBroadcasterScreen::dimName)
                                       .collect(java.util.stream.Collectors.joining(", "));
                if (dimFilter.size() <= 2)
                    label = names;
                else if (font.width(names + "  " + label) < 176)
                    label = names + "  " + label;
            }
            button(116, 190, 200, label + "  ▾", dialog == Dialog.DIMENSIONS, true, () -> {
                dialog = Dialog.DIMENSIONS;
                dimSearch.setValue("");
                dimSearch.setFocused(true);
            });
        }
        ui.text(tr("filter_hint"), 43, 222, 272, GREY);
        button(43, 251, 63, tr("reset"), false, true, () -> {
            tierFilter.clear();
            kindFilter.clear();
            dimFilter.clear();
            filter();
        });
        button(251, 251, 64, tr("done"), true, true, () -> {
            dialog = Dialog.NONE;
            filter();
        });
        if (dialog != Dialog.DIMENSIONS) return;
        tip = null;
        hits.clear();
        hits.add(new Hit(0, 0, 360, 302, () -> dialog = Dialog.FILTER));
        hits.add(new Hit(97, 48, 223, 141, () -> {}));
        ui.box(97, 48, 223, 141, 0xFF101010, GREY);
        ui.box(104, 58, 209, 18, 0xFF060606, DIM);
        dimSearch.render(g, mx, my, partial);
        for (int i = dimFirst; i < Math.min(dimFirst + 5, dimRows.size()); i++) {
            int y = 79 + (i - dimFirst) * 16;
            ResourceLocation dim = dimRows.get(i);
            if (over(104, y, 198, 16)) {
                g.fill(104, y, 302, y + 16, 0xFF383838);
                tip = dimName(dim) + "\n" + dim;
            }
            if (dimFilter.contains(dim)) ui.text("✓", 106, y + 4, 12, WHITE);
            ui.text(dimName(dim), 119, y + 4, 147, WHITE);
            ui.right(dimensions.get(dim).toString(), 300, y + 4, 32, GREY);
            hits.add(new Hit(104, y, 198, 16, () -> toggle(dimFilter, dim)));
        }
        if (dimRows.size() > 5) {
            int h = Math.max(10, 400 / dimRows.size()), y = 79 + dimFirst * (80 - h) / (dimRows.size() - 5);
            g.fill(307, 79, 309, 159, RULE);
            g.fill(306, y, 310, y + h, GREY);
            hits.add(new Hit(302, 79, 13, 80, () -> scrollDimensions((my - 79) * (dimRows.size() - 5) / 79)));
        }
        ui.text(dimRows.size() + "  /  " + tr("selected", dimFilter.size()), 105, 169, 117, GREY);
        button(227, 164, 85, tr("clear"), false, true, dimFilter::clear);
    }

    private EditBox editing() {
        if (dialog == Dialog.DIMENSIONS) return dimSearch;
        return page == 1 && dialog == Dialog.NONE ? search : null;
    }

    private void scrollDimensions(int n) { dimFirst = Math.max(0, Math.min(dimRows.size() - 5, n)); }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        mx = layout.localX(x);
        my = layout.localY(y);
        EditBox edit = editing();
        if (edit != null) {
            boolean focus = edit == search ? over(15, 89, 237, 18) : over(104, 58, 209, 18);
            edit.setFocused(focus);
            if (focus) {
                edit.mouseClicked(mx, my, button);
                return true;
            }
        }
        if (button != 0) return true;
        if (page == 1 && dialog == Dialog.NONE && list.rows.size() > layout.rows() && over(338, 110, 11, 140)) {
            drag = over(338, thumbTop, 11, thumbHeight) ? my - thumbTop : thumbHeight / 2;
            dragTo(my);
            return true;
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!hit.contains(mx, my)) continue;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            hit.action.run();
            hits.clear();
            return true;
        }
        if (dialog == Dialog.NONE && page == 1 && over(15, 110, 322, 140)) {
            list.clear();
            selection();
        }
        return true;
    }

    private void dragTo(int y) {
        int index =
                (int) Math.round((y - 110 - drag) * (list.rows.size() - layout.rows()) / (double) (140 - thumbHeight));
        list.scroll(index, layout.rows());
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (drag >= 0) dragTo(layout.localY(y));
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        drag = -1;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        int step = delta > 0 ? -1 : 1;
        if (dialog == Dialog.DIMENSIONS)
            scrollDimensions(dimFirst + step);
        else if (dialog == Dialog.FILTER)
            filterFirst = Math.max(0, Math.min(filterHeight, filterFirst + step));
        else if (dialog == Dialog.NONE && page == 1 && layout.localX(x) >= 15 && layout.localX(x) < 350
                && layout.localY(y) >= 110 && layout.localY(y) < 250) {
            list.scroll(list.first + step * (hasShiftDown() ? layout.rows() : 3), layout.rows());
        }
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        EditBox field = editing();
        return field != null && field.isFocused() && field.charTyped(ch, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && dialog != Dialog.NONE) {
            if (dialog == Dialog.DIMENSIONS)
                dialog = Dialog.FILTER;
            else {
                if (dialog == Dialog.FILTER) filter();
                dialog = Dialog.NONE;
            }
            hits.clear();
            return true;
        }
        EditBox field = editing();
        if (field != null && field.isFocused() && key != GLFW.GLFW_KEY_ESCAPE) {
            field.keyPressed(key, scan, mods);
            return true;
        }
        if (dialog != Dialog.NONE) return true;
        if (page == 1) {
            switch (key) {
                case GLFW.GLFW_KEY_A -> {
                    if (!hasControlDown()) return super.keyPressed(key, scan, mods);
                    if (state.canConfigure()) {
                        list.all();
                        selection();
                    }
                }
                case GLFW.GLFW_KEY_HOME -> list.scroll(0, layout.rows());
                case GLFW.GLFW_KEY_END -> list.scroll(list.rows.size(), layout.rows());
                case GLFW.GLFW_KEY_PAGE_UP -> list.scroll(list.first - layout.rows(), layout.rows());
                case GLFW.GLFW_KEY_PAGE_DOWN -> list.scroll(list.first + layout.rows(), layout.rows());
                default -> {
                    return super.keyPressed(key, scan, mods);
                }
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
