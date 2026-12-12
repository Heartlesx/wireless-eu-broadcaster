package com.wirelesseu.client;

import com.wirelesseu.WirelessEuMod;
import com.electronwill.nightconfig.core.file.FileConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;

/** Independent terminal and HUD display preferences. */
public final class WirelessEuClientConfig {
    public static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.IntValue TERMINAL_SCALE;
    private static final ForgeConfigSpec.IntValue HUD_WINDOW_MINUTES;
    private static final ForgeConfigSpec.IntValue HUD_BACKGROUND_OPACITY;
    private static final ForgeConfigSpec.IntValue HUD_SCALE;
    private static final ForgeConfigSpec.IntValue HUD_X;
    private static final ForgeConfigSpec.IntValue HUD_Y;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("hud");
        HUD_WINDOW_MINUTES = builder
                .comment("How many minutes of broadcaster history the HUD draws (1-5).")
                .defineInRange("windowMinutes", 5, 1, 5);
        HUD_BACKGROUND_OPACITY = builder.comment("Panel background opacity in percent. Text and curves stay opaque.")
                .defineInRange("backgroundOpacity", 65, 10, 100);
        HUD_SCALE = builder.comment("HUD size in percent of the normal GUI size.")
                .defineInRange("scale", 100, 75, 150);
        HUD_X = builder
                .comment("Panel x position in GUI units. -1 places it automatically on the right.")
                .defineInRange("x", -1, -1, 100000);
        HUD_Y = builder
                .comment("Panel y position in GUI units. -1 places it automatically.")
                .defineInRange("y", -1, -1, 100000);
        builder.pop();
        builder.push("broadcaster");
        TERMINAL_SCALE = builder.defineInRange("scale", 100, 75, 150);
        builder.pop();
        SPEC = builder.build();
    }

    private WirelessEuClientConfig() {
    }

    // Reuse Forge's watched file; don't register a second file watcher.
    static boolean reload(ModConfig config) {
        if (config == null || !(config.getConfigData() instanceof FileConfig file)) {
            return false;
        }
        try {
            file.load();
            SPEC.afterReload();
            return true;
        } catch (RuntimeException e) {
            WirelessEuMod.LOGGER.warn("Cannot reload HUD settings; skipping position save", e);
            return false;
        }
    }

    public static int windowMinutes() {
        return HUD_WINDOW_MINUTES.get();
    }

    public static int backgroundOpacity() {
        return HUD_BACKGROUND_OPACITY.get();
    }

    public static int scale() {
        return HUD_SCALE.get();
    }

    public static int hudX() {
        return HUD_X.get();
    }

    public static int hudY() {
        return HUD_Y.get();
    }

    public static void setHudPosition(int x, int y) {
        HUD_X.set(x);
        HUD_Y.set(y);
    }
}
