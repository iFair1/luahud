package dev.ifair.luahud.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.io.AtomicFileWriter;
import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ConfigManager {
    static final Path CONFIG_DIR = FabricLoader.getInstance().getConfigDir();
    static final Path MOD_CONFIG_DIR = CONFIG_DIR.resolve("luahud");
    static final Path SYSTEM_DIR = MOD_CONFIG_DIR.resolve("system");
    static final Path PROFILES_DIR = MOD_CONFIG_DIR.resolve("profiles");
    static final Path API_DIR = MOD_CONFIG_DIR.resolve("api");
    static final Path JSON_CONFIG = CONFIG_DIR.resolve("luahud.json");

    private static final Pattern PROFILE_SUFFIX = Pattern.compile("^(.*)\\((\\d+)\\)$");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final AtomicBoolean profileReloadNeeded = new AtomicBoolean(false);
    private static ConfigData config = new ConfigData();
    private static long profileRevision;
    private static long profileKeybindRevision;
    private static volatile long profileFilesRevision;

    private enum Change { PROFILES, KEYBINDS, RELOAD }

    public static synchronized void load() {
        boolean saveNormalizedConfig = false;
        if (Files.notExists(JSON_CONFIG)) {
            config = new ConfigData();
            save();
            profileRevision++;
            profileKeybindRevision++;
            return;
        }

        try (BufferedReader reader = Files.newBufferedReader(JSON_CONFIG)) {
            JsonElement document = JsonParser.parseReader(reader);
            ConfigData loaded = GSON.fromJson(document, ConfigData.class);
            config = (loaded != null) ? loaded : new ConfigData();
            if (config.profiles == null) config.profiles = new ConfigData().profiles;
            boolean removedProfiles = config.profiles.removeIf(profile -> profile == null
                    || !ConfigData.isValidProfileName(profileDisplayName(profile.getName())));
            saveNormalizedConfig = document == null
                    || !document.isJsonObject()
                    || !document.getAsJsonObject().has("luaTimeoutMs")
                    || !document.getAsJsonObject().has("sectionDurationClock");
            saveNormalizedConfig |= config.normalize();
            saveNormalizedConfig |= removedProfiles;
            var storageIds = new HashSet<UUID>();
            for (ConfigData.ProfileData profile : config.profiles) {
                saveNormalizedConfig |= profile.normalize();
                UUID storageId = profile.getStorageId();
                if (storageId == null || !storageIds.add(storageId)) {
                    profile.assignStorageId();
                    storageIds.add(profile.getStorageId());
                    saveNormalizedConfig = true;
                }
            }

        } catch (IOException e) {
            ErrorManager.reportSystem("config read", e);
        } catch (JsonSyntaxException e) {
            ErrorManager.reportSystem("config read", e);
            config = new ConfigData();
        }
        if (saveNormalizedConfig) save();
        profileRevision++;
        profileKeybindRevision++;
    }

    private static void save() {
        persist(config);
    }

    private static boolean persist(ConfigData candidate) {
        try {
            AtomicFileWriter.write(JSON_CONFIG, GSON.toJson(candidate).getBytes(StandardCharsets.UTF_8),
                    AtomicFileWriter.Atomicity.PREFERRED);
            return true;
        } catch (IOException error) {
            ErrorManager.reportSystem("config write", error);
            return false;
        }
    }

    private static boolean commit(ConfigData candidate, Change... changes) {
        if (!persist(candidate)) return false;
        config = candidate;
        for (Change change : changes) {
            switch (change) {
                case PROFILES -> profileRevision++;
                case KEYBINDS -> profileKeybindRevision++;
                case RELOAD -> profileReloadNeeded.set(true);
            }
        }
        return true;
    }

    private static void updateConfig(Consumer<ConfigData> update, Change... changes) {
        ConfigData candidate = copyConfig();
        update.accept(candidate);
        commit(candidate, changes);
    }

    private static ConfigData copyConfig() {
        ConfigData copy = new ConfigData();
        copy.showHiddenFiles = config.showHiddenFiles;
        copy.generateExampleProfiles = config.generateExampleProfiles;
        copy.luaTimeoutMs = config.luaTimeoutMs;
        copy.sectionDurationClock = config.sectionDurationClock;
        config.profiles.forEach(profile -> copy.profiles.add(profile.copy()));
        return copy;
    }

    /** System scripts have runtime owners, but no configurable profile entries. */
    public static List<String> getSystemScripts() {
        return ProfileFiles.systemScripts(SYSTEM_DIR);
    }

    public static Path getProfilePath(String name) {
        return ProfileId.parse(name).resolve(PROFILES_DIR, SYSTEM_DIR);
    }

    public static boolean isHudPack(String name) {
        return ConfigData.isHudPack(name);
    }

    public static String profileDisplayName(String name) {
        return ConfigData.profileDisplayName(name);
    }

    public static Path getScriptsDir() {
        return PROFILES_DIR;
    }

    public static Path getModConfigDir() {
        return MOD_CONFIG_DIR;
    }

    public static Path getApiDir() {
        return API_DIR;
    }

    public static synchronized boolean isShowHiddenFilesEnabled() { return config.showHiddenFiles; }
    public static synchronized boolean isGenerateExampleProfilesEnabled() { return config.generateExampleProfiles; }
    public static synchronized int getLuaTimeoutMs() { return config.luaTimeoutMs; }
    public static synchronized String getSectionDurationClock() { return config.sectionDurationClock; }
    public static synchronized List<ConfigData.ProfileData> getProfiles() {
        List<ConfigData.ProfileData> snapshot = new ArrayList<>();
        config.profiles.forEach(profile -> snapshot.add(profile.copy()));
        return Collections.unmodifiableList(snapshot);
    }

    public static synchronized void setShowHiddenFiles(boolean value) {
        if (config.showHiddenFiles == value) return;

        updateConfig(candidate -> candidate.showHiddenFiles = value, Change.PROFILES);
    }

    public static synchronized void setGenerateExampleProfiles(boolean value) {
        if (config.generateExampleProfiles == value) return;

        updateConfig(candidate -> candidate.generateExampleProfiles = value);
    }

    public static synchronized boolean hasProfile(String name) {
        return findProfile(name) != null;
    }

    public static synchronized Path getProfileStoragePath(String name) {
        return storagePath(findProfile(name));
    }

    public static Path storagePath(ConfigData.ProfileData profile) {
        UUID id = profile == null ? null : profile.getStorageId();
        return id == null ? null : MOD_CONFIG_DIR.resolve("storage").resolve(id + ".json");
    }

    public static synchronized void addProfile(String name, ConfigData.ProfileData profile) {
        if (!validateProfileName(name)) return;
        while (ConfigManager.hasProfile(name)) {
            name = incrementSuffix(name);
        }
        ConfigData candidate = copyConfig();
        ConfigData.ProfileData added = profile.copy();
        added.assignStorageId();
        added.setName(name);
        added.normalize();
        candidate.profiles.add(added);
        commitProfiles(candidate);
    }

    private static String incrementSuffix(String name) {
        Matcher matcher = PROFILE_SUFFIX.matcher(name);

        if (matcher.matches()) {
            String prefix = matcher.group(1);
            BigInteger number = new BigInteger(matcher.group(2));
            return prefix + "(" + number.add(BigInteger.ONE) + ")";
        } else {
            return name + " (1)";
        }
    }

    public static synchronized void addProfile(String name) {
        addProfile(name, new ConfigData.ProfileData(name));
    }

    static synchronized void addDiscoveredProfile(String id) {
        if (hasProfile(id)) return;
        updateConfig(candidate -> candidate.profiles.add(new ConfigData.ProfileData(id)),
                Change.RELOAD, Change.PROFILES, Change.KEYBINDS);
    }

    public static synchronized void createProfile(String name) {
        if (!validateProfileName(name)) return;
        Path profileFile = getProfilePath(name);
        while (hasProfile(name) || Files.exists(profileFile)) {
            name = incrementSuffix(name);
            profileFile = getProfilePath(name);
        }

        ConfigData candidate = copyConfig();
        candidate.profiles.add(new ConfigData.ProfileData(name));

        ProfileFiles.create(profileFile, () -> commitProfiles(candidate));
    }

    private static boolean commitProfiles(ConfigData candidate) {
        return commit(candidate, Change.RELOAD, Change.PROFILES, Change.KEYBINDS);
    }

    public static synchronized void removeProfile(String name) {
        int index = indexOfProfile(name);
        if (index < 0) return;
        updateConfig(candidate -> candidate.profiles.remove(index),
                Change.RELOAD, Change.PROFILES, Change.KEYBINDS);
    }

    public static synchronized void deleteProfile(String name) {
        int index = indexOfProfile(name);
        if (index < 0) return;

        Path profileFile = getProfilePath(name);
        ConfigData candidate = copyConfig();
        candidate.profiles.remove(index);
        ProfileFiles.delete(profileFile, isHudPack(name), () -> commitProfiles(candidate));
    }

    public static synchronized void moveProfile(String name, int offset) {
        int index = indexOfProfile(name);
        int target = index + offset;
        if (index < 0 || target < 0 || target >= config.profiles.size()) return;

        updateConfig(candidate -> Collections.swap(candidate.profiles, index, target),
                Change.RELOAD, Change.PROFILES);
    }

    public static synchronized JsonObject getHudPackSettings(String id) {
        ConfigData.ProfileData profile = findProfile(id);
        return profile == null ? new JsonObject() : profile.getSettings();
    }

    public static synchronized boolean saveHudPackSettings(String id, JsonObject overrides) {
        int index = indexOfProfile(id);
        if (!isHudPack(id) || index < 0) return false;
        if (config.profiles.get(index).getSettings().equals(overrides)) return true;
        ConfigData candidate = copyConfig();
        candidate.profiles.get(index).setSettings(overrides);
        return commit(candidate, Change.RELOAD);
    }

    public static synchronized boolean saveHudPackSetting(String id, Path expectedStorage, String key, JsonPrimitive value) {
        ConfigData.ProfileData profile = findProfile(id);
        if (profile == null || !isHudPack(id) || !Objects.equals(storagePath(profile), expectedStorage)) return false;
        JsonObject overrides = profile.getSettings();
        overrides.add(key, value);
        return saveHudPackSettings(id, overrides);
    }

    private static void updateProfile(String name, Predicate<ConfigData.ProfileData> needsChange,
                                      Consumer<ConfigData.ProfileData> update, Change... changes) {
        int index = indexOfProfile(name);
        if (index < 0 || !needsChange.test(config.profiles.get(index))) return;
        updateConfig(candidate -> update.accept(candidate.profiles.get(index)), changes);
    }

    public static synchronized void setProfileActive(String name, boolean active) {
        updateProfile(name, profile -> profile.isActive() != active, profile -> profile.setActive(active),
                Change.RELOAD, Change.PROFILES);
    }

    public static synchronized void toggleProfileActive(String name) {
        updateProfile(name, profile -> true, profile -> profile.setActive(!profile.isActive()),
                Change.RELOAD, Change.PROFILES);
    }

    public static synchronized void setProfileHidden(String name, boolean hidden) {
        updateProfile(name, profile -> profile.isHidden() != hidden, profile -> profile.setHidden(hidden), Change.PROFILES);
    }

    public static synchronized void setProfileKeybind(String name, String keybind) {
        String normalized = ConfigData.ProfileData.normalizeKeybind(keybind);
        updateProfile(name, profile -> !profile.getKeybind().equals(normalized), profile -> profile.setKeybind(normalized),
                Change.PROFILES, Change.KEYBINDS);
    }

    public static synchronized void renameProfile(String oldName, String newName) {
        if (!validateProfileName(newName)) return;
        int index = indexOfProfile(oldName);
        if (index < 0) return;
        Path oldFile = getProfilePath(oldName);
        ProfileId.Kind kind = ProfileId.parse(oldName).kind();
        boolean zip = kind == ProfileId.Kind.PACK && ProfileFiles.isArchive(oldFile);
        if (zip && newName.endsWith(".zip")) newName = newName.substring(0, newName.length() - 4);
        String extension = zip ? ".zip" : "";
        String newId = new ProfileId(kind, newName + extension).key();
        if (oldName.equals(newId)) return;
        while (hasProfile(newId)) {
            newName = incrementSuffix(newName);
            newId = new ProfileId(kind, newName + extension).key();
        }

        Path newFile = getProfilePath(newId);

        ConfigData candidate = copyConfig();
        candidate.profiles.get(index).setName(newId);

        ProfileFiles.rename(oldFile, newFile, () -> commitProfiles(candidate));
    }

    public static boolean consumeProfileReloadSignal() {
        return profileReloadNeeded.compareAndSet(true, false);
    }

    public static synchronized long getProfileRevision() {
        return profileRevision;
    }

    public static synchronized long getProfileKeybindRevision() {
        return profileKeybindRevision;
    }

    static synchronized void markProfileFilesChanged() {
        profileFilesRevision++;
    }

    public static long getProfileFilesRevision() {
        return profileFilesRevision;
    }

    private static ConfigData.ProfileData findProfile(String name) {
        int index = indexOfProfile(name);
        if (index == -1) return null;

        return config.profiles.get(index);
    }

    private static boolean validateProfileName(String name) {
        if (ConfigData.isValidProfileName(name)) return true;
        ErrorManager.reportSystem("profile name", "Profile name must be a nonblank file name without path separators");
        return false;
    }

    private static int indexOfProfile(String name) {
        for (int index = 0; index < config.profiles.size(); index++) {
            if (name.equals(config.profiles.get(index).getName())) return index;
        }
        return -1;
    }
}
