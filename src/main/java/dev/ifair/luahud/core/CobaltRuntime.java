package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.core.ProfileRuntime.Environment;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.profile.HudPack;
import dev.ifair.luahud.profile.Profile;
import dev.ifair.luahud.profile.ProfileAccess;
import dev.ifair.luahud.profile.ProfileSource;
import dev.ifair.luahud.profile.ProfileStorage;
import dev.ifair.luahud.render.VanillaHudElement;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.lib.CoreLibraries;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.LongSupplier;

/** Owns profile Lua environments, API bindings, and callback execution lifecycle. */
public final class CobaltRuntime {
    private static final int DEFAULT_TIMEOUT_MS = 25;

    record Callback(ProfileRuntime profile, LuaFunction function, String key) {}
    private record ChatClick(WeakReference<CobaltRuntime> runtime) implements Runnable {
        @Override
        public void run() {
            CobaltRuntime active = runtime.get();
            if (active != null) active.runChatCallback(this);
        }
    }

    private final ApiRegistry registry;
    private final Runnable invocationBoundary;
    private final ExecutionWatchdog watchdog;
    private final LuaFunctionBinder binder;
    private final TimerScheduler timers;
    private final Map<String, List<Callback>> listeners = new HashMap<>();
    // Chat text and any rendered sections own the click handle.
    private final Map<ChatClick, Callback> chatCallbacks = new WeakHashMap<>();
    private final Map<ProfileId, ProfileRuntime> profiles = new LinkedHashMap<>();
    private final Map<Path, ProfileStorage> stores = new HashMap<>();
    private final Map<ProfileId, ProfileRuntime> snippets = new HashMap<>();
    private final Map<ProfileId, Integer> profileOrder = new HashMap<>();
    private boolean orderDirty;
    private Environment standalone;
    private Path scriptsDirectory;
    private ProfileRuntime currentProfile;

    public CobaltRuntime(ApiRegistry registry) {
        this(registry, () -> {}, DEFAULT_TIMEOUT_MS);
    }

    public CobaltRuntime(ApiRegistry registry, Runnable invocationBoundary) {
        this(registry, invocationBoundary, DEFAULT_TIMEOUT_MS);
    }

    public CobaltRuntime(ApiRegistry registry, Runnable invocationBoundary, int timeoutMs) {
        this(registry, invocationBoundary, timeoutMs, System::nanoTime);
    }

    CobaltRuntime(ApiRegistry registry, Runnable invocationBoundary, int timeoutMs, LongSupplier nanoTime) {
        if (!registry.isFrozen()) throw new IllegalArgumentException("Lua API registry must be frozen before starting Cobalt");
        this.registry = registry;
        this.invocationBoundary = Objects.requireNonNull(invocationBoundary, "invocationBoundary");
        this.watchdog = new ExecutionWatchdog(timeoutMs, nanoTime);
        this.timers = new TimerScheduler(nanoTime);
        this.binder = new LuaFunctionBinder(this, watchdog);
    }

    public void start() throws LuaError {
        start(null);
    }

    public void start(Path scriptsDirectory) throws LuaError {
        this.scriptsDirectory = scriptsDirectory;
        stop();
        RenderBuffer.clear();
        RenderModule.resetSection();
        standalone = createEnvironment(null);
    }

    private Environment createEnvironment(HudPack pack) throws LuaError {
        LuaState state = new LuaState();
        Environment environment = new Environment(state, new LuaValueConverter(state));
        CoreLibraries.standardGlobals(state);
        if (pack == null) LuaModules.install(state, scriptsDirectory);
        else LuaModules.installPack(state, pack);
        binder.install(environment, registry.rootNode());
        watchdog.install(state);
        return environment;
    }

    public boolean isReady() { return standalone != null; }

