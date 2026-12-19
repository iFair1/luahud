package dev.ifair.luahud.api.core;

import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldEventsTest {
    @Test
    void eventsDeliverTheirPayloadsToLua() throws Exception {
        ApiRegistry registry = new ApiRegistry(message -> { throw new AssertionError(message); });
        CoreApi.register(registry, null);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                count = 0
                lh.on('world-join', function() count = count + 1 end)
                lh.on('world-leave', function() count = count + 1 end)
                lh.on('respawn', function() count = count + 1 end)
                lh.on('dimension-change', function(id) dimension = id end)
                lh.on('chat-receive', function(text) message = text:plain() end)
                """, "events");
        runtime.fireEvent("world-join");
        runtime.fireEvent("world-leave");
        runtime.fireEvent("respawn");
        runtime.fireEvent("dimension-change", "minecraft:the_nether");
        runtime.fireEvent("chat-receive", Text.literal("Hello"));
        assertEquals(3, runtime.global("count").checkInteger());
        assertEquals("minecraft:the_nether", runtime.global("dimension").checkString());
        assertEquals("Hello", runtime.global("message").checkString());
    }
}
