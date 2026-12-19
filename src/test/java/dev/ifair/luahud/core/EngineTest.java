package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.models.ErrorModel;
import dev.ifair.luahud.api.models.ProfileModel;
import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.profile.Profile;
import dev.ifair.luahud.profile.ProfileSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static dev.ifair.luahud.core.RuntimeTestSupport.executeProfile;
import static org.junit.jupiter.api.Assertions.*;

class EngineTest {
    @TempDir Path directory;

    @Test void engineValidatesEachPublicationOnceBeforeDispatch() {
        ApiRegistry registry = registry();
        Engine engine = new Engine(registry, () -> true, () -> new CobaltRuntime(registry),
                directory, List::of, watcher -> Optional.empty());
        AtomicInteger reads = new AtomicInteger();
        List<Profile> payload = new AbstractList<>() {
            @Override public int size() { return 1; }
            @Override public Profile get(int index) {
                reads.incrementAndGet();
                return new Profile("test", true, false, "key.keyboard.unknown");
            }
        };
        try {
            assertThrows(IllegalArgumentException.class, () -> engine.fireEvent("profile-list-test", "invalid"));
            engine.checkForUpdates();
            engine.fireEvent("profile-list-test", payload);
            assertEquals(1, reads.get());
            assertThrows(IllegalArgumentException.class, () -> engine.fireEvent("profile-list-test", List.of(123)));
            assertThrows(IllegalArgumentException.class, () -> engine.fireEvent("unknown"));
        } finally {
            engine.shutdown();
        }
    }

    @Test void profilesStartWithoutReloadEventsOnWorldEntryAndReentry() throws Exception {
        Path profile = directory.resolve("Profile.lua");
        Files.writeString(profile, "loads=1; initialized=0; ticks=0; timers=0; "
                + "lh.on('reload', function() initialized=initialized+1 end); "
                + "lh.on('tick', function() assert(initialized==0); ticks=ticks+1 end); "
                + "lh.on(1,'tick',function() assert(initialized==0); timers=timers+1 end)");
        AtomicBoolean inWorld = new AtomicBoolean();
        AtomicBoolean reloadRequested = new AtomicBoolean(true);
        AtomicInteger creations = new AtomicInteger();
        AtomicReference<CobaltRuntime> current = new AtomicReference<>();
        Engine engine = engine(inWorld, reloadRequested, creations, current, profile);

        engine.checkForUpdates();
        engine.reloadAll();
        engine.runScript(profile);
        engine.fireEvent("reload");
        assertFalse(engine.isReady());
        assertEquals(0, creations.get());
        assertTrue(reloadRequested.get());

        inWorld.set(true);
        engine.checkForUpdates();
        CobaltRuntime first = current.get();
        assertTrue(engine.isReady());
        assertEquals(1, creations.get());
        assertEquals(1, first.global("Profile", "loads").checkInteger());
        assertEquals(0, first.global("Profile", "initialized").checkInteger());
        engine.fireEvent("tick");
        engine.checkForUpdates();
        assertEquals(1, creations.get());
        assertEquals(1, first.global("Profile", "ticks").checkInteger());
        assertEquals(1, first.global("Profile", "timers").checkInteger());

        // Execution must stop immediately, before the next lifecycle tick.
        inWorld.set(false);
        engine.fireEvent("tick");
        engine.runScript(profile);
        assertFalse(engine.isReady());
        assertEquals(1, first.global("Profile", "ticks").checkInteger());
        assertEquals(1, first.global("Profile", "timers").checkInteger());
        engine.checkForUpdates();

        inWorld.set(true);
        engine.checkForUpdates();
        assertEquals(2, creations.get());
        assertNotSame(first, current.get());
        assertEquals(0, current.get().global("Profile", "initialized").checkInteger());
        assertEquals(0, current.get().global("Profile", "ticks").checkInteger());
        assertEquals(0, current.get().global("Profile", "timers").checkInteger());
    }