    public Varargs execute(String source, String name) throws LuaError, CompileException {
        return execute(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), name);
    }

    /** Executes a standalone snippet outside the environments of loaded profiles. */
    public Varargs execute(InputStream source, String name) throws LuaError, CompileException {
        ready();
        ProfileId id = ProfileId.parse(name);
        ProfileRuntime profile = snippets.computeIfAbsent(id,
                key -> new ProfileRuntime(key, standalone, null, null, null, this::unregister));
        return executeInEnvironment(source, name, profile);
    }

    Varargs execute(InputStream source, String name, String profile, Path storageFile) throws LuaError, CompileException {
        ready();
        ProfileId id = ProfileId.parse(profile);
        ProfileRuntime owner = profiles.get(id);
        if (owner == null) {
            ProfileSource sourceProfile = storageFile == null ? null : new ProfileSource(id, null, storageFile,
                    new JsonObject(), new Profile(id.name(), true, false, "key.keyboard.unknown"));
            owner = new ProfileRuntime(id, createEnvironment(null), sourceProfile,
                    sourceProfile == null ? null : profileAccess(sourceProfile), null, this::unregister);
            profiles.put(id, owner);
        }
        return executeInEnvironment(source, name, owner);
    }

    void loadProfile(ProfileSource source) throws IOException, LuaError, CompileException {
        ready();
        ProfileId id = source.id();
        unloadProfile(id);
        HudPack pack = id.kind() == ProfileId.Kind.PACK ? new HudPack(source.file()) : null;
        String entry = pack == null ? source.file().getFileName().toString() : HudPack.ENTRYPOINT;
        ProfileRuntime profile;
        try (InputStream stream = pack == null ? Files.newInputStream(source.file()) : pack.openScript(entry)) {
            if (stream == null) throw new IOException("Hudpack is missing " + entry);
            profile = new ProfileRuntime(id, createEnvironment(pack), source, profileAccess(source),
                    pack, this::unregister);
            profiles.put(id, profile);
            executeInEnvironment(pack == null ? stream : LuaModules.skipBom(stream), "@" + entry, profile);
        } catch (IOException | LuaError | CompileException | RuntimeException error) {
            unloadProfile(id);
            throw error;
        }
        profile.loaded = true;
    }

    Profile profileView(ProfileSource source) {
        ProfileRuntime loaded = profiles.get(source.id());
        return source.profileView(loaded != null && loaded.loaded,
                loaded != null ? loaded.access : profileAccess(source));
    }

    private ProfileAccess profileAccess(ProfileSource source) {
        Path file = source.storage();
        ProfileStorage storage = file == null ? null : stores.computeIfAbsent(file, ProfileStorage::new);
        return new ProfileAccess(source, storage, () -> {
            ProfileRuntime loaded = profiles.get(source.id());
            return loaded != null && loaded.source != null && Objects.equals(loaded.source.file(), source.file())
                    ? loaded.pack : null;
        });
    }

    /** Restores the outer profile, rendering state and time budget after a nested Lua call. */
    private final class Invocation implements AutoCloseable {
        private final ProfileRuntime previous = currentProfile;
        private final ExecutionWatchdog.Budget budget;

        Invocation(ProfileRuntime profile, Object renderOwner) {
            RenderModule.beginInvocation(renderOwner, profile.textures);
            currentProfile = profile;
            try {
                invocationBoundary.run();
                budget = watchdog.begin();
            } catch (RuntimeException | Error failure) {
                restore();
                throw failure;
            }
        }

        private void restore() {
            currentProfile = previous;
            RenderModule.endInvocation();
        }

        @Override
        public void close() {
            budget.close();
            restore();
        }
    }

    private Varargs executeInEnvironment(InputStream source, String name, ProfileRuntime profile)
            throws LuaError, CompileException {
        try (var invocation = new Invocation(profile, profile)) {
            try {
                LuaState state = profile.environment.state();
                Varargs result = LuaThread.runMain(state, LoadState.load(state, source, name, state.globals()));
                watchdog.check();
                return result;
            } catch (LuaError error) {
                profile.hidden.clear();
                if (watchdog.timedOut()) unregister(profile);
                throw error;
            }
        }
    }

    public LuaValue global(String name) { ready(); return standalone.state().globals().rawget(name); }

    LuaValue global(String profile, String name) {
        ProfileRuntime owner = profiles.get(ProfileId.parse(profile));
        return owner == null ? Constants.NIL : owner.environment.state().globals().rawget(name);
    }

    public void fireEvent(String eventName) { fireEvent(eventName, null); }

    public void fireEvent(String eventName, Object payload) {
        dispatchEvent(registry.event(eventName), payload);
    }

    public void fireEvent(EventType<Void> event) { dispatchEvent(event, null); }

    public <T> void fireEvent(EventType<T> event, T payload) { dispatchEvent(event, payload); }

    private void dispatchEvent(EventType<?> event, Object payload) {
        registry.validateEvent(event, payload);
        dispatchValidated(event, payload);
    }

    void dispatchValidated(EventType<?> event, Object payload) {
        if (event.name().equals("error") && event.providerId().equals("luahud")) {
            ErrorManager.withoutEvents(() -> dispatchCallbacks(event, payload));
        } else {
            dispatchCallbacks(event, payload);
        }
    }

    void syncProfiles(Collection<ProfileSource> sources) {
        profileOrder.clear();
        for (ProfileSource source : sources) {
            profileOrder.put(source.id(), profileOrder.size());
            ProfileRuntime loaded = profiles.get(source.id());
            if (loaded != null) loaded.source = source;
        }
        orderDirty = true;
    }

    // Callbacks can register more callbacks after loading. Stable sort preserves registration order within a profile.
    private void applyProfileOrder() {
        if (!orderDirty || profileOrder.isEmpty()) return;
        Comparator<Callback> order = Comparator.comparingInt(c -> profileOrder.getOrDefault(c.profile.id, Integer.MAX_VALUE));
        listeners.values().forEach(callbacks -> callbacks.sort(order));
        timers.sort(order);
    }

    private void dispatchCallbacks(EventType<?> event, Object payload) {
        applyProfileOrder();
        List<Callback> callbacks = listeners.get(event.name());
        List<Callback> callbackSnapshot = callbacks == null ? List.of() : List.copyOf(callbacks);
        timers.onEvent(event.name(), callback -> invokeCallback(callback, null, event, payload));
        for (Callback callback : callbackSnapshot) {
            if (callback.key != null && !callback.key.equals(payload)) continue;
            if (invokeCallback(callback, event.name(), event, payload)) {
                callbacks.removeIf(candidate -> candidate == callback);
            }
        }
        if (callbacks != null && callbacks.isEmpty()) listeners.remove(event.name());
    }

    void runDueTimers() {
        applyProfileOrder();
        timers.runDue(callback -> invokeCallback(callback, null, null, null));
    }

    /** @return whether this callback timed out and should be removed. */
    private boolean invokeCallback(Callback callback, String cooldownKey, EventType<?> event, Object payload) {
        return invokeCallback(callback, cooldownKey, event, payload, callback);
    }

    private boolean invokeCallback(Callback callback, String cooldownKey, EventType<?> event, Object payload, Object renderOwner) {
        try (var invocation = new Invocation(callback.profile, renderOwner)) {
            try {
                Varargs arguments = callback.key == null && event != null && event.hasPayload()
                        ? callback.profile.environment.converter().toLua(payload, event.payloadType(), "event " + event.name(), event.providerId())
                        : Constants.NONE;
                LuaState state = callback.profile.environment.state();
                runEventCallback(state, callback.function, arguments);
                watchdog.check();
                return false;
            } catch (LuaError error) {
                ErrorManager.reportProfile(callback.profile.id.key(), cooldownKey == null ? "timer" : cooldownKey, error);
                return watchdog.timedOut();
            }
        }
    }

    private static void runEventCallback(LuaState state, LuaFunction function, Varargs arguments) throws LuaError {
        if (state.getCurrentThread().getStatus() != LuaThread.Status.RUNNING) {
            LuaThread.run(new LuaThread(state, function), arguments);
            return;
        }

        // Starting another Java-driven Lua thread on the same state would leave it selected
        // when the outer event callback resumes. Keep reentrant events on the active stack.
        LibFunction nested = LibFunction.createV((luaState, args) -> {
            var call = new ProtectedCall(DebugState.get(luaState).getStackUnsafe(), null);
            try {
                return call.apply(luaState, function, args).asBoolAndResult();
            } catch (UnwindThrowable unwind) {
                try {
                    return call.resumeError(luaState, new LuaError("Nested event callbacks cannot yield")).asBoolAndResult();
                } catch (UnwindThrowable unexpected) {
                    throw new IllegalStateException("Protected call without an error handler yielded", unexpected);
                }
            }
        });
        Varargs result;
        try {
            result = Dispatch.invoke(state, nested, arguments);
        } catch (UnwindThrowable unexpected) {
            throw new IllegalStateException("Nested event wrapper yielded", unexpected);
        }
        if (!result.first().toBoolean()) throw new LuaError(result.arg(2));
    }

    boolean isHudElementHidden(VanillaHudElement element) {
        for (ProfileRuntime profile : profiles.values()) {
            if (profile.hidden.contains(element)) return true;
        }
        for (ProfileRuntime snippet : snippets.values()) {
            if (snippet.hidden.contains(element)) return true;
        }
        return false;
    }

    void setHudElementHidden(VanillaHudElement element, boolean hidden) {
        if (hidden) currentProfile.hidden.add(element);
        else currentProfile.hidden.remove(element);
    }

    void unloadProfile(String name) {
        ProfileId id = ProfileId.parse(name);
        unloadProfile(id);
        ProfileRuntime snippet = snippets.remove(id);
        if (snippet != null) snippet.close();
    }

    void unloadProfile(ProfileId id) {
        ProfileRuntime profile = profiles.remove(id);
        if (profile != null) profile.close();
    }

    void stop() {
        standalone = null;
        profiles.values().forEach(ProfileRuntime::close);
        profiles.clear();
        stores.clear();
        snippets.values().forEach(ProfileRuntime::close);
        snippets.clear();
        profileOrder.clear();
        orderDirty = false;
    }

    private void unregister(ProfileRuntime owner) {
        listeners.values().forEach(list -> list.removeIf(callback -> callback.profile == owner));
        listeners.entrySet().removeIf(entry -> entry.getValue().isEmpty());
        timers.remove(owner);
        // Timed-out callbacks may still own drawings after leaving the dispatch lists.
        RenderBuffer.removeOwners(key -> key instanceof Callback callback && callback.profile == owner);
        chatCallbacks.entrySet().removeIf(entry -> {
            if (entry.getValue().profile != owner) return false;
            RenderBuffer.removeOwner(entry.getKey());
            return true;
        });
    }

    Runnable bindChatCallback(LuaFunction function) {
        ChatClick click = new ChatClick(new WeakReference<>(this));
        chatCallbacks.put(click, new Callback(currentProfile, function, null));
        return click;
    }

    private void runChatCallback(ChatClick click) {
        Callback callback = chatCallbacks.get(click);
        if (callback != null && invokeCallback(callback, "chat click", null, null, click)) {
            chatCallbacks.remove(click);
            RenderBuffer.removeOwner(click);
        }
    }

    Profile currentProfile() {
        if (currentProfile == null || currentProfile.source == null || currentProfile.source.metadata() == null) return null;
        return currentProfile.source.profileView(currentProfile.loaded, currentProfile.access);
    }

    void registerKeyCallback(String event, LuaFunction function, String key) {
        orderDirty = true;
        listeners.computeIfAbsent(event, ignored -> new ArrayList<>()).add(new Callback(currentProfile, function, key));
    }

    void registerEventCallback(Varargs args) throws LuaError {
        boolean repeated = args.first().type() == Constants.TNUMBER;
        int eventIndex = repeated ? 2 : 1;
        String event = args.arg(eventIndex).checkString();
        boolean usesMilliseconds = registry.isMillisecondInterval(event);
        if (!usesMilliseconds) {
            try { registry.event(event); }
            catch (IllegalArgumentException error) { throw new LuaError(error.getMessage()); }
        }

        orderDirty = true;
        Callback callback = new Callback(currentProfile, args.arg(eventIndex + 1).checkFunction(), null);
        if (usesMilliseconds) {
            double milliseconds = repeated ? args.first().checkDouble() : 1;
            if (!(milliseconds >= 1 && milliseconds <= Integer.MAX_VALUE && milliseconds == Math.floor(milliseconds))) {
                throw new LuaError("Timer interval must be an integer from 1 to " + Integer.MAX_VALUE + " milliseconds");
            }
            timers.everyMillis((int) milliseconds, callback);
        } else if (repeated) {
            timers.everyEvent(event, args.first().checkInteger(), callback);
        } else {
            listeners.computeIfAbsent(event, ignored -> new ArrayList<>()).add(callback);
        }
    }

    private void ready() {
        if (!isReady()) throw new IllegalStateException("Cobalt runtime is not ready");
    }
}
