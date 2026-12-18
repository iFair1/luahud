package dev.ifair.luahud.core;

import dev.ifair.luahud.api.core.ApiRegistry;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.compiler.CompileException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.LongSupplier;

/** Allows tests in other packages to use the runtime's controlled-clock constructor. */
public final class RuntimeTestSupport {
    private RuntimeTestSupport() {}

    public static Engine inWorldEngine(ApiRegistry registry) {
        return new Engine(registry, () -> true);
    }

    public static void unload(CobaltRuntime runtime, String name) {
        runtime.unloadProfile(name);
    }

    public static CobaltRuntime withWatchdog(ApiRegistry registry, LongSupplier nanoTime) {
        return new CobaltRuntime(registry, () -> {}, 25, nanoTime);
    }

    static void executeProfile(CobaltRuntime runtime, String profile, String source) throws LuaError, CompileException {
        runtime.execute(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), "@" + profile + ".lua", profile);
    }
}
