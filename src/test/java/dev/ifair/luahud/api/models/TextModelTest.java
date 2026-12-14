package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.compat.ChatText;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.text.Text;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class TextModelTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void exposesComponentFormattingAndInheritsItInChildren() throws Exception {
        Text component = ChatText.decode(Map.of(
                "translate", "luahud.test.missing", "fallback", "Status",
                "color", "#123456", "font", "minecraft:alt", "bold", true,
                "extra", List.of(Map.of("text", " ready", "bold", false, "italic", true,
                        "underlined", true, "strikethrough", true, "obfuscated", true))), null);
        //? if <1.21.4 {
        Text source = component;
        String expectShadowColor = "assert(lh.sample.shadowColor == nil)";
        //?} else {
        /*Text source = component.copy().setStyle(component.getStyle().withShadowColor(0x33123456));
        String expectShadowColor = "assert(lh.sample.shadowColor == 0x33123456)";
        *///?}

        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var text = TextModel.register(api);
        api.root().value("sample", text.type(), LuaDoc.NONE, () -> source);
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local root = lh.sample
                assert(root:plain() == 'Status ready')
                assert(root.translationKey == 'luahud.test.missing')
                assert(root.color == '#123456' and root.font == 'minecraft:alt')
                assert(root.bold and not root.italic)

                local children = root.children
                assert(#children == 1)
                local child = children[1]
                assert(child:plain() == ' ready' and child.translationKey == nil and #child.children == 0)
                assert(child.color == root.color and child.font == root.font)
                assert(not child.bold and child.italic and child.underlined and child.strikethrough and child.obfuscated)

                local combined = child:append('!')
                assert(combined:plain() == ' ready!' and child:plain() == ' ready')
                assert(combined.children[1].italic)
                assert(combined.children[2].color == nil and combined.children[2].font == 'minecraft:default')
                """, "text-model-fields");
        runtime.execute(expectShadowColor, "text-shadow-color");
    }
}
