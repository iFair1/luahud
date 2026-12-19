package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaType;

public final class ColorType {
    public static final LuaType<Object> COLOR = LuaType.alias("Color", LuaType.union(LuaType.string(), LuaType.integer(), LuaType.literal("transparent")),
            "Packed ARGB integer (0xAARRGGBB) or a 6-digit RGB / 8-digit ARGB hex string with an optional #. "
                    + "Use 'transparent' for a fully transparent color. Six-digit strings are opaque. Integer alpha is always read from the top byte.");

    private ColorType() {}

    public static int fromChannels(int r, int g, int b, int a) {
        return channel("a", a) << 24 | channel("r", r) << 16 | channel("g", g) << 8 | channel("b", b);
    }

    public static int fromRgb(int rgb) {
        return rgb | 0xFF000000;
    }

    public static int toArgb(Object value) {
        if (value instanceof Number number) return number.intValue();
        String hex = (String) value;
        if (hex.equals("transparent")) return 0;
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (!hex.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}")) {
            throw new IllegalArgumentException("Expected 'transparent', RGB (#RRGGBB), or ARGB (#AARRGGBB) color");
        }
        int packed = (int) Long.parseLong(hex, 16);
        return hex.length() == 6 ? fromRgb(packed) : packed;
    }

    private static int channel(String name, int value) {
        if (value < 0 || value > 255) throw new IllegalArgumentException("Color channel '" + name + "' must be between 0 and 255");
        return value;
    }
}
