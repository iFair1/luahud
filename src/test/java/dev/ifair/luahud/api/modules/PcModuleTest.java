package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.core.CobaltRuntime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PcModuleTest {
    @Test void readsSystemMetricsFromLua() throws Exception {
        var registry = new ApiRegistry(Assertions::fail);
        PcModule.register(registry.registrar("luahud"), null);
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                total = lh.pc.ram.total
                available = lh.pc.ram.available
                cpuUsage = lh.pc.cpu.systemUsage
                renderer = lh.pc.gpu.renderer
                """, "pc-metrics");

        int total = runtime.global("total").checkInteger();
        int available = runtime.global("available").checkInteger();
        int cpuUsage = runtime.global("cpuUsage").checkInteger();
        assertTrue(total > 0);
        assertTrue(available >= 0 && available <= total);
        assertTrue(cpuUsage >= -1 && cpuUsage <= 100);
        assertEquals("Unknown GPU", runtime.global("renderer").checkString());
    }
}