    @Test void fileChangesEmitProfileReloadAndMenuChangesLoadSilently() throws Exception {
        Path profile = directory.resolve("Profile.lua");
        Files.writeString(profile, "version=1");
        AtomicBoolean inWorld = new AtomicBoolean(true);
        AtomicBoolean reloadRequested = new AtomicBoolean();
        AtomicInteger creations = new AtomicInteger();
        AtomicReference<CobaltRuntime> current = new AtomicReference<>();
        Engine engine = engine(inWorld, reloadRequested, creations, current, profile);
        engine.checkForUpdates();

        Files.writeString(profile, "version=2; initialized=0; lh.on('reload', function() initialized=-10 end); "
                + "lh.on('profile-reload', function(p) assert(p.name=='Profile' and p.loaded); initialized=initialized+1 end)");
        reloadRequested.set(true);
        engine.checkForUpdates();
        engine.checkForUpdates();
        assertEquals(1, creations.get());
        assertEquals(2, current.get().global("Profile", "version").checkInteger());
        assertEquals(1, current.get().global("Profile", "initialized").checkInteger());

        inWorld.set(false);
        engine.checkForUpdates();
        Files.writeString(profile, "version=3; initialized=0; lh.on('reload', function() initialized=initialized+1 end); "
                + "lh.on('profile-reload', function() initialized=initialized+1 end)");
        reloadRequested.set(true);
        engine.reloadAll();
        engine.checkForUpdates();
        assertEquals(1, creations.get());
        inWorld.set(true);
        engine.checkForUpdates();
        assertEquals(2, creations.get());
        assertEquals(3, current.get().global("Profile", "version").checkInteger());
        assertEquals(0, current.get().global("Profile", "initialized").checkInteger());
    }

    @Test void partialReloadReplacesOnlyEditedProfileAndDisposesDeletedOnes() throws Exception {
        Path first = Files.writeString(directory.resolve("First.lua"),
                "ticks=0; lh.on('tick', function() ticks=ticks+1 end)");
        Path second = Files.writeString(directory.resolve("Second.lua"),
                "ticks=0; lh.on('tick', function() ticks=ticks+1 end)");
        var sources = new AtomicReference<>(List.of(script(first), script(second)));
        var changes = new AtomicReference<Optional<Set<ProfileId>>>(Optional.empty());
        ApiRegistry api = registry();
        CobaltRuntime runtime = new CobaltRuntime(api, () -> {}, 0);
        Engine engine = new Engine(api, () -> true, () -> runtime, directory,
                sources::get, watcher -> changes.getAndSet(Optional.empty()));
        try {
            engine.checkForUpdates();
            engine.fireEvent("tick");
            Files.writeString(first, "ticks=10; lh.on('tick', function() ticks=ticks+1 end)");
            changes.set(Optional.of(Set.of(ProfileId.parse("First"))));
            engine.checkForUpdates();
            engine.fireEvent("tick");
            assertEquals(11, runtime.global("First", "ticks").checkInteger());
            assertEquals(2, runtime.global("Second", "ticks").checkInteger());

            sources.set(List.of(script(second)));
            changes.set(Optional.of(Set.of()));
            engine.checkForUpdates();
            assertTrue(runtime.global("First", "ticks").isNil());
            engine.fireEvent("tick");
            assertEquals(3, runtime.global("Second", "ticks").checkInteger());
        } finally {
            engine.shutdown();
        }
        assertTrue(runtime.global("Second", "ticks").isNil());
    }

