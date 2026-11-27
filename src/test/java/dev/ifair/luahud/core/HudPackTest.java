package dev.ifair.luahud.core;

import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.squiddev.cobalt.LuaError;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class HudPackTest {
    @TempDir Path directory;

    @Test void folderAndZipUseIndependentModuleCachesFromMainAndCallbacks() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Path zip = directory.resolve("Archive.zip");
        String main = """
                local value = require('widgets.health')
                assert(_G == _ENV and package.loaded['widgets.health'] == value)
                lh.on('tick', function()
                    assert(require('widgets.health') == value)
                    assert(require('late').owner == value.owner)
                    lh.record(value.owner)
                end)
                """;
        writeFolder(folder, files(main, "folder"));
        writeZip(zip, files(main, "zip"));
        Files.writeString(directory.resolve("widgets.lua"), "return 'legacy'");
        var calls = new ArrayList<String>();
        CobaltRuntime runtime = runtime(calls);
        runtime.execute("assert(require('widgets') == 'legacy')", "legacy");
        runtime.executePack(folder, "pack/Folder");
        runtime.executePack(zip, "pack/Archive.zip");
        runtime.fireEvent("tick");
        assertEquals(List.of("folder", "zip"), calls);

        runtime.unloadProfile("pack/Folder");
        Files.writeString(folder.resolve("widgets/health.lua"), "return {owner='reloaded'}");
        Files.writeString(folder.resolve("late.lua"), "return require('widgets.health')");
        runtime.executePack(folder, "pack/Folder");
        calls.clear();
        runtime.fireEvent("tick");
        assertEquals(List.of("zip", "reloaded"), calls);
    }

    @Test void assetsResolveInsideBothPackFormats() throws Exception {
        Map<String, String> entries = Map.of("pack.json", "{\"packFormat\":1}", "main.lua", "",
                "assets/icons/bar.png", "texture", "private.png", "outside assets");
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Path zip = directory.resolve("Archive.zip");
        writeFolder(folder, entries);
        writeZip(zip, entries);
        for (Path file : new Path[]{folder, zip}) {
            HudPack pack = new HudPack(file);
            try (var asset = pack.openAsset("icons/bar.png")) {
                assertNotNull(asset);
                assertEquals("texture", new String(asset.readAllBytes(), StandardCharsets.UTF_8));
            }
            assertNull(pack.openAsset("private.png"));
            assertThrows(IOException.class, () -> pack.openAsset("../private.png"));
            assertThrows(IOException.class, () -> pack.openAsset("./icons/bar.png"));
            assertThrows(IOException.class, () -> pack.openAsset("/icons/bar.png"));
        }
        Files.createSymbolicLink(folder.resolve("assets/link.png"), folder.resolve("private.png"));
        assertNull(new HudPack(folder).openAsset("link.png"));
    }

    @Test void discoveryRequiresBothFilesAtThePackRoot() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Path zip = directory.resolve("Archive.zip");
        String manifest = "{\"packFormat\":1}";
        writeFolder(folder, Map.of("main.lua", ""));
        writeZip(zip, Map.of("main.lua", "", "nested/pack.json", manifest));
        assertFalse(HudPack.hasRequiredFiles(folder));
        assertFalse(HudPack.hasRequiredFiles(zip));

        Files.createDirectory(folder.resolve("pack.json"));
        writeZip(zip, Map.of("pack.json", manifest, "main.lua/", ""));
        assertFalse(HudPack.hasRequiredFiles(folder));
        assertFalse(HudPack.hasRequiredFiles(zip));

        Files.delete(folder.resolve("pack.json"));
        writeFolder(folder, Map.of("pack.json", manifest));
        writeZip(zip, Map.of("pack.json", manifest, "main.lua", ""));
        assertTrue(HudPack.hasRequiredFiles(folder));
        assertTrue(HudPack.hasRequiredFiles(zip));

        Files.writeString(zip, "not a ZIP");
        assertFalse(HudPack.hasRequiredFiles(zip));
    }

    @Test void rejectsUnsupportedManifestAndMissingEntrypoint() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Path manifest = folder.resolve("pack.json");
        CobaltRuntime runtime = runtime(new ArrayList<>());
        for (String json : new String[]{"{}", "{\"packFormat\":2}", "{\"packFormat\":\"1\"}", "{\"packFormat\":1.9}"}) {
            Files.writeString(manifest, json);
            IOException error = assertThrows(IOException.class, () -> runtime.executePack(folder, "pack/Folder"));
            assertTrue(error.getMessage().contains("packFormat"));
        }
        Files.writeString(manifest, "{\"packFormat\":1}");
        IOException error = assertThrows(IOException.class, () -> runtime.executePack(folder, "pack/Folder"));
        assertTrue(error.getMessage().contains("main.lua"));
    }

    @Test void failedPackLoadRemovesCallbacksAndCannotRequireFromProfiles() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Files.writeString(directory.resolve("outside.lua"), "return true");
        writeFolder(folder, Map.of("pack.json", "{\"packFormat\":1}", "main.lua", """
                lh.on('tick', function() lh.record('failed') end)
                package.path = '../?.lua'
                require('outside')
                """));
        var calls = new ArrayList<String>();
        CobaltRuntime runtime = runtime(calls);
        assertThrows(LuaError.class, () -> runtime.executePack(folder, "pack/Folder"));
        runtime.fireEvent("tick");
        assertTrue(calls.isEmpty());
    }

    private CobaltRuntime runtime(List<String> calls) throws LuaError {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var registrar = registry.registrar("luahud");
        registrar.event("tick", "");
        var record = registrar.root().function("record", LuaType.nil(), "");
        var owner = record.parameter("owner", LuaType.string(), "");
        record.call(arguments -> {
            calls.add(arguments.get(owner));
            return null;
        });
        registry.addEventFunctions();
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start(directory);
        return runtime;
    }

    private static Map<String, String> files(String main, String owner) {
        return Map.of("pack.json", "{\"packFormat\":1}", "main.lua", main,
                "widgets/health.lua", "return {owner='" + owner + "'}", "late.lua", "return require('widgets.health')");
    }

    private static void writeFolder(Path folder, Map<String, String> files) throws IOException {
        for (var entry : files.entrySet()) {
            Path path = folder.resolve(entry.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, entry.getValue());
        }
    }

    private static void writeZip(Path path, Map<String, String> files) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (var entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
}
