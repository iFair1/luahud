package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.core.Engine;
import dev.ifair.luahud.core.RuntimeTestSupport;
import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.preview.BlockPainter;
import dev.ifair.luahud.render.preview.GuiBlockBreaking;
import dev.ifair.luahud.render.resource.EntityResolver;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import static org.junit.jupiter.api.Assertions.*;

class BlockRenderingTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @AfterEach void clear() {
        RenderBuffer.clear();
        RenderModule.resetSection();
    }

    @Test void shutdownReleasesCachedWorldReferences() throws Exception {
        Engine engine = RuntimeTestSupport.inWorldEngine(new ApiRegistry(ignored -> {}));
        var world = allocate(net.minecraft.client.world.ClientWorld.class);
        var blocks = BlockPainter.class.getDeclaredField("world");
        var entities = EntityResolver.class.getDeclaredField("entityCacheWorld");
        blocks.setAccessible(true);
        entities.setAccessible(true);
        try {
            blocks.set(null, world);
            entities.set(null, world);
        } finally {
            engine.shutdown();
        }
        assertNull(blocks.get(null));
        assertNull(entities.get(null));
    }

    @Test void blocksAcceptIdsTablesAndModelsAndPreservePlacedState() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        var stairs = Blocks.OAK_STAIRS.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.EAST);
        api.root().value("block", models.block().type(), LuaDoc.NONE,
                () -> new CoreModels.BlockView(null, BlockPos.ORIGIN, stairs));
        RenderModule.register(registry, models);
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                lh.section({iconScale=2, opacity=0.5})
                lh.drawBlock('minecraft:air', {drawAir=true})
                lh.drawBlock('minecraft:stone')
                lh.drawBlock({id='minecraft:dirt'}, {scale=3, opacity=0.5, newLine=true})
                lh.drawBlock(lh.block, {yaw=405, pitch=-390, roll=450, showBreakOverlay=true})
                lh.canvas({width=30, height=30}, function(c)
                    c:block(4, 5, lh.block, {rotation=20, yaw=0, pitch=0, roll=15})
                end)
                """, "draw-block");

        var section = RenderBuffer.sections().getFirst();
        var air = (RenderElement.Block) section.rows().getFirst().entries().getFirst().element();
        assertEquals(24, RenderElementMeasurer.width(air, null, 1));
        assertEquals(24, RenderElementMeasurer.height(air, null, 1));
        var first = (RenderElement.Block) section.rows().getFirst().entries().get(1).element();
        var second = (RenderElement.Block) section.rows().getFirst().entries().get(2).element();
        var placed = (RenderElement.Block) section.rows().get(1).entries().getFirst().element();
        assertEquals(Blocks.STONE.getDefaultState(), first.value());
        assertEquals(2, first.scale());
        assertEquals(0.5f, first.opacity());
        assertEquals(45, first.yaw());
        assertEquals(-30, first.pitch());
        assertEquals(0, first.roll());
        assertEquals(-1, first.breakStage());
        assertEquals(Blocks.DIRT.getDefaultState(), second.value());
        assertEquals(6, second.scale());
        assertEquals(0.25f, second.opacity());
        assertSame(stairs, placed.value());
        assertEquals(45, placed.yaw());
        assertEquals(-30, placed.pitch());
        assertEquals(90, placed.roll());
        assertEquals(BlockPos.ORIGIN, placed.sourcePos());
        assertEquals(-1, placed.breakStage());
        assertEquals(24, RenderElementMeasurer.width(placed, null, 1));
        assertEquals(0, RenderElementMeasurer.height(
                new RenderElement.Block(Blocks.AIR.getDefaultState(), 1, 0, 0, 0, 1), null, 1));
        var canvas = RenderBuffer.sections().getLast().canvas();
        var content = (CanvasDrawing.Content) canvas.drawing().commands().getFirst();
        assertSame(stairs, ((RenderElement.Block) content.element()).value());
        assertEquals(15, ((RenderElement.Block) content.element()).roll());
        assertEquals(0, ((RenderElement.Block) content.element()).pitch());
        assertEquals(new CanvasTransform(4, 5, 1, 20, 0, 0), content.transform());

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@class Block\n"));
        assertFalse(stub.contains("PlacedBlock"));
        assertTrue(stub.contains("---@param block BlockId | Block | BlockInput"));
        assertTrue(stub.contains("---@param options? BlockOptions"));
        String blockOptions = stub.substring(stub.indexOf("---@class BlockOptions"));
        blockOptions = blockOptions.substring(0, blockOptions.indexOf("\n\n"));
        assertFalse(blockOptions.contains("fullBright"));
    }

    @Test void invalidBlocksAndOptionsSurfaceAsLuaErrors() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        for (String reference : new String[]{"'minecraft:Invalid ID'", "'minecraft:missing_block'", "{id='minecraft:missing_block'}", "{}"}) {
            assertThrows(LuaError.class, () -> runtime.execute("lh.drawBlock(" + reference + ")", "invalid-block"));
        }
        assertThrows(LuaError.class, () -> runtime.execute("lh.drawBlock('stone', {scle=2})", "invalid-options"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.drawBlock('stone', {x=2})", "removed-coordinate"));
        for (String key : new String[]{"yaw", "pitch", "roll"}) {
            assertThrows(LuaError.class, () -> runtime.execute("lh.drawBlock('stone', {" + key + "=0/0})", "invalid-angle"));
        }
        assertThrows(LuaError.class, () -> runtime.execute(
                "lh.drawBlock({id='oak_stairs', properties={waterlogged='maybe'}})", "invalid-state"));
    }

    @Test void crackStagesMatchVanillaAndRendererMixinsApply() throws Exception {
        assertEquals(-1, RenderModule.breakStage(0));
        assertEquals(-1, RenderModule.breakStage(Double.NaN));
        assertEquals(0, RenderModule.breakStage(0.01));
        assertEquals(3, RenderModule.breakStage(0.375));
        assertEquals(9, RenderModule.breakStage(1));
        Class.forName("net.minecraft.client.render.entity.DisplayEntityRenderer$BlockDisplayEntityRenderer");
        //? if >=1.21.2 {
        /*var first = (GuiBlockBreaking) new net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState();
        var second = (GuiBlockBreaking) new net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState();
        first.luahud$setBreakStage(3);
        assertEquals(3, first.luahud$getBreakStage());
        assertEquals(-1, second.luahud$getBreakStage());
        *///?}
    }

    @Test void breakingCracksAreCapturedOnlyForTheMatchingPlacedBlockAndCanBeDisabled() throws Exception {
        var client = allocate(net.minecraft.client.MinecraftClient.class);
        client.world = allocate(net.minecraft.client.world.ClientWorld.class);
        client.interactionManager = allocate(net.minecraft.client.network.ClientPlayerInteractionManager.class);
        var pos = new BlockPos(10, 64, 20);
        set(client.interactionManager, "currentBreakingPos", pos);
        set(client.interactionManager, "currentBreakingProgress", 0.375f);
        set(client.interactionManager, "breakingBlock", true);
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        api.root().value("target", models.block().type(), LuaDoc.NONE,
                () -> new CoreModels.BlockView(client.world, pos, Blocks.STONE.getDefaultState()));
        api.root().value("other", models.block().type(), LuaDoc.NONE,
                () -> new CoreModels.BlockView(client.world, pos.up(), Blocks.STONE.getDefaultState()));
        RenderModule.register(registry, models);
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        var singleton = net.minecraft.client.MinecraftClient.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        Object original = singleton.get(null);
        try {
            singleton.set(null, client);
            runtime.start();
            runtime.execute("""
                    lh.drawBlock(lh.target, {showBreakOverlay=true})
                    lh.drawBlock(lh.target, {showBreakOverlay=false})
                    lh.drawBlock(lh.other, {showBreakOverlay=true})
                    lh.drawBlock('stone', {showBreakOverlay=true})
                    """, "breaking-overlay");
            var elements = RenderTestAssertions.elements(RenderBuffer.sections().getFirst().rows().getFirst());
            assertEquals(3, ((RenderElement.Block) elements.get(0)).breakStage());
            for (int i = 1; i < elements.size(); i++) assertEquals(-1, ((RenderElement.Block) elements.get(i)).breakStage());
            set(client.interactionManager, "currentBreakingProgress", 0.8f);
            assertEquals(3, ((RenderElement.Block) elements.getFirst()).breakStage());
        } finally {
            singleton.set(null, original);
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
