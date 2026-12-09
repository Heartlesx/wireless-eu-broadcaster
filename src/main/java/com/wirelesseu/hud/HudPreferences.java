package com.wirelesseu.hud;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Per-save record of which players keep the power HUD open across sessions. */
public final class HudPreferences extends WorldSavedData {
    private static final String DATA_NAME = "wireless_eu_hud";
    private static final String KEY_ENABLED = "Enabled";

    private final Set<UUID> enabled = new HashSet<>();

    /** Used when the store has no file yet and the caller creates the instance itself. */
    public HudPreferences() {
        this(DATA_NAME);
    }

    /**
     * {@code MapStorage.getOrLoadData} instantiates an existing file through
     * {@code clazz.getConstructor(String.class)} only - there is no no-arg fallback. Without this constructor the
     * reload throws internally, returns null, and the caller's fresh instance would overwrite the saved intent.
     */
    public HudPreferences(String name) {
        super(name);
    }

    public static HudPreferences get(EntityPlayerMP player) {
        MapStorage storage = player.world.getMapStorage();
        WorldSavedData data = storage.getOrLoadData(HudPreferences.class, DATA_NAME);
        if (!(data instanceof HudPreferences)) {
            data = new HudPreferences();
            storage.setData(DATA_NAME, data);
        }
        return (HudPreferences) data;
    }

    public boolean isEnabled(UUID player) {
        return enabled.contains(player);
    }

    public void setEnabled(UUID player, boolean value) {
        boolean changed = value ? enabled.add(player) : enabled.remove(player);
        if (changed) {
            markDirty();
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        enabled.clear();
        NBTTagList list = tag.getTagList(KEY_ENABLED, 8);
        for (int index = 0; index < list.tagCount(); index++) {
            try {
                enabled.add(UUID.fromString(list.getStringTagAt(index)));
            } catch (IllegalArgumentException ignored) {
                // Corrupt entry: drop it rather than fail the whole file.
            }
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (UUID uuid : enabled) {
            list.appendTag(new NBTTagString(uuid.toString()));
        }
        tag.setTag(KEY_ENABLED, list);
        return tag;
    }
}
