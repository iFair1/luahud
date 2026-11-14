package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaArguments;
import dev.ifair.luahud.api.LuaParameter;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.models.CoreModels;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.fluid.Fluids;
import net.minecraft.state.property.Properties;
import dev.ifair.luahud.test.FluidTestWorld;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.*;

class FacingModuleTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void nilDistanceReadsTheCurrentCrosshairTargetWithoutRaycasting() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        FacingModule.register(api, client, CoreModels.register(api));
        registry.freeze();
        var facing = (ApiRegistry.NamespaceNode) registry.rootNode().children().get("facing");
        var block = (ApiRegistry.FunctionNode) facing.children().get("getTargetBlock");
        var entity = (ApiRegistry.FunctionNode) facing.children().get("getTargetEntity");
        LuaArguments nilDistance = new LuaArguments() {
            @Override public <T> T get(LuaParameter<T> parameter) { return null; }
        };

        BlockPos pos = new BlockPos(4, 64, 8);
        client.crosshairTarget = new BlockHitResult(Vec3d.ofCenter(pos), Direction.NORTH, pos, false);
        assertEquals(pos, ((CoreModels.BlockView) block.callable().call(nilDistance)).pos());
        assertNull(entity.callable().call(nilDistance));

        PigEntity pig = allocate(PigEntity.class);
        client.crosshairTarget = new EntityHitResult(pig, Vec3d.ZERO);
        assertSame(pig, entity.callable().call(nilDistance));
        assertNull(block.callable().call(nilDistance));

        client.crosshairTarget = BlockHitResult.createMissed(Vec3d.ZERO, Direction.NORTH, BlockPos.ORIGIN);
        assertNull(block.callable().call(nilDistance));
        assertNull(entity.callable().call(nilDistance));
        client.crosshairTarget = null;
        assertNull(block.callable().call(nilDistance));
        assertNull(entity.callable().call(nilDistance));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    @Test void fluidRaycastFindsSourcesAndFlowingFluidsAndRespectsDistanceAndSolidBlocks() {
        FluidTestWorld world = new FluidTestWorld();
        BlockPos pos = new BlockPos(0, 64, 4);
        Vec3d start = new Vec3d(0.5, 64.1, 0.5);
        Vec3d end = start.add(0, 0, 10);
        for (var state : new net.minecraft.fluid.FluidState[]{
                Fluids.WATER.getStill(false), Fluids.FLOWING_WATER.getFlowing(3, false),
                Fluids.LAVA.getStill(false), Fluids.FLOWING_LAVA.getFlowing(8, true)}) {
            world.set(pos, state.getBlockState());
            var hit = FacingModule.raycastFluid(world, start, end, ShapeContext.absent());
            var fluid = FacingModule.fluidAt(world, hit);
            assertNotNull(fluid);
            assertEquals(pos, fluid.pos());
            assertEquals(state.getFluid(), fluid.state().getFluid());
            assertNull(FacingModule.fluidAt(world,
                    FacingModule.raycastFluid(world, start, start.add(0, 0, 2), ShapeContext.absent())));
        }
        world.set(new BlockPos(0, 64, 2), Blocks.STONE.getDefaultState());
        assertNull(FacingModule.fluidAt(world, FacingModule.raycastFluid(world, start, end, ShapeContext.absent())));
    }

    @Test void fluidConversionIncludesWaterloggedBlocksAndRejectsMissesEntitiesAndEmptyBlocks() throws Exception {
        FluidTestWorld world = new FluidTestWorld();
        BlockPos pos = new BlockPos(0, 64, 4);
        var hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.NORTH, pos, false);
        assertNull(FacingModule.fluidAt(world, hit));
        world.set(pos, Blocks.OAK_SLAB.getDefaultState().with(Properties.WATERLOGGED, true));
        assertNotNull(FacingModule.fluidAt(world, hit));
        assertNull(FacingModule.fluidAt(world, BlockHitResult.createMissed(Vec3d.ofCenter(pos), Direction.NORTH, pos)));
        assertNull(FacingModule.fluidAt(world, new EntityHitResult(allocate(PigEntity.class), Vec3d.ZERO)));
        assertNull(FacingModule.fluidAt(null, hit));
        assertNull(FacingModule.fluidAt(world, null));
    }

    @Test void fluidXrayPassesThroughWallsButStillRespectsFluidShapesAndRange() {
        FluidTestWorld world = new FluidTestWorld();
        Vec3d start = new Vec3d(0.5, 64.1, 0.5);
        Vec3d end = start.add(0, 0, 10);
        world.set(new BlockPos(0, 64, 2), Blocks.STONE.getDefaultState());
        BlockPos water = new BlockPos(0, 64, 4);
        world.set(water, Fluids.FLOWING_WATER.getFlowing(3, false).getBlockState());
        world.set(new BlockPos(0, 64, 6), Fluids.LAVA.getStill(false).getBlockState());

        assertNull(FacingModule.fluidAt(world,
                FacingModule.raycastFluid(world, start, end, ShapeContext.absent(), false)));
        var hit = FacingModule.raycastFluid(world, start, end, ShapeContext.absent(), true);
        assertEquals(water, FacingModule.fluidAt(world, hit).pos());
        assertNull(FacingModule.fluidAt(world,
                FacingModule.raycastFluid(world, start, start.add(0, 0, 3), ShapeContext.absent(), true)));

        // The ray goes over the shallow water, then hits the taller lava surface.
        Vec3d highStart = start.add(0, 0.5, 0);
        var highHit = FacingModule.raycastFluid(world, highStart, highStart.add(0, 0, 10), ShapeContext.absent(), true);
        assertEquals(new BlockPos(0, 64, 6), FacingModule.fluidAt(world, highHit).pos());
        assertNull(FacingModule.fluidAt(world,
                FacingModule.raycastFluid(world, start, start.add(10, 0, 0), ShapeContext.absent(), true)));
    }

}
