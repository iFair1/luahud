package dev.ifair.luahud.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class LuaHUDCommandsTest {
    private CommandDispatcher<FabricClientCommandSource> dispatcher;

    @BeforeEach
    void setup() {
        ErrorManager.beginProfileReload();
        dispatcher = new CommandDispatcher<>();
        LuaHUDCommands.register(dispatcher, null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stubs", "examples", "system", "luarc"})
    void regenerateAcceptsAnOptionalBooleanForEachTarget(String target) {
        String command = "luahud regenerate " + target;
        for (String suffix : new String[]{"", " false", " true"}) {
            var parsed = dispatcher.parse(command + suffix, (FabricClientCommandSource) null);
            assertFalse(parsed.getReader().canRead());
            assertNotNull(parsed.getContext().getCommand());
        }
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(command + " yes", null));
    }

    @Test
    void regenerateRequiresAKnownTarget() {
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("luahud regenerate", null));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("luahud regenerate config true", null));
    }

    @Test
    void clearRunsWithoutALoadedEngine() throws CommandSyntaxException {
        assertEquals(1, dispatcher.execute("luahud clear", null));
    }

    @Test
    void systemReportPreservesQuotedPhaseAndMessageWithSpaces() throws Exception {
        assertEquals(1, dispatcher.execute("luahud report system \"command test\" Test system error", null));

        ErrorEntry error = ErrorManager.snapshot().stream()
                .filter(entry -> entry.system() && entry.phase().equals("command test"))
                .findFirst().orElseThrow();
        assertEquals("Test system error", error.message());
        assertTrue(ErrorManager.drainNotifications().stream().anyMatch(entry -> entry.id() == error.id()));
    }

    @Test
    void profileReportUsesNormalDuplicateCountingAndReloadClearing() throws Exception {
        String command = "luahud report profile \"My Profile\" tick My Profile.lua:12: Test profile error";
        dispatcher.execute(command, null);
        dispatcher.execute(command, null);

        ErrorEntry error = ErrorManager.snapshot().stream().filter(entry -> !entry.system()).findFirst().orElseThrow();
        assertEquals("My Profile", error.group());
        assertEquals("tick", error.phase());
        assertEquals("My Profile.lua:12: Test profile error", error.message());
        assertEquals("12", error.line());
        assertEquals(2, error.count());

        ErrorManager.beginProfileReload();
        assertTrue(ErrorManager.find(error.id()).isEmpty());
    }

    @Test
    void incompleteReportDoesNotCreateAnError() {
        int before = ErrorManager.distinctCount();
        assertThrows(CommandSyntaxException.class,
                () -> dispatcher.execute("luahud report system tick", null));
        assertThrows(CommandSyntaxException.class,
                () -> dispatcher.execute("luahud report profile Example tick", null));
        assertEquals(before, ErrorManager.distinctCount());
    }
}
