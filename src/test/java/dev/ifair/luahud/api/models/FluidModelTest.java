package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.test.FluidTestWorld;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FluidModelTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void luaExposesCoordinatesSourceFlowingAndFallingStatesAndLiveHeight() throws Exception {
        FluidTestWorld world = new FluidTestWorld();
        BlockPos pos = new BlockPos(4, 64, -8);
        world.set(pos, Fluids.WATER.getStill(false).getBlockState());
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        api.root().value("fluid", models.fluid().type(), LuaDoc.NONE, () -> new FluidModel.FluidView(world, pos));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.fluid.id == 'minecraft:water')
                assert(type(lh.fluid.name) == 'string' and #lh.fluid.name > 0)
                assert(lh.fluid.x == 4 and lh.fluid.y == 64 and lh.fluid.z == -8)
                assert(lh.fluid.isSource and not lh.fluid.isFalling)
                assert(lh.fluid.level == 8)
                assert(math.abs(lh.fluid.height - 8/9) < 0.00001)
                """, "source-fluid");

        world.set(pos.up(), Fluids.WATER.getStill(false).getBlockState());
        runtime.execute("assert(lh.fluid.height == 1)", "submerged-fluid");
        world.set(pos, Fluids.FLOWING_WATER.getFlowing(3, false).getBlockState());
        runtime.execute("""
                assert(lh.fluid.id == 'minecraft:flowing_water')
                assert(not lh.fluid.isSource and not lh.fluid.isFalling)
                assert(lh.fluid.level == 3)
                """, "flowing-fluid");
        world.set(pos, Fluids.FLOWING_LAVA.getFlowing(8, true).getBlockState());
        runtime.execute("""
                assert(lh.fluid.id == 'minecraft:flowing_lava')
                assert(lh.fluid.isFalling and not lh.fluid.isSource)
                """, "falling-fluid");
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@class Fluid"));
        assertTrue(stub.contains("---@field id FluidId"));
        // Registry tags are bound when a world is loaded, outside this test fixture.
        assertTrue(stub.contains("---@field isWater boolean"));
        assertTrue(stub.contains("---@field isLava boolean"));
        assertTrue(stub.contains("---| \"minecraft:flowing_water\""));
    }

    @Test void mutablePositionsAreCopied() {
        var pos = new BlockPos.Mutable(1, 2, 3);
        var fluid = new FluidModel.FluidView(new FluidTestWorld(), pos);
        pos.set(4, 5, 6);
        assertEquals(new BlockPos(1, 2, 3), fluid.pos());
    }
}
