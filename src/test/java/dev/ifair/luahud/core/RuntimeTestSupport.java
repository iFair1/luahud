package dev.ifair.luahud.core;

import dev.ifair.luahud.api.core.ApiRegistry;

import java.util.function.LongSupplier;

/** Allows tests in other packages to use the runtime's controlled-clock constructor. */
public final class RuntimeTestSupport {
    private RuntimeTestSupport() {}

    public static CobaltRuntime withWatchdog(ApiRegistry registry, LongSupplier nanoTime) {
        return new CobaltRuntime(registry, () -> {}, 25, nanoTime);
    }
}
