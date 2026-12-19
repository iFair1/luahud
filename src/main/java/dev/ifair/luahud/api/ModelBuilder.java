package dev.ifair.luahud.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** Defines a lazy Java view and the fields consumed from structurally compatible Lua tables. */
public final class ModelBuilder<T> {
    public enum InputMode { OUTPUT_ONLY, REQUIRED, OPTIONAL, DEFAULT }

    public record Concatenation<V, T>(LuaType<V> operandType, BiFunction<V, V, ? extends T> combine) {}

    @FunctionalInterface
    public interface MethodCallable<T, R> {
        R call(T self, LuaArguments arguments) throws Exception;
    }

    /** An instance method called from Lua with {@code value:method(...)}. */
    public static final class Method<T, R> {
        private final ModelBuilder<T> owner;
        private final String name;
        private final LuaType<R> returnType;
        private final LuaDoc doc;
        private final List<LuaParameter<?>> parameters = new ArrayList<>();
        private MethodCallable<T, R> callable;
        private boolean frozen;

        private Method(ModelBuilder<T> owner, String name, LuaType<R> returnType, LuaDoc doc) {
            this.owner = owner;
            this.name = name;
            this.returnType = returnType;
            this.doc = doc;
        }

        public <V> LuaParameter<V> parameter(String name, LuaType<V> type, String description) {
            ensureMutable();
            validateName(name);
            if (name.equals("self") || parameters.stream().anyMatch(parameter -> parameter.name().equals(name))) {
                throw new IllegalArgumentException("Duplicate method parameter: " + name);
            }
            if (type.kind() == LuaType.Kind.FUNCTION) throw new IllegalArgumentException("Model methods cannot receive Lua callbacks");
            LuaParameter<V> parameter = new LuaParameter<>(this, parameters.size(), name, type, LuaDoc.of(description));
            parameters.add(parameter);
            return parameter;
        }

        public <V> LuaParameter<V> optionalParameter(String name, LuaType<V> type, String description) {
            return parameter(name, LuaType.optional(type), description);
        }

        public void call(MethodCallable<T, R> callable) {
            ensureMutable();
            if (this.callable != null) throw new IllegalStateException("Model method already implemented: " + name);
            this.callable = Objects.requireNonNull(callable);
        }

        public String name() { return name; }
        public ModelBuilder<T> owner() { return owner; }
        public LuaType<R> returnType() { return returnType; }
        public LuaDoc doc() { return doc; }
        public List<LuaParameter<?>> parameters() { return Collections.unmodifiableList(parameters); }
        public MethodCallable<T, R> callable() { return callable; }

        private void ensureMutable() {
            if (frozen) throw new IllegalStateException("Lua model method registration is closed");
        }
    }

    /** A typed field handle shared by accessors, input conversion, and documentation. */
    public static final class Field<T, V> {
        private final ModelBuilder<?> owner;
        private final String name;
        private final LuaType<V> type;
        private final LuaDoc doc;
        private final boolean optional;
        private final Function<? super T, ? extends V> accessor;
        private InputMode inputMode = InputMode.OUTPUT_ONLY;
        private V defaultValue;
        private boolean frozen;

        private Field(ModelBuilder<?> owner, String name, LuaType<V> type, LuaDoc doc, boolean optional,
                      Function<? super T, ? extends V> accessor) {
            this.owner = owner;
            this.name = name;
            this.type = type;
            this.doc = doc;
            this.optional = optional;
            this.accessor = accessor;
        }

        public Field<T, V> inputRequired() { return input(InputMode.REQUIRED, null); }
        public Field<T, V> inputOptional() { return input(InputMode.OPTIONAL, null); }
        public Field<T, V> inputDefault(V value) { return input(InputMode.DEFAULT, Objects.requireNonNull(value)); }
        public Field<T, V> outputOnly() { return input(InputMode.OUTPUT_ONLY, null); }

        private Field<T, V> input(InputMode mode, V value) {
            owner.ensureMutable();
            if (frozen) throw new IllegalStateException("Lua model field registration is closed");
            inputMode = mode;
            defaultValue = value;
            return this;
        }

        public String name() { return name; }
        public LuaType<V> type() { return type; }
        public LuaDoc doc() { return doc; }
        /** Whether the output field can be nil; independent of input presence. */
        public boolean optional() { return optional; }
        public Function<? super T, ? extends V> accessor() { return accessor; }
        public InputMode inputMode() { return inputMode; }
        public V defaultValue() { return defaultValue; }
    }

