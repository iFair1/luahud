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

import java.util.HexFormat;
import java.util.List;

/** An existing Minecraft text component, including its formatting. */
public final class TextModel {
    private TextModel() {}

    public static ModelBuilder<Text> register(LuaApiRegistrar api) {
        ModelBuilder<Text> model = api.model("Text", Text.class);
        model.optionalString("color", "Component color as #RRGGBB, or nil if unspecified", TextModel::color);
        model.optionalField("shadowColor", ColorType.COLOR,
                "Packed ARGB shadow color, or nil if unspecified or unsupported", TextModel::shadowColor);
        model.optionalString("font", "Namespaced font ID, or nil for sprite components", TextModel::font);
        model.bool("bold", "Whether this component is bold", text -> text.getStyle().isBold());
        model.bool("italic", "Whether this component is italic", text -> text.getStyle().isItalic());
        model.bool("underlined", "Whether this component is underlined", text -> text.getStyle().isUnderlined());
        model.bool("strikethrough", "Whether this component is struck through", text -> text.getStyle().isStrikethrough());
        model.bool("obfuscated", "Whether this component uses randomized glyphs", text -> text.getStyle().isObfuscated());
        model.optionalString("translationKey", "Translation key of this component, if it is translatable",
                text -> text.getContent() instanceof TranslatableTextContent translated ? translated.getKey() : null);
        model.field("children", LuaType.list(model.type()), "Appended components in order, with inherited formatting",
                TextModel::children);

        model.method("plain", LuaType.string(), "Return the text content as a plain string.")
                .call((self, arguments) -> self.getString());

        var append = model.method("append", model.type(),
                "Return new text with another value appended, preserving each part's formatting.");
        var value = append.parameter("value", LuaType.union(LuaType.string(), model.type()), "Text to append");
        append.call((self, arguments) -> {
            Object suffix = arguments.get(value);
            return Text.empty().append(self).append(suffix instanceof Text text ? text : Text.literal((String) suffix));
        });
        return model;
    }

    private static String color(Text text) {
        var color = text.getStyle().getColor();
        return color == null ? null : "#" + HexFormat.of().toHexDigits(color.getRgb(), 6);
    }

    private static Integer shadowColor(Text text) {
        //? if <1.21.4 {
        return null;
        //?} else {
        /*return text.getStyle().getShadowColor();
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
