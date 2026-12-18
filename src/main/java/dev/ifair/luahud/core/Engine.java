package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.api.EventType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.config.FileWatcher;
import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.render.RenderBuffer;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

public final class Engine {
    private final BooleanSupplier inWorld;
    private final ApiRegistry registry;
    private final Supplier<CobaltRuntime> runtimeFactory;
    private final Supplier<List<ProfileSource>> sources;
    private final Function<FileWatcher, Optional<Set<ProfileId>>> changes;
    private final Path scriptsDirectory;
    private boolean worldActive;
    private boolean reloadPending = true;
    private final FileWatcher fileWatcher = new FileWatcher();
    final KeyInputEvents keyInputEvents = new KeyInputEvents();
    private CobaltRuntime runtime;
    private final Map<ProfileId, ProfileSource> knownProfiles = new LinkedHashMap<>();

    public Engine(ApiRegistry registry) {
        this(registry, () -> {
            MinecraftClient client = MinecraftClient.getInstance();
            return client.world != null && client.player != null;
        });
    }

    Engine(ApiRegistry registry, BooleanSupplier inWorld) {
        this(registry, inWorld, () -> {
            RenderBuffer.configureClock("gameTime".equals(ConfigManager.getSectionDurationClock()));
            return new CobaltRuntime(registry, RenderModule::resetSection, ConfigManager.getLuaTimeoutMs());
        }, ConfigManager.getScriptsDir(), ProfileSource::configured, Engine::pendingChanges);
    }

    Engine(ApiRegistry registry, BooleanSupplier inWorld, Supplier<CobaltRuntime> runtimeFactory,
           Path scriptsDirectory, Supplier<List<ProfileSource>> sources,
           Function<FileWatcher, Optional<Set<ProfileId>>> changes) {
        this.registry = registry;
        this.inWorld = inWorld;
        this.runtimeFactory = runtimeFactory;
        this.scriptsDirectory = scriptsDirectory;
        this.sources = sources;
        this.changes = changes;
    }

    private static Optional<Set<ProfileId>> pendingChanges(FileWatcher watcher) {
        boolean files = watcher.consumeReloadSignal();
        boolean config = ConfigManager.consumeProfileReloadSignal();
        if (!files && !config) return Optional.empty();
        Set<ProfileId> ids = new LinkedHashSet<>();
        watcher.consumeChangedProfiles().forEach(name -> ids.add(ProfileId.parse(name)));
        return Optional.of(ids);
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
            replacement.start(scriptsDirectory);
            runtime = replacement;
        } catch (Exception error) {
            runtime = null;
            ErrorManager.reportSystem("runtime", error);
            return;
        }
        knownProfiles.clear();
        loadProfiles(Set.of(), true);
    }

    public void runProfile(String name) {
        ProfileId id = ProfileId.parse(name);
        load(new ProfileSource(id, ConfigManager.getProfilePath(name), ConfigManager.getProfileStoragePath(name),
                ConfigManager.getHudPackSettings(name), null));
    }

    public void runScript(Path file) {
        if (!isReady()) return;
        ProfileId id = ProfileId.script(file);
        load(new ProfileSource(id, file, ConfigManager.getProfileStoragePath(id.key()), new JsonObject(), null));
    }

    private boolean load(ProfileSource source) {
        if (!isReady()) return false;
        try {
            runtime.loadProfile(source);
            LuaHUD.LOGGER.info("Profile loaded successfully at {}", source.file().toAbsolutePath());
            return true;
        } catch (Exception error) {
            ErrorManager.reportProfile(source.id().key(), "load", error);
            return false;
        }
    }

    private void loadProfiles(Set<ProfileId> edited, boolean fullReload) {
        List<ProfileSource> current = sources.get();
        Set<ProfileId> changed = new LinkedHashSet<>(edited);
        for (ProfileSource source : current) {
            if (source.needsReload(knownProfiles.remove(source.id()))) changed.add(source.id());
        }
        // Only deleted profiles remain in the previous snapshot.
        changed.addAll(knownProfiles.keySet());
        knownProfiles.clear();
        for (ProfileSource source : current) knownProfiles.put(source.id(), source);
        if (!fullReload) {
            for (ProfileId id : changed) {
                runtime.unloadProfile(id);
                ErrorManager.beginProfileReload(id.key());
            }
        }
        runtime.setProfileOrder(knownProfiles.keySet());
        if (!fullReload && changed.isEmpty()) return;

        List<Profile> loaded = new ArrayList<>();
        for (ProfileSource source : current) {
            if (!source.active() || !changed.contains(source.id())) continue;
            if (load(source) && source.metadata() != null) loaded.add(source.metadata());
        }
        fireEvent("reload", loaded);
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
        Optional<Set<ProfileId>> edited = changes.apply(fileWatcher);
        if (reloadPending || (edited.isPresent() && !isReady())) reloadAll();
        else edited.ifPresent(ids -> loadProfiles(ids, false));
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
        registry.validateEvent(registry.event(event), payload);
        if (isReady()) runtime.fireEvent(event, payload);
    }
    public void fireEvent(EventType<Void> event) { fireEvent(event, null); }
    public <T> void fireEvent(EventType<T> event, T payload) {
        registry.validateEvent(event, payload);
        if (isReady()) runtime.fireEvent(event, payload);
    }
    public void validateEvent(String event, Object payload) {
        registry.validateEvent(registry.event(event), payload);
    }
    public void validateEvent(EventType<?> event, Object payload) {
        registry.validateEvent(event, payload);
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
        knownProfiles.clear();
        RenderModule.clearEntityCache();
        RenderBuffer.clear();
        RenderModule.resetSection();
    }
}