    /** Engine-neutral, typed input values. Source fields remain lazy until read. */
    public static final class Fields<T> {
        private final ModelBuilder<T> model;
        private final LuaTableValue values;
        private final Supplier<? extends T> source;

        private Fields(ModelBuilder<T> model, LuaTableValue values, Supplier<? extends T> source) {
            this.model = model;
            this.values = values;
            this.source = source;
        }

        /** Original Java object for a model proxy, or null for a plain Lua table. */
        public T source() { return source.get(); }

        @SuppressWarnings("unchecked")
        public <V> V get(Field<? super T, V> field) {
            check(field);
            V value = values.contains(field.name()) ? (V) values.get(field.name()) : null;
            if (value != null) return value;
            if (field.inputMode() == InputMode.REQUIRED) throw new IllegalArgumentException("Missing field '" + field.name() + "'");
            return field.defaultValue();
        }

        /** True for an explicitly supplied Lua value, rather than a lazy source value or default. */
        public boolean isExplicit(Field<? super T, ?> field) {
            check(field);
            return values.isExplicit(field.name());
        }

        private void check(Field<? super T, ?> field) {
            if (!model.fields.contains(field)) throw new IllegalArgumentException("Field does not belong to model " + model.name);
            if (field.inputMode() == InputMode.OUTPUT_ONLY) throw new IllegalArgumentException("Field is output-only: " + field.name());
        }
    }

    private final String providerId;
    private final String name;
    private final Class<T> javaType;
    private final List<ModelBuilder<? super T>> parents = new ArrayList<>();
    private final List<Field<? super T, ?>> fields = new ArrayList<>();
    private final List<Method<? super T, ?>> methods = new ArrayList<>();
    private Function<Fields<T>, ? extends T> decoder;
    private Concatenation<?, T> concatenation;
    private boolean frozen;
    private boolean mutableTable;
    private boolean sourceOverrides;

    public ModelBuilder(String providerId, String name, Class<T> javaType) {
        this.providerId = Objects.requireNonNull(providerId);
        validateName(name);
        this.name = name;
        this.javaType = Objects.requireNonNull(javaType);
    }

    public <V> Field<T, V> field(String name, LuaType<V> type, String description, Function<? super T, ? extends V> accessor) {
        return field(name, type, description, false, accessor);
    }

    public <V> Field<T, V> optionalField(String name, LuaType<V> type, String description,
                                        Function<? super T, ? extends V> accessor) {
        return field(name, type, description, true, accessor);
    }

    private <V> Field<T, V> field(String name, LuaType<V> type, String description, boolean optional,
                                Function<? super T, ? extends V> accessor) {
        ensureMutable();
        validateNewMember(name);
        Field<T, V> field = new Field<>(this, name, Objects.requireNonNull(type), LuaDoc.of(description), optional, Objects.requireNonNull(accessor));
        fields.add(field);
        return field;
    }

    public <R> Method<T, R> method(String name, LuaType<R> returnType, String description) {
        ensureMutable();
        validateNewMember(name);
        Method<T, R> method = new Method<>(this, name, Objects.requireNonNull(returnType), LuaDoc.of(description));
        methods.add(method);
        return method;
    }

    /** Defines Lua's concatenation operator with operands in their original order. */
    public <V> void concatenate(LuaType<V> operandType, BiFunction<V, V, ? extends T> combine) {
        ensureMutable();
        if (concatenation != null) throw new IllegalStateException("Model concatenation already implemented: " + name);
        concatenation = new Concatenation<>(Objects.requireNonNull(operandType), Objects.requireNonNull(combine));
    }

    public Concatenation<?, T> concatenation() { return concatenation; }

    private void validateNewMember(String name) {
        validateName(name);
        if (fields.stream().anyMatch(field -> field.name().equals(name))
                || methods.stream().anyMatch(method -> method.name().equals(name))) {
            throw new IllegalArgumentException("Duplicate model member: " + name);
        }
    }

