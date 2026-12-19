package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.config.ProfileId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.squiddev.cobalt.LuaError;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProfileStorageTest {
    @TempDir Path directory;

    @Test
    void luaProfilesKeepSeparateValuesAcrossRuntimeRestarts() throws Exception {
        Path first = directory.resolve("storage/first.json");
        Path second = directory.resolve("storage/second.json");
        CobaltRuntime original = runtime();
        runProfile(original, "First", first, """
                local store = lh.storage
                assert(store.get("missing") == nil)
                assert(store.get("missing", false) == false)
                store.remove("missing")
                store.set("score", 12.5)
                store.set("visible", false)
                store.set("name", "İlk")
                assert(store.get("visible", true) == false)
                assert(not pcall(store.set, "score", {}))
                assert(not pcall(store.set, "score", math.huge))
                assert(store.get("score") == 12.5)
                """);
        runProfile(original, "Second", second, """
                assert(lh.storage.get("score", 0) == 0)
                lh.storage.set("score", 2)
                """);
        assertThrows(LuaError.class, () -> original.execute("lh.storage.get('score')", "standalone"));
        original.stop();

        CobaltRuntime reloaded = runtime();
        runProfile(reloaded, "Renamed", first, """
                assert(lh.storage.get("score") == 12.5)
                assert(lh.storage.get("visible") == false)
                assert(lh.storage.get("name") == "İlk")
                lh.storage.remove("score")
                """);
        runProfile(reloaded, "Second", second, "assert(lh.storage.get('score') == 2)");
        reloaded.unloadProfile("Renamed");
        runProfile(reloaded, "Renamed", first, "assert(lh.storage.get('score') == nil)");
    }

    @Test
    void hudpackModulesUseTheirPacksStore() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Example"));
        Files.writeString(folder.resolve("pack.json"), "{\"packFormat\":1}");
        Files.writeString(folder.resolve("main.lua"), """
                require("helper")
                assert(lh.storage.get("key") == "value")
                """);
        Files.writeString(folder.resolve("helper.lua"), "lh.storage.set('key', 'value')");
        CobaltRuntime runtime = runtime();
        Path file = directory.resolve("storage/pack.json");
        runtime.loadProfile(new ProfileSource(ProfileId.parse("pack/Example"), folder, file, new JsonObject(), null));
        assertEquals("value", new ProfileStorage(file).get("key", null));
    }

    @Test
    void failedWriteLeavesCachedValueUnchangedAndCanBeRetried() throws Exception {
        Path parent = directory.resolve("storage");
        Path file = parent.resolve("profile.json");
        ProfileStorage storage = new ProfileStorage(file);
        assertNull(storage.get("key", null));
        Files.writeString(parent, "blocks directory creation");
        assertThrows(java.io.IOException.class, () -> storage.set("key", "value"));
        assertNull(storage.get("key", null));

        Files.delete(parent);
        storage.set("key", "value");
        assertEquals("value", new ProfileStorage(file).get("key", null));
    }

    private static CobaltRuntime runtime() throws LuaError {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreApi.register(registry);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        return runtime;
    }

    private static void runProfile(CobaltRuntime runtime, String name, Path file, String source) throws Exception {
        runtime.execute(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), "@" + name, name, file);
    }
}
