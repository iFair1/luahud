package dev.ifair.luahud.core;

import org.squiddev.cobalt.*;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.function.LibFunction;

import java.io.File;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Host filesystem bindings for the Lua 5.2 package library. */
final class LuaModules {
    private static final String RESOURCE = "/assets/luahud/lua/runtime/package.lua";

    @FunctionalInterface
    private interface OpenModule {
        InputStream open(String requested) throws IOException;
    }

    private LuaModules() {}

    static void install(LuaState state, Path scriptsDirectory) throws LuaError {
        Path root = scriptsDirectory == null ? null : scriptsDirectory.toAbsolutePath().normalize();
        install(state, state.globals(), state.registry().get(), File.separator, requested -> {
            Path file = resolve(root, requested);
            return file == null ? null : Files.newInputStream(file);
        });
    }

    static LuaTable packEnvironment(LuaState state, HudPack pack) throws LuaError {
        LuaTable environment = new LuaTable();
        LuaTable metatable = new LuaTable();
        metatable.rawset("__index", state.globals());
        environment.setMetatable(state, metatable);
        environment.rawset("_G", environment);
        install(state, environment, new LuaTable(), "/", pack::open);
        return environment;
    }

    private static void install(LuaState state, LuaTable environment, LuaTable registry,
                                String separator, OpenModule modules) throws LuaError {
        LuaTable host = new LuaTable();
        host.rawset("separator", ValueFactory.valueOf(separator));
        host.rawset("registry", registry);
        host.rawset("readable", LibFunction.create((luaState, requested) -> {
            try (InputStream source = modules.open(requested.checkString())) {
                return source == null ? Constants.FALSE : Constants.TRUE;
            } catch (IOException | InvalidPathException error) {
                return Constants.FALSE;
            }
        }));
        host.rawset("loadfile", LibFunction.createV((luaState, args) -> {
            String requested = args.arg(1).checkString();
            try (InputStream source = modules.open(requested)) {
                if (source == null) return failure("cannot open " + requested);
                return LoadState.load(luaState, skipBom(source), "@" + requested, environment);
            } catch (IOException | InvalidPathException | CompileException error) {
                return failure(error.getMessage());
            }
        }));
        try (InputStream source = LuaModules.class.getResourceAsStream(RESOURCE)) {
            if (source == null) throw new IllegalStateException("Missing Lua package resource: " + RESOURCE);
            LuaThread.runMain(state, LoadState.load(state, source, "=LuaHUD package", environment), host);
        } catch (CompileException | IOException error) {
            throw new IllegalStateException("Cannot initialize Lua package library", error);
        }
    }

    static InputStream skipBom(InputStream stream) throws IOException {
        BufferedInputStream source = new BufferedInputStream(stream);
        // luaL_loadfile accepts a UTF-8 BOM before the chunk (and optional shebang).
        source.mark(3);
        if (source.read() != 0xEF || source.read() != 0xBB || source.read() != 0xBF) {
            source.reset();
        }
        return source;
    }

    private static Path resolve(Path root, String requested) throws IOException {
        if (root == null) return null;
        Path file = root.resolve(requested).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) return null;
        return file.toRealPath().startsWith(root.toRealPath()) ? file : null;
    }

    private static Varargs failure(String message) {
        return ValueFactory.varargsOf(Constants.NIL, ValueFactory.valueOf(message));
    }
}
