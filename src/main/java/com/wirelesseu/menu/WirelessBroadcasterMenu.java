package com.wirelesseu.menu;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.wirelesseu.machine.WirelessEuBroadcasterMachine;
import com.wirelesseu.machine.WirelessTarget;
import com.wirelesseu.machine.WirelessRemoteTarget;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public final class WirelessBroadcasterMenu extends AbstractContainerMenu {
    // Keep the last device snapshot only for the lifetime of this menu.
    private List<WirelessTarget> scanned;
    private List<WirelessTarget> local;
    private List<WirelessRemoteTarget> remote;

    public boolean updateTargets(List<WirelessTarget> scanned, List<WirelessTarget> local,
                                 List<WirelessRemoteTarget> remote) {
        if (scanned.equals(this.scanned) && local.equals(this.local) && remote.equals(this.remote)) return false;
        this.scanned = scanned;
        this.local = local;
        this.remote = remote;
        return true;
    }

    private final BlockPos pos;
    private final WirelessEuBroadcasterMachine machine;

    public WirelessBroadcasterMenu(int containerId, Inventory inventory, FriendlyByteBuf buffer) {
        this(containerId, inventory, buffer.readBlockPos());
    }

    public WirelessBroadcasterMenu(int containerId, Inventory inventory, WirelessEuBroadcasterMachine machine) {
        this(containerId, inventory, machine.getPos());
    }

    private WirelessBroadcasterMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(WirelessMenuRegistry.BROADCASTER.get(), containerId);
        this.pos = pos;
        MetaMachine metaMachine = MetaMachine.getMachine(inventory.player.level(), pos);
        this.machine = metaMachine instanceof WirelessEuBroadcasterMachine broadcaster ? broadcaster : null;
    }

    public BlockPos getPos() {
        return pos;
    }

    public WirelessEuBroadcasterMachine getMachine() {
        return machine;
    }

    @Override
    public boolean stillValid(Player player) {
        return machine != null && !machine.isInValid()
                && player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64D;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
