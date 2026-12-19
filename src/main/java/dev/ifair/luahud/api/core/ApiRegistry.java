package dev.ifair.luahud.api.core;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.models.RegistryIds;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.render.VanillaHudElement;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Engine-neutral, frozen definition of the complete {@code lh} API. */
public final class ApiRegistry {
    public static final String ENTRYPOINT_KEY = "luahud:api";
    static final String MILLISECOND_INTERVAL = "millisecond";
    public enum SpecialFunction {
        NONE, EVENT, KEY_PRESS, KEY_RELEASE, SET_HUD_HIDDEN, GET_PACK_SETTING,
        STORAGE_GET, STORAGE_SET, STORAGE_REMOVE, CANVAS
    }

    public sealed interface Node permits NamespaceNode, ValueNode, FunctionNode {
        String name(); String providerId(); LuaDoc doc();
    }

    public static final class NamespaceNode implements Node {
        private final String name, providerId;
        private final LuaDoc doc;
        private final Map<String, Node> children = new LinkedHashMap<>();
        private NamespaceNode(String name, String providerId, LuaDoc doc) { this.name = name; this.providerId = providerId; this.doc = doc; }
        public String name() { return name; } public String providerId() { return providerId; } public LuaDoc doc() { return doc; }
        public Map<String, Node> children() { return Collections.unmodifiableMap(children); }
    }

    public record ValueNode(String name, String providerId, LuaDoc doc, LuaType<?> type, Supplier<?> supplier) implements Node {}

    public record FunctionOverload(LuaType<?> returnType, List<LuaType<?>> parameterTypes) {
        public FunctionOverload {
            Objects.requireNonNull(returnType);
            parameterTypes = List.copyOf(parameterTypes);
        }
    }

    public static final class FunctionNode implements Node {
        private final String name, providerId;
        private final LuaDoc doc;
        private final List<LuaType<?>> returnTypes;
        private final List<LuaParameter<?>> parameters = new ArrayList<>();
        private final List<FunctionOverload> overloads = new ArrayList<>();
        private LuaCallable<?> callable;
        private final SpecialFunction special;
        private FunctionNode(String name, String providerId, LuaDoc doc, LuaType<?> returnType, SpecialFunction special) {
            this(name, providerId, doc, List.of(returnType), special);
        }
        private FunctionNode(String name, String providerId, LuaDoc doc, List<LuaType<?>> returnTypes, SpecialFunction special) {
            this.name = name; this.providerId = providerId; this.doc = doc;
            this.returnTypes = List.copyOf(returnTypes); this.special = special;
        }
        public String name() { return name; } public String providerId() { return providerId; } public LuaDoc doc() { return doc; }
        public LuaType<?> returnType() { return returnTypes.getFirst(); }
        public List<LuaType<?>> returnTypes() { return returnTypes; }
        public List<LuaParameter<?>> parameters() { return List.copyOf(parameters); }
        public LuaCallable<?> callable() { return callable; } public SpecialFunction special() { return special; }
        public List<FunctionOverload> overloads() { return List.copyOf(overloads); }
    }

    private final NamespaceNode root = new NamespaceNode("lh", "luahud", LuaDoc.NONE);
    private final List<ModelBuilder<?>> models = new ArrayList<>();
    private final Map<String, EventType<?>> events = new LinkedHashMap<>();
    private final Consumer<String> warnings;
    private boolean frozen;
    private BuiltinModels builtinModels;

    void builtinModels(BuiltinModels models) {
        mutable();
        if (builtinModels != null) throw new IllegalStateException("Built-in models are already initialized");
        builtinModels = Objects.requireNonNull(models);
    }

    public ApiRegistry() { this(LuaHUD.LOGGER::warn); }
    public ApiRegistry(Consumer<String> warnings) { this.warnings = Objects.requireNonNull(warnings); }
    public LuaApiRegistrar registrar(String providerId) { mutable(); return new Registrar(providerId); }

    /** Stages a provider contribution and merges only after it returns successfully. */
    public void registerAddon(String providerId, Consumer<LuaApiRegistrar> contribution) {
        mutable();
        ApiRegistry staged = new ApiRegistry(warnings);
        staged.builtinModels = builtinModels;
        try {
            contribution.accept(staged.new Registrar(providerId));
            staged.freeze();
        } finally {
            staged.closeRegistration();
        }
        merge(root, staged.root, "lh");
        staged.models.forEach(this::addModel);
        staged.events.values().forEach(this::addEvent);
    }

