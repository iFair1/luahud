package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.ColorType;

import static dev.ifair.luahud.api.models.ColorType.COLOR;

public final class ColorModule {
    private ColorModule() {}

    public static void register(LuaApiRegistrar api) {
        api.root().namespace("color", color -> {
            var rgb = color.function("rgb", COLOR, "Pack byte channels into an ARGB integer; omitted alpha is 255.");
            var r = rgb.parameter("r", LuaType.integer(), "Red channel (0 to 255)");
            var g = rgb.parameter("g", LuaType.integer(), "Green channel (0 to 255)");
            var b = rgb.parameter("b", LuaType.integer(), "Blue channel (0 to 255)");
            var a = rgb.optionalParameter("a", LuaType.integer(), "Alpha channel (0 to 255); defaults to 255");
            rgb.call(args -> ColorType.fromChannels(args.get(r), args.get(g), args.get(b), args.get(a) == null ? 255 : args.get(a)));

            var from = color.function("from", COLOR, "Convert a Color to a packed ARGB integer.");
            var value = from.parameter("value", COLOR, "Color to convert");
            from.call(args -> ColorType.toArgb(args.get(value)));

            var fromRgb = color.function("fromRgb", COLOR, "Create an opaque Color from a packed RGB integer; upper bits are ignored.");
            var packed = fromRgb.parameter("value", LuaType.integer(), "Packed RGB integer (0xRRGGBB)");
            fromRgb.call(args -> ColorType.fromRgb(args.get(packed)));
        });
    }
}
