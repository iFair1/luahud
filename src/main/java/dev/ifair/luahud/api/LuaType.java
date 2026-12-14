package dev.ifair.luahud.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class LuaType<T> {
    public enum Kind { NIL, ANY, STRING, INTEGER, NUMBER, BOOLEAN, ALIAS, LITERAL, UNION, OPTIONAL, LIST, MAP, MODEL, MODEL_INPUT, INPUT_TABLE, FUNCTION }

    public record InputField(String name, LuaType<?> type, LuaDoc doc, boolean optional) {}

    private static final class InputTable {
        private final LuaType<LuaTableValue> parent;
        private Map<String, InputField> fields;

        private InputTable(LuaType<LuaTableValue> parent) {
            this.parent = parent;
        }
    }

    public static final class InputTableBuilder {
        private final Map<String, InputField> fields = new LinkedHashMap<>();

        public InputTableBuilder field(String name, LuaType<?> type, String description) {
            return field(name, type, LuaDoc.of(description), false);
        }

        public InputTableBuilder optional(String name, LuaType<?> type, String description) {
            return field(name, type, LuaDoc.of(description), true);
        }

        public InputTableBuilder field(String name, LuaType<?> type, LuaDoc doc, boolean optional) {
            validateName(name);
            if (fields.putIfAbsent(name, new InputField(name, Objects.requireNonNull(type), Objects.requireNonNull(doc), optional)) != null) {
                throw new IllegalArgumentException("Duplicate input field: " + name);
            }
            return this;
        }
    }

    private final Supplier<? extends Collection<String>> stringValues;

    private final LuaDoc doc;
    private final Kind kind;
    private final String displayName;
    private final List<LuaType<?>> alternatives;
    private final LuaType<?> elementType;
    private final LuaType<String> keyType;
    private final ModelBuilder<?> model;
    private final InputTable inputTable;

    private LuaType(Kind kind, String displayName, List<LuaType<?>> alternatives, LuaType<?> elementType,
                    ModelBuilder<?> model, InputTable inputTable) {
        this(kind, displayName, alternatives, elementType, model, inputTable, null);
    }

    private LuaType(Kind kind, String displayName, List<LuaType<?>> alternatives, LuaType<?> elementType,
                    ModelBuilder<?> model, InputTable inputTable,
                    Supplier<? extends Collection<String>> stringValues) {
        this(kind, displayName, alternatives, elementType, model, inputTable, stringValues, null);
    }

    private LuaType(Kind kind, String displayName, List<LuaType<?>> alternatives, LuaType<?> elementType,
                    ModelBuilder<?> model, InputTable inputTable,
                    Supplier<? extends Collection<String>> stringValues, LuaType<String> keyType) {
        this(kind, displayName, alternatives, elementType, model, inputTable, stringValues, keyType, LuaDoc.NONE);
    }

    private LuaType(Kind kind, String displayName, List<LuaType<?>> alternatives, LuaType<?> elementType,
                    ModelBuilder<?> model, InputTable inputTable,
                    Supplier<? extends Collection<String>> stringValues, LuaType<String> keyType, LuaDoc doc) {
        this.doc = Objects.requireNonNull(doc);
        this.keyType = keyType;
        this.stringValues = stringValues;
        this.kind = kind;
        this.displayName = displayName;
        this.alternatives = alternatives == null ? List.of() : List.copyOf(alternatives);
        this.elementType = elementType;
        this.model = model;
        this.inputTable = inputTable;
    }

    public static LuaType<Void> nil() { return simple(Kind.NIL, "nil"); }
    public static LuaType<Object> any() { return simple(Kind.ANY, "any"); }
    public static LuaType<String> string() { return simple(Kind.STRING, "string"); }
    public static LuaType<Integer> integer() { return simple(Kind.INTEGER, "integer"); }
    public static LuaType<Double> number() { return simple(Kind.NUMBER, "number"); }
    public static LuaType<Boolean> bool() { return simple(Kind.BOOLEAN, "boolean"); }

    /** Creates a named annotation type with the same runtime contract as its underlying type. */
    public static <T> LuaType<T> alias(String name, LuaType<T> underlyingType) {
        return alias(name, underlyingType, "");
    }

    public static <T> LuaType<T> alias(String name, LuaType<T> underlyingType, String description) {
        validateName(name);
        return new LuaType<>(Kind.ALIAS, name, null, Objects.requireNonNull(underlyingType), null, null, null, null,
                LuaDoc.of(description));
    }

    /**
     * Creates a string alias whose literal values are read only when generating a stub.
     * The supplier should return the complete current set; values are sorted and deduplicated.
     * Runtime conversion remains string-based, so registry validation stays with the API consumer.
     */
    public static LuaType<String> stringAlias(String name, Supplier<? extends Collection<String>> values) {
        return stringAlias(name, "", values);
    }

    /** Creates a registry-style alias with a description independent of its runtime ID snapshot. */
    public static LuaType<String> stringAlias(String name, String description, Supplier<? extends Collection<String>> values) {
        validateName(name);
        return new LuaType<>(Kind.ALIAS, name, null, string(), null, null, Objects.requireNonNull(values), null,
                LuaDoc.of(description));
    }

    /** Creates a string alias with fixed values included in the API documentation. */
    public static LuaType<String> fixedStringAlias(String name, String description, Collection<String> values) {
        validateName(name);
        List<String> snapshot = values.stream().distinct().sorted().toList();
        List<LuaType<?>> literals = snapshot.stream().<LuaType<?>>map(LuaType::literal).toList();
        return new LuaType<>(Kind.ALIAS, name, literals, string(), null, null, () -> snapshot, null, LuaDoc.of(description));
    }

    /** Returns a fresh, deterministic snapshot of the alias's documented string literals. */
    public List<String> stringValues() {
        return stringValues == null ? List.of() : stringValues.get().stream().distinct().sorted().toList();
    }

    public static LuaType<String> literal(String value) {
        return new LuaType<>(Kind.LITERAL, Objects.requireNonNull(value), null, null, null, null);
    }

    @SafeVarargs
    public static <T> LuaType<T> union(LuaType<? extends T>... types) {
        if (types.length < 2) throw new IllegalArgumentException("A union needs at least two alternatives");
        List<LuaType<?>> values = new ArrayList<>(types.length);
        Collections.addAll(values, types);
        return new LuaType<>(Kind.UNION, "union", values, null, null, null);
    }

    public static <T> LuaType<T> optional(LuaType<T> type) {
        return new LuaType<>(Kind.OPTIONAL, "optional", null, Objects.requireNonNull(type), null, null);
    }

    public static <T> LuaType<List<T>> list(LuaType<T> element) {
        return new LuaType<>(Kind.LIST, "list", null, Objects.requireNonNull(element), null, null);
    }

    public static <T> LuaType<Map<String, T>> map(LuaType<T> value) {
        return map(string(), value);
    }

    /** Creates a string-keyed map with a documented key type, such as a registry ID alias. */
    public static <T> LuaType<Map<String, T>> map(LuaType<String> key, LuaType<T> value) {
        LuaType<?> underlying = Objects.requireNonNull(key);
        while (underlying.kind() == Kind.ALIAS) underlying = underlying.elementType();
        if (underlying.kind() != Kind.STRING) throw new IllegalArgumentException("Map keys must use a string type or alias");
        return new LuaType<>(Kind.MAP, "map", null, Objects.requireNonNull(value), null, null, null, key);
    }

    public static <T> LuaType<T> model(ModelBuilder<T> model) {
        return new LuaType<>(Kind.MODEL, model.name(), null, null, Objects.requireNonNull(model), null);
    }

    public static <T> LuaType<T> modelInput(ModelBuilder<T> model) {
        return new LuaType<>(Kind.MODEL_INPUT, model.name() + "Input", null, null, Objects.requireNonNull(model), null);
    }

    /** Defines a strict options table which rejects undeclared keys. */
    public static LuaType<LuaTableValue> inputTable(String name, Consumer<InputTableBuilder> definition) {
        return inputTable(name, (fields, self) -> definition.accept(fields));
    }

    /** Extends a strict options table with additional fields. Inherited fields cannot be redefined. */
    public static LuaType<LuaTableValue> inputTable(String name, LuaType<LuaTableValue> parent,
            Consumer<InputTableBuilder> definition) {
        Objects.requireNonNull(parent);
        if (parent.inputTable == null || parent.inputTable.fields == null) {
            throw new IllegalArgumentException("Parent must be a defined input table");
        }
        return defineInputTable(name, parent, (fields, self) -> definition.accept(fields));
    }

    /** Defines a strict recursive table; self can be used in nested fields and lists. */
    public static LuaType<LuaTableValue> inputTable(String name,
            BiConsumer<InputTableBuilder, LuaType<LuaTableValue>> definition) {
        return defineInputTable(name, null, definition);
    }

    private static LuaType<LuaTableValue> defineInputTable(String name, LuaType<LuaTableValue> parent,
            BiConsumer<InputTableBuilder, LuaType<LuaTableValue>> definition) {
        InputTable table = new InputTable(parent);
        LuaType<LuaTableValue> self = new LuaType<>(Kind.INPUT_TABLE, Objects.requireNonNull(name), null, null, null, table);
        InputTableBuilder builder = new InputTableBuilder();
        if (parent != null) builder.fields.putAll(parent.inputFields());
        definition.accept(builder, self);
        table.fields = Collections.unmodifiableMap(new LinkedHashMap<>(builder.fields));
        return self;
    }

    /** Documentation-only callback type. Registrars reject it for addon-defined functions. */
    public static LuaType<Object> function() { return simple(Kind.FUNCTION, "function"); }

    /** Documentation-only callback with one typed parameter. */
    public static LuaType<Object> function(String parameterName, LuaType<?> parameterType) {
        validateName(parameterName);
        return new LuaType<>(Kind.FUNCTION, parameterName, null, Objects.requireNonNull(parameterType), null, null);
    }

    private static <T> LuaType<T> simple(Kind kind, String name) {
        return new LuaType<>(kind, name, null, null, null, null);
    }

    public LuaDoc doc() { return doc; }
    public Kind kind() { return kind; }
    public String displayName() { return displayName; }
    public List<LuaType<?>> alternatives() { return alternatives; }
    public LuaType<String> keyType() { return keyType; }
    public LuaType<?> elementType() { return elementType; }
    public ModelBuilder<?> model() { return model; }
    public LuaType<LuaTableValue> inputTableParent() { return inputTable == null ? null : inputTable.parent; }
    public Map<String, InputField> inputFields() {
        return inputTable == null || inputTable.fields == null ? Map.of() : inputTable.fields;
    }

    public String luaName() {
        return switch (kind) {
            case NIL, ANY, STRING, INTEGER, NUMBER, BOOLEAN -> displayName;
            case FUNCTION -> elementType == null ? displayName : "fun(" + displayName + ": " + elementType.luaName() + ")";
            case LITERAL -> "\"" + displayName.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
            case UNION -> String.join(" | ", alternatives.stream().map(LuaType::luaName).toList());
            case OPTIONAL -> elementType.luaName() + "?";
            case LIST -> elementType.luaName() + "[]";
            case MAP -> "table<" + keyType.luaName() + ", " + elementType.luaName() + ">";
            case ALIAS, MODEL, MODEL_INPUT, INPUT_TABLE -> displayName;
        };
    }

    private static void validateName(String name) {
        if (name == null || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Invalid Lua identifier: " + name);
        }
    }
}
