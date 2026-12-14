package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.text.Text;

/** An existing Minecraft text component, including its formatting. */
public final class TextModel {
    private TextModel() {}

    public static ModelBuilder<Text> register(LuaApiRegistrar api) {
        ModelBuilder<Text> model = api.model("Text", Text.class);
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
}
