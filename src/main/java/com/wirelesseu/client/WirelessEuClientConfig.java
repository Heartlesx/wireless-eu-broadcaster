package com.wirelesseu.client;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import java.io.File;

/**
 * Client-only HUD settings. Kept in its own file so a server owner never edits the client keys by accident, which
 * mirrors how the 1.20.1 build separates {@code wireless_eu-client.toml} from the server config.
 */
public final class WirelessEuClientConfig {
    private static final String CATEGORY_HUD = "hud";

    private static Configuration config;
    private static int windowMinutes = 5;
    private static int hudX = -1;
    private static int hudY = -1;

    private WirelessEuClientConfig() {
    }

    public static void load(File configDirectory) {
        config = new Configuration(new File(configDirectory, "wireless_eu-client.cfg"));
        config.load();
        config.addCustomCategoryComment(CATEGORY_HUD, "Power chart HUD shown by /wireless_eu ui open.");
        windowMinutes = config.getInt("windowMinutes", CATEGORY_HUD, 5, 1, 5,
                "Minutes of history plotted by the HUD panel.");
        hudX = config.getInt("x", CATEGORY_HUD, -1, -1, 100000,
                "Panel X in GUI units; -1 places it against the right edge.");
        hudY = config.getInt("y", CATEGORY_HUD, -1, -1, 100000,
                "Panel Y in GUI units; -1 places it at 45% of the screen height.");
        if (config.hasChanged()) {
            config.save();
        }
    }

    public static int windowMinutes() {
        return windowMinutes;
    }

    public static int hudX() {
        return hudX;
    }

    public static int hudY() {
        return hudY;
    }

    public static void setHudPosition(int x, int y) {
        hudX = x;
        hudY = y;
        if (config == null) {
            return;
        }
        Property xProperty = config.get(CATEGORY_HUD, "x", -1);
        Property yProperty = config.get(CATEGORY_HUD, "y", -1);
        xProperty.set(x);
        yProperty.set(y);
        config.save();
    }
}
