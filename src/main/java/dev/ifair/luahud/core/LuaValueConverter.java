package dev.ifair.luahud.core;

import dev.ifair.luahud.api.LuaArguments;
import dev.ifair.luahud.api.LuaParameter;
import dev.ifair.luahud.api.LuaTableValue;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

/** Converts public API values and model proxies for a single Lua state. */
final class LuaValueConverter {
    private final LuaState state;
    private Function<LuaFunction, Runnable> chatCallbackBinder;
    // Keep model metadata owned by each Lua table so unreachable tables remain collectible.
    private final LuaValue modelValueKey = new LuaUserdata(new Object());
    private final Map<ModelBuilder<?>, LuaTable> modelMethods = new IdentityHashMap<>();
    private final CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT);

    private record ModelValue(Supplier<Object> supplier, ModelBuilder<Object> model) {}

    LuaValueConverter(LuaState state) {
        this.state = Objects.requireNonNull(state, "state");
    }

    LuaValue supplied(Supplier<?> supplier, LuaType<?> type, String path, String provider) throws LuaError {
        try {
            while (type.kind() == LuaType.Kind.ALIAS) type = type.elementType();
            if (type.kind() == LuaType.Kind.MODEL && !type.model().isMutableTable()) {
                @SuppressWarnings("unchecked") Supplier<Object> dynamic = (Supplier<Object>) supplier;
                @SuppressWarnings("unchecked") ModelBuilder<Object> model = (ModelBuilder<Object>) type.model();
                return modelTable(dynamic, model, path, provider);
            }
            return toLua(supplier.get(), type, path, provider);
        }
        catch (LuaError error) { throw error; }
        catch (Throwable error) { throw providerError(path, error); }
    }

    static LuaError providerError(String path, Throwable error) {
        String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();

        return new LuaError("Error at " + path + ": " + detail);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    LuaValue toLua(Object value, LuaType<?> type, String path, String provider) throws LuaError {
        if (value == null || type.kind() == LuaType.Kind.NIL) return Constants.NIL;
        return switch (type.kind()) {
            case STRING, LITERAL -> luaString((String) value);
            case INTEGER -> ValueFactory.valueOf(((Number) value).intValue());
            case NUMBER -> ValueFactory.valueOf(((Number) value).doubleValue());
            case BOOLEAN -> ValueFactory.valueOf((Boolean) value);
            case ALIAS, OPTIONAL -> toLua(value, type.elementType(), path, provider);
            case UNION -> {
                LuaValue result = null;
                for (LuaType<?> alternative : type.alternatives()) {
                    if (matchesJava(value, alternative)) { result = toLua(value, alternative, path, provider); break; }
                }
                if (result == null) throw new LuaError("value does not match declared union at " + path);
                yield result;
            }
            case LIST -> {
                LuaTable table = new LuaTable(); int i = 1;
                for (Object element : (List<?>) value) table.rawset(i++, toLua(element, type.elementType(), path, provider));
                yield table;
            }
            case MAP -> {
                LuaTable table = new LuaTable();
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) table.rawset(luaString(String.valueOf(entry.getKey())), toLua(entry.getValue(), type.elementType(), path, provider));
                yield table;
            }
            case MODEL, MODEL_INPUT -> modelTable(() -> value, (ModelBuilder) type.model(), path, provider);
            case INPUT_TABLE -> tableValueToLua((LuaTableValue) value, type, path, provider);
            case ANY -> anyToLua(value, path, provider);
            case FUNCTION -> throw new LuaError("callbacks cannot cross the public addon API");
            case NIL -> Constants.NIL;
        };
    }

    private LuaTable modelTable(Supplier<Object> object, ModelBuilder<Object> model, String path, String provider) throws LuaError {
        LuaTable table = new LuaTable();
        Map<String, ModelBuilder.Field<? super Object, ?>> fields = new HashMap<>();
        for (ModelBuilder.Field<? super Object, ?> field : model.fields()) fields.put(field.name(), field);
        LuaTable metatable = new LuaTable();
        if (model.isMutableTable()) {
            Object instance = object.get();
            for (ModelBuilder.Field<? super Object, ?> field : model.fields()) {
                if (field.inputMode() != ModelBuilder.InputMode.OUTPUT_ONLY) {
                    table.rawset(field.name(), toLua(field.accessor().apply(instance), field.type(), path + "." + field.name(), provider));
                }
            }
        } else {
            metatable.rawset(modelValueKey, new LuaUserdata(new ModelValue(object, model)));
        }
        metatable.rawset("__index", LibFunction.create((luaState, ignored, key) -> {
            if (!key.isString()) return Constants.NIL;
            ModelBuilder.Field<? super Object, ?> field = fields.get(key.checkString());
            if (field == null) {
                return model.methods().isEmpty() ? Constants.NIL
                        : modelMethods.computeIfAbsent(model, this::createModelMethods).rawget(key);
            }
            // A removed input field must stay nil rather than recursively decoding itself.
            if (model.isMutableTable() && field.inputMode() != ModelBuilder.InputMode.OUTPUT_ONLY) return Constants.NIL;
            try {
                Object instance = model.isMutableTable() || model.hasSourceOverrides()
                        ? modelFromLua(table, model.inputType()) : object.get();
                Object value = instance == null ? null : field.accessor().apply(instance);
                return toLua(value, field.type(), path + "." + field.name(), provider);
            } catch (Throwable error) { throw providerError(path + "." + field.name(), error); }
        }));
        var concatenation = model.concatenation();
        if (concatenation != null) {
            metatable.rawset("__concat", modelConcatenation(model, concatenation));
        }
        table.setMetatable(state, metatable);
        return table;
    }

    @SuppressWarnings("unchecked")
    private <V, T> LuaFunction modelConcatenation(ModelBuilder<T> model, ModelBuilder.Concatenation<V, T> concatenation) {
        String path = model.name() + ".__concat";
        return LibFunction.create((luaState, left, right) -> {
            try {
                V prefix = (V) fromLua(left, concatenation.operandType());
                V suffix = (V) fromLua(right, concatenation.operandType());
                return toLua(concatenation.combine().apply(prefix, suffix), model.type(), path, model.providerId());
            } catch (LuaError error) {
                throw error;
            } catch (Throwable error) {
                throw providerError(path, error);
            }
        });
    }

    private <T> LuaTable createModelMethods(ModelBuilder<T> model) {
        LuaTable methods = new LuaTable();
        for (ModelBuilder.Method<? super T, ?> method : model.methods()) {
            methods.rawset(method.name(), modelMethod(method));
        }
        return methods;
    }

    private <T> LuaFunction modelMethod(ModelBuilder.Method<T, ?> method) {
        ModelBuilder<T> model = method.owner();
        String path = model.name() + ":" + method.name();
        LuaType<T> selfType = model.type();
        return LibFunction.createV((luaState, args) -> {
            try {
                T self;
                try { self = model.javaType().cast(fromLua(args.arg(1), selfType)); }
                catch (LuaError error) { throw new LuaError(path + ": bad receiver: " + error.getMessage()); }
                List<Object> values = convertArguments(args, 1, method.parameters());
                Object result = method.callable().call(self, new Arguments(method, values));
                return toLua(result, method.returnType(), path, model.providerId());
            } catch (LuaError error) {
                throw error;
            } catch (Throwable error) {
                throw providerError(path, error);
            }
        });
    }

    List<Object> convertArguments(Varargs args, int offset, List<LuaParameter<?>> parameters) throws LuaError {
        List<Object> values = new ArrayList<>(parameters.size());
        for (int i = 0; i < parameters.size(); i++) {
            LuaParameter<?> parameter = parameters.get(i);
            try { values.add(fromLua(args.arg(offset + i + 1), parameter.type())); }
            catch (LuaError error) { throw new LuaError("bad argument #" + (i + 1) + " ('" + parameter.name() + "'): " + error.getMessage()); }
        }
        return values;
    }

    List<Object> convertChatArguments(Varargs args, List<LuaParameter<?>> parameters,
                                      Function<LuaFunction, Runnable> binder) throws LuaError {
        chatCallbackBinder = binder;
        try {
            return convertArguments(args, 0, parameters);
        } finally {
            chatCallbackBinder = null;
        }
    }

    record Arguments(Object owner, List<Object> values) implements LuaArguments {
        @SuppressWarnings("unchecked") public <T> T get(LuaParameter<T> parameter) {
            if (parameter.owner() != owner) throw new IllegalArgumentException("Parameter belongs to another function");
            return (T) values.get(parameter.index());
        }
    }

    private LuaValue tableValueToLua(LuaTableValue value, LuaType<?> type, String path, String provider) throws LuaError {
        LuaTable table = new LuaTable();
        for (Map.Entry<String, Object> entry : value.values().entrySet()) {
            LuaType.InputField field = type.inputFields().get(entry.getKey());
            table.rawset(entry.getKey(), toLua(entry.getValue(), field == null ? LuaType.any() : field.type(), path, provider));
        }
        return table;
    }

    private LuaValue anyToLua(Object value, String path, String provider) throws LuaError {
        if (value == null) return Constants.NIL;
        if (value instanceof String string) return luaString(string);
        if (value instanceof Boolean bool) return ValueFactory.valueOf(bool);
        if (value instanceof Integer integer) return ValueFactory.valueOf(integer);
        if (value instanceof Number number) return ValueFactory.valueOf(number.doubleValue());
        if (value instanceof LuaTableValue table) return tableValueToLua(table, LuaType.inputTable("table", ignored -> {}), path, provider);
        if (value instanceof List<?> list) return toLua(list, LuaType.list(LuaType.any()), path, provider);
        if (value instanceof Map<?, ?> map) return toLua(map, LuaType.map(LuaType.any()), path, provider);
        return luaString(String.valueOf(value));
    }

    private boolean matchesJava(Object value, LuaType<?> type) {
        return switch (type.kind()) {
            case ALIAS -> matchesJava(value, type.elementType());
            case OPTIONAL -> value == null || matchesJava(value, type.elementType());
            case UNION -> type.alternatives().stream().anyMatch(part -> matchesJava(value, part));
            case STRING -> value instanceof String;
            case LITERAL -> type.displayName().equals(value);
            case INTEGER -> value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long;
            case NUMBER -> value instanceof Number;
            case BOOLEAN -> value instanceof Boolean;
            case NIL -> value == null;
            case MODEL, MODEL_INPUT -> type.model().javaType().isInstance(value);
            case LIST -> value instanceof List<?> list
                    && list.stream().allMatch(item -> matchesJava(item, type.elementType()));
            case MAP -> value instanceof Map<?, ?> map
                    && map.keySet().stream().allMatch(String.class::isInstance)
                    && map.values().stream().allMatch(item -> matchesJava(item, type.elementType()));
            case INPUT_TABLE -> value instanceof LuaTableValue;
            case ANY -> true;
            case FUNCTION -> false;
        };
    }

    Object fromLua(LuaValue value, LuaType<?> type) throws LuaError {
        return switch (type.kind()) {
            case NIL -> { if (!value.isNil()) throw new LuaError("expected nil, got " + value.typeName()); yield null; }
            case ANY -> anyFromLua(value);
            case ALIAS -> fromLua(value, type.elementType());
            case STRING -> javaString(value);
            case INTEGER -> value.checkInteger();
            case NUMBER -> value.checkDouble();
            case BOOLEAN -> value.checkBoolean();
            case LITERAL -> { String actual = javaString(value); if (!actual.equals(type.displayName())) throw new LuaError("expected '" + type.displayName() + "'"); yield actual; }
            case OPTIONAL -> value.isNil() ? null : fromLua(value, type.elementType());
            case UNION -> unionFromLua(value, type);
            case LIST -> listFromLua(value.checkTable(), type.elementType());
            case MAP -> mapFromLua(value.checkTable(), type.elementType());
            case INPUT_TABLE -> inputTable(value.checkTable(), type);
            case MODEL, MODEL_INPUT -> modelFromLua(value, type);
            case FUNCTION -> {
                if (chatCallbackBinder == null) throw new LuaError("callbacks cannot cross the public addon API");
                yield chatCallbackBinder.apply(value.checkFunction());
            }
        };
    }

    private Object modelFromLua(LuaValue value, LuaType<?> type) throws LuaError {
        LuaTable table = value.checkTable();
        ModelBuilder<?> model = type.model();
        Map<String, Object> fields = new LinkedHashMap<>();
        Set<String> lazyKeys = new LinkedHashSet<>();
        ModelValue source = modelValue(table);
        boolean matchingSource = source != null && source.model().isA(model);
        Supplier<Object> sourceInstance = matchingSource ? memoize(source.supplier()) : () -> null;
        Function<String, Object> sourceField = matchingSource
                ? key -> resolveModelField(model, sourceInstance.get(), key)
                : ignored -> null;
        for (ModelBuilder.Field<?, ?> field : model.fields()) {
            if (field.inputMode() == ModelBuilder.InputMode.OUTPUT_ONLY) continue;
            // Own proxies keep explicit overrides separate from lazy source fields.
            // Other tables follow ordinary Lua lookup, including their __index.
            LuaValue fieldValue = matchingSource ? table.rawget(field.name()) : modelInputField(table, field.name());
            if (!fieldValue.isNil()) {
                try {
                    fields.put(field.name(), fromLua(fieldValue, field.type()));
                } catch (LuaError error) {
                    throw new LuaError("field '" + field.name() + "': " + error.getMessage());
                }
            } else if (matchingSource) {
                lazyKeys.add(field.name());
            } else if (field.inputMode() == ModelBuilder.InputMode.REQUIRED) {
                throw new LuaError("missing field '" + field.name() + "'");
            }
        }
        try {
            if (matchingSource && fields.isEmpty()) {
                Object instance = sourceInstance.get();
                if (instance == null) throw new IllegalStateException("Source " + model.name() + " is no longer available");
                return instance;
            }
            return decodeModel(model, new LuaTableValue(fields, lazyKeys, sourceField), sourceInstance);
        } catch (Throwable error) {
            String message = error.getMessage();
            throw new LuaError(message == null ? "invalid " + type.displayName() + " model" : message);
        }
    }

    private LuaValue modelInputField(LuaTable table, String name) throws LuaError {
        try {
            return OperationHelper.getTable(state, table, luaString(name));
        } catch (UnwindThrowable error) {
            throw new LuaError("model input field '" + name + "' cannot yield");
        } catch (LuaError error) {
            throw new LuaError("field '" + name + "': " + error.getMessage());
        }
    }

    private static <T> T decodeModel(ModelBuilder<T> model, LuaTableValue fields, Supplier<Object> source) {
        return model.decode(fields, () -> model.javaType().cast(source.get()));
    }

    private ModelValue modelValue(LuaTable table) {
        LuaTable metatable = table.getMetatable(state);
        if (metatable == null) return null;
        LuaValue metadata = metatable.rawget(modelValueKey);
        return metadata instanceof LuaUserdata userdata && userdata.userdata() instanceof ModelValue value
                ? value
                : null;
    }

    private <T> Object resolveModelField(ModelBuilder<T> model, Object instance, String key) {
        if (instance == null) return null;
        for (ModelBuilder.Field<? super T, ?> field : model.fields()) {
            if (field.name().equals(key)) return field.accessor().apply(model.javaType().cast(instance));
        }
        return null;
    }

    private static <T> Supplier<T> memoize(Supplier<T> supplier) {
        return new Supplier<>() {
            private boolean resolved;
            private T value;

            @Override public T get() {
                if (!resolved) {
                    value = supplier.get();
                    resolved = true;
                }
                return value;
            }
        };
    }

    private Object unionFromLua(LuaValue value, LuaType<?> type) throws LuaError {
        ModelValue source = value instanceof LuaTable table ? modelValue(table) : null;
        LuaError last = null;
        for (LuaType<?> alternative : type.alternatives()) {
            if (!matchesLua(value, alternative)) continue;
            // A known model with edits must surface invalid edits instead of falling back to a plain table.
            if (source != null && alternative.model() != null && alternative.model().hasSourceOverrides()
                    && source.model().isA(alternative.model())) {
                return fromLua(value, alternative);
            }
            try { return fromLua(value, alternative); } catch (LuaError error) { last = error; }
        }
        throw new LuaError("expected " + type.luaName() + (last == null ? "" : ", got " + value.typeName()));
    }

    /**
     * Check a value's Lua type before attempting a union conversion. Cobalt's
     * {@code checkString()} accepts numbers, so trying a string alternative
     * first would otherwise turn numeric values into decimal strings.
     */
    private boolean matchesLua(LuaValue value, LuaType<?> type) {
        return switch (type.kind()) {
            case ALIAS -> matchesLua(value, type.elementType());
            case NIL -> value.isNil();
            case STRING, LITERAL -> value.type() == Constants.TSTRING;
            case INTEGER, NUMBER -> value.type() == Constants.TNUMBER;
            case BOOLEAN -> value.type() == Constants.TBOOLEAN;
            case LIST, MAP, INPUT_TABLE -> value.type() == Constants.TTABLE;
            case FUNCTION -> value.type() == Constants.TFUNCTION;
            case OPTIONAL -> value.isNil() || matchesLua(value, type.elementType());
            case UNION -> type.alternatives().stream().anyMatch(alternative -> matchesLua(value, alternative));
            case ANY -> true;
            case MODEL, MODEL_INPUT -> value.type() == Constants.TTABLE;
        };
    }

    private List<Object> listFromLua(LuaTable table, LuaType<?> element) throws LuaError {
        List<Object> result = new ArrayList<>();
        for (int i = 1; !table.rawget(i).isNil(); i++) result.add(fromLua(table.rawget(i), element));
        return result;
    }

    private Map<String, Object> mapFromLua(LuaTable table, LuaType<?> element) throws LuaError {
        Map<String, Object> result = new LinkedHashMap<>(); LuaValue key = Constants.NIL;
        while (true) {
            Varargs next = table.next(key); key = next.arg(1); if (key.isNil()) break;
            result.put(javaString(key), fromLua(next.arg(2), element));
        }
        return result;
    }

    private LuaTableValue inputTable(LuaTable table, LuaType<?> type) throws LuaError {
        Map<String, Object> result = new LinkedHashMap<>();
        LuaValue key = Constants.NIL;
        while (true) {
            Varargs next = table.next(key);
            key = next.arg(1);
            if (key.isNil()) break;
            if (key.type() != Constants.TSTRING || !type.inputFields().containsKey(javaString(key))) {
                throw new LuaError("unknown field '" + key + "' in " + type.displayName());
            }
        }
        for (LuaType.InputField field : type.inputFields().values()) {
            LuaValue value = table.rawget(field.name());
            if (value.isNil() && field.optional()) continue;
            if (value.isNil()) throw new LuaError("missing field '" + field.name() + "'");
            result.put(field.name(), fromLua(value, field.type()));
        }
        return new LuaTableValue(result);
    }

    private Object anyFromLua(LuaValue value) throws LuaError {
        if (value.isNil()) return null;
        if (value.type() == Constants.TSTRING) return javaString(value);
        if (value instanceof LuaInteger) return value.toInteger();
        if (value.isNumber()) return value.toDouble();
        if (value.type() == Constants.TBOOLEAN) return value.checkBoolean();
        if (value.type() == Constants.TTABLE) return new LuaTableValue(mapFromLua(value.checkTable(), LuaType.any()));
        return value.toString();
    }

    private static LuaString luaString(String value) {
        return ValueFactory.valueOf(value.getBytes(StandardCharsets.UTF_8));
    }

    private String javaString(LuaValue value) throws LuaError {
        LuaString string = value.checkLuaString();
        try {
            return utf8Decoder.decode(string.toBuffer()).toString();
        } catch (CharacterCodingException ignored) {
            return string.toString();
        }
    }
}
