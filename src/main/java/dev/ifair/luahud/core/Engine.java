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
import dev.ifair.luahud.profile.Profile;
import dev.ifair.luahud.profile.ProfileSource;
import dev.ifair.luahud.render.VanillaHudElement;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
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
        }, ConfigManager.getScriptsDir(), ProfileSource::configured, new ProfileChanges());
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

    private static final class ProfileChanges implements Function<FileWatcher, Optional<Set<ProfileId>>> {
        private long profileRevision = ConfigManager.getProfileRevision();

        @Override
        public Optional<Set<ProfileId>> apply(FileWatcher watcher) {
            boolean files = watcher.consumeReloadSignal();
            boolean config = ConfigManager.consumeProfileReloadSignal();
            long revision = ConfigManager.getProfileRevision();
            boolean metadataChanged = revision != profileRevision;
            profileRevision = revision;
            if (!files && !config) return metadataChanged ? Optional.of(Set.of()) : Optional.empty();
            Set<ProfileId> ids = new LinkedHashSet<>();
            watcher.consumeChangedProfiles().forEach(name -> ids.add(ProfileId.parse(name)));
            return Optional.of(ids);
        }
    }

    public void init() { fileWatcher.start(); }

    public void reloadAll() {
        reloadPending = true;
        if (!inWorld.getAsBoolean()) return;
        reloadPending = false;
        worldActive = true;
        boolean replacingRuntime = runtime != null;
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
        loadProfiles(Set.of());
        if (replacingRuntime) fireEvent("reload");
    }

    public void runScript(Path file) {
        if (!isReady()) return;
        ProfileId id = ProfileId.script(file);
        ProfileSource source = knownProfiles.get(id);
        if (source != null && source.file().toAbsolutePath().normalize().equals(file.toAbsolutePath().normalize())) {
            boolean reloading = source.metadata() != null && runtime.profileView(source).loaded();
            if (load(source) && reloading) fireEvent("profile-reload", runtime.profileView(source));
        } else {
            load(new ProfileSource(id, file, null, new JsonObject(), null));
        }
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

    private void loadProfiles(Set<ProfileId> edited) {
        List<ProfileSource> current = sources.get();
        Map<ProfileId, ProfileSource> previous = new LinkedHashMap<>(knownProfiles);
        Set<ProfileId> changed = new LinkedHashSet<>(edited);
        for (ProfileSource source : current) {
            if (source.needsReload(previous.get(source.id()))) changed.add(source.id());
        }
        knownProfiles.clear();
        for (ProfileSource source : current) knownProfiles.put(source.id(), source);
        for (ProfileId id : previous.keySet()) {
            if (!knownProfiles.containsKey(id)) changed.add(id);
        }
        for (ProfileId id : changed) {
            runtime.unloadProfile(id);
            if (previous.containsKey(id)) ErrorManager.beginProfileReload(id.key());
        }
        runtime.syncProfiles(current);

        Map<ProfileSource, String> events = new LinkedHashMap<>();
        for (ProfileSource source : current) {
            if (!changed.contains(source.id())) continue;
            boolean loaded = source.active() && load(source);
            ProfileSource before = previous.get(source.id());
            if (source.metadata() == null || before == null) continue;
            if (before.active() != source.active()) {
                events.put(source, source.active() ? "profile-enable" : "profile-disable");
            } else if (loaded) {
                events.put(source, "profile-reload");
            }
        }
        events.forEach((source, event) -> fireEvent(event, runtime.profileView(source)));
    }

    List<Profile> profileSnapshot() {
        CobaltRuntime current = isReady() ? runtime : null;
        return knownProfiles.values().stream()
                .filter(source -> source.metadata() != null)
                .map(source -> current == null ? source.profileView(false, null) : current.profileView(source))
                .toList();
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
        else edited.ifPresent(this::loadProfiles);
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

    public void fireEvent(String name) {
        fireEvent(name, null);
    }

    public void fireEvent(String name, Object payload) {
        dispatchValidated(validateEvent(name, payload), payload);
    }

    public void fireEvent(EventType<Void> event) {
        fireEvent(event, null);
    }

    public <T> void fireEvent(EventType<T> event, T payload) {
        dispatchValidated(validateEvent(event, payload), payload);
    }

    EventType<?> validateEvent(String name, Object payload) {
        return validateEvent(registry.event(name), payload);
    }

    EventType<?> validateEvent(EventType<?> event, Object payload) {
        registry.validateEvent(event, payload);
        return event;
    }

    void dispatchValidated(EventType<?> event, Object payload) {
        if (isReady()) runtime.dispatchValidated(event, payload);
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
