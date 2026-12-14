package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.models.ColorType;
import dev.ifair.luahud.render.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.ifair.luahud.api.models.ColorType.COLOR;

/** Canvas-only primitives and resource-backed image options. */
final class CanvasModule {
    private static final Map<Identifier, ImageSize> IMAGE_SIZES = new LinkedHashMap<>();
    private record ImageSize(int width, int height) {}
    private CanvasModule() {}

    static float number(LuaTableValue options, String key, float fallback) {
        return coordinate(LuaTableValue.orEmpty(options).number(key, fallback), key);
    }

    static float length(LuaTableValue options, String key, float fallback) {
        float value = number(options, key, fallback);
        CanvasGeometry.length(value);
        return value;
    }

    static float coordinate(double value, String name) {
        if (!Double.isFinite(value) || Math.abs(value) > 1_000_000) {
            throw new IllegalArgumentException(name + " must be finite and between -1000000 and 1000000");
        }
        return (float) value;
    }

    static void register(LuaApiRegistrar api, ModelBuilder<RenderModule.Canvas> canvas, LuaType<Text> textType) {
        var shapeOptions = LuaType.inputTable("CanvasShapeOptions", fields -> fields
                .optional("opacity", LuaType.number(), "Opacity from 0 to 1; multiplies canvas opacity; defaults to 1"));
        LuaType<LuaTableValue> rect = LuaType.inputTable("RectOptions", shapeOptions, fields -> fields
                .optional("color", COLOR, "Fill color; defaults to white")
                .optional("radius", LuaType.number(), "Corner radius; defaults to zero")
                .optional("borderColor", COLOR, "Border color; defaults to white")
                .optional("borderWidth", LuaType.number(), "Inset border width; defaults to zero"));
        LuaType<LuaTableValue> gradient = LuaType.inputTable("GradientOptions", shapeOptions, fields -> fields
                .field("fromColor", COLOR, "Top or left color")
                .field("toColor", COLOR, "Bottom or right color")
                .optional("direction", LuaType.union(LuaType.literal("horizontal"), LuaType.literal("vertical")),
                        "Gradient direction; defaults to vertical"));
        LuaType<LuaTableValue> stroke = LuaType.inputTable("StrokeOptions", shapeOptions, fields -> fields
                .optional("color", COLOR, "Color; defaults to white")
                .optional("thickness", LuaType.number(), "Stroke width; circle defaults to filled, line and arc to 1"));
        registerShape(canvas, "rect", List.of("x", "y", "width", "height"), rect, false,
                (p, o) -> CanvasGeometry.rect(p[0], p[1], p[2], p[3], length(o, "radius", 0),
                        color(o, "color"), length(o, "borderWidth", 0), color(o, "borderColor")));
        registerShape(canvas, "gradient", List.of("x", "y", "width", "height"), gradient, true,
                (p, o) -> CanvasGeometry.gradient(p[0], p[1], p[2], p[3], color(o, "fromColor"),
                        color(o, "toColor"), "horizontal".equals(o.string("direction", "vertical"))));
        registerShape(canvas, "line", List.of("x1", "y1", "x2", "y2"), stroke, false,
                (p, o) -> CanvasGeometry.line(p[0], p[1], p[2], p[3], length(o, "thickness", 1), color(o, "color")));
        registerShape(canvas, "circle", List.of("cx", "cy", "radius"), stroke, false,
                (p, o) -> CanvasGeometry.arc(p[0], p[1], p[2], 0, 360, length(o, "thickness", p[2]), color(o, "color")));
        registerShape(canvas, "arc", List.of("cx", "cy", "radius", "startAngle", "sweepAngle"), stroke, false,
                (p, o) -> CanvasGeometry.arc(p[0], p[1], p[2], p[3], p[4], length(o, "thickness", 1), color(o, "color")));

        var measureOptions = LuaType.inputTable("MeasureTextOptions", fields -> fields
                .optional("scale", LuaType.number(), "Text scale; defaults to 1"));
        var measure = api.root().functionWithReturns("measureText", List.of(LuaType.number(), LuaType.number()),
                "Measure text without drawing. Returns width first and height second in local GUI units, excluding shadow.");
        var text = measure.parameter("text", LuaType.union(textType, LuaType.any()),
                "Text with formatting, or any value converted to a string");
        var opts = measure.optionalParameter("options", measureOptions, "Measurement options");
        measure.call(args -> {
            var renderer = MinecraftClient.getInstance().textRenderer;
            float scale = length(args.get(opts), "scale", 1);
            if (scale == 0) throw new IllegalArgumentException("Scale must be greater than zero");
            return List.of(RenderText.of(args.get(text)).width(renderer) * (double) scale,
                    renderer.fontHeight * (double) scale);
        });
    }

