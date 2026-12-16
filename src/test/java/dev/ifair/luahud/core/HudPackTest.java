package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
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
                assert(_G == _ENV and load('return _G')() == _G)
                assert(package.loaded['widgets.health'] == value)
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
        runtime.executePack(folder, "pack/Folder", new JsonObject());
        runtime.executePack(zip, "pack/Archive.zip", new JsonObject());
        runtime.fireEvent("tick");
        assertEquals(List.of("folder", "zip"), calls);

        runtime.unloadProfile("pack/Folder");
        Files.writeString(folder.resolve("widgets/health.lua"), "return {owner='reloaded'}");
        Files.writeString(folder.resolve("late.lua"), "return require('widgets.health')");
        runtime.executePack(folder, "pack/Folder", new JsonObject());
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

    @Test void luaReadsTypedSettingsAndKeepsEachPacksOverridesSeparate() throws Exception {
        String manifest = """
                {"packFormat":1,"settings":[
                  {"key":"enabled","label":"Enabled","type":"boolean","default":true},
                  {"key":"scale","label":"Scale","type":"number","default":1.25,"min":0.5,"max":2.75},
                  {"key":"title","label":"Title","type":"string","default":"Status"},
                  {"key":"shortcut","label":"Shortcut","type":"keybind","default":"key.keyboard.k"},
                  {"key":"unbound","label":"Unbound","type":"keybind","default":"key.keyboard.unknown"}
                ]}
                """;
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        Path zip = directory.resolve("Archive.zip");
        writeFolder(folder, Map.of("pack.json", manifest, "main.lua", """
                local get = lh.settings.get
                assert(get("enabled") == false and get("scale") == 1.25 and get("title") == "Folder")
                assert(get("shortcut") == "key.mouse.left" and get("unbound") == "key.keyboard.unknown")
                assert(get("removed") == nil)
                lh.on("tick", function()
                    if get("title") == "Folder" then lh.record("folder") end
                end)
                """));
        writeZip(zip, Map.of("pack.json", manifest, "main.lua", """
                local get = lh.settings.get
                assert(get("enabled") == true and get("scale") == 2.75 and get("title") == "Status")
                assert(get("shortcut") == "key.keyboard.k" and get("unbound") == "key.keyboard.unknown")
                lh.on("tick", function()
                    if get("scale") == 2.75 then lh.record("zip") end
                end)
                """));
        List<String> calls = new ArrayList<>();
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreApi.register(registry);
        registerRecorder(registry, calls);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start(directory);

        JsonObject folderOverrides = new JsonObject();
        folderOverrides.addProperty("enabled", false);
        folderOverrides.addProperty("scale", 3);
        folderOverrides.addProperty("title", "Folder");
        folderOverrides.addProperty("shortcut", "key.mouse.left");
        folderOverrides.addProperty("removed", true);
        JsonObject zipOverrides = new JsonObject();
        zipOverrides.addProperty("scale", 2.75);
        zipOverrides.addProperty("shortcut", "key.inventory");
        runtime.executePack(folder, "pack/Folder", folderOverrides);
        runtime.executePack(zip, "pack/Archive.zip", zipOverrides);
        runtime.execute("assert(lh.settings.get('title') == nil)", "legacy");
        assertThrows(LuaError.class, () -> runtime.execute("lh.settings.get()", "missing key"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.settings.get({})", "invalid key"));
        runtime.fireEvent("tick");
        assertEquals(List.of("folder", "zip"), calls);
    }

    @Test void readsTooltipsAndAppliesInclusiveNumberBounds() throws Exception {
        Files.writeString(directory.resolve("pack.json"), """
                {"packFormat":1,"settings":[
                  {"key":"scale","label":"Scale","type":"number","default":1,"min":0.5,"max":2,"tooltip":"HUD scale"},
                  {"key":"x","label":"X","type":"number","default":0,"min":0},
                  {"key":"y","label":"Y","type":"number","default":0,"max":0},
                  {"key":"title","label":"Title","type":"string","default":"Status","tooltip":"HUD title"}
                ]}
                """);
        List<HudPack.Setting> settings = new HudPack(directory).settings();
        var scale = settings.get(0);
        assertEquals("HUD scale", scale.tooltip());
        assertEquals("HUD title", settings.get(3).tooltip());
        assertNull(settings.get(1).tooltip());
        assertTrue(scale.accepts(new JsonPrimitive(0.5)));
        assertTrue(scale.accepts(new JsonPrimitive(2)));
        assertFalse(scale.accepts(new JsonPrimitive(0.49)));
        assertFalse(scale.accepts(new JsonPrimitive(2.01)));
        assertFalse(scale.accepts(new JsonPrimitive("1")));
        assertTrue(settings.get(1).accepts(new JsonPrimitive(5)));
        assertFalse(settings.get(1).accepts(new JsonPrimitive(-1)));
        assertTrue(settings.get(2).accepts(new JsonPrimitive(-5)));
        assertFalse(settings.get(2).accepts(new JsonPrimitive(1)));
    }

    @Test void rejectsInvalidTooltipsAndNumberBounds() throws Exception {
        Path manifest = directory.resolve("pack.json");
        String template = """
                {"packFormat":1,"settings":[{"key":"scale","label":"Scale","type":%s,"default":%s,%s}]}
                """;
        for (String field : List.of("\"min\":\"0\"", "\"max\":true", "\"min\":null", "\"max\":1e400",
                "\"min\":2,\"max\":0", "\"min\":2", "\"max\":0", "\"tooltip\":42", "\"tooltip\":\" \"")) {
            Files.writeString(manifest, template.formatted("\"number\"", "1", field));
            assertThrows(IOException.class, () -> new HudPack(directory), field);
        }
        Files.writeString(manifest, template.formatted("\"boolean\"", "true", "\"min\":0"));
        assertThrows(IOException.class, () -> new HudPack(directory));
    }

    @Test void keybindDefaultsRequireCanonicalInputIds() throws Exception {
        Path manifest = directory.resolve("pack.json");
        String template = """
                {"packFormat":1,"settings":[{"key":"shortcut","label":"Shortcut","type":"keybind","default":%s}]}
                """;
        for (String invalid : List.of("42", "\"R\"", "\"key.inventory\"", "\"key.mouse.0\"", "\"scancode.-1\"")) {
            Files.writeString(manifest, template.formatted(invalid));
            assertThrows(IOException.class, () -> new HudPack(directory), invalid);
        }
    }

    @Test void manifestRejectsDuplicateKeysAndDefaultsOfTheWrongType() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Folder"));
        String valid = """
                {"key":"enabled","label":"Enabled","type":"boolean","default":true}
                """;
        Path manifest = folder.resolve("pack.json");
        Files.writeString(manifest, "{\"packFormat\":1,\"settings\":[" + valid + "," + valid + "]}");
        assertTrue(assertThrows(IOException.class, () -> new HudPack(folder)).getMessage().contains("Duplicate"));
        Files.writeString(manifest, "{\"packFormat\":1,\"settings\":[" + valid.replace("true", "\"true\"") + "]}");
        assertTrue(assertThrows(IOException.class, () -> new HudPack(folder)).getMessage().contains("Invalid default"));
    }

    @Test void errorsShowPackFilesAndKeepLegacyProfilesSeparate() throws Exception {
        Path folder = Files.createDirectory(directory.resolve("Example"));
        Path zip = directory.resolve("Example.zip");
        String manifest = "{\"packFormat\":1}";
        writeFolder(folder, Map.of("pack.json", manifest, "main.lua", "error('broken main')"));
        writeZip(zip, Map.of("pack.json", manifest, "main.lua", "require('widgets.health')",
                "widgets/health.lua", "lh.on('tick', function() error('broken module') end)"));
        CobaltRuntime runtime = runtime(new ArrayList<>());
        ErrorManager.beginProfileReload();
        try {
            LuaError load = assertThrows(LuaError.class, () -> runtime.executePack(folder, "pack/Example", new JsonObject()));
            ErrorManager.reportProfile("pack/Example", "load", load);
            ErrorManager.reportProfile("Example", "load", "Example.lua:1: broken main");
            runtime.executePack(zip, "pack/Example.zip", new JsonObject());
            runtime.fireEvent("tick");

            List<ErrorEntry> errors = ErrorManager.snapshot().stream().filter(error -> !error.system()).toList();
            assertEquals(List.of("Example.lua", "Example/main.lua", "Example.zip/widgets/health.lua"),
                    errors.stream().map(ErrorEntry::source).toList());
            assertEquals(List.of("Example", "Example", "Example.zip"), errors.stream().map(ErrorEntry::displayGroup).toList());
            assertEquals("1", errors.getLast().line());
            ErrorManager.beginProfileReload("pack/Example");
            assertTrue(ErrorManager.snapshot().stream().anyMatch(error -> error.group().equals("Example")));

            writeFolder(folder, Map.of("main.lua", "require('utils')", "utils.lua", "\nreturn {"));
            LuaError compile = assertThrows(LuaError.class,
                    () -> runtime.executePack(folder, "pack/Example", new JsonObject()));
            ErrorManager.reportProfile("pack/Example", "load", compile);
            ErrorEntry module = ErrorManager.snapshot().stream().filter(error -> error.group().equals("pack/Example"))
                    .findFirst().orElseThrow();
            assertEquals("Example/utils.lua", module.source(), module.message());
            assertEquals("2", module.line());
        } finally {
            ErrorManager.beginProfileReload();
        }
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
            IOException error = assertThrows(IOException.class, () -> runtime.executePack(folder, "pack/Folder", new JsonObject()));
            assertTrue(error.getMessage().contains("packFormat"));
        }
        Files.writeString(manifest, "{\"packFormat\":1}");
        IOException error = assertThrows(IOException.class, () -> runtime.executePack(folder, "pack/Folder", new JsonObject()));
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
        assertThrows(LuaError.class, () -> runtime.executePack(folder, "pack/Folder", new JsonObject()));
        runtime.fireEvent("tick");
        assertTrue(calls.isEmpty());
    }

    private CobaltRuntime runtime(List<String> calls) throws LuaError {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var registrar = registry.registrar("luahud");
        registrar.event("tick", "");
        registerRecorder(registry, calls);
        registry.addEventFunctions();
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start(directory);
        return runtime;
    }

    private static void registerRecorder(ApiRegistry registry, List<String> calls) {
        var record = registry.registrar("fixture").root().function("record", LuaType.nil(), "");
        var owner = record.parameter("owner", LuaType.string(), "");
        record.call(arguments -> {
            calls.add(arguments.get(owner));
            return null;
        });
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
