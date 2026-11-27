package dev.ifair.luahud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuaHUDTest {
    @Test
    void configShortcutOpensConfigWithErrorsPresent() {
        assertFalse(LuaHUD.shouldOpenErrors(false, false, 1));
    }

    @Test
    void errorsShortcutOpensErrorsEvenWhenEmpty() {
        assertTrue(LuaHUD.shouldOpenErrors(true, false, 0));
    }

    @Test
    void conditionalShortcutUsesTheCurrentErrorCount() {
        assertFalse(LuaHUD.shouldOpenErrors(false, true, 0));
        assertTrue(LuaHUD.shouldOpenErrors(false, true, 1));
    }
}
