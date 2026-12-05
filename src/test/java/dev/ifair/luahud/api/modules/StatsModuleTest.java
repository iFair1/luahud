package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Items;
import net.minecraft.stat.Stat;
import net.minecraft.stat.StatHandler;
import net.minecraft.stat.Stats;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

class StatsModuleTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void readsCustomItemBlockAndEntityStatsFromLua() throws Exception {
        StatHandler stats = new StatHandler();
        stats.setStat(null, Stats.CUSTOM.getOrCreateStat(Stats.WALK_ONE_CM), 1234);
        stats.setStat(null, Stats.USED.getOrCreateStat(Items.DIAMOND_PICKAXE), 42);
        stats.setStat(null, Stats.MINED.getOrCreateStat(Blocks.STONE), 18);
        stats.setStat(null, Stats.KILLED.getOrCreateStat(EntityType.ZOMBIE), 3);
        var runtime = new CobaltRuntime(registry(stats::getStat), () -> {}, 0);
        runtime.start();
        runtime.execute("""
                walked = lh.getStat('custom', 'minecraft:walk_one_cm')
                used = lh.getStat('used', 'minecraft:diamond_pickaxe')
                mined = lh.getStat('mined', 'stone')
                killed = lh.getStat('killed', 'zombie')
                killedBy = lh.getStat('killed_by', 'zombie')
                """, "stats");

        assertEquals(1234, runtime.global("walked").checkInteger());
        assertEquals(42, runtime.global("used").checkInteger());
        assertEquals(18, runtime.global("mined").checkInteger());
        assertEquals(3, runtime.global("killed").checkInteger());
        assertEquals(0, runtime.global("killedBy").checkInteger());
        assertThrows(LuaError.class, () -> runtime.execute("lh.getStat('minecraft:walk_one_cm')", "missing-category"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.getStat('custom')", "missing-custom-id"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.getStat('used')", "missing-target"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.getStat('unknown', 'stone')", "unknown-category"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.getStat('mined', 'diamond_pickaxe')", "wrong-registry"));
    }

    @Test void generatesCategorySpecificCompletionsAndReturnsZeroWithoutPlayer() throws Exception {
        ApiRegistry registry = new ApiRegistry(Assertions::fail);
        StatsModule.register(registry.registrar("luahud"), null);
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("walked = lh.getStat('custom', 'walk_one_cm')", "disconnected");
        assertEquals(0, runtime.global("walked").checkInteger());

        String stub = StubGenerator.generate(registry, true);
        assertTrue(stub.contains("---@alias CustomStatId\n"));
        assertTrue(stub.contains("---| \"minecraft:walk_one_cm\""));
        assertTrue(stub.contains("---@overload fun(category: \"used\", id: ItemId): number\n"));
        assertTrue(stub.contains("---@overload fun(category: \"mined\", id: BlockId): number\n"));
        assertTrue(stub.contains("---@overload fun(category: \"killed\", id: EntityTypeId): number\n"));
        assertTrue(stub.contains("---@param category \"custom\" Statistic category\n"));
        assertTrue(stub.contains("---@param id CustomStatId Registry ID for the statistic category\n"));
        assertTrue(stub.contains("---@return number\nfunction lh.getStat(category, id) end"));
    }

    private static ApiRegistry registry(ToIntFunction<Stat<?>> read) {
        var registry = new ApiRegistry(Assertions::fail);
        StatsModule.registerReader(registry.registrar("luahud"), read);
        registry.freeze();
        return registry;
    }
}
