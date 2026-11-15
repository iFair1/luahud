package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.state.property.Properties;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BlockModelTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void breakingProgressTracksOnlyTheActiveBlockAndResetsWhenStopped() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        client.world = allocate(ClientWorld.class);
        client.interactionManager = allocate(ClientPlayerInteractionManager.class);
        BlockPos pos = new BlockPos(10, 64, 20);
        var block = new CoreModels.BlockView(client.world, pos);
        set(client.interactionManager, "currentBreakingPos", pos);
        set(client.interactionManager, "currentBreakingProgress", 0.375f);
        set(client.interactionManager, "breakingBlock", true);

        assertEquals(0.375, BlockModel.breakProgress(block, client));
        assertEquals(0, BlockModel.breakProgress(new CoreModels.BlockView(client.world, pos.up()), client));
        assertEquals(0, BlockModel.breakProgress(new CoreModels.BlockView(allocate(ClientWorld.class), pos), client));
        assertEquals(0, BlockModel.breakProgress(new CoreModels.BlockView(null, pos), client));
        assertEquals(0, BlockModel.breakProgress(new CoreModels.BlockView(client.world, null), client));
        assertEquals(0, BlockModel.breakProgress(block, null));

        set(client.interactionManager, "currentBreakingProgress", 1.25f);
        assertEquals(1, BlockModel.breakProgress(block, client));
        set(client.interactionManager, "currentBreakingProgress", -0.25f);
        assertEquals(0, BlockModel.breakProgress(block, client));
        set(client.interactionManager, "currentBreakingProgress", 0.5f);
        set(client.interactionManager, "breakingBlock", false);
        assertEquals(0, BlockModel.breakProgress(block, client));
        client.interactionManager = null;
        assertEquals(0, BlockModel.breakProgress(block, client));
    }

    @Test void breakingProgressIsANonOptionalLuaNumber() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var model = BlockModel.register(api);
        api.root().value("block", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, BlockPos.ORIGIN));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(type(lh.block.breakProgress) == 'number'); assert(lh.block.breakProgress == 0)", "block-progress");
        assertTrue(StubGenerator.generate(registry).contains("---@field breakProgress number"));
    }

    @Test void statePropertiesAndPhysicalFieldsAreAvailableInLuaAndInputsRoundTrip() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var model = BlockModel.register(api);
        var stairs = Blocks.OAK_STAIRS.getDefaultState();
        api.root().value("stairs", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, null, stairs));
        api.root().value("stone", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, null, Blocks.STONE.getDefaultState()));
        api.root().value("bedrock", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, null, Blocks.BEDROCK.getDefaultState()));
        api.root().value("air", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, null, Blocks.AIR.getDefaultState()));
        api.root().value("lamp", model.type(), LuaDoc.NONE,
                () -> new CoreModels.BlockView(null, null, Blocks.REDSTONE_LAMP.getDefaultState().with(Properties.LIT, true)));
        var inputs = new ArrayList<CoreModels.BlockView>();
        var capture = api.root().function("capture", LuaType.nil(), "");
        var input = capture.parameter("block", model.inputType(), "");
        capture.call(args -> { inputs.add(args.get(input)); return null; });
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.stone.hardness == 1.5 and lh.stone.blastResistance == 6)
                assert(lh.stone.isSolid and not lh.stone.isReplaceable)
                assert(lh.bedrock.hardness == -1)
                assert(lh.lamp.luminance == 15 and lh.lamp.properties.lit == 'true')
                assert(lh.air.isReplaceable and not lh.air.isSolid)
                assert(lh.stairs.properties.waterlogged == 'false')
                lh.capture(lh.stairs)
                lh.capture({id=lh.stairs.id, properties={facing='east', waterlogged='true'}})
                """, "block-properties");
        assertSame(stairs, inputs.get(0).state());
        assertEquals("east", BlockModel.properties(inputs.get(1).state()).get("facing"));
        assertTrue(inputs.get(1).state().get(Properties.WATERLOGGED));
        assertEquals(Map.of("lit", "true"), BlockModel.properties(Blocks.REDSTONE_LAMP.getDefaultState().with(Properties.LIT, true)));
        assertThrows(org.squiddev.cobalt.LuaError.class, () -> runtime.execute(
                "lh.capture({id='oak_stairs', properties={facing='up'}})", "invalid-value"));
        assertThrows(org.squiddev.cobalt.LuaError.class, () -> runtime.execute(
                "lh.capture({id='stone', properties={facing='east'}})", "invalid-property"));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
