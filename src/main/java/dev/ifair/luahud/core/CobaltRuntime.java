package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.core.ProfileRuntime.Environment;
import dev.ifair.luahud.render.RenderBuffer;
import dev.ifair.luahud.render.VanillaHudElement;
import dev.ifair.luahud.error.ErrorManager;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugHook;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.ResumableVarArgFunction;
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
    private static final int WATCHDOG_HOOK_INTERVAL = 1000;

    private record Callback(ProfileRuntime profile, LuaFunction function, String key) {}
    private record ChatClick(WeakReference<CobaltRuntime> runtime) implements Runnable {
        @Override
        public void run() {
            CobaltRuntime active = runtime.get();
            if (active != null) active.runChatCallback(this);
        }
    }
    private record Timer(int interval, String event, Callback callback, int[] elapsed) {}

    private static final class MillisecondTimer {
        final long intervalNanos;
        final Callback callback;
        long nextDeadline;

        MillisecondTimer(long intervalNanos, Callback callback, long now) {
            this.intervalNanos = intervalNanos;
            this.callback = callback;
            this.nextDeadline = now + intervalNanos;
        }
    }

    private final ApiRegistry registry;
    private final Runnable invocationBoundary;
    private final int timeoutMs;
    private final LongSupplier nanoTime;
    private final Map<String, List<Callback>> listeners = new HashMap<>();
    private final List<Timer> timers = new ArrayList<>();
    private final List<MillisecondTimer> millisecondTimers = new ArrayList<>();
    // Chat text and any rendered sections own the click handle.
    private final Map<ChatClick, Callback> chatCallbacks = new WeakHashMap<>();
    private final Map<ProfileId, ProfileRuntime> profiles = new LinkedHashMap<>();
    private final Map<ProfileId, ProfileRuntime> snippets = new HashMap<>();
    private final Map<ProfileId, Integer> profileOrder = new HashMap<>();
    private boolean orderDirty;
    private Environment standalone;
    private Path scriptsDirectory;
    private ProfileRuntime currentProfile;
    private boolean watchdogActive;
    private boolean watchdogTimedOut;
    private long watchdogDeadline;

    private record WatchdogState(boolean active, boolean timedOut, long deadline) {}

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
        if (timeoutMs < 0) throw new IllegalArgumentException("Lua timeout must not be negative");
        this.registry = registry;
        this.invocationBoundary = Objects.requireNonNull(invocationBoundary, "invocationBoundary");
        this.timeoutMs = timeoutMs;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public void start() throws LuaError {
        start(null);
    }

    public void start(Path scriptsDirectory) throws LuaError {
        this.scriptsDirectory = scriptsDirectory;
        stop();
        RenderBuffer.clear();
        RenderModule.resetSection();
        standalone = createEnvironment(null, null);
    }

    private Environment createEnvironment(HudPack pack, Path storageFile) throws LuaError {
        LuaState state = new LuaState();
        Environment environment = new Environment(state, new LuaValueConverter(state),
                storageFile == null ? null : new ProfileStorage(storageFile));
        CoreLibraries.standardGlobals(state);
        if (pack == null) LuaModules.install(state, scriptsDirectory);
        else LuaModules.installPack(state, pack);
        state.globals().rawset("lh", namespace(environment, registry.rootNode(), "lh"));
        if (timeoutMs > 0) {
            state.getMainThread().getDebugState().setHook(new WatchdogHook(), false, false, false,
                    WATCHDOG_HOOK_INTERVAL);
        }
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
                key -> new ProfileRuntime(key, standalone, null, null, this::unregister));
        return executeInEnvironment(source, name, profile);
    }

    Varargs execute(InputStream source, String name, String profile) throws LuaError, CompileException {
        return execute(source, name, profile, null);
    }

    Varargs execute(InputStream source, String name, String profile, Path storageFile) throws LuaError, CompileException {
        ready();
        ProfileId id = ProfileId.parse(profile);
        ProfileRuntime owner = profiles.get(id);
        if (owner == null) {
            owner = new ProfileRuntime(id, createEnvironment(null, storageFile), null, null, this::unregister);
            profiles.put(id, owner);
        }
        return executeInEnvironment(source, name, owner);
    }

    void executePack(Path file, String profile, JsonObject overrides) throws IOException, LuaError, CompileException {
        executePack(file, profile, overrides, null);
    }

    void executePack(Path file, String profile, JsonObject overrides, Path storageFile)
            throws IOException, LuaError, CompileException {
        loadProfile(new ProfileSource(ProfileId.parse(profile), file, storageFile, overrides, null));
    }

    void loadProfile(ProfileSource source) throws IOException, LuaError, CompileException {
        ready();
        ProfileId id = source.id();
        unloadProfile(id);
        HudPack pack = id.kind() == ProfileId.Kind.PACK ? new HudPack(source.file()) : null;
        String entry = pack == null ? source.file().getFileName().toString() : HudPack.ENTRYPOINT;
        try (InputStream stream = pack == null ? Files.newInputStream(source.file()) : pack.open(entry)) {
            if (stream == null) throw new IOException("Hudpack is missing " + entry);
            ProfileRuntime profile = new ProfileRuntime(id, createEnvironment(pack, source.storage()),
                    pack, source.settings(), this::unregister);
            profiles.put(id, profile);
            executeInEnvironment(pack == null ? stream : LuaModules.skipBom(stream), "@" + entry, profile);
        } catch (IOException | LuaError | CompileException | RuntimeException error) {
            unloadProfile(id);
            throw error;
        }
    }

    private Varargs executeInEnvironment(InputStream source, String name, ProfileRuntime profile)
            throws LuaError, CompileException {
        ProfileRuntime previousProfile = currentProfile;
        currentProfile = profile;
        RenderModule.beginInvocation(profile, profile.textures);
        try {
            invocationBoundary.run();
            WatchdogState previousWatchdog = beginWatchdog();
            try {
                LuaState state = profile.environment.state();
                Varargs result = LuaThread.runMain(state, LoadState.load(state, source, name, state.globals()));
                throwIfTimedOut();
                return result;
            } catch (LuaError error) {
                profile.hidden.clear();
                if (watchdogTimedOut) unregister(profile);
                throw error;
            } finally {
                endWatchdog(previousWatchdog);
            }
        } finally {
            RenderModule.endInvocation();
            currentProfile = previousProfile;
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
        if (event.name().equals("error") && event.providerId().equals("luahud")) {
            ErrorManager.withoutEvents(() -> dispatchCallbacks(event, payload));
        } else {
            dispatchCallbacks(event, payload);
        }
    }

    void setProfileOrder(Set<ProfileId> names) {
        profileOrder.clear();
        for (ProfileId name : names) profileOrder.put(name, profileOrder.size());
        orderDirty = true;
    }

    // Callbacks can register more callbacks after loading. Stable sort preserves registration order within a profile.
    private void applyProfileOrder() {
        if (!orderDirty || profileOrder.isEmpty()) return;
        Comparator<Callback> order = Comparator.comparingInt(c -> profileOrder.getOrDefault(c.profile.id, Integer.MAX_VALUE));
        listeners.values().forEach(callbacks -> callbacks.sort(order));
        timers.sort(Comparator.comparing(Timer::callback, order));
        millisecondTimers.sort(Comparator.comparing(timer -> timer.callback, order));
        orderDirty = false;
    }

    private void dispatchCallbacks(EventType<?> event, Object payload) {
        applyProfileOrder();
        List<Callback> callbacks = listeners.get(event.name());
        List<Callback> callbackSnapshot = callbacks == null ? List.of() : List.copyOf(callbacks);
        for (Timer timer : List.copyOf(timers)) {
            if (!timer.event.equals(event.name())) continue;
            if (++timer.elapsed[0] >= timer.interval) {
                timer.elapsed[0] = 0;
                if (invokeCallback(timer.callback, null, event, payload)) {
                    timers.removeIf(candidate -> candidate == timer);
                }
            }
        }
        for (Callback callback : callbackSnapshot) {
            if (callback.key != null && !callback.key.equals(payload)) continue;
            if (invokeCallback(callback, event.name(), event, payload)) {
                callbacks.removeIf(candidate -> candidate == callback);
            }
        }
        if (callbacks != null && callbacks.isEmpty()) listeners.remove(event.name());
    }

    void runDueTimers() {
        if (millisecondTimers.isEmpty()) return;
        applyProfileOrder();
        long now = nanoTime.getAsLong();
        for (MillisecondTimer timer : List.copyOf(millisecondTimers)) {
            long lateness = now - timer.nextDeadline;
            if (lateness < 0) continue;
            // Keep the original cadence while skipping intervals missed between client updates.
            timer.nextDeadline = now + (timer.intervalNanos - lateness % timer.intervalNanos);
            if (invokeCallback(timer.callback, null, null, null)) {
                millisecondTimers.remove(timer);
                RenderBuffer.removeOwner(timer.callback);
            }
        }
    }

    /** @return whether this callback timed out and should be removed. */
    private boolean invokeCallback(Callback callback, String cooldownKey, EventType<?> event, Object payload) {
        return invokeCallback(callback, cooldownKey, event, payload, callback);
    }

    private boolean invokeCallback(Callback callback, String cooldownKey, EventType<?> event, Object payload, Object renderOwner) {
        ProfileRuntime previousProfile = currentProfile;
        currentProfile = callback.profile;
        RenderModule.beginInvocation(renderOwner, callback.profile.textures);
        try {
            invocationBoundary.run();
            WatchdogState previousWatchdog = beginWatchdog();
            try {
                Varargs arguments = callback.key == null && event != null && event.hasPayload()
                        ? callback.profile.environment.converter().toLua(payload, event.payloadType(), "event " + event.name(), event.providerId())
                        : Constants.NONE;
                LuaState state = callback.profile.environment.state();
                runEventCallback(state, callback.function, arguments);
                throwIfTimedOut();
                return false;
            } catch (LuaError error) {
                ErrorManager.reportProfile(callback.profile.id.key(), cooldownKey == null ? "timer" : cooldownKey, error);
                return watchdogTimedOut;
            } finally {
                endWatchdog(previousWatchdog);
            }
        } finally {
            RenderModule.endInvocation();
            currentProfile = previousProfile;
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

    private WatchdogState beginWatchdog() {
        WatchdogState previous = new WatchdogState(watchdogActive, watchdogTimedOut, watchdogDeadline);
        watchdogTimedOut = false;
        if (timeoutMs > 0) {
            long deadline = nanoTime.getAsLong() + timeoutMs * 1_000_000L;
            // A nested publication must not extend the calling callback's execution budget.
            if (!watchdogActive || deadline - watchdogDeadline < 0) watchdogDeadline = deadline;
            watchdogActive = true;
        }
        return previous;
    }

    private void endWatchdog(WatchdogState previous) {
        watchdogActive = previous.active();
        watchdogTimedOut = previous.timedOut();
        watchdogDeadline = previous.deadline();
    }

    private void throwIfTimedOut() throws LuaError {
        if (timeoutMs == 0 || watchdogTimedOut) {
            if (watchdogTimedOut) throw timeoutError();
            return;
        }
        if (nanoTime.getAsLong() - watchdogDeadline >= 0) {
            watchdogTimedOut = true;
            throw timeoutError();
        }
    }

    private LuaError timeoutError() {
        return new LuaError("Lua execution exceeded " + timeoutMs + " ms and was stopped");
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

    private void setHudElementHidden(VanillaHudElement element, boolean hidden) {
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
        snippets.values().forEach(ProfileRuntime::close);
        snippets.clear();
        profileOrder.clear();
        orderDirty = false;
    }

    private void unregister(ProfileRuntime owner) {
        listeners.values().forEach(list -> list.removeIf(callback -> callback.profile == owner));
        listeners.entrySet().removeIf(entry -> entry.getValue().isEmpty());
        timers.removeIf(timer -> timer.callback.profile == owner);
        millisecondTimers.removeIf(timer -> timer.callback.profile == owner);
        // Timed-out callbacks may still own drawings after leaving the dispatch lists.
        RenderBuffer.removeOwners(key -> key instanceof Callback callback && callback.profile == owner);
        chatCallbacks.entrySet().removeIf(entry -> {
            if (entry.getValue().profile != owner) return false;
            RenderBuffer.removeOwner(entry.getKey());
            return true;
        });
    }

    private final class WatchdogHook implements DebugHook {
        @Override
        public void onCount(LuaState state, DebugState debugState, DebugFrame frame) throws LuaError {
            if (!watchdogActive || nanoTime.getAsLong() - watchdogDeadline < 0) return;
            watchdogTimedOut = true;
            throw timeoutError();
        }
    }

    private LuaTable namespace(Environment environment, ApiRegistry.NamespaceNode definition, String path) throws LuaError {
        LuaTable table = new LuaTable();
        Map<String, ApiRegistry.ValueNode> lazy = new HashMap<>();
        for (ApiRegistry.Node child : definition.children().values()) {
            String childPath = path + "." + child.name();
            if (child instanceof ApiRegistry.NamespaceNode namespace) table.rawset(child.name(), namespace(environment, namespace, childPath));
            else if (child instanceof ApiRegistry.ValueNode value) lazy.put(child.name(), value);
            else if (child instanceof ApiRegistry.FunctionNode function) table.rawset(child.name(), function(environment, function, childPath));
        }
        if (!lazy.isEmpty()) {
            LuaTable metatable = new LuaTable();
            metatable.rawset("__index", LibFunction.create((luaState, ignored, key) -> {
                ApiRegistry.ValueNode value = key.isString() ? lazy.get(key.checkString()) : null;
                if (value == null) return Constants.NIL;
                return environment.converter().supplied(value.supplier(), value.type(), path + "." + value.name(), value.providerId());
            }));
            table.setMetatable(environment.state(), metatable);
        }
        return table;
    }

    private Runnable bindChatCallback(LuaFunction function) {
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

    private void registerEventCallback(Varargs args) throws LuaError {
        boolean repeated = args.first().type() == Constants.TNUMBER;
        int eventIndex = repeated ? 2 : 1;
        String event = args.arg(eventIndex).checkString();
        boolean usesMilliseconds = repeated && registry.isMillisecondInterval(event);
        if (!usesMilliseconds) {
            try { registry.event(event); }
            catch (IllegalArgumentException error) { throw new LuaError(error.getMessage()); }
        }

        orderDirty = true;
        Callback callback = new Callback(currentProfile, args.arg(eventIndex + 1).checkFunction(), null);
        if (usesMilliseconds) {
            double milliseconds = args.first().checkDouble();
            if (!(milliseconds >= 1 && milliseconds <= Integer.MAX_VALUE && milliseconds == Math.floor(milliseconds))) {
                throw new LuaError("Timer interval must be an integer from 1 to " + Integer.MAX_VALUE + " milliseconds");
            }
            long intervalNanos = (long) milliseconds * 1_000_000L;
            millisecondTimers.add(new MillisecondTimer(intervalNanos, callback, nanoTime.getAsLong()));
        } else if (repeated) {
            timers.add(new Timer(args.first().checkInteger(), event, callback, new int[]{0}));
        } else {
            listeners.computeIfAbsent(event, ignored -> new ArrayList<>()).add(callback);
        }
    }

    private LuaFunction function(Environment environment, ApiRegistry.FunctionNode definition, String path) {
        LuaValueConverter converter = environment.converter();
        if (definition.special() == ApiRegistry.SpecialFunction.CANVAS) return canvasFunction(converter, definition);
        return LibFunction.createV((luaState, args) -> {
            try {
                if (definition.special() == ApiRegistry.SpecialFunction.EVENT) {
                    registerEventCallback(args);
                    return Constants.NIL;
                }
                if (definition.special() == ApiRegistry.SpecialFunction.KEY_PRESS
                        || definition.special() == ApiRegistry.SpecialFunction.KEY_RELEASE) {
                    String event = definition.special() == ApiRegistry.SpecialFunction.KEY_PRESS ? "key-press" : "key-release";
                    String key = (String) converter.fromLua(args.arg(1), definition.parameters().getFirst().type());
                    orderDirty = true;
                    listeners.computeIfAbsent(event, ignored -> new ArrayList<>())
                            .add(new Callback(currentProfile, args.arg(2).checkFunction(), key));
                    return Constants.NIL;
                }
                List<Object> converted = path.equals("lh.sendMessage") && definition.providerId().equals("luahud")
                        ? converter.convertChatArguments(args, definition.parameters(), this::bindChatCallback)
                        : converter.convertArguments(args, 0, definition.parameters());
                if (definition.special() == ApiRegistry.SpecialFunction.SET_HUD_HIDDEN) {
                    setHudElementHidden(VanillaHudElement.byId((String) converted.get(0)), (Boolean) converted.get(1));
                    return Constants.NIL;
                }
                if (definition.special() == ApiRegistry.SpecialFunction.GET_PACK_SETTING) {
                    Object value = currentProfile.settings.get((String) converted.getFirst());
                    return converter.toLua(value, definition.returnType(), path, definition.providerId());
                }
                switch (definition.special()) {
                    case STORAGE_GET -> {
                        Object value = storage(environment).get((String) converted.getFirst(), converted.get(1));
                        return converter.toLua(value, definition.returnType(), path, definition.providerId());
                    }
                    case STORAGE_SET -> {
                        storage(environment).set((String) converted.getFirst(), converted.get(1));
                        return Constants.NIL;
                    }
                    case STORAGE_REMOVE -> {
                        storage(environment).remove((String) converted.getFirst());
                        return Constants.NIL;
                    }
                    default -> { }
                }
                LuaArguments arguments = new LuaValueConverter.Arguments(definition, converted);
                Object result = definition.callable().call(arguments);
                List<LuaType<?>> types = definition.returnTypes();
                if (types.size() > 1) {
                    if (!(result instanceof List<?> values) || values.size() != types.size()) {
                        throw new IllegalStateException("Expected " + types.size() + " return values");
                    }
                    LuaValue[] returns = new LuaValue[types.size()];
                    for (int i = 0; i < returns.length; i++) {
                        returns[i] = converter.toLua(values.get(i), types.get(i), path, definition.providerId());
                    }
                    return ValueFactory.varargsOf(returns);
                }
                return converter.toLua(result, definition.returnType(), path, definition.providerId());
            } catch (LuaError error) {
                throw error;
            } catch (Throwable error) {
                throw LuaValueConverter.providerError(path, error);
            }
        });
    }

    private record CanvasCall(RenderModule.Canvas canvas, ProtectedCall callback) {}

    private LuaFunction canvasFunction(LuaValueConverter converter, ApiRegistry.FunctionNode definition) {
        LuaType<?> optionsType = definition.parameters().getFirst().type();
        LuaType<?> canvasType = definition.parameters().get(1).type().elementType();
        return new ResumableVarArgFunction<CanvasCall>() {
            @Override
            protected Varargs invoke(LuaState state, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
                LuaFunction draw = args.arg(2).checkFunction();
                LuaTableValue options = (LuaTableValue) converter.fromLua(args.arg(1), optionsType);
                RenderModule.Canvas canvas;
                try {
                    canvas = RenderModule.createCanvas(options);
                } catch (IllegalArgumentException error) {
                    throw LuaValueConverter.providerError("lh.canvas", error);
                }
                LuaValue receiver = converter.toLua(canvas, canvasType, "lh.canvas", definition.providerId());
                CanvasCall call = new CanvasCall(canvas, new ProtectedCall(frame, null));
                frame.state = call;
                return finish(call, call.callback().apply(state, draw, receiver));
            }

            @Override
            public Varargs resume(LuaState state, CanvasCall call, Varargs result) throws LuaError, UnwindThrowable {
                return finish(call, call.callback().resume(state, result));
            }

            @Override
            public Varargs resumeError(LuaState state, CanvasCall call, LuaError error) throws LuaError, UnwindThrowable {
                return finish(call, call.callback().resumeError(state, error));
            }

            private Varargs finish(CanvasCall call, ProtectedCall.Result result) throws LuaError {
                try (RenderModule.Canvas canvas = call.canvas()) {
                    if (!result.isSuccess()) throw new LuaError(result.result().first());
                    throwIfTimedOut();
                    try {
                        canvas.publish();
                    } catch (IllegalStateException error) {
                        throw LuaValueConverter.providerError("lh.canvas", error);
                    }
                    return Constants.NIL;
                }
            }
        };
    }

    private static ProfileStorage storage(Environment environment) throws LuaError {
        if (environment.storage() == null) throw new LuaError("lh.storage requires a configured profile or hudpack");
        return environment.storage();
    }

    private void ready() { if (!isReady()) throw new IllegalStateException("Cobalt runtime is not ready"); }

}
