package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.api.EventType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.config.ConfigData;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.config.FileWatcher;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.render.RenderBuffer;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.MinecraftClient;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class Engine {
    private final BooleanSupplier inWorld;
    private final ApiRegistry registry;
    private final Supplier<CobaltRuntime> runtimeFactory;
    private final Consumer<Engine> profileLoader;
    private final BooleanSupplier reloadRequested;
    private final Supplier<Path> scriptsDirectory;
    private boolean worldActive;
    private boolean reloadPending = true;
    private final FileWatcher fileWatcher = new FileWatcher();
    final KeyInputEvents keyInputEvents = new KeyInputEvents();
    private CobaltRuntime runtime;
    private record ProfileState(boolean active, JsonObject settings) {
        ProfileState(ConfigData.ProfileData profile) {
            this(profile.isActive(), profile.getSettings());
        }
    }

    private static final ProfileState SYSTEM_PROFILE = new ProfileState(true, new JsonObject());
    private final Map<String, ProfileState> knownProfiles = new LinkedHashMap<>();

    public Engine(ApiRegistry registry) {
        this(registry, () -> {
            MinecraftClient client = MinecraftClient.getInstance();
            return client.world != null && client.player != null;
        });
    }

    Engine(ApiRegistry registry, BooleanSupplier inWorld) {
        this.registry = registry;
        this.inWorld = inWorld;
        scriptsDirectory = ConfigManager::getScriptsDir;
        runtimeFactory = () -> {
            RenderBuffer.configureClock("gameTime".equals(ConfigManager.getSectionDurationClock()));
            return new CobaltRuntime(registry, RenderModule::resetSection, ConfigManager.getLuaTimeoutMs());
        };
        profileLoader = engine -> engine.loadProfiles(true);
        reloadRequested = () -> {
            boolean filesChanged = fileWatcher.consumeReloadSignal();
            boolean profilesChanged = ConfigManager.consumeProfileReloadSignal();
            return filesChanged || profilesChanged;
        };
    }

    Engine(BooleanSupplier inWorld, Supplier<CobaltRuntime> runtimeFactory,
           Consumer<Engine> profileLoader, BooleanSupplier reloadRequested) {
        this.registry = null;
        this.inWorld = inWorld;
        this.runtimeFactory = runtimeFactory;
        this.profileLoader = profileLoader;
        this.reloadRequested = reloadRequested;
        this.scriptsDirectory = () -> null;
    }

    public void init() { fileWatcher.start(); }

    public void reloadAll() {
        reloadPending = true;
        if (!inWorld.getAsBoolean()) return;
        reloadPending = false;
        RenderBuffer.clear();
        if (runtime != null) runtime.stop();
        ErrorManager.beginProfileReload();
        try {
            CobaltRuntime replacement = runtimeFactory.get();
            replacement.start(scriptsDirectory.get());
            runtime = replacement;
        } catch (Exception error) {
            runtime = null;
            ErrorManager.reportSystem("runtime", error);
            return;
        }
        profileLoader.accept(this);
        if (registry == null) runtime.fireEvent("reload");
    }

    public void runProfile(String name) { tryLoadProfile(name); }

    private boolean tryLoadProfile(String name) {
        Path file = ConfigManager.getProfilePath(name);
        if (!ConfigManager.isHudPack(name)) return runScript(file, name);
        if (!isReady()) return false;
        try {
            runtime.executePack(file, name, ConfigManager.getHudPackSettings(name),
                    ConfigManager.getProfileStoragePath(name));
            LuaHUD.LOGGER.info("Hudpack loaded successfully at {}", file.toAbsolutePath());
            return true;
        } catch (Exception error) {
            ErrorManager.reportProfile(name, "load", error);
            return false;
        }
    }

    private void loadProfiles(boolean fullReload) {
        List<String> systemScripts = ConfigManager.getSystemScripts();
        List<ConfigData.ProfileData> profiles = ConfigManager.getProfiles();
        Map<String, ProfileState> current = new LinkedHashMap<>();
        systemScripts.forEach(name -> current.put(name, SYSTEM_PROFILE));
        profiles.forEach(profile -> current.put(profile.getName(), new ProfileState(profile)));

        Set<String> changed = fullReload ? current.keySet() : fileWatcher.consumeChangedProfiles();
        if (!fullReload) {
            current.forEach((name, state) -> {
                if (!state.equals(knownProfiles.get(name))) changed.add(name);
            });
            knownProfiles.keySet().stream().filter(name -> !current.containsKey(name)).forEach(changed::add);
            for (String name : changed) {
                runtime.unloadProfile(name);
                ErrorManager.beginProfileReload(name);
            }
        }
        knownProfiles.clear();
        knownProfiles.putAll(current);
        runtime.setProfileOrder(current.keySet());
        if (!fullReload && changed.isEmpty()) return;

        List<Profile> loaded = new ArrayList<>();
        for (String name : systemScripts) {
            if (changed.contains(name)) runProfile(name);
        }
        for (ConfigData.ProfileData profile : profiles) {
            String name = profile.getName();
            if (profile.isActive() && changed.contains(name) && tryLoadProfile(name)) {
                loaded.add(new Profile(ConfigManager.profileDisplayName(name), true, profile.isHidden(), profile.getKeybind()));
            }
        }
        fireEvent("reload", loaded);
    }

    public void runScript(Path file) { runScript(file, stripExtension(file.getFileName().toString())); }
    private boolean runScript(Path file, String profile) {
        if (!isReady()) return false;
        if (Files.notExists(file)) {
            String message = "Couldn't find the Lua profile at " + file.toAbsolutePath();
            ErrorManager.reportProfile(profile, "load", message);
            return false;
        }
        try (InputStream stream = Files.newInputStream(file)) {
            runtime.execute(stream, "@" + file.getFileName(), profile, ConfigManager.getProfileStoragePath(profile));
            LuaHUD.LOGGER.info("Script loaded successfully at {}", file.toAbsolutePath());
            return true;
        } catch (Exception error) {
            runtime.unloadProfile(profile);
            ErrorManager.reportProfile(profile, "load", error);
            return false;
        }
    }

    /** Updates the world lifecycle even when no Lua runtime is ready yet. */
    public void checkForUpdates() {
        if (!inWorld.getAsBoolean()) {
            keyInputEvents.clear();
            ErrorManager.drainEvents();
            if (worldActive || runtime != null) {
                stopRuntime();
            }
            worldActive = false;
            reloadPending = true;
            return;
        }
        if (!worldActive) {
            worldActive = true;
            reloadPending = true;
        }
        if (reloadRequested.getAsBoolean()) {
            LuaHUD.LOGGER.info("A profile or script change was detected. HUD is reloading...");
            if (registry == null || !isReady()) reloadPending = true;
            else if (!reloadPending) loadProfiles(false);
        }
        if (reloadPending) {
            fileWatcher.consumeChangedProfiles();
            reloadAll();
        }
        // Deliver after Lua execution has unwound and every active profile has registered listeners.
        for (ErrorEntry error : ErrorManager.drainEvents()) {
            if (isReady()) runtime.fireEvent("error", error);
        }
        keyInputEvents.dispatch(this::fireEvent);
    }

    public boolean isReady() { return inWorld.getAsBoolean() && runtime != null && runtime.isReady(); }
    public void runDueTimers() {
        if (isReady()) runtime.runDueTimers();
    }

    boolean isHudElementHidden(VanillaHudElement element) {
        return isReady() && runtime.isHudElementHidden(element);
    }

    public void fireEvent(String event) { fireEvent(event, null); }
    public void fireEvent(String event, Object payload) {
        if (registry != null) registry.validateEvent(registry.event(event), payload);
        if (isReady()) runtime.fireEvent(event, payload);
    }
    public void fireEvent(EventType<Void> event) { fireEvent(event, null); }
    public <T> void fireEvent(EventType<T> event, T payload) {
        if (registry != null) registry.validateEvent(event, payload);
        if (isReady()) runtime.fireEvent(event, payload);
    }
    public void validateEvent(String event, Object payload) {
        if (registry != null) registry.validateEvent(registry.event(event), payload);
    }
    public void validateEvent(EventType<?> event, Object payload) {
        if (registry != null) registry.validateEvent(event, payload);
    }
    public void shutdown() {
        fileWatcher.stop();
        keyInputEvents.clear();
        stopRuntime();
        worldActive = false;
        ErrorManager.drainEvents();
        reloadPending = true;
    }

    private void stopRuntime() {
        if (runtime != null) runtime.stop();
        runtime = null;
        RenderModule.clearEntityCache();
        RenderBuffer.clear();
        RenderModule.resetSection();
    }

    private static String stripExtension(String fileName) {
        return fileName.endsWith(".lua") ? fileName.substring(0, fileName.length() - 4) : fileName;
    }
}