    @Test void profileSnapshotDistinguishesEnabledFromSuccessfullyLoaded() throws Exception {
        Path first = Files.writeString(directory.resolve("First.lua"), "");
        Path broken = Files.writeString(directory.resolve("Broken.lua"), "error('failed to load')");
        var disabledId = ProfileId.parse("Disabled");
        var disabled = new ProfileSource(disabledId, directory.resolve("Disabled.lua"), null, new JsonObject(),
                new Profile(disabledId.name(), false, true, "key.keyboard.k"));
        var system = new ProfileSource(ProfileId.parse("system/Helper"),
                Files.writeString(directory.resolve("Helper.lua"), ""), null, new JsonObject(), null);
        var sources = new AtomicReference<>(List.of(system, script(first), disabled, script(broken)));
        var changes = new AtomicReference<Optional<Set<ProfileId>>>(Optional.empty());
        ApiRegistry api = registry();
        CobaltRuntime runtime = new CobaltRuntime(api, () -> {}, 0);
        Engine engine = new Engine(api, () -> true, () -> runtime, directory,
                sources::get, watcher -> changes.getAndSet(Optional.empty()));
        try {
            engine.checkForUpdates();
            var profiles = engine.profileSnapshot();
            assertEquals(List.of("First", "Disabled", "Broken"), profiles.stream().map(Profile::name).toList());
            assertTrue(profiles.getFirst().loaded());
            assertFalse(profiles.get(1).loaded());
            assertFalse(profiles.get(1).active());
            assertFalse(profiles.getLast().loaded());
            assertTrue(profiles.getLast().active());

            var rebound = new ProfileSource(disabledId, disabled.file(), null, new JsonObject(),
                    new Profile(disabledId.name(), false, true, "key.keyboard.j"));
            sources.set(List.of(system, rebound, script(first), script(broken)));
            changes.set(Optional.of(Set.of()));
            engine.checkForUpdates();
            assertEquals("key.keyboard.j", engine.profileSnapshot().getFirst().keybind());
            assertTrue(engine.profileSnapshot().get(1).loaded());

            Files.writeString(broken, "");
            changes.set(Optional.of(Set.of(ProfileId.script(broken))));
            engine.checkForUpdates();
            assertTrue(engine.profileSnapshot().getLast().loaded());
        } finally {
            engine.shutdown();
            ErrorManager.beginProfileReload("Broken");
        }
    }

    @Test void manualReloadReadsEditedProfilesWithoutAFileWatcherSignal() throws Exception {
        Path profile = directory.resolve("Profile.lua");
        Files.writeString(profile, "version=1");
        AtomicBoolean inWorld = new AtomicBoolean(true);
        AtomicBoolean reloadRequested = new AtomicBoolean();
        AtomicInteger creations = new AtomicInteger();
        AtomicReference<CobaltRuntime> current = new AtomicReference<>();
        Engine engine = engine(inWorld, reloadRequested, creations, current, profile);
        engine.checkForUpdates();
        CobaltRuntime first = current.get();

        Files.writeString(profile, "version=2; initialized=0; lh.on('reload', function(...) assert(select('#', ...)==0); initialized=initialized+1 end)");
        engine.reloadAll();
        engine.checkForUpdates();

        assertTrue(engine.isReady());
        assertEquals(2, creations.get());
        assertNotSame(first, current.get());
        assertEquals(2, current.get().global("Profile", "version").checkInteger());
        assertEquals(1, current.get().global("Profile", "initialized").checkInteger());
    }

    @Test void reloadSignalsCanRecoverAnUnreadyRuntime() throws Exception {
        Path profile = directory.resolve("Profile.lua");
        Files.writeString(profile, "loaded=true");
        AtomicBoolean reloadRequested = new AtomicBoolean();
        AtomicInteger attempts = new AtomicInteger();
        ApiRegistry registry = registry();
        Engine engine = new Engine(registry, () -> true, () -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException("Startup failed");
            return new CobaltRuntime(registry, () -> {}, 0);
        }, profile.getParent(), () -> List.of(script(profile)),
                watcher -> changes(reloadRequested, profile));

