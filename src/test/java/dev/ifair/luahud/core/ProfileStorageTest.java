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
                local store = assert(lh.profile)
                assert(store:getStored("missing") == nil)
                assert(store:getStored("missing", false) == false)
                store:removeStored("missing")
                store:setStored("score", 12.5)
                store:setStored("visible", false)
                store:setStored("name", "İlk")
                assert(store:getStored("visible", true) == false)
                assert(not pcall(store.setStored, store, "score", {}))
                assert(not pcall(store.setStored, store, "score", math.huge))
                assert(store:getStored("score") == 12.5)
                """);
        runProfile(original, "Second", second, """
                assert(lh.profile:getStored("score", 0) == 0)
                lh.profile:setStored("score", 2)
                """);
        assertThrows(LuaError.class, () -> original.execute("lh.profile:getStored('score')", "standalone"));
        original.stop();

        CobaltRuntime reloaded = runtime();
        runProfile(reloaded, "Renamed", first, """
                assert(lh.profile:getStored("score") == 12.5)
                assert(lh.profile:getStored("visible") == false)
                assert(lh.profile:getStored("name") == "İlk")
                lh.profile:removeStored("score")
                """);
        runProfile(reloaded, "Second", second, "assert(lh.profile:getStored('score') == 2)");
        reloaded.unloadProfile("Renamed");
        runProfile(reloaded, "Renamed", first, "assert(lh.profile:getStored('score') == nil)");
    }

    @Test
    void hudpackModulesUseTheirPacksStore() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Example"));
        Files.writeString(folder.resolve("pack.json"), "{\"packFormat\":1}");
        Files.writeString(folder.resolve("main.lua"), """
                require("helper")
                assert(lh.profile:getStored("key") == "value")
                """);
        Files.writeString(folder.resolve("helper.lua"), "lh.profile:setStored('key', 'value')");
        CobaltRuntime runtime = runtime();
        Path file = directory.resolve("storage/pack.json");
        runtime.loadProfile(new ProfileSource(ProfileId.parse("pack/Example"), folder, file, new JsonObject(),
                new Profile("Example", true, false, "key.keyboard.unknown")));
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
