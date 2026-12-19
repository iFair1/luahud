package dev.ifair.luahud.config;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.io.AtomicFileWriter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

import static dev.ifair.luahud.config.ConfigManager.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public class ConfigInstaller {
    private static final String LUA_SOURCE = "/assets/luahud/lua/";
    private static final String PROFILES_SOURCE = LUA_SOURCE + "profiles/";

    public static void generateDefaults() {
        try {
            Files.createDirectories(PROFILES_DIR);
            Files.createDirectories(SYSTEM_DIR);
            Files.createDirectories(API_DIR);
        } catch (IOException error) {
            ErrorManager.reportSystem("default config", error);
            return;
        }

        try {
            generateSystem(false);
        } catch (IOException error) {
            ErrorManager.reportSystem("default config", error);
        }

        if (ConfigManager.isGenerateExampleProfilesEnabled()) {
            try {
                generateExamples(false);
                ConfigManager.setGenerateExampleProfiles(false);
            } catch (IOException error) {
                ErrorManager.reportSystem("default config", error);
            }
        }

        try {
            generateLuarc(false);
        } catch (IOException error) {
            ErrorManager.reportSystem("default config", error);
        }
    }

    public static void updateStub(ApiRegistry api) throws IOException {
        StubGenerator.writeIfChanged(API_DIR.resolve("lh.lua"), StubGenerator.generate(api, true));
    }

    public static boolean generateStub(ApiRegistry api, boolean force) throws IOException {
        Path target = API_DIR.resolve("lh.lua");
        if (!force && Files.exists(target, NOFOLLOW_LINKS)) return false;
        return write(target, StubGenerator.generate(api, true).getBytes(StandardCharsets.UTF_8), force);
    }

    public static int generateSystem(boolean force) throws IOException {
        int written = 0;
        for (String file : new String[]{"keybinds.lua", "notifications.lua"}) {
            if (copyFromResource(LUA_SOURCE + "system/" + file, SYSTEM_DIR, force)) written++;
        }
        return written;
    }

    public static boolean generateLuarc(boolean force) throws IOException {
        return copyFromResource(LUA_SOURCE + "api/.luarc.json", MOD_CONFIG_DIR, force);
    }

    public static int generateExamples(boolean force) throws IOException {
        // Register new examples with their bundled settings before the watcher can discover them.
        synchronized (ConfigManager.class) {
            int written = generateExampleProfile("Welcome Profile", true, false, "key.keyboard.j", force);
            return written + generateExampleProfile("fun", false, true, "key.keyboard.unknown", force);
        }
    }

    static boolean copyFromResource(String resourcePath, Path targetDir, boolean force) throws IOException {
        try (var stream = ConfigInstaller.class.getResourceAsStream(resourcePath)) {
            if (stream == null) throw new IllegalStateException("Resource not found: " + resourcePath);
            String fileName = resourcePath.substring(resourcePath.lastIndexOf('/') + 1);
            return write(targetDir.resolve(fileName), stream.readAllBytes(), force);
        }
    }

    private static boolean write(Path target, byte[] content, boolean force) throws IOException {
        if (force) {
            if (Files.isDirectory(target, NOFOLLOW_LINKS)) {
                throw new IOException("Cannot replace directory: " + target);
            }
            AtomicFileWriter.write(target, content, AtomicFileWriter.Atomicity.PREFERRED);
        } else {
            Files.createDirectories(target.getParent());
            try {
                Files.copy(new ByteArrayInputStream(content), target);
            } catch (FileAlreadyExistsException ignored) {
                return false;
            }
        }
        return true;
    }

    private static int generateExampleProfile(String name, boolean active, boolean hidden, String keybind, boolean force)
            throws IOException {
        String fileName = name + ".lua";
        boolean written = copyFromResource(PROFILES_SOURCE + fileName, PROFILES_DIR, force);
        if (Files.isRegularFile(PROFILES_DIR.resolve(fileName)) && !ConfigManager.hasProfile(name)) {
            ConfigData.ProfileData profile = new ConfigData.ProfileData(name);
            profile.setActive(active);
            profile.setHidden(hidden);
            profile.setKeybind(keybind);
            ConfigManager.addProfile(name, profile);
            if (!ConfigManager.hasProfile(name)) throw new IOException("Could not register example profile: " + name);
        }
        return written ? 1 : 0;
    }
}
