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

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextModelTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void concatenatesStringsAndTextInEitherOrderWithFormatting() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var text = TextModel.register(api);
        api.root().value("sample", text.type(), LuaDoc.NONE, () -> Text.literal("ready"));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local text = lh.sample
                text.bold = true
                local prefixed = 'Status: ' .. text
                assert(prefixed:plain() == 'Status: ready')
                assert(not prefixed.children[1].bold and prefixed.children[2].bold)

                local suffixed = text .. '!'
                assert(suffixed:plain() == 'ready!')
                assert(suffixed.children[1].bold and not suffixed.children[2].bold)
                assert((text .. text):plain() == 'readyready')
                assert(('Status: ' .. text .. '!'):plain() == 'Status: ready!')
                assert(text:plain() == 'ready' and #text.children == 0)
                assert(not pcall(function() return false .. text end))
                """, "text-concatenation");
    }

    @Test void exposesComponentFormattingAndInheritsItInChildren() throws Exception {
        Text component = ChatText.decode(Map.of(
                "translate", "luahud.test.missing", "fallback", "Status",
                "color", "#123456", "font", "minecraft:alt", "bold", true,
                "extra", List.of(Map.of("text", " ready", "bold", false, "italic", true,
                        "underlined", true, "strikethrough", true, "obfuscated", true))), null);
        //? if <1.21.4 {
        Text source = component;
        int expectedShadowColor = 0xFF040D15;
        int expectedShadowAfterEdit = 0xFF102030;
        //?} else {
        /*Text source = component.copy().setStyle(component.getStyle().withShadowColor(0x33123456));
        int expectedShadowColor = 0x33123456;
        int expectedShadowAfterEdit = expectedShadowColor;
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
                defaultShadow = combined.children[2].shadowColor
                originalShadow = root.shadowColor
                root.color = '#4080c0'
                root.font = 'minecraft:uniform'
                changedShadow = root.shadowColor
                assert(root.children[1].color == '#4080c0' and root.children[1].font == 'minecraft:uniform')
                root.color = nil
                assert(root.children[1].color == '#123456' and lh.sample.font == 'minecraft:alt')
                """, "text-model-fields");
        assertEquals(0xFF3F3F3F, runtime.global("defaultShadow").checkInteger());
        assertEquals(expectedShadowColor, runtime.global("originalShadow").checkInteger());
        assertEquals(expectedShadowAfterEdit, runtime.global("changedShadow").checkInteger());

        //? if >=1.21.4 {
        /*runtime.execute("""
                local text = lh.sample
                text.shadowColor = '#66010203'
                editedShadow = text:append('').children[1].shadowColor
                text.shadowColor = nil
                resetShadow = text.shadowColor
                """, "shadow-edit");
        assertEquals(0x66010203, runtime.global("editedShadow").checkInteger());
        assertEquals(expectedShadowColor, runtime.global("resetShadow").checkInteger());
        *///?}
    }
}
