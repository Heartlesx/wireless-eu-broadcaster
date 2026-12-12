package com.wirelesseu.client;

import com.wirelesseu.WirelessEuMod;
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
    private static int backgroundOpacity = 65;
    private static int scale = 100;
    private static int hudX = -1;
    private static int hudY = -1;

    private WirelessEuClientConfig() {
    }

    public static void load(File configDirectory) {
        config = new Configuration(new File(configDirectory, "wireless_eu-client.cfg"));
        readSettings();
        if (config.hasChanged()) {
            config.save();
        }
    }

    static boolean reload() {
        try {
            config.load();
            readSettings();
            return true;
        } catch (RuntimeException e) {
            WirelessEuMod.LOGGER.warn("Cannot reload HUD settings; skipping position save", e);
            return false;
        }
    }

    static int terminalScale = 100;

    static void setTerminalScale(int value) {
        if (!reload()) return;
        terminalScale = Math.max(75, Math.min(150, value));
        config.get("broadcaster", "scale", 100).set(terminalScale);
        config.save();
    }

    private static void readSettings() {
        terminalScale = config.getInt("scale", "broadcaster", 100, 75, 150, "Terminal scale in percent.");
        config.addCustomCategoryComment(CATEGORY_HUD, "Power chart HUD shown by /wireless_eu ui open.");
        windowMinutes = config.getInt("windowMinutes", CATEGORY_HUD, 5, 1, 5,
                "Minutes of history plotted by the HUD panel.");
        backgroundOpacity = config.getInt("backgroundOpacity", CATEGORY_HUD, 65, 10, 100,
                "Panel background opacity in percent. Text and curves stay opaque.");
        scale = config.getInt("scale", CATEGORY_HUD, 100, 75, 150,
                "HUD size in percent of the normal GUI size.");
        hudX = config.getInt("x", CATEGORY_HUD, -1, -1, 100000,
                "Panel X in GUI units; -1 places it against the right edge.");
        hudY = config.getInt("y", CATEGORY_HUD, -1, -1, 100000,
                "Panel Y in GUI units; -1 places it at 45% of the screen height.");
    }

    public static int windowMinutes() {
        return windowMinutes;
    }

    public static int backgroundOpacity() {
        return backgroundOpacity;
    }

    public static int scale() {
        return scale;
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
