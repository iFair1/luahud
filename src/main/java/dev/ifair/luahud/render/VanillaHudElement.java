package dev.ifair.luahud.render;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The Lua-facing IDs are shared across all supported Minecraft versions. */
public enum VanillaHudElement {
    HOTBAR,
    STATUS_EFFECTS,
    HEALTH_BAR,
    FOOD_BAR,
    ARMOR_BAR,
    AIR_BAR,
    MOUNT_HEALTH,
    EXPERIENCE_BAR,
    EXPERIENCE_LEVEL,
    SCOREBOARD,
    CROSSHAIR,
    BOSS_BAR,
    ATTACK_INDICATOR;

    private static final List<String> IDS = Arrays.stream(values()).map(VanillaHudElement::id).toList();

    private final String id = name().toLowerCase(Locale.ROOT);

    public String id() {
        return id;
    }

    public static List<String> ids() {
        return IDS;
    }

    public static VanillaHudElement byId(String id) {
        for (VanillaHudElement element : values()) {
            if (element.id.equals(id)) return element;
        }
        throw new IllegalArgumentException("Unknown vanilla HUD element: " + id);
    }
}
