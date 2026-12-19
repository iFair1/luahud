package dev.ifair.luahud.core;

import dev.ifair.luahud.core.CobaltRuntime.Callback;
import dev.ifair.luahud.render.pipeline.RenderBuffer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/** Event intervals count publications. Wall-clock intervals keep their cadence across missed updates. */
final class TimerScheduler {
    private static final class EventTimer {
        final String event;
        final int interval;
        final Callback callback;
        int elapsed;

        EventTimer(String event, int interval, Callback callback) {
            this.event = event;
            this.interval = interval;
            this.callback = callback;
        }
    }

    private static final class MillisecondTimer {
        final long intervalNanos;
        final Callback callback;
        long nextDeadline;

        MillisecondTimer(int milliseconds, Callback callback, long now) {
            this.intervalNanos = milliseconds * 1_000_000L;
            this.callback = callback;
            this.nextDeadline = now + intervalNanos;
        }
    }

    private final LongSupplier nanoTime;
    private final List<EventTimer> events = new ArrayList<>();
    private final List<MillisecondTimer> clock = new ArrayList<>();

    TimerScheduler(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    void everyEvent(String event, int interval, Callback callback) {
        events.add(new EventTimer(event, interval, callback));
    }

    void everyMillis(int milliseconds, Callback callback) {
        clock.add(new MillisecondTimer(milliseconds, callback, nanoTime.getAsLong()));
    }

    void sort(Comparator<Callback> order) {
        events.sort(Comparator.comparing(timer -> timer.callback, order));
        clock.sort(Comparator.comparing(timer -> timer.callback, order));
    }

    void remove(ProfileRuntime owner) {
        events.removeIf(timer -> timer.callback.profile() == owner);
        clock.removeIf(timer -> timer.callback.profile() == owner);
    }

    // Snapshot before invocation because a callback can register another timer.
    void onEvent(String event, Predicate<Callback> invokeAndCheckTimeout) {
        for (EventTimer timer : List.copyOf(events)) {
            if (!timer.event.equals(event) || ++timer.elapsed < timer.interval) continue;
            timer.elapsed = 0;
            if (invokeAndCheckTimeout.test(timer.callback)) events.remove(timer);
        }
    }

    void runDue(Predicate<Callback> invokeAndCheckTimeout) {
        if (clock.isEmpty()) return;
        long now = nanoTime.getAsLong();
        for (MillisecondTimer timer : List.copyOf(clock)) {
            long lateness = now - timer.nextDeadline;
            if (lateness < 0) continue;
            timer.nextDeadline = now + (timer.intervalNanos - lateness % timer.intervalNanos);
            if (invokeAndCheckTimeout.test(timer.callback)) {
                clock.remove(timer);
                RenderBuffer.removeOwner(timer.callback);
            }
        }
    }
}