        engine.checkForUpdates();
        assertFalse(engine.isReady());
        engine.checkForUpdates();
        assertEquals(1, attempts.get());
        reloadRequested.set(true);
        engine.checkForUpdates();
        assertTrue(engine.isReady());
        assertEquals(2, attempts.get());
        ErrorManager.beginProfileReload();
    }

    @Test void errorEventsDeliverOccurrencesAfterProfilesLoadAndDoNotRecurse() throws Exception {
        ErrorManager.drainEvents();
        Path broken = directory.resolve("Broken.lua");
        Path observer = directory.resolve("Observer.lua");
        Files.writeString(broken, "error('load failed')");
        Files.writeString(observer, """
                errors = {}
                lh.on('error', function(err)
                    errors[#errors + 1] = err
                    error('observer failed')
                end)
                lh.on('tick', function() error('tick failed') end)
                lh.on(1, 'render', function() error('timer failed') end)
                """);
        ApiRegistry registry = registry();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        Engine engine = new Engine(registry, () -> true, () -> runtime, directory,
                () -> List.of(script(broken), script(observer)), watcher -> Optional.empty());

        try {
            engine.checkForUpdates();
            executeProfile(runtime, "Observer", """
                    assert(#errors == 1)
                    assert(errors[1].phase == 'load' and errors[1].isNew)
                    assert(errors[1].line == 1)
                    assert(errors[1].message == 'load failed')
                    """);
            engine.checkForUpdates();
            executeProfile(runtime, "Observer", "assert(#errors == 1)");
            engine.fireEvent("tick");
            engine.fireEvent("tick");
            engine.fireEvent("render");
            engine.checkForUpdates();
            executeProfile(runtime, "Observer", """
                    assert(#errors == 4)
                    assert(errors[2].id == errors[3].id)
                    assert(errors[2].count == 1 and errors[2].isNew)
                    assert(errors[3].count == 2 and not errors[3].isNew)
                    assert(errors[2].group == 'Observer' and not errors[2].system)
                    assert(errors[2].phase == 'tick')
                    assert(errors[2].line == 6)
                    assert(errors[2].message == 'tick failed')
                    assert(errors[4].phase == 'timer')
                    """);
            ErrorEntry handlerError = ErrorManager.snapshot().stream()
                    .filter(error -> error.group().equals("Observer") && error.phase().equals("error"))
                    .findFirst().orElseThrow();
            assertEquals(4, handlerError.count());

            ErrorManager.reportSystem("error-event-test", "system failure");
            engine.checkForUpdates();
            executeProfile(runtime, "Observer", """
                    assert(#errors == 5)
                    assert(errors[5].system and errors[5].group == 'LuaHUD')
                    assert(errors[5].line == -1)
                    assert(errors[5].message == 'system failure')
                    """);
            engine.checkForUpdates();
            executeProfile(runtime, "Observer", "assert(#errors == 5)");
        } finally {
            engine.shutdown();
            ErrorManager.beginProfileReload();
            for (ErrorEntry error : ErrorManager.snapshot()) {
                if (error.phase().equals("error-event-test")) ErrorManager.dismiss(error.id());
            }
        }
    }

    private static Engine engine(AtomicBoolean inWorld, AtomicBoolean reloadRequested,
                                 AtomicInteger creations, AtomicReference<CobaltRuntime> current, Path profile) {
        ApiRegistry registry = registry();
        return new Engine(registry, inWorld::get, () -> {
            creations.incrementAndGet();
            CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
            current.set(runtime);
            return runtime;
        }, profile.getParent(), () -> List.of(script(profile)),
                watcher -> changes(reloadRequested, profile));
    }

    private static ProfileSource script(Path file) {
        ProfileId id = ProfileId.script(file);
        return new ProfileSource(id, file, null, new JsonObject(),
                new Profile(id.name(), true, false, "key.keyboard.unknown"));
    }

    private static Optional<Set<ProfileId>> changes(AtomicBoolean requested, Path profile) {
        return requested.getAndSet(false) ? Optional.of(Set.of(ProfileId.script(profile))) : Optional.empty();
    }

    private static ApiRegistry registry() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var profile = ProfileModel.register(api).type();
        api.event("profile-list-test", LuaType.list(profile), "");
        api.event("reload", "");
        api.event("profile-enable", profile, "");
        api.event("profile-disable", profile, "");
        api.event("profile-reload", profile, "");
        registry.registrar("luahud").event("tick", "");
        registry.registrar("luahud").event("render", "");
        api.event("error", ErrorModel.register(api).type(), "");
        registry.addEventFunctions();
        registry.freeze();
        return registry;
    }
}