    public void discoverAddons() {
        mutable();
        for (EntrypointContainer<LuaHUDApiEntrypoint> entry : FabricLoader.getInstance().getEntrypointContainers(ENTRYPOINT_KEY, LuaHUDApiEntrypoint.class)) {
            String provider = entry.getProvider().getMetadata().getId();
            try { registerAddon(provider, entry.getEntrypoint()::register); }
            catch (Throwable error) {
                ErrorManager.reportSystem("addon " + provider, error);
            }
        }
    }

    public void addEventFunctions() {
        FunctionNode on = special("on",
                "Register a callback with `lh.on(event, callback)`. "
                        + "Use `lh.on(number, event, callback)` to run it every N occurrences of the event. "
                        + "Use `lh.on(milliseconds, \"millisecond\", callback)` for elapsed real time, or `lh.on(\"millisecond\", callback)` for every millisecond. "
                        + "Millisecond timers run on the next client tick or HUD frame once due and skip missed runs.",
                SpecialFunction.EVENT);
        param(on, "event", LuaType.string(), "Registered event name");
        param(on, "callback", LuaType.function(), "Callback receives the registered event payload, if any");
    }

    public void addCanvasFunction(LuaType<LuaTableValue> options, LuaType<?> canvas) {
        mutable();
        FunctionNode function = special("canvas", "Draw a fixed-size canvas using a callback. "
                + "The canvas is added when the callback returns successfully.", SpecialFunction.CANVAS);
        param(function, "options", options, "Canvas dimensions and placement");
        param(function, "draw", LuaType.function("canvas", canvas), "Receives the canvas and records its draw commands");
    }

    void addKeyFunctions() {
        addKeyFunction("onPress", "Run a callback when the specified input is pressed.", SpecialFunction.KEY_PRESS);
        addKeyFunction("onRelease", "Run a callback when the specified input is released.", SpecialFunction.KEY_RELEASE);
    }

    private void addKeyFunction(String name, String doc, SpecialFunction kind) {
        NamespaceNode keys = (NamespaceNode) root.children.get("keys");
        FunctionNode function = new FunctionNode(name, "luahud", LuaDoc.of(doc), LuaType.nil(), kind);
        leaf(keys, function, "lh.keys." + name);
        param(function, "key", RegistryIds.KEY, "Input ID, such as key.keyboard.k or key.mouse.left");
        param(function, "callback", LuaType.function(), "Callback invoked without arguments");
    }

    void addHudFunctions() {
        NamespaceNode display = (NamespaceNode) root.children.get("display");
        FunctionNode setHidden = new FunctionNode("setHidden", "luahud",
                LuaDoc.of("Control whether this profile hides a vanilla HUD element. The element stays hidden "
                        + "while any active profile hides it. Vanilla HUD spacing is preserved. "
                        + "`boss_bar` hides all boss bars. `attack_indicator` hides the attack indicator "
                        + "in either position, and `crosshair` hides the crosshair independently."),
                LuaType.nil(), SpecialFunction.SET_HUD_HIDDEN);
        leaf(display, setHidden, "lh.display.setHidden");
        param(setHidden, "element", LuaType.fixedStringAlias("VanillaHudElement",
                "Vanilla HUD element that can be hidden individually.", VanillaHudElement.ids()),
                "Element to hide or restore. The experience bar and level number are separate elements");
        param(setHidden, "hidden", LuaType.bool(), "Whether this profile wants the element hidden");
    }

    void addSettingsFunctions() {
        NamespaceNode settings = new NamespaceNode("settings", "luahud", LuaDoc.NONE);
        leaf(root, settings, "lh.settings");
        var value = LuaType.optional(LuaType.union(LuaType.bool(), LuaType.number(), LuaType.string()));
        FunctionNode get = new FunctionNode("get", "luahud",
                LuaDoc.of("Return the saved value or manifest default for a hudpack setting. "
                        + "A keybind is an input ID string, such as key.keyboard.k, key.mouse.left, "
                        + "or key.keyboard.unknown when unbound. "
                        + "A choice is returned as the selected string. "
                        + "A color is declared as an eight-digit AARRGGBB string and returned as an unsigned packed ARGB number. "
                        + "Returns nil when the setting is not declared by the current hudpack."),
                value, SpecialFunction.GET_PACK_SETTING);
        leaf(settings, get, "lh.settings.get");
        param(get, "key", LuaType.string(), "Setting key declared in pack.json");
    }

