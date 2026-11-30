package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.CobaltRuntime;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import static org.junit.jupiter.api.Assertions.*;

class ColorModuleTest {
    @Test void helpersReturnPackedArgbIntegers() throws Exception {
        var registry = registry();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local opaque = 0xFF78B4FF - 0x100000000
                local translucent = 0x8078B4FF - 0x100000000
                assert(lh.color.rgb(120, 180, 255) == opaque)
                assert(lh.color.rgb(120, 180, 255, 128) == translucent)
                assert(lh.color.from('#78B4FF') == opaque)
                assert(lh.color.from('8078b4ff') == translucent)
                assert(lh.color.from(0x8078B4FF) == translucent)
                assert(lh.color.from(translucent) == translucent)
                assert(lh.color.from(0) == 0)
                assert(lh.color.from(0x112233) == 0x112233)
                assert(lh.color.fromRgb(0x112233) == 0xFF112233 - 0x100000000)
                assert(lh.color.fromRgb(0x80112233) == lh.color.fromRgb(0x112233))
                """, "color-helpers");
    }

    @Test void rejectsInvalidChannelsHexStringsAndTables() throws Exception {
        var runtime = new CobaltRuntime(registry(), () -> {}, 0);
        runtime.start();
        for (String expression : new String[] {
                "lh.color.rgb(-1, 0, 0)", "lh.color.rgb(0, 256, 0)", "lh.color.rgb(0, 0, 0, 256)",
                "lh.color.from('#123')", "lh.color.from('#GG112233')", "lh.color.from('#123456789')",
                "lh.color.from({r = 1, g = 2, b = 3})"
        }) {
            assertThrows(LuaError.class, () -> runtime.execute(expression, "invalid-color"), expression);
        }
    }

    @Test void stubUsesOneDescribedAliasForRenderOptionsHelpersAndBiomeColors() {
        String stub = StubGenerator.generate(registry());
        assertTrue(stub.contains("""
                ---Packed ARGB integer (0xAARRGGBB) or a 6-digit RGB / 8-digit ARGB hex string with an optional #. Six-digit strings are opaque. Integer alpha is always read from the top byte.
                ---@alias Color string | integer
                """));
        assertFalse(stub.contains("---@class Color"));
        assertTrue(stub.contains("""
                ---Convert a Color to a packed ARGB integer.
                ---@param value Color Color to convert
                ---@return Color
                function lh.color.from(value) end
                """));
        assertTrue(stub.contains("---@return Color\nfunction lh.color.rgb(r, g, b, a) end"));
        assertTrue(stub.contains("---@return Color\nfunction lh.color.fromRgb(value) end"));
        for (String field : new String[]{"waterColor", "skyColor", "foliageColor", "grassColor"}) {
            assertTrue(stub.contains("---@field " + field + " Color "), field);
        }
        for (String field : new String[]{"textColor?", "backgroundColor?", "color?", "borderColor?", "fromColor", "toColor"}) {
            assertTrue(stub.contains("---@field " + field + " Color "), field);
        }
    }

    private ApiRegistry registry() {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        ColorModule.register(api);
        PositionModule.register(api, null, models);
        RenderModule.register(api, models);
        registry.freeze();
        return registry;
    }
}
