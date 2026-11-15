package dev.ifair.luahud.render;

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

    @Test void opaqueBlockUsesExteriorLightAndPreservesEachFacesActualLight() {
        var source = new View();
        source.states.put(BlockPos.ORIGIN, Blocks.STONE.getDefaultState());
        var icon = GuiBlockRenderData.create(source, Blocks.STONE.getDefaultState(), BlockPos.ORIGIN, false, null);
        assertEquals(0, net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(icon.view(), BlockPos.ORIGIN));
        assertEquals(0xF000C0, GuiBlockRenderData.surfaceLight(icon.view(), BlockPos.ORIGIN));
        assertEquals(15, icon.view().getLightLevel(LightType.SKY, BlockPos.ORIGIN.up()));
        assertEquals(0, icon.view().getLightLevel(LightType.SKY, BlockPos.ORIGIN.east()));
        assertEquals(12, icon.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN.east()));
        assertEquals(0.8f, icon.view().getBrightness(Direction.NORTH, true));
    }

    @Test void fullBrightAndBiomeColorsRemainIndependent() {
        var source = new View();
        var state = Blocks.SHORT_GRASS.getDefaultState();
        var normal = GuiBlockRenderData.create(source, state, BlockPos.ORIGIN, false, null);
        var bright = GuiBlockRenderData.create(source, state, BlockPos.ORIGIN, true, null);
        assertEquals(0, normal.view().getLightLevel(LightType.SKY, BlockPos.ORIGIN));
        assertEquals(15, bright.view().getLightLevel(LightType.SKY, BlockPos.ORIGIN));
        assertEquals(15, bright.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN));
        assertEquals(0xF000F0, GuiBlockRenderData.surfaceLight(bright.view(), BlockPos.ORIGIN));
        assertEquals(0x448822, normal.view().getColor(BlockPos.ORIGIN, null));
        assertEquals(0x448822, bright.view().getColor(BlockPos.ORIGIN, null));
        assertSame(state, bright.view().getBlockState(BlockPos.ORIGIN));
        assertSame(Blocks.AIR.getDefaultState(), bright.view().getBlockState(BlockPos.ORIGIN.up()));
    }

    @Test void chestAndSignModelsUseBlockEntitiesWithTheirActualState() {
        var source = new View();
        var chest = Blocks.CHEST.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST);
        var icon = GuiBlockRenderData.create(source, chest, BlockPos.ORIGIN, true, null);
        assertInstanceOf(ChestBlockEntity.class, icon.blockEntity());
        assertSame(chest, icon.blockEntity().getCachedState());
        assertEquals(Direction.EAST, icon.blockEntity().getCachedState().get(Properties.HORIZONTAL_FACING));
        var reused = GuiBlockRenderData.create(source, chest, BlockPos.ORIGIN, false, icon);
        assertSame(icon.blockEntity(), reused.blockEntity());

        var sign = Blocks.OAK_SIGN.getDefaultState().with(Properties.ROTATION, 4);
        var signIcon = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN, true, null);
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
        var first = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN, false, null);
        var second = GuiBlockRenderData.create(source, sign, BlockPos.ORIGIN.up(), true, first);
        assertSame(entity, first.blockEntity());
        assertNotSame(first.blockEntity(), second.blockEntity());
        assertEquals(BlockPos.ORIGIN, first.pos());
        assertEquals(BlockPos.ORIGIN.up(), second.pos());
        assertEquals(0, first.view().getLightLevel(LightType.BLOCK, BlockPos.ORIGIN));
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
            if (type == LightType.SKY && pos.equals(BlockPos.ORIGIN.up())) return 15;
            if (type == LightType.BLOCK && pos.equals(BlockPos.ORIGIN.east())) return 12;
            return 0;
        }
    }
}
