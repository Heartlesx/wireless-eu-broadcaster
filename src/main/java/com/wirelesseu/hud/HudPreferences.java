package com.wirelesseu.hud;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Per-save record of which players keep the power HUD open across sessions. */
public final class HudPreferences extends SavedData {
    private static final String DATA_NAME = "wireless_eu_hud";
    private static final String KEY_ENABLED = "Enabled";

    private final Set<UUID> enabled = new HashSet<>();

    public static HudPreferences get(ServerPlayer player) {
        return player.getServer().overworld().getDataStorage()
                .computeIfAbsent(HudPreferences::load, HudPreferences::new, DATA_NAME);
    }

    public boolean isEnabled(UUID player) {
        return enabled.contains(player);
    }

    public void setEnabled(UUID player, boolean value) {
        boolean changed = value ? enabled.add(player) : enabled.remove(player);
        if (changed) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (UUID uuid : enabled) {
            list.add(StringTag.valueOf(uuid.toString()));
        }
        tag.put(KEY_ENABLED, list);
        return tag;
    }

    private static HudPreferences load(CompoundTag tag) {
        HudPreferences data = new HudPreferences();
        for (Tag element : tag.getList(KEY_ENABLED, Tag.TAG_STRING)) {
            try {
                data.enabled.add(UUID.fromString(element.getAsString()));
            } catch (IllegalArgumentException ignored) {
                // Corrupt entry: drop it rather than fail the whole file.
            }
        }
        return data;
    }
}
