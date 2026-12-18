package dev.ifair.luahud.core;

import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugHook;
import org.squiddev.cobalt.debug.DebugState;

import java.util.Objects;
import java.util.function.LongSupplier;

/** Shares the outer execution budget with nested Lua calls. */
final class ExecutionWatchdog implements DebugHook {
    private static final int HOOK_INTERVAL = 1000;
    private final int timeoutMs;
    private final LongSupplier nanoTime;
    private Budget current;

    ExecutionWatchdog(int timeoutMs, LongSupplier nanoTime) {
        if (timeoutMs < 0) throw new IllegalArgumentException("Lua timeout must not be negative");
        this.timeoutMs = timeoutMs;
        this.nanoTime = Objects.requireNonNull(nanoTime);
    }

    void install(LuaState state) {
        if (timeoutMs > 0) {
            state.getMainThread().getDebugState().setHook(this, false, false, false, HOOK_INTERVAL);
        }
    }

    final class Budget implements AutoCloseable {
        private final Budget parent;
        private final long deadline;
        private boolean expired;

        private Budget(Budget parent, long deadline) {
            this.parent = parent;
            this.deadline = deadline;
        }

        @Override
        public void close() {
            current = parent;
        }
    }

    Budget begin() {
        long deadline = timeoutMs == 0 ? 0 : nanoTime.getAsLong() + timeoutMs * 1_000_000L;
        if (current != null && deadline - current.deadline >= 0) deadline = current.deadline;
        current = new Budget(current, deadline);
        return current;
    }

    boolean timedOut() {
        return current != null && current.expired;
    }

    void check() throws LuaError {
        if (current == null || timeoutMs == 0) return;
        if (current.expired || nanoTime.getAsLong() - current.deadline >= 0) {
            current.expired = true;
            throw new LuaError("Lua execution exceeded " + timeoutMs + " ms and was stopped");
        }
    }

    @Override
    public void onCount(LuaState state, DebugState debugState, DebugFrame frame) throws LuaError {
        check();
    }
}
