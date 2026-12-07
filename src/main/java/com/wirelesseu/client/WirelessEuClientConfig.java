package com.wirelesseu.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client-only HUD settings: the visible time window plus the dragged panel position. */
public final class WirelessEuClientConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue HUD_WINDOW_MINUTES;
    private static final ForgeConfigSpec.IntValue HUD_X;
    private static final ForgeConfigSpec.IntValue HUD_Y;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("hud");
        HUD_WINDOW_MINUTES = builder
                .comment("How many minutes of broadcaster history the HUD draws (1-5).")
                .defineInRange("windowMinutes", 5, 1, 5);
        HUD_X = builder
                .comment("Panel x position in GUI units. -1 places it automatically on the right.")
                .defineInRange("x", -1, -1, 100000);
        HUD_Y = builder
                .comment("Panel y position in GUI units. -1 places it automatically.")
                .defineInRange("y", -1, -1, 100000);
        builder.pop();
        SPEC = builder.build();
    }

    private WirelessEuClientConfig() {
    }

    public static int windowMinutes() {
        return HUD_WINDOW_MINUTES.get();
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
