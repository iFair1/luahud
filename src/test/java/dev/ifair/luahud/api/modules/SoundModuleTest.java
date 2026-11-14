package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.sound.RecordTracker;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SoundModuleTest {
    @Test void soundStubsDeclareNullableRecordAndAllFields() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        SoundModule.register(registry.registrar("luahud"), null);
        registry.freeze();
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field mood number"));
        assertTrue(stub.contains("---@field record PlayingRecord?"));
        assertTrue(stub.contains("---@field length number"));
        for (String field : new String[] {"elapsed", "remaining"}) {
            assertTrue(stub.contains("---@field " + field + " integer"));
        }
        for (String field : new String[] {"id", "name"}) {
            assertTrue(stub.contains("---@field " + field + " string"));
        }
    }

    @Test void recordModelIsReadableFromLuaAndAllowsNil() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        SoundModule.register(api, null);
        @SuppressWarnings("unchecked")
        var model = (ModelBuilder<RecordTracker.PlayingRecord>) registry.models().getFirst();
        AtomicReference<RecordTracker.PlayingRecord> current = new AtomicReference<>();
        api.root().value("testRecord", LuaType.optional(model.type()), LuaDoc.NONE, current::get);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(lh.testRecord == nil)", "empty-record");
        current.set(new RecordTracker.PlayingRecord("minecraft:music_disc_cat", "C418 - cat", 185, 25));
        runtime.execute("local r=lh.testRecord; assert(r.id == 'minecraft:music_disc_cat'); "
                + "assert(r.name == 'C418 - cat'); assert(r.length == 185); "
                + "assert(r.elapsed == 25); assert(r.remaining == 160); "
                + "assert(tostring(r.elapsed) == '25'); assert(tostring(r.remaining) == '160')", "playing-record");
        current.set(new RecordTracker.PlayingRecord("minecraft:music_disc_cat", "C418 - cat", 185, 0));
        runtime.execute("assert(lh.testRecord.elapsed == 0); assert(lh.testRecord.remaining == 185)", "before-first-second");
        current.set(new RecordTracker.PlayingRecord("minecraft:music_disc_cat", "C418 - cat", 185, 1));
        runtime.execute("assert(lh.testRecord.elapsed == 1); assert(lh.testRecord.remaining == 184)", "first-second");
        current.set(new RecordTracker.PlayingRecord("minecraft:music_disc_cat", "C418 - cat", 185, 185));
        runtime.execute("assert(lh.testRecord.elapsed == 185); assert(lh.testRecord.remaining == 0)", "finished-record");
    }
}