    private interface Shape { List<CanvasGeometry.Quad> create(float[] parameters, LuaTableValue options); }

    private static void registerShape(ModelBuilder<RenderModule.Canvas> canvas, String name, List<String> names,
                                       LuaType<LuaTableValue> options, boolean requiredOptions, Shape shape) {
        var function = canvas.method(name, LuaType.nil(), "Draw using local GUI coordinates.");
        var parameters = names.stream().map(n -> function.parameter(n, LuaType.number(), "Local " + n)).toList();
        var opts = requiredOptions ? function.parameter("options", options, "Shape options")
                : function.optionalParameter("options", options, "Shape options");
        function.call((self, args) -> {
            CanvasDrawing drawing = self.drawing();
            float[] values = new float[parameters.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = coordinate(args.get(parameters.get(i)), names.get(i));
            }
            LuaTableValue shapeOptions = LuaTableValue.orEmpty(args.get(opts));
            drawing.addMesh(shape.create(values, shapeOptions), RenderModule.opacity(shapeOptions));
            return null;
        });
    }

    private static int color(LuaTableValue options, String key) {
        return options.contains(key) ? ColorType.toArgb(options.get(key)) : 0xFFFFFFFF;
    }

    static void drawImage(CanvasDrawing drawing, Identifier texture, LuaTableValue options, CanvasTransform transform, float opacity) {
        ImageSize size = IMAGE_SIZES.computeIfAbsent(texture, CanvasModule::readSize);
        drawImage(drawing, texture, size.width, size.height, options, transform, opacity);
    }

    static void drawImage(CanvasDrawing drawing, Identifier texture, int sourceWidth, int sourceHeight,
                          LuaTableValue options, CanvasTransform transform, float opacity) {
        drawImage(drawing, texture, sourceWidth, sourceHeight, 0, 0, sourceWidth, sourceHeight, options, transform, opacity);
    }

    static void drawImage(CanvasDrawing drawing, TextureImage image, LuaTableValue options, CanvasTransform transform, float opacity) {
        drawImage(drawing, image.id(), image.sourceWidth(), image.sourceHeight(), image.x(), image.y(),
                image.width(), image.height(), options, transform, opacity);
    }

    private static void drawImage(CanvasDrawing drawing, Identifier texture, int sourceWidth, int sourceHeight,
                                  int x, int y, int width, int height,
                                  LuaTableValue options, CanvasTransform transform, float opacity) {
        options = LuaTableValue.orEmpty(options);
        LuaTableValue region = options.table("region");
        LuaTableValue slice = options.table("nineSlice");
        if (region != null && slice != null) throw new IllegalArgumentException("region and nineSlice cannot be combined");
        int sx = region == null ? 0 : region.integer("x", 0);
        int sy = region == null ? 0 : region.integer("y", 0);
        int sw = region == null ? width : region.integer("width", width);
        int sh = region == null ? height : region.integer("height", height);
        if (sx < 0 || sy < 0 || sw <= 0 || sh <= 0 || (long) sx + sw > width || (long) sy + sh > height) {
            throw new IllegalArgumentException("Texture region must be inside the source image");
        }
        int left = slice == null ? 0 : slice.integer("left", 0);
        int right = slice == null ? 0 : slice.integer("right", 0);
        int top = slice == null ? 0 : slice.integer("top", 0);
        int bottom = slice == null ? 0 : slice.integer("bottom", 0);
        if (left < 0 || right < 0 || top < 0 || bottom < 0
                || (long) left + right >= width || (long) top + bottom >= height) {
            throw new IllegalArgumentException("Nine-slice borders must leave a nonempty source center");
        }
        drawing.addImage(texture, sourceWidth, sourceHeight, length(options, "width", sw), length(options, "height", sh),
                x + sx, y + sy, sw, sh, left, right, top, bottom, slice != null,
                RenderModule.invertTextureBlend(options), transform, opacity);
    }

    static void clearImageSizes() { IMAGE_SIZES.clear(); }

    private static ImageSize readSize(Identifier texture) {
        try (var stream = MinecraftClient.getInstance().getResourceManager().getResourceOrThrow(texture).getInputStream();
             NativeImage image = NativeImage.read(stream)) {
            return new ImageSize(image.getWidth(), image.getHeight());
        } catch (IOException error) {
            throw new IllegalArgumentException("Cannot read texture: " + texture, error);
        }
    }
}