    private static void validateName(String name) {
        if (name == null || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IllegalArgumentException("Invalid Lua identifier: " + name);
    }

    public Field<T, String> string(String name, String description, Function<? super T, String> accessor) { return field(name, LuaType.string(), description, accessor); }
    public Field<T, Integer> integer(String name, String description, Function<? super T, Integer> accessor) { return field(name, LuaType.integer(), description, accessor); }
    public Field<T, Double> number(String name, String description, Function<? super T, Double> accessor) { return field(name, LuaType.number(), description, accessor); }
    public Field<T, Boolean> bool(String name, String description, Function<? super T, Boolean> accessor) { return field(name, LuaType.bool(), description, accessor); }
    public Field<T, String> optionalString(String name, String description, Function<? super T, String> accessor) { return optionalField(name, LuaType.string(), description, accessor); }
    public Field<T, Integer> optionalInteger(String name, String description, Function<? super T, Integer> accessor) { return optionalField(name, LuaType.integer(), description, accessor); }
    public Field<T, Double> optionalNumber(String name, String description, Function<? super T, Double> accessor) { return optionalField(name, LuaType.number(), description, accessor); }
    public Field<T, Boolean> optionalBool(String name, String description, Function<? super T, Boolean> accessor) { return optionalField(name, LuaType.bool(), description, accessor); }

    /** Builds a Java value using only fields declared as input-capable. */
    public ModelBuilder<T> fromFields(Function<Fields<T>, ? extends T> decoder) {
        ensureMutable();
        this.decoder = Objects.requireNonNull(decoder);
        sourceOverrides = false;
        return this;
    }

    /** Applies input fields as edits to an existing model value, including when reading derived fields. */
    public ModelBuilder<T> fromOverrides(Function<Fields<T>, ? extends T> decoder) {
        fromFields(decoder);
        sourceOverrides = true;
        return this;
    }

    /** Materializes input fields as a mutable Lua snapshot; output-only fields decode its current values. */
    public ModelBuilder<T> mutableTable() {
        ensureMutable();
        mutableTable = true;
        return this;
    }

    public boolean isMutableTable() { return mutableTable; }

    public ModelBuilder<T> include(ModelBuilder<? super T> parent) {
        ensureMutable();
        if (parent.isA(this)) throw new IllegalArgumentException("Cyclic model inheritance: " + name);
        if (parents.contains(parent)) return this;
        parent.fields().forEach(field -> validateNewMember(field.name()));
        parent.methods().forEach(method -> validateNewMember(method.name()));
        fields.addAll(parent.fields());
        methods.addAll(parent.methods());
        parents.add(parent);
        return this;
    }

    public List<ModelBuilder<? super T>> parents() { return Collections.unmodifiableList(parents); }
    public boolean isA(ModelBuilder<?> model) {
        return this == model || parents.stream().anyMatch(parent -> parent.isA(model));
    }

    public LuaType<T> type() { return LuaType.model(this); }
    /** Function argument schema; additional table fields are ignored and __index lookup is supported. */
    public LuaType<T> inputType() { return LuaType.modelInput(this); }
    public String providerId() { return providerId; }
    public String name() { return name; }
    public Class<T> javaType() { return javaType; }
    public List<Field<? super T, ?>> fields() { return Collections.unmodifiableList(fields); }
    public List<Method<? super T, ?>> methods() { return Collections.unmodifiableList(methods); }
    /** Whether a plain Lua table can be decoded without an existing model value. */
    public boolean canDecode() { return decoder != null && !sourceOverrides; }
    public boolean hasSourceOverrides() { return sourceOverrides; }
    public T decode(LuaTableValue value) { return decode(value, () -> null); }

    public T decode(LuaTableValue value, Supplier<? extends T> source) {
        if (decoder == null) throw new IllegalStateException("Model " + name + " does not accept plain tables");
        if (sourceOverrides) {
            T original = source.get();
            if (original == null) throw new IllegalStateException("Expected an existing " + name + " value");
            source = () -> original;
        }
        T decoded = decoder.apply(new Fields<>(this, Objects.requireNonNull(value), Objects.requireNonNull(source)));
        return javaType.cast(Objects.requireNonNull(decoded, "Model decoder returned null: " + name));
    }
    public void freeze() {
        if (mutableTable && !canDecode()) throw new IllegalStateException("Mutable table model needs a plain table decoder: " + name);
        for (Method<?, ?> method : methods) {
            if (method.callable() == null) throw new IllegalStateException("Model method has no implementation: " + name + ":" + method.name());
        }
        fields.forEach(field -> field.frozen = true);
        methods.forEach(method -> method.frozen = true);
        frozen = true;
    }
    private void ensureMutable() { if (frozen) throw new IllegalStateException("Lua model registration is closed; the registry has already been frozen"); }
}
