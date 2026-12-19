package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
//? if >=1.21.9 {
/*import net.minecraft.text.StyleSpriteSource;
*///?}
import net.minecraft.util.Identifier;

import java.util.HexFormat;
import java.util.List;

/** An existing Minecraft text component, including its formatting. */
public final class TextModel {
    private TextModel() {}

    public static ModelBuilder<Text> register(LuaApiRegistrar api) {
        ModelBuilder<Text> model = api.model("Text", Text.class);
        var color = model.optionalString("color", "Component color as #RRGGBB, or nil if unspecified",
                TextModel::color).inputOptional();
        var shadowColor = model.field("shadowColor", ColorType.COLOR,
                "Packed ARGB shadow color. The default is a quarter of the component's RGB, using white if unspecified. "
                        + "Custom shadow colors require Minecraft 1.21.4 or newer.", TextModel::shadowColor).inputOptional();
        var font = model.optionalString("font", "Namespaced font ID, or nil for sprite components",
                TextModel::font).inputOptional();
        var bold = model.bool("bold", "Whether this component is bold", text -> text.getStyle().isBold()).inputOptional();
        var italic = model.bool("italic", "Whether this component is italic", text -> text.getStyle().isItalic()).inputOptional();
        var underlined = model.bool("underlined", "Whether this component is underlined", text -> text.getStyle().isUnderlined()).inputOptional();
        var strikethrough = model.bool("strikethrough", "Whether this component is struck through", text -> text.getStyle().isStrikethrough()).inputOptional();
        var obfuscated = model.bool("obfuscated", "Whether this component uses randomized glyphs", text -> text.getStyle().isObfuscated()).inputOptional();

        model.fromOverrides(fields -> {
            Text source = fields.source();
            Style style = source.getStyle();
            if (fields.isExplicit(color)) style = style.withColor(ColorType.toArgb(fields.get(color)) & 0xFFFFFF);
            if (fields.isExplicit(shadowColor)) style = withShadowColor(style, ColorType.toArgb(fields.get(shadowColor)));
            if (fields.isExplicit(font)) style = withFont(style, Identifier.of(fields.get(font)));
            if (fields.isExplicit(bold)) style = style.withBold(fields.get(bold));
            if (fields.isExplicit(italic)) style = style.withItalic(fields.get(italic));
            if (fields.isExplicit(underlined)) style = style.withUnderline(fields.get(underlined));
            if (fields.isExplicit(strikethrough)) style = style.withStrikethrough(fields.get(strikethrough));
            if (fields.isExplicit(obfuscated)) style = style.withObfuscated(fields.get(obfuscated));
            return source.copy().setStyle(style);
        });
        model.optionalString("translationKey", "Translation key of this component, if it is translatable",
                text -> text.getContent() instanceof TranslatableTextContent translated ? translated.getKey() : null);
        model.field("children", LuaType.list(model.type()), "Appended components in order, with inherited formatting",
                TextModel::children);

        model.method("plain", LuaType.string(), "Return the text content as a plain string.")
                .call((self, arguments) -> self.getString());

        var operandType = LuaType.union(LuaType.string(), model.type());
        var append = model.method("append", model.type(),
                "Return new text with another value appended, preserving each part's formatting.");
        var value = append.parameter("value", operandType, "Text to append");
        append.call((self, arguments) -> concatenate(self, arguments.get(value)));
        model.concatenate(operandType, TextModel::concatenate);
        return model;
    }

    private static Text concatenate(Object left, Object right) {
        return Text.empty().append(asText(left)).append(asText(right));
    }

    private static Text asText(Object value) {
        return value instanceof Text text ? text : Text.literal((String) value);
    }

    private static String color(Text text) {
        var color = text.getStyle().getColor();
        return color == null ? null : "#" + HexFormat.of().toHexDigits(color.getRgb(), 6);
    }

    private static int shadowColor(Text text) {
        Style style = text.getStyle();
        //? if >=1.21.4 {
        /*Integer shadow = style.getShadowColor();
        if (shadow != null) return shadow;
        *///?}
        var color = style.getColor();
        int rgb = color == null ? 0xFFFFFF : color.getRgb();
        return ColorType.fromChannels((rgb >> 16 & 0xFF) / 4, (rgb >> 8 & 0xFF) / 4, (rgb & 0xFF) / 4, 255);
    }

    private static Style withShadowColor(Style style, int color) {
        //? if <1.21.4 {
        throw new IllegalArgumentException("Custom text shadow colors require Minecraft 1.21.4 or newer");
        //?} else {
        /*return style.withShadowColor(color);
        *///?}
    }

    private static Style withFont(Style style, Identifier font) {
        //? if <1.21.9 {
        return style.withFont(font);
        //?} else {
        /*return style.withFont(new StyleSpriteSource.Font(font));
        *///?}
    }

    private static String font(Text text) {
        //? if <1.21.9 {
        return text.getStyle().getFont().toString();
        //?} else {
        /*return text.getStyle().getFont() instanceof StyleSpriteSource.Font font ? font.id().toString() : null;
        *///?}
    }

    private static List<Text> children(Text text) {
        Style parent = text.getStyle();
        return text.getSiblings().stream()
                .map(child -> (Text) child.copy().setStyle(child.getStyle().withParent(parent)))
                .toList();
    }
}