    void addStorageFunctions() {
        NamespaceNode storage = new NamespaceNode("storage", "luahud",
                LuaDoc.of("Persistent storage owned by the current profile or hudpack."));
        leaf(root, storage, "lh.storage");
        var value = LuaType.union(LuaType.bool(), LuaType.number(), LuaType.string());
        var optionalValue = LuaType.optional(value);

        FunctionNode get = new FunctionNode("get", "luahud",
                LuaDoc.of("Read a saved value. Returns the supplied default or nil when the key is missing."),
                optionalValue, SpecialFunction.STORAGE_GET);
        leaf(storage, get, "lh.storage.get");
        param(get, "key", LuaType.string(), "Storage key");
        param(get, "default", optionalValue, "Fallback when the key is missing");

        FunctionNode set = new FunctionNode("set", "luahud",
                LuaDoc.of("Save a string, boolean, or finite number across reloads and restarts. Call when the value changes."),
                LuaType.nil(), SpecialFunction.STORAGE_SET);
        leaf(storage, set, "lh.storage.set");
        param(set, "key", LuaType.string(), "Storage key");
        param(set, "value", value, "Value to save");

        FunctionNode remove = new FunctionNode("remove", "luahud",
                LuaDoc.of("Delete a saved key. A missing key has no effect."),
                LuaType.nil(), SpecialFunction.STORAGE_REMOVE);
        leaf(storage, remove, "lh.storage.remove");
        param(remove, "key", LuaType.string(), "Storage key");
    }

    public void freeze() {
        mutable();
        validate(root, "lh");
        closeRegistration();
    }
    private void closeRegistration() {
        models.forEach(ModelBuilder::freeze);
        frozen = true;
    }
    public boolean isFrozen() { return frozen; }
    public NamespaceNode rootNode() { return root; }
    public List<ModelBuilder<?>> models() { return List.copyOf(models); }
    public List<EventType<?>> events() { return List.copyOf(events.values()); }

    public boolean isMillisecondInterval(String name) {
        // Preserve the meaning of a registered addon event with this name.
        return MILLISECOND_INTERVAL.equals(name) && !events.containsKey(name);
    }

    public EventType<?> event(String name) {
        EventType<?> event = events.get(name);
        if (event == null) throw new IllegalArgumentException("Unknown event: " + name);
        return event;
    }

    public void validateEvent(EventType<?> event, Object payload) {
        Objects.requireNonNull(event, "event");
        if (events.get(event.name()) != event) {
            throw new IllegalArgumentException("Event handle is not registered here: " + event.name());
        }
        event.validatePayload(payload);
    }

    private void addEvent(EventType<?> event) {
        if (events.putIfAbsent(event.name(), event) != null) {
            warn(event.providerId(), "event " + event.name(), "duplicate event");
        }
    }

