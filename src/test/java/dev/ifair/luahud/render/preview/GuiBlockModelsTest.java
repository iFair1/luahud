package dev.ifair.luahud.render.preview;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GuiBlockModelsTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void blockIconsAreAlwaysBrightAndIgnoreSurroundingBlocksWhileKeepingBiomeTint() {
        var source = new View();
        source.states.put(BlockPos.ORIGIN.up(), Blocks.STONE.getDefaultState());
        source.states.put(BlockPos.ORIGIN.east(), Blocks.STONE.getDefaultState());
        var state = Blocks.SHORT_GRASS.getDefaultState();
        var icon = GuiBlockRenderData.create(source, state, BlockPos.ORIGIN, null);
        assertEquals(15, icon.view().getLightLevel(LightType.SKY, BlockPos.ORIGIN));
        assertEquals(15, icon.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN));
        assertEquals(15, icon.view().getBaseLightLevel(BlockPos.ORIGIN, 11));
        assertEquals(1, icon.view().getBrightness(Direction.NORTH, true));
        assertEquals(0x448822, icon.view().getColor(BlockPos.ORIGIN, null));
        assertSame(state, icon.view().getBlockState(BlockPos.ORIGIN));
        assertSame(Blocks.AIR.getDefaultState(), icon.view().getBlockState(BlockPos.ORIGIN.up()));
        assertSame(Blocks.AIR.getDefaultState(), icon.view().getBlockState(BlockPos.ORIGIN.east()));
    }

    @Test void chestAndSignModelsUseBlockEntitiesWithTheirActualState() {
        var source = new View();
        var chest = Blocks.CHEST.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST);
        var icon = GuiBlockRenderData.create(source, chest, BlockPos.ORIGIN, null);
        assertInstanceOf(ChestBlockEntity.class, icon.blockEntity());
        assertSame(chest, icon.blockEntity().getCachedState());
        assertEquals(Direction.EAST, icon.blockEntity().getCachedState().get(Properties.HORIZONTAL_FACING));
        var reused = GuiBlockRenderData.create(source, chest, BlockPos.ORIGIN, icon);
        assertSame(icon.blockEntity(), reused.blockEntity());

        var sign = Blocks.OAK_SIGN.getDefaultState().with(Properties.ROTATION, 4);
        var signIcon = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN, null);
        assertInstanceOf(SignBlockEntity.class, signIcon.blockEntity());
        assertSame(sign, signIcon.blockEntity().getCachedState());
        assertEquals(BlockRenderType.MODEL, Blocks.FURNACE.getDefaultState().getRenderType());
    }

    @Test void placedSignKeepsItsBlockEntityAndDifferentDrawingsKeepTheirOwnContext() {
        var source = new View();
        var sign = Blocks.OAK_SIGN.getDefaultState();
        var entity = new SignBlockEntity(BlockPos.ORIGIN, sign);
        source.states.put(BlockPos.ORIGIN, sign);
        source.entities.put(BlockPos.ORIGIN, entity);
        var first = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN, null);
        var second = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN.up(), first);
        assertSame(entity, first.blockEntity());
        assertNotSame(first.blockEntity(), second.blockEntity());
        assertEquals(BlockPos.ORIGIN, first.pos());
        assertEquals(BlockPos.ORIGIN.up(), second.pos());
        assertEquals(15, first.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN));
        assertEquals(15, second.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN));
    }

    private static final class View implements BlockRenderView {
        final Map<BlockPos, BlockState> states = new HashMap<>();
        final Map<BlockPos, BlockEntity> entities = new HashMap<>();
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.getDefaultState()); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return entities.get(pos); }
        @Override public net.minecraft.fluid.FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getHeight() { return 384; }
        @Override public int getBottomY() { return -64; }
        @Override public float getBrightness(Direction direction, boolean shaded) { return shaded ? 0.8f : 1; }
        @Override public LightingProvider getLightingProvider() { throw new AssertionError("Use per-position light"); }
        @Override public int getColor(BlockPos pos, ColorResolver resolver) { return 0x448822; }
        @Override public int getLightLevel(LightType type, BlockPos pos) {
            throw new AssertionError("HUD icons must not sample world lighting");
        }
    }
}
