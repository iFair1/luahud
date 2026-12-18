package dev.ifair.luahud.core;

import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.core.ProfileRuntime.Environment;
import dev.ifair.luahud.render.VanillaHudElement;
import org.squiddev.cobalt.*;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.ResumableVarArgFunction;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Binds a frozen API tree to each environment's globals. */
final class LuaFunctionBinder {
    private final CobaltRuntime runtime;
    private final ExecutionWatchdog watchdog;

    LuaFunctionBinder(CobaltRuntime runtime, ExecutionWatchdog watchdog) {
        this.runtime = runtime;
        this.watchdog = watchdog;
    }

    void install(Environment environment, ApiRegistry.NamespaceNode root) throws LuaError {
        environment.state().globals().rawset("lh", namespace(environment, root, "lh"));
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

    private LuaFunction function(Environment environment, ApiRegistry.FunctionNode definition, String path) {
        LuaValueConverter converter = environment.converter();
        if (definition.special() == ApiRegistry.SpecialFunction.CANVAS) return canvasFunction(converter, definition);
        return LibFunction.createV((luaState, args) -> {
            try {
                if (definition.special() == ApiRegistry.SpecialFunction.EVENT) {
                    runtime.registerEventCallback(args);
                    return Constants.NIL;
                }
                if (definition.special() == ApiRegistry.SpecialFunction.KEY_PRESS
                        || definition.special() == ApiRegistry.SpecialFunction.KEY_RELEASE) {
                    String event = definition.special() == ApiRegistry.SpecialFunction.KEY_PRESS ? "key-press" : "key-release";
                    String key = (String) converter.fromLua(args.arg(1), definition.parameters().getFirst().type());
                    runtime.registerKeyCallback(event, args.arg(2).checkFunction(), key);
                    return Constants.NIL;
                }
                List<Object> converted = path.equals("lh.sendMessage") && definition.providerId().equals("luahud")
                        ? converter.convertChatArguments(args, definition.parameters(), runtime::bindChatCallback)
                        : converter.convertArguments(args, 0, definition.parameters());
                if (definition.special() == ApiRegistry.SpecialFunction.SET_HUD_HIDDEN) {
                    runtime.setHudElementHidden(VanillaHudElement.byId((String) converted.get(0)), (Boolean) converted.get(1));
                    return Constants.NIL;
                }
                if (definition.special() == ApiRegistry.SpecialFunction.GET_PACK_SETTING) {
                    Object value = runtime.packSetting((String) converted.getFirst());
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
                    watchdog.check();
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
}
