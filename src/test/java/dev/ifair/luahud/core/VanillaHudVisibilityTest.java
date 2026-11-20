package dev.ifair.luahud.core;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.render.VanillaHudElement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaHudVisibilityTest {
    private final ApiRegistry registry = new ApiRegistry();
    private CobaltRuntime runtime;

    @BeforeEach
    void startRuntime() throws LuaError {
        CoreApi.register(registry);
        registry.freeze();
        runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
    }

    @Test
    void profilesHideElementsIndependentlyAndCanReleaseTheirOwnRequests() throws Exception {
        runtime.execute("""
                lh.display.setHidden("hotbar", true)
                lh.display.setHidden("food_bar", true)
                lh.on("tick", function() lh.display.setHidden("hotbar", false) end)
                """, "first");
        runtime.execute("lh.display.setHidden('hotbar', true)", "second");

        assertTrue(runtime.isHudElementHidden(VanillaHudElement.HOTBAR));
        assertTrue(runtime.isHudElementHidden(VanillaHudElement.FOOD_BAR));
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.HEALTH_BAR));

        runtime.fireEvent("tick");
        assertTrue(runtime.isHudElementHidden(VanillaHudElement.HOTBAR));
        runtime.unloadProfile("second");
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.HOTBAR));
        assertTrue(runtime.isHudElementHidden(VanillaHudElement.FOOD_BAR));
        runtime.unloadProfile("first");
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.FOOD_BAR));
    }

    @Test
    void failedLoadsAndRuntimeRestartsClearRequests() throws Exception {
        assertThrows(LuaError.class, () -> runtime.execute(
                "lh.display.setHidden('experience_level', true); error('broken profile')", "broken"));
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.EXPERIENCE_LEVEL));

        runtime.execute("lh.display.setHidden('experience_bar', true)", "xp");
        assertTrue(runtime.isHudElementHidden(VanillaHudElement.EXPERIENCE_BAR));
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.EXPERIENCE_LEVEL));
        runtime.start();
        assertFalse(runtime.isHudElementHidden(VanillaHudElement.EXPERIENCE_BAR));
    }

    @Test
    void documentsFixedIdsAndRejectsUnknownElements() {
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("function lh.display.setHidden(element, hidden) end"));
        for (String id : VanillaHudElement.ids()) {
            assertTrue(stub.contains("\"" + id + "\""), id);
        }
        LuaError error = assertThrows(LuaError.class, () -> runtime.execute(
                "lh.display.setHidden('typo', true)", "unknown-element"));
        assertTrue(error.getMessage().contains("Unknown vanilla HUD element: typo"));
    }
}