    private FunctionNode special(String name, String doc, SpecialFunction kind) {
        FunctionNode node = new FunctionNode(name, "luahud", LuaDoc.of(doc), LuaType.nil(), kind);
        leaf(root, node, "lh." + name); return node;
    }
    private <T> void param(FunctionNode fn, String name, LuaType<T> type, String doc) {
        fn.parameters.add(new LuaParameter<>(fn, fn.parameters.size(), name, type, LuaDoc.of(doc)));
    }
    private void validate(NamespaceNode ns, String path) {
        for (Node child : ns.children.values()) {
            if (child instanceof NamespaceNode table) validate(table, path + "." + child.name());
            if (child instanceof FunctionNode fn && fn.special == SpecialFunction.NONE && fn.callable == null)
                throw new IllegalStateException("Lua API function has no implementation: " + path + "." + fn.name);
            if (child instanceof FunctionNode fn && fn.overloads.stream().anyMatch(overload -> overload.parameterTypes().size() != fn.parameters.size()))
                throw new IllegalStateException("Lua API overload parameter count differs from its function: " + path + "." + fn.name);
        }
    }
    private void merge(NamespaceNode target, NamespaceNode source, String path) {
        for (Node child : source.children.values()) {
            Node existing = target.children.get(child.name()); String childPath = path + "." + child.name();
            if (existing == null) target.children.put(child.name(), child);
            else if (existing instanceof NamespaceNode a && child instanceof NamespaceNode b) merge(a, b, childPath);
            else warn(child.providerId(), childPath, "duplicate or table/leaf conflict");
        }
    }
    private void addModel(ModelBuilder<?> model) {
        if (models.stream().noneMatch(x -> x.providerId().equals(model.providerId()) && x.name().equals(model.name()))) models.add(model);
    }
    private boolean leaf(NamespaceNode parent, Node child, String path) {
        if (parent.children.putIfAbsent(child.name(), child) == null) return true;
        warn(child.providerId(), path, "duplicate or table/leaf conflict"); return false;
    }
    private void warn(String provider, String path, String reason) { warnings.accept("Skipping Lua API " + reason + " from '" + provider + "' at " + path + "; first definition wins"); }
    private void mutable() { if (frozen) throw new IllegalStateException("Lua API registration is closed; the registry has already been frozen"); }
    private static void name(String value) { if (value == null || !value.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IllegalArgumentException("Invalid Lua identifier: " + value); }

    private final class Registrar implements LuaApiRegistrar {
        private final String provider;
        private Registrar(String provider) { this.provider = Objects.requireNonNull(provider); }
        public BuiltinModels models() {
            if (builtinModels == null) throw new IllegalStateException("Built-in models have not been initialized");
            return builtinModels;
        }
        public NamespaceBuilder root() { mutable(); return new Namespace(provider, root, "lh"); }
        public <T> EventType<T> event(String name, LuaType<T> type, String description) {
            mutable();
            EventType<T> event = new EventType<>(name, provider, type, LuaDoc.of(description));
            addEvent(event);
            return event;
        }
        public <T> ModelBuilder<T> model(String name, Class<T> type) { mutable(); ModelBuilder<T> model = new ModelBuilder<>(provider, name, type); addModel(model); return model; }
    }

    private final class Namespace implements NamespaceBuilder {
        private final String provider, path; private final NamespaceNode node;
        private Namespace(String provider, NamespaceNode node, String path) { this.provider = provider; this.node = node; this.path = path; }
        public NamespaceBuilder namespace(String childName, Consumer<NamespaceBuilder> definition) {
            mutable(); name(childName); String childPath = path + "." + childName; Node old = node.children.get(childName);
            if (old != null && !(old instanceof NamespaceNode)) { warn(provider, childPath, "table/leaf conflict"); return this; }
            NamespaceNode child = old instanceof NamespaceNode table ? table : new NamespaceNode(childName, provider, LuaDoc.NONE);
            if (old == null) node.children.put(childName, child);
            definition.accept(new Namespace(provider, child, childPath)); return this;
        }
        public <T> NamespaceBuilder value(String childName, LuaType<T> type, LuaDoc doc, Supplier<? extends T> supplier) {
            mutable(); name(childName); leaf(node, new ValueNode(childName, provider, doc, type, supplier), path + "." + childName); return this;
        }
        public <R> FunctionBuilder<R> function(String childName, LuaType<R> result, String doc) {
            return registerFunction(childName, List.of(result), doc);
        }
        public FunctionBuilder<List<?>> functionWithReturns(String childName, List<LuaType<?>> results, String doc) {
            if (results.size() < 2) throw new IllegalArgumentException("Multiple returns require at least two types");
            return registerFunction(childName, results, doc);
        }
        private <R> FunctionBuilder<R> registerFunction(String childName, List<LuaType<?>> results, String doc) {
            mutable(); name(childName); FunctionNode fn = new FunctionNode(childName, provider, LuaDoc.of(doc), results, SpecialFunction.NONE);
            return leaf(node, fn, path + "." + childName) ? new Function<>(fn) : new IgnoredFunction<>();
        }
    }

    private final class Function<R> implements FunctionBuilder<R> {
        private final FunctionNode node; private Function(FunctionNode node) { this.node = node; }
        public <T> LuaParameter<T> parameter(String name, LuaType<T> type, String doc) {
            mutable();
            if (type.kind() == LuaType.Kind.FUNCTION) throw new IllegalArgumentException("Addon functions cannot receive Lua callbacks");
            LuaParameter<T> p = new LuaParameter<>(node, node.parameters.size(), name, type, LuaDoc.of(doc)); node.parameters.add(p); return p;
        }
        public <T> LuaParameter<T> optionalParameter(String name, LuaType<T> type, String doc) { return parameter(name, LuaType.optional(type), doc); }
        public FunctionBuilder<R> overload(LuaType<?> returnType, LuaType<?>... parameterTypes) {
            mutable(); node.overloads.add(new FunctionOverload(returnType, Arrays.asList(parameterTypes))); return this;
        }
        public FunctionBuilder<R> call(LuaCallable<R> callable) { mutable(); if (node.callable != null) throw new IllegalStateException("Function already implemented"); node.callable = Objects.requireNonNull(callable); return this; }
    }
    private final class IgnoredFunction<R> implements FunctionBuilder<R> {
        private int index; private final Object owner = new Object();
        public <T> LuaParameter<T> parameter(String n, LuaType<T> t, String d) { mutable(); return new LuaParameter<>(owner, index++, n, t, LuaDoc.of(d)); }
        public <T> LuaParameter<T> optionalParameter(String n, LuaType<T> t, String d) { return parameter(n, LuaType.optional(t), d); }
        public FunctionBuilder<R> overload(LuaType<?> r, LuaType<?>... p) { mutable(); return this; }
        public FunctionBuilder<R> call(LuaCallable<R> c) { mutable(); return this; }
    }
}
