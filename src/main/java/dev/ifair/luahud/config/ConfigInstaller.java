package dev.ifair.luahud.config;

import dev.ifair.luahud.error.ErrorManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

import static dev.ifair.luahud.config.ConfigManager.*;

public class ConfigInstaller {
    private static final String LUA_SOURCE = "/assets/luahud/lua/";
    private static final String PROFILES_SOURCE = LUA_SOURCE + "profiles/";
    private static final String SYSTEM_SOURCE = LUA_SOURCE + "system/";

    public static void generateDefaults() {

        try {
            Files.createDirectories(PROFILES_DIR);
            Files.createDirectories(SYSTEM_DIR);
            Files.createDirectories(API_DIR);
        } catch (IOException e) {
            ErrorManager.reportSystem("default config", e);
            return;
        }

        copyFromResourceIfAbsent(SYSTEM_SOURCE + "notifications.lua", SYSTEM_DIR);

        if (ConfigManager.isGenerateExampleProfilesEnabled()) {
            generateExampleProfile("Welcome Profile", true, false, "key.keyboard.j");
            generateExampleProfile("fun", false, true);
            // other default profiles will come here

            ConfigManager.setGenerateExampleProfiles(false);
        }

        copyFromResourceIfAbsent(LUA_SOURCE + "api/.luarc.json", MOD_CONFIG_DIR);
    }

    static void copyFromResourceIfAbsent(String resourcePath, Path targetDir) {
        try (InputStream stream = ConfigInstaller.class.getResourceAsStream(resourcePath)) {
            if (stream == null) throw new IllegalStateException("Resource not found: " + resourcePath); // If it's null, then me (the developer) made the mistake, so I should fail-fast

            String fileName = resourcePath.contains("/")
                    ? resourcePath.substring(resourcePath.lastIndexOf("/") + 1)
                    : resourcePath;

            Path targetFile = targetDir.resolve(fileName);

            Files.copy(stream, targetFile);
        } catch (FileAlreadyExistsException ignored) {
            // Preserve user changes to files installed on an earlier run.
        } catch (IOException e) {
            ErrorManager.reportSystem("default config", e);
        }
    }

    private static void generateExampleProfile(String name, boolean active, boolean hidden) {
        generateExampleProfile(name, active, hidden, "key.keyboard.unknown");
    }

    private static void generateExampleProfile(String name, boolean active, boolean hidden, String keybind) {
        String nameWithExtension = name + ".lua";
        copyFromResourceIfAbsent(PROFILES_SOURCE + nameWithExtension, PROFILES_DIR);
        if (Files.isRegularFile(PROFILES_DIR.resolve(nameWithExtension))
        && !ConfigManager.hasProfile(name)) {
            ConfigData.ProfileData newProfile = new ConfigData.ProfileData(name);
            newProfile.setActive(active);
            newProfile.setHidden(hidden);
            newProfile.setKeybind(keybind);

            ConfigManager.addProfile(name, newProfile);
        }
    }
}
