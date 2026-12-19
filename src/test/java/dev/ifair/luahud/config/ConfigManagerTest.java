package dev.ifair.luahud.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.api.models.ErrorModel;
import dev.ifair.luahud.api.models.ProfileModel;
import dev.ifair.luahud.api.models.RegistryIds;
import dev.ifair.luahud.api.modules.LuaHUDModule;
import dev.ifair.luahud.core.Engine;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.core.RuntimeTestSupport;
import dev.ifair.luahud.error.ErrorManager;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ConfigManagerTest {
    @TempDir
    static Path directory;

    private long revision;
    private String originalJson;

    @BeforeAll
    static void configureLoaderDirectory() throws Exception {
        // Point Fabric's config directory at the fixture before ConfigManager initializes.
        Object loader = FabricLoader.getInstance();
        Field configDir = loader.getClass().getDeclaredField("configDir");
        configDir.setAccessible(true);
        configDir.set(loader, directory);
        assertEquals(directory, ConfigManager.CONFIG_DIR, "Config tests must use the isolated fixture");
    }

    @BeforeEach
    void loadProfiles() throws Exception {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                if (!path.equals(directory)) Files.delete(path);
            }
        }
        Files.createDirectories(ConfigManager.PROFILES_DIR);
        ConfigData initial = new ConfigData();
        initial.profiles.add(new ConfigData.ProfileData("First"));
        initial.profiles.add(new ConfigData.ProfileData("Second"));
        Files.writeString(ConfigManager.JSON_CONFIG, new Gson().toJson(initial));
        Files.writeString(ConfigManager.PROFILES_DIR.resolve("First.lua"), "first script");
        Files.writeString(ConfigManager.PROFILES_DIR.resolve("Second.lua"), "second script");
        ConfigManager.load();
        ConfigManager.consumeProfileReloadSignal();
        revision = ConfigManager.getProfileRevision();
        originalJson = Files.readString(ConfigManager.JSON_CONFIG);
    }

    @Test
    void oldProfilesReceiveDistinctStorageIdsThatSurviveReloadAndRename() throws Exception {
        Files.writeString(ConfigManager.JSON_CONFIG, """
                {"profiles":[{"name":"First"},{"name":"Second"}]}
                """);
        ConfigManager.load();
        Path first = ConfigManager.getProfileStoragePath("First");
        Path second = ConfigManager.getProfileStoragePath("Second");
        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);
        assertEquals(ConfigManager.MOD_CONFIG_DIR.resolve("storage"), first.getParent());
        assertNull(ConfigManager.getProfileStoragePath("system/notifications"));

        ConfigManager.addProfile("Copy", ConfigManager.getProfiles().getFirst());
        assertNotEquals(first, ConfigManager.getProfileStoragePath("Copy"));
        ConfigManager.renameProfile("First", "Renamed");
        ConfigManager.load();
        assertNull(ConfigManager.getProfileStoragePath("First"));
        assertEquals(first, ConfigManager.getProfileStoragePath("Renamed"));
        assertEquals(second, ConfigManager.getProfileStoragePath("Second"));
    }

    @Test
    void defaultsUseSeparateProfileAndApiDirectoriesWithRootEditorSettings() throws Exception {
        ConfigInstaller.generateDefaults();

        assertEquals(ConfigManager.MOD_CONFIG_DIR.resolve("profiles"), ConfigManager.getScriptsDir());
        assertEquals(ConfigManager.MOD_CONFIG_DIR.resolve("api"), ConfigManager.getApiDir());
        assertTrue(Files.isDirectory(ConfigManager.getApiDir()));
        assertTrue(Files.isRegularFile(ConfigManager.getScriptsDir().resolve("Welcome Profile.lua")));
        assertFalse(Files.exists(ConfigManager.MOD_CONFIG_DIR.resolve("Welcome Profile.lua")));
        assertFalse(Files.exists(ConfigManager.getApiDir().resolve(".luarc.json")));
        assertTrue(Files.isRegularFile(ConfigManager.getProfilePath("system/notifications")));
        assertFalse(ConfigManager.hasProfile("system/notifications"));
        assertEquals(List.of("system/keybinds", "system/notifications"), ConfigManager.getSystemScripts());
        String settings = Files.readString(ConfigManager.MOD_CONFIG_DIR.resolve(".luarc.json"));
        assertEquals("./api", com.google.gson.JsonParser.parseString(settings).getAsJsonObject()
                .getAsJsonArray("Lua.workspace.library").get(0).getAsString());

        Files.writeString(ConfigManager.getProfilePath("system/notifications"), "custom notifications");
        Files.writeString(ConfigManager.MOD_CONFIG_DIR.resolve(".luarc.json"), "custom settings");
        Files.writeString(ConfigManager.getScriptsDir().resolve("Welcome Profile.lua"), "custom profile");
        ConfigInstaller.generateDefaults();

        assertEquals("custom notifications", Files.readString(ConfigManager.getProfilePath("system/notifications")));
        assertFalse(ConfigManager.hasProfile("system/notifications"));
        assertEquals("custom settings", Files.readString(ConfigManager.MOD_CONFIG_DIR.resolve(".luarc.json")));
        assertEquals("custom profile", Files.readString(ConfigManager.getScriptsDir().resolve("Welcome Profile.lua")));
    }

    @Test
    void explicitExampleGenerationRestoresFilesWithoutResettingProfileSettings() throws Exception {
        ConfigManager.setGenerateExampleProfiles(false);
        Path welcome = ConfigManager.getProfilePath("Welcome Profile");
        Path fun = ConfigManager.getProfilePath("fun");

        assertEquals(2, ConfigInstaller.generateExamples(false));
        String bundledWelcome = Files.readString(welcome);
        ConfigManager.setProfileActive("Welcome Profile", false);
        ConfigManager.setProfileHidden("Welcome Profile", true);
        ConfigManager.setProfileKeybind("Welcome Profile", "key.keyboard.k");
        String configuredProfiles = Files.readString(ConfigManager.JSON_CONFIG);

        Files.writeString(welcome, "custom welcome");
        Files.delete(fun);
        assertEquals(1, ConfigInstaller.generateExamples(false));
        assertEquals("custom welcome", Files.readString(welcome));
        assertTrue(Files.isRegularFile(fun));

        assertEquals(2, ConfigInstaller.generateExamples(true));
        assertEquals(bundledWelcome, Files.readString(welcome));
        assertEquals(configuredProfiles, Files.readString(ConfigManager.JSON_CONFIG));
        assertFalse(ConfigManager.isGenerateExampleProfilesEnabled());
    }

    @Test
    void explicitGenerationHonorsForceForStubSystemAndEditorFiles() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        registry.freeze();
        Path stub = ConfigManager.getApiDir().resolve("lh.lua");
        Path notifications = ConfigManager.getProfilePath("system/notifications");
        Path keybinds = ConfigManager.getProfilePath("system/keybinds");
        Path luarc = ConfigManager.getModConfigDir().resolve(".luarc.json");

        assertTrue(ConfigInstaller.generateStub(registry, false));
        assertEquals(2, ConfigInstaller.generateSystem(false));
        assertTrue(ConfigInstaller.generateLuarc(false));
        List<Path> targets = List.of(stub, notifications, keybinds, luarc);
        var originals = new ArrayList<String>();
        for (Path target : targets) {
            originals.add(Files.readString(target));
            Files.writeString(target, "custom content");
        }

        assertFalse(ConfigInstaller.generateStub(registry, false));
        assertEquals(0, ConfigInstaller.generateSystem(false));
        assertFalse(ConfigInstaller.generateLuarc(false));
        for (Path target : targets) assertEquals("custom content", Files.readString(target));

        Files.delete(keybinds);
        assertEquals(1, ConfigInstaller.generateSystem(false));
        assertEquals(originals.get(2), Files.readString(keybinds));
        assertEquals("custom content", Files.readString(notifications));

        assertTrue(ConfigInstaller.generateStub(registry, true));
        assertEquals(2, ConfigInstaller.generateSystem(true));
        assertTrue(ConfigInstaller.generateLuarc(true));
        for (int index = 0; index < targets.size(); index++) {
            assertEquals(originals.get(index), Files.readString(targets.get(index)));
        }

        Files.writeString(stub, "outdated stub");
        ConfigInstaller.updateStub(registry);
        assertEquals(originals.getFirst(), Files.readString(stub));
        assertEquals(originalJson, Files.readString(ConfigManager.JSON_CONFIG));
    }

    @Test
    void systemKeybindsToggleMatchingProfilesOnlyOutsideScreens() throws Exception {
        String key = "key.keyboard.j";
        String mouse = "key.mouse.middle";
        Files.writeString(ConfigManager.getProfilePath("First"), "");
        Files.writeString(ConfigManager.getProfilePath("Second"), "");
        ConfigInstaller.copyFromResource("/assets/luahud/lua/system/keybinds.lua", ConfigManager.SYSTEM_DIR, false);
        ConfigManager.setProfileKeybind("First", key);
        ConfigManager.setProfileKeybind("Second", key);
        ConfigManager.setProfileActive("Second", false);

        AtomicBoolean screenOpen = new AtomicBoolean(true);
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        api.event("key-press", RegistryIds.KEY, "");
        var error = ErrorModel.register(api).type();
        api.event("error", error, "");
        var profile = ProfileModel.register(api).type();
        api.event("profile-enable", profile, "");
        api.event("profile-disable", profile, "");
        api.root().namespace("display", display -> display.bool("isScreenOpen", "", screenOpen::get));
        LuaHUDModule.register(api, api.model("Mod", ModMetadata.class), profile, error);
        registry.addEventFunctions();
        registry.freeze();
        Engine engine = RuntimeTestSupport.inWorldEngine(registry);
        EventDispatcher.attach(engine);
        try {
            engine.checkForUpdates();
            engine.fireEvent("key-press", key);
            assertTrue(ConfigManager.getProfiles().getFirst().isActive());
            assertFalse(ConfigManager.getProfiles().getLast().isActive());

            screenOpen.set(false);
            engine.fireEvent("key-press", key);
            assertFalse(ConfigManager.getProfiles().getFirst().isActive());
            assertTrue(ConfigManager.getProfiles().getLast().isActive());

            ConfigManager.setProfileKeybind("First", mouse);
            engine.checkForUpdates();
            engine.fireEvent("key-press", mouse);
            ConfigManager.load();
            assertTrue(ConfigManager.getProfiles().getFirst().isActive());
            assertTrue(ConfigManager.getProfiles().getLast().isActive());
        } finally {
            engine.shutdown();
            EventDispatcher.attach(null);
            ErrorManager.beginProfileReload();
        }
    }

    @Test
    void watcherOnlyDiscoversProfilesInsideProfilesDirectory() throws Exception {
        Files.writeString(ConfigManager.MOD_CONFIG_DIR.resolve("Root.lua"), "root script");
        Files.createDirectories(ConfigManager.getApiDir());
        Files.writeString(ConfigManager.getApiDir().resolve("lh.lua"), "api definitions");
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            assertEquals(List.of("First", "Second"), names());
            Files.writeString(ConfigManager.MOD_CONFIG_DIR.resolve("Another Root.lua"), "root script");
            Files.writeString(ConfigManager.getApiDir().resolve("addon.lua"), "addon definitions");
            Files.writeString(ConfigManager.getScriptsDir().resolve("Third.lua"), "third script");
            await(() -> ConfigManager.hasProfile("Third"));

            assertEquals(List.of("First", "Second", "Third"), names());
        } finally {
            watcher.stop();
        }
    }

    @Test
    void watcherTracksSystemScriptsWithoutCreatingProfiles() throws Exception {
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            Path script = ConfigManager.getProfilePath("system/custom");
            Files.writeString(script, "-- custom");
            await(watcher::consumeReloadSignal);
            assertTrue(watcher.consumeChangedProfiles().contains("system/custom"));
            assertEquals(List.of("First", "Second"), names());
            Files.writeString(script, "-- edited");
            await(watcher::consumeReloadSignal);
            assertTrue(watcher.consumeChangedProfiles().contains("system/custom"));
            assertEquals(List.of("First", "Second"), names());
            Files.delete(script);
            await(watcher::consumeReloadSignal);
            assertTrue(watcher.consumeChangedProfiles().contains("system/custom"));
            assertEquals(List.of("First", "Second"), names());
        } finally {
            watcher.stop();
        }
    }

    @Test
    void oldSystemProfileSettingsAreDiscardedOnLoad() throws Exception {
        ConfigData oldConfig = new ConfigData();
        ConfigData.ProfileData system = new ConfigData.ProfileData("system/notifications");
        system.setActive(false);
        oldConfig.profiles.add(system);
        Files.writeString(ConfigManager.JSON_CONFIG, new Gson().toJson(oldConfig));

        ConfigManager.load();

        assertTrue(ConfigManager.getProfiles().isEmpty());
        assertFalse(Files.readString(ConfigManager.JSON_CONFIG).contains("system/notifications"));
    }

    @Test
    void failedRenameKeepsMemoryAndJsonUnchanged() throws Exception {
        Files.delete(ConfigManager.PROFILES_DIR.resolve("First.lua"));

        ConfigManager.renameProfile("First", "Renamed");

        assertUnchanged();
        assertEquals(originalJson, Files.readString(ConfigManager.JSON_CONFIG));
    }

    @Test
    void renameNeverOverwritesAnExistingScript() throws Exception {
        Path target = ConfigManager.PROFILES_DIR.resolve("Renamed.lua");
        Files.writeString(target, "unregistered script");

        ConfigManager.renameProfile("First", "Renamed");

        assertUnchanged();
        assertEquals("unregistered script", Files.readString(target));
        assertEquals("first script", Files.readString(ConfigManager.PROFILES_DIR.resolve("First.lua")));
    }

    @Test
    void failedJsonWriteRestoresRenamedScript() throws Exception {
        blockJsonWrite();

        ConfigManager.renameProfile("First", "Renamed");

        assertUnchanged();
        assertEquals("first script", Files.readString(ConfigManager.PROFILES_DIR.resolve("First.lua")));
        assertFalse(Files.exists(ConfigManager.PROFILES_DIR.resolve("Renamed.lua")));
    }

    @Test
    void failedDeleteKeepsProfileRegistered() throws Exception {
        Path script = ConfigManager.PROFILES_DIR.resolve("First.lua");
        Files.delete(script);
        Files.createDirectory(script);
        Files.writeString(script.resolve("child"), "cannot delete as a file");

        ConfigManager.deleteProfile("First");

        assertUnchanged();
        assertEquals(originalJson, Files.readString(ConfigManager.JSON_CONFIG));
        assertTrue(Files.exists(script.resolve("child")));
    }

    @Test
    void failedJsonWriteRestoresDeletedScript() throws Exception {
        blockJsonWrite();

        ConfigManager.deleteProfile("First");

        assertUnchanged();
        assertEquals("first script", Files.readString(ConfigManager.PROFILES_DIR.resolve("First.lua")));
        try (var files = Files.list(ConfigManager.PROFILES_DIR)) {
            assertEquals(2, files.count());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("settingChanges")
    void failedJsonWriteLeavesSettingsAndRevisionsUnchanged(String name, Runnable change) throws Exception {
        blockJsonWrite();

        change.run();

        assertUnchanged();
        assertFalse(ConfigManager.isShowHiddenFilesEnabled());
        assertTrue(ConfigManager.isGenerateExampleProfilesEnabled());
        ConfigData.ProfileData first = ConfigManager.getProfiles().getFirst();
        assertTrue(first.isActive());
        assertFalse(first.isHidden());
        assertEquals("key.keyboard.unknown", first.getKeybind());
        assertTrue(Files.exists(ConfigManager.JSON_CONFIG.resolve("blocker")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("successfulSettingChanges")
    void successfulChangesNotifyOnlyAffectedConsumers(String name, Runnable change,
                                                       boolean profilesChanged, boolean reload) throws Exception {
        change.run();

        assertEquals(revision + (profilesChanged ? 1 : 0), ConfigManager.getProfileRevision());
        assertEquals(reload, ConfigManager.consumeProfileReloadSignal());
        assertFalse(ConfigManager.consumeProfileReloadSignal());
        Gson gson = new Gson();
        ConfigData saved = gson.fromJson(Files.readString(ConfigManager.JSON_CONFIG), ConfigData.class);
        assertEquals(ConfigManager.isShowHiddenFilesEnabled(), saved.showHiddenFiles);
        assertEquals(ConfigManager.isGenerateExampleProfilesEnabled(), saved.generateExampleProfiles);
        assertEquals(gson.toJson(ConfigManager.getProfiles()), gson.toJson(saved.profiles));
    }

    private static Stream<Arguments> successfulSettingChanges() {
        return Stream.of(
                Arguments.of("show hidden files", (Runnable) () -> ConfigManager.setShowHiddenFiles(true), true, false),
                Arguments.of("example profiles", (Runnable) () -> ConfigManager.setGenerateExampleProfiles(false), false, false),
                Arguments.of("active profile", (Runnable) () -> ConfigManager.setProfileActive("First", false), true, true),
                Arguments.of("hidden profile", (Runnable) () -> ConfigManager.setProfileHidden("First", true), true, false),
                Arguments.of("profile keybind", (Runnable) () -> ConfigManager.setProfileKeybind("First", "key.keyboard.a"), true, false),
                Arguments.of("profile order", (Runnable) () -> ConfigManager.moveProfile("First", 1), true, true),
                Arguments.of("remove profile", (Runnable) () -> ConfigManager.removeProfile("First"), true, true),
                Arguments.of("add profile", (Runnable) () -> ConfigManager.addProfile("Third"), true, true));
    }

    @Test
    void unchangedSettingsDoNotWriteOrNotify() throws Exception {
        ConfigManager.setShowHiddenFiles(false);
        ConfigManager.setGenerateExampleProfiles(true);
        ConfigManager.setProfileActive("First", true);
        ConfigManager.setProfileHidden("First", false);
        ConfigManager.setProfileKeybind("First", "key.keyboard.unknown");

        assertUnchanged();
        assertEquals(originalJson, Files.readString(ConfigManager.JSON_CONFIG));
    }

    private static Stream<Arguments> settingChanges() {
        return Stream.of(
                settingChange("show hidden files", () -> ConfigManager.setShowHiddenFiles(true)),
                settingChange("example profiles", () -> ConfigManager.setGenerateExampleProfiles(false)),
                settingChange("active profile", () -> ConfigManager.setProfileActive("First", false)),
                settingChange("hidden profile", () -> ConfigManager.setProfileHidden("First", true)),
                settingChange("profile keybind", () -> ConfigManager.setProfileKeybind("First", "key.keyboard.a")),
                settingChange("profile order", () -> ConfigManager.moveProfile("First", 1)),
                settingChange("remove profile", () -> ConfigManager.removeProfile("First")),
                settingChange("add profile", () -> ConfigManager.addProfile("Third")));
    }

    private static Arguments settingChange(String name, Runnable change) {
        return Arguments.of(name, change);
    }

    @Test
    void successfulRenameCommitsBothFilesAndSignals() throws Exception {
        ConfigManager.renameProfile("First", "Second");

        assertEquals(List.of("Second (1)", "Second"), names());
        assertFalse(Files.exists(ConfigManager.PROFILES_DIR.resolve("First.lua")));
        assertEquals("first script", Files.readString(ConfigManager.PROFILES_DIR.resolve("Second (1).lua")));
        assertCommittedProfilesAndSignals();
    }

    @Test
    void successfulDeleteCommitsBothFilesAndSignals() throws Exception {
        ConfigManager.deleteProfile("First");

        assertEquals(List.of("Second"), names());
        assertFalse(Files.exists(ConfigManager.PROFILES_DIR.resolve("First.lua")));
        assertCommittedProfilesAndSignals();
        try (var files = Files.list(ConfigManager.PROFILES_DIR)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void missingScriptCanStillBeRemovedFromConfig() throws Exception {
        Files.delete(ConfigManager.PROFILES_DIR.resolve("First.lua"));

        ConfigManager.deleteProfile("First");

        assertEquals(List.of("Second"), names());
        assertCommittedProfilesAndSignals();
    }

    @Test
    void addedProfileUsesUniqueNameAndDoesNotRetainCallerReference() throws Exception {
        ConfigData.ProfileData supplied = new ConfigData.ProfileData("Unrelated");
        ConfigManager.addProfile("First", supplied);
        supplied.setName("Mutated");
        supplied.setActive(false);

        assertEquals(List.of("First", "Second", "First (1)"), names());
        assertTrue(ConfigManager.getProfiles().getLast().isActive());
        assertCommittedProfilesAndSignals();
    }

    @Test
    void createdProfileHasUniqueNameAndEmptyScript() throws Exception {
        Files.writeString(ConfigManager.PROFILES_DIR.resolve("New Profile.lua"), "unregistered");

        ConfigManager.createProfile("New Profile");

        assertEquals(List.of("First", "Second", "New Profile (1)"), names());
        Path script = ConfigManager.PROFILES_DIR.resolve("New Profile (1).lua");
        assertTrue(Files.isRegularFile(script));
        assertEquals("", Files.readString(script));
        assertCommittedProfilesAndSignals();
    }

    @Test
    void failedJsonWriteRemovesCreatedScript() throws Exception {
        blockJsonWrite();

        ConfigManager.createProfile("New Profile");

        assertUnchanged();
        assertFalse(Files.exists(ConfigManager.PROFILES_DIR.resolve("New Profile.lua")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", ".", "..", "../Outside", "nested/Profile", "..\\Outside", "/tmp/Outside", "nul\u0000name"})
    void invalidNamesNeverChangeFilesOrConfiguration(String name) throws Exception {
        ConfigManager.createProfile(name);
        ConfigManager.addProfile(name);
        ConfigManager.renameProfile("First", name);

        assertUnchanged();
        assertEquals(originalJson, Files.readString(ConfigManager.JSON_CONFIG));
        assertEquals("first script", Files.readString(ConfigManager.PROFILES_DIR.resolve("First.lua")));
    }

    @Test
    void largeNumericSuffixCanBeIncrementedWithoutOverflow() {
        ConfigManager.addProfile("Profile (2147483647)");
        ConfigManager.addProfile("Profile (2147483647)");
        ConfigManager.addProfile("Profile (99999999999999999999)");
        ConfigManager.addProfile("Profile (99999999999999999999)");

        assertTrue(ConfigManager.hasProfile("Profile (2147483648)"));
        assertTrue(ConfigManager.hasProfile("Profile (100000000000000000000)"));
    }

    @Test
    void loadingNormalizesUnsafeNamesAndInvalidKeybindsOnDisk() throws Exception {
        ConfigData initial = new ConfigData();
        initial.profiles.add(new ConfigData.ProfileData("../Outside"));
        ConfigData.ProfileData valid = new ConfigData.ProfileData("First");
        valid.setKeybind("key.keyboard.invalid");
        initial.profiles.add(valid);
        Files.writeString(ConfigManager.JSON_CONFIG, new Gson().toJson(initial));

        ConfigManager.load();

        assertEquals(List.of("First"), names());
        assertEquals("key.keyboard.unknown", ConfigManager.getProfiles().getFirst().getKeybind());
        ConfigData saved = new Gson().fromJson(Files.readString(ConfigManager.JSON_CONFIG), ConfigData.class);
        assertEquals(1, saved.profiles.size());
        assertEquals("key.keyboard.unknown", saved.profiles.getFirst().getKeybind());
    }

    @Test
    void editorSavePreservesProfileSettingsAndOrder() throws Exception {
        ConfigManager.setProfileActive("First", false);
        ConfigManager.setProfileHidden("First", true);
        ConfigManager.setProfileKeybind("First", "key.keyboard.a");
        ConfigManager.consumeProfileReloadSignal();
        long beforeSave = ConfigManager.getProfileRevision();
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            Path script = ConfigManager.PROFILES_DIR.resolve("First.lua");
            Files.delete(script);
            Thread.sleep(50); // A save may span multiple WatchService event batches.
            Files.writeString(script, "updated script");
            await(watcher::consumeReloadSignal);

            assertEquals(List.of("First", "Second"), names());
            ConfigData.ProfileData first = ConfigManager.getProfiles().getFirst();
            assertFalse(first.isActive());
            assertTrue(first.isHidden());
            assertEquals("key.keyboard.a", first.getKeybind());
            assertEquals(beforeSave, ConfigManager.getProfileRevision());
        } finally {
            watcher.stop();
        }
    }

    @Test
    void watcherDetectsRealCreationAndDeletionButIgnoresDirectories() throws Exception {
        Files.createDirectory(ConfigManager.PROFILES_DIR.resolve("Directory.lua"));
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            assertFalse(ConfigManager.hasProfile("Directory"));
            Files.writeString(ConfigManager.PROFILES_DIR.resolve("Third.lua"), "third script");
            await(() -> ConfigManager.hasProfile("Third"));
            Files.delete(ConfigManager.PROFILES_DIR.resolve("First.lua"));
            Files.createDirectory(ConfigManager.PROFILES_DIR.resolve("First.lua"));
            await(() -> !ConfigManager.hasProfile("First"));

            assertEquals(List.of("Second", "Third"), names());
        } finally {
            watcher.stop();
        }
    }

    @Test void manifestEditsAdvanceTheFileRevisionWithoutChangingTheProfileList() throws Exception {
        Path folder = Files.createDirectory(ConfigManager.PROFILES_DIR.resolve("Example"));
        Files.writeString(folder.resolve("main.lua"), "");
        Path manifest = Files.writeString(folder.resolve("pack.json"), "{\"packFormat\":1}");
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            long filesRevision = ConfigManager.getProfileFilesRevision();
            long profilesRevision = ConfigManager.getProfileRevision();
            Files.writeString(manifest, "{\"packFormat\":1,\"settings\":[]}");
            await(watcher::consumeReloadSignal);
            assertEquals(Set.of("pack/Example"), watcher.consumeChangedProfiles());
            assertTrue(ConfigManager.getProfileFilesRevision() > filesRevision);
            assertEquals(profilesRevision, ConfigManager.getProfileRevision());
        } finally {
            watcher.stop();
        }
    }

    @Test void invalidArchiveRetainsSettingsAndStorageAcrossWatcherRestartAndRepair() throws Exception {
        Path zip = ConfigManager.PROFILES_DIR.resolve("Example.zip");
        String id = "pack/Example.zip";
        writeHudPackZip(zip, true);
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            Path storage = ConfigManager.getProfileStoragePath(id);
            assertNotNull(storage);
            JsonObject settings = new JsonObject();
            settings.addProperty("enabled", false);
            assertTrue(ConfigManager.saveHudPackSettings(id, settings));
            ConfigManager.setProfileActive(id, false);
            Files.writeString(zip, "partial archive");
            await(watcher::consumeReloadSignal);
            assertEquals(Set.of(id), watcher.consumeChangedProfiles());
            assertEquals(storage, ConfigManager.getProfileStoragePath(id));
            watcher.stop();
            ConfigManager.load();
            watcher.start();
            assertEquals(settings, ConfigManager.getHudPackSettings(id));
            writeHudPackZip(zip, true);
            await(watcher::consumeReloadSignal);
            assertEquals(storage, ConfigManager.getProfileStoragePath(id));
            assertFalse(ConfigManager.getProfiles().getLast().isActive());
            Files.delete(zip);
            await(() -> !ConfigManager.hasProfile(id));
        } finally {
            watcher.stop();
        }
    }

    @Test void profileMethodsShareSettingsAndStorageAcrossScripts() throws Exception {
        String packId = "pack/Target";
        Path folder = Files.createDirectory(ConfigManager.getProfilePath(packId));
        Files.writeString(folder.resolve("pack.json"), """
                {"packFormat":1,"settings":[
                  {"key":"enabled","label":"Enabled","type":"boolean","default":true},
                  {"key":"accent","label":"Accent","type":"color","default":"ffff0000"}
                ]}
                """);
        Files.writeString(folder.resolve("main.lua"), """
                lh.on('tick', function()
                    assert(lh.profile.name == 'Target' and lh.profile.loaded and lh.profile.isHudPack)
                    assert(lh.profile:getStored('score') == 7)
                    assert(lh.profile:getSetting('enabled') == false)
                    assert(lh.profile:getSetting('accent') == 0xFF010203)
                    lh.profile:removeStored('score')
                end)
                """);
        Files.writeString(ConfigManager.getProfilePath("First"), """
                lh.on('tick', function()
                    assert(lh.profile.name == 'First' and lh.profile.loaded and lh.profile.isHudPack == false)
                    local target = lh.luahud.profiles[3]
                    assert(target.name == 'Target' and target.isHudPack)
                    assert(not pcall(target.setSetting, target, 'enabled', 'false'))
                    assert(not pcall(target.setSetting, target, 'unknown', true))
                    assert(not pcall(target.setSetting, target, 'accent', 0x100000000))
                    target:setSetting('enabled', false)
                    target:setSetting('accent', 0xFF010203)
                    target:setStored('score', 7)
                end)
                """);
        Files.writeString(ConfigManager.getProfilePath("Second"), "");
        ConfigManager.addDiscoveredProfile(packId);
        ConfigManager.setProfileActive(packId, false);

        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreApi.register(registry);
        registry.freeze();
        Engine engine = RuntimeTestSupport.inWorldEngine(registry);
        EventDispatcher.attach(engine);
        Path storage = ConfigManager.getProfileStoragePath(packId);
        try {
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertFalse(ConfigManager.getHudPackSettings(packId).get("enabled").getAsBoolean());
            assertEquals("ff010203", ConfigManager.getHudPackSettings(packId).get("accent").getAsString());
            assertTrue(Files.readString(storage).contains("\"score\": 7"));

            ConfigManager.setProfileActive(packId, true);
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertEquals("{}", Files.readString(storage).trim());

            ConfigManager.load();
            assertFalse(ConfigManager.getHudPackSettings(packId).get("enabled").getAsBoolean());
            assertEquals("ff010203", ConfigManager.getHudPackSettings(packId).get("accent").getAsString());
        } finally {
            engine.shutdown();
            EventDispatcher.attach(null);
            ErrorManager.beginProfileReload();
        }
    }

    @Test void profileTogglesPublishAfterLoadAndDisposalAndPreserveCallbackOrder() throws Exception {
        Files.createDirectories(ConfigManager.SYSTEM_DIR);
        Files.writeString(ConfigManager.getProfilePath("First"), """
                lh.on('tick', function() lh.capture('first') end)
                lh.on(1, 'tick', function() lh.capture('timer') end)
                error('failed after registration')
                """);
        Files.writeString(ConfigManager.getProfilePath("Second"), """
                local ticks = 0
                lh.on('tick', function() ticks = ticks + 1; lh.capture('second' .. ticks) end)
                lh.on('profile-enable', function(p) lh.capture('enable:' .. p.name .. ':' .. tostring(p.loaded)) end)
                lh.on('profile-disable', function(p) lh.capture('disable:' .. p.name .. ':' .. tostring(p.loaded)) end)
                """);
        List<String> calls = new ArrayList<>();
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        api.event("tick", "");
        api.event("error", ErrorModel.register(api).type(), "");
        var profile = ProfileModel.register(api).type();
        api.event("profile-enable", profile, "");
        api.event("profile-disable", profile, "");
        api.event("profile-reload", profile, "");
        var capture = api.root().function("capture", LuaType.nil(), "");
        var value = capture.parameter("value", LuaType.string(), "");
        capture.call(args -> { calls.add(args.get(value)); return null; });
        registry.addEventFunctions();
        registry.freeze();
        Engine engine = RuntimeTestSupport.inWorldEngine(registry);
        try {
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertEquals(List.of("second1"), calls);
            calls.clear();
            ConfigManager.setProfileActive("First", false);
            engine.checkForUpdates();
            assertEquals(List.of("disable:First:false"), calls);
            calls.clear();
            Files.writeString(ConfigManager.getProfilePath("First"), """
                    lh.on('tick', function() lh.capture('first') end)
                    lh.on('profile-enable', function(p) lh.capture('self-enable:' .. tostring(p.loaded)) end)
                    lh.on('profile-disable', function() lh.capture('self-disable') end)
                    """);
            ConfigManager.setProfileActive("First", true);
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertEquals(List.of("self-enable:true", "enable:First:true", "first", "second2"), calls);
            calls.clear();
            ConfigManager.moveProfile("First", 1);
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertEquals(List.of("second3", "first"), calls);
            calls.clear();
            ConfigManager.setProfileActive("First", false);
            engine.checkForUpdates();
            assertEquals(List.of("disable:First:false"), calls);
        } finally {
            engine.shutdown();
            ErrorManager.beginProfileReload();
        }
        assertFalse(engine.isReady());
    }

    @Test void watcherDiscoversFolderAndZipAndTracksNestedChangesAsOneHud() throws Exception {
        Path folder = Files.createDirectory(ConfigManager.PROFILES_DIR.resolve("First"));
        Path modules = Files.createDirectory(folder.resolve("widgets"));
        Path script = Files.writeString(modules.resolve("health.lua"), "return 'first'");
        Path zip = ConfigManager.PROFILES_DIR.resolve("First.zip");
        Files.writeString(folder.resolve("pack.json"), "{\"packFormat\":1}");
        writeHudPackZip(zip, false);
        FileWatcher watcher = new FileWatcher();
        watcher.start();
        try {
            assertEquals(List.of("First", "Second"), names());
            Files.writeString(folder.resolve("main.lua"), "require('widgets.health')");
            writeHudPackZip(zip, true);
            await(watcher::consumeReloadSignal);
            assertEquals(4, names().size());
            assertTrue(names().containsAll(List.of("pack/First", "pack/First.zip")));
            assertEquals("First.zip", ConfigManager.profileDisplayName("pack/First.zip"));
            watcher.consumeChangedProfiles();

            Files.writeString(script, "return 'updated'");
            await(watcher::consumeReloadSignal);
            assertEquals(Set.of("pack/First"), watcher.consumeChangedProfiles());

            ConfigManager.renameProfile("pack/First.zip", "Archive");
            assertTrue(Files.isRegularFile(ConfigManager.PROFILES_DIR.resolve("Archive.zip")));
            ConfigManager.renameProfile("pack/First", "Renamed pack");
            await(watcher::consumeReloadSignal);
            watcher.consumeChangedProfiles();
            Path renamed = ConfigManager.PROFILES_DIR.resolve("Renamed pack");
            Files.writeString(renamed.resolve("widgets/health.lua"), "return 'renamed'");
            await(watcher::consumeReloadSignal);
            assertEquals(Set.of("pack/Renamed pack"), watcher.consumeChangedProfiles());

            ConfigManager.deleteProfile("pack/Renamed pack");
            assertFalse(Files.exists(renamed));
            assertTrue(Files.isRegularFile(ConfigManager.PROFILES_DIR.resolve("First.lua")));
        } finally {
            watcher.stop();
        }
    }

    @Test void packSettingsPersistIndependentlyAndRetainTheirValuesOnRename() throws Exception {
        String id = "pack/First";
        Path folder = Files.createDirectory(ConfigManager.PROFILES_DIR.resolve("First"));
        Files.writeString(folder.resolve("pack.json"), "{\"packFormat\":1}");
        Files.writeString(folder.resolve("main.lua"), "");
        ConfigManager.addDiscoveredProfile(id);
        ConfigManager.consumeProfileReloadSignal();

        JsonObject overrides = new JsonObject();
        overrides.addProperty("enabled", false);
        assertTrue(ConfigManager.saveHudPackSettings(id, overrides));
        assertTrue(ConfigManager.consumeProfileReloadSignal());
        overrides.addProperty("enabled", true);
        assertFalse(ConfigManager.getHudPackSettings(id).get("enabled").getAsBoolean());
        assertTrue(ConfigManager.getHudPackSettings("First").isEmpty());
        assertFalse(ConfigManager.saveHudPackSettings("First", overrides));

        ConfigManager.load();
        ConfigManager.renameProfile(id, "Renamed");
        assertFalse(ConfigManager.getHudPackSettings("pack/Renamed").get("enabled").getAsBoolean());
        assertTrue(ConfigManager.saveHudPackSettings("pack/Renamed", new JsonObject()));
        ConfigManager.load();
        assertTrue(ConfigManager.getHudPackSettings("pack/Renamed").isEmpty());
    }

    @Test void durationClockIsPersistedWhenMissingAndPreservedByOtherSettingChanges() throws Exception {
        Files.writeString(ConfigManager.JSON_CONFIG, "{}");
        ConfigManager.load();
        assertEquals("realTime", ConfigManager.getSectionDurationClock());
        assertTrue(Files.readString(ConfigManager.JSON_CONFIG).contains("sectionDurationClock"));
        Files.writeString(ConfigManager.JSON_CONFIG, "{\"sectionDurationClock\":\"gameTime\"}");
        ConfigManager.load();
        ConfigManager.setShowHiddenFiles(true);
        ConfigData saved = new Gson().fromJson(Files.readString(ConfigManager.JSON_CONFIG), ConfigData.class);
        assertEquals("gameTime", saved.sectionDurationClock);
    }

    private static void writeHudPackZip(Path zip, boolean withEntrypoint) throws Exception {
        try (var archive = new ZipOutputStream(Files.newOutputStream(zip))) {
            archive.putNextEntry(new ZipEntry("pack.json"));
            archive.write("{\"packFormat\":1}".getBytes(StandardCharsets.UTF_8));
            if (withEntrypoint) archive.putNextEntry(new ZipEntry("main.lua"));
        }
    }

    private static void await(BooleanSupplier condition) {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            while (!condition.getAsBoolean()) Thread.sleep(10);
        });
    }

    private void blockJsonWrite() throws Exception {
        // A nonempty directory fails replacement even when tests run as root.
        Files.delete(ConfigManager.JSON_CONFIG);
        Files.createDirectory(ConfigManager.JSON_CONFIG);
        Files.writeString(ConfigManager.JSON_CONFIG.resolve("blocker"), "preserve");
    }

    private List<String> names() {
        return ConfigManager.getProfiles().stream().map(ConfigData.ProfileData::getName).toList();
    }

    private void assertUnchanged() {
        assertEquals(List.of("First", "Second"), names());
        assertEquals(revision, ConfigManager.getProfileRevision());
        assertFalse(ConfigManager.consumeProfileReloadSignal());
    }

    private void assertCommittedProfilesAndSignals() throws Exception {
        ConfigData saved = new Gson().fromJson(Files.readString(ConfigManager.JSON_CONFIG), ConfigData.class);
        assertEquals(names(), saved.profiles.stream().map(ConfigData.ProfileData::getName).toList());
        assertEquals(revision + 1, ConfigManager.getProfileRevision());
        assertTrue(ConfigManager.consumeProfileReloadSignal());
        assertFalse(ConfigManager.consumeProfileReloadSignal());
    }
}
