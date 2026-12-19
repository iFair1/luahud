package dev.ifair.luahud.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.core.RuntimeTestSupport;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.squiddev.cobalt.ValueFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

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
    void triggerDeliversTheRemainingCommandTextAsOneLuaString(@TempDir Path scriptsDirectory) throws Exception {
        ApiRegistry registry = new ApiRegistry(message -> { throw new AssertionError(message); });
        CoreApi.register(registry);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        var engine = RuntimeTestSupport.inWorldEngine(registry, runtime, scriptsDirectory);
        try {
            engine.reloadAll();
            runtime.execute("""
                    lh.on("trigger", function(payload, ...)
                        argCount = 1 + select("#", ...)
                        payloadType = type(payload)
                        received = payload
                    end)
                    """, "trigger-test");
            var commands = new CommandDispatcher<FabricClientCommandSource>();
            LuaHUDCommands.register(commands, engine, registry);

            String payload = "merhaba  \"LuaHUD\" dünya";
            assertEquals(1, commands.execute("luahud trigger " + payload, null));
            assertEquals(1, runtime.global("argCount").checkInteger());
            assertEquals("string", runtime.global("payloadType").checkString());
            assertEquals(ValueFactory.valueOf(payload.getBytes(StandardCharsets.UTF_8)), runtime.global("received"));
            assertThrows(CommandSyntaxException.class, () -> commands.execute("luahud trigger", null));
        } finally {
            engine.shutdown();
        }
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
