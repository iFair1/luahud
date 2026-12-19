package dev.ifair.luahud.core;

import dev.ifair.luahud.api.core.ApiRegistry;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.compiler.CompileException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

/** Shared fixtures for running scripts with a controlled world and clock. */
public final class RuntimeTestSupport {
    private RuntimeTestSupport() {}

    public static Engine inWorldEngine(ApiRegistry registry) {
        return new Engine(registry, () -> true);
    }

    public static Engine inWorldEngine(ApiRegistry registry, CobaltRuntime runtime, Path scriptsDirectory) {
        return new Engine(registry, () -> true, () -> runtime, scriptsDirectory, List::of, watcher -> Optional.empty());
    }

    public static void unload(CobaltRuntime runtime, String name) {
        runtime.unloadProfile(name);
    }

    public static CobaltRuntime withWatchdog(ApiRegistry registry, LongSupplier nanoTime) {
        return new CobaltRuntime(registry, () -> {}, 25, nanoTime);
    }

    static void executeProfile(CobaltRuntime runtime, String profile, String source) throws LuaError, CompileException {
        runtime.execute(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), "@" + profile + ".lua", profile, null);
    }
}
