package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class PlacedBlockModelTest {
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

        assertEquals(0.375, PlacedBlockModel.breakProgress(block, client));
        assertEquals(0, PlacedBlockModel.breakProgress(new CoreModels.BlockView(client.world, pos.up()), client));
        assertEquals(0, PlacedBlockModel.breakProgress(new CoreModels.BlockView(allocate(ClientWorld.class), pos), client));
        assertEquals(0, PlacedBlockModel.breakProgress(new CoreModels.BlockView(null, pos), client));
        assertEquals(0, PlacedBlockModel.breakProgress(new CoreModels.BlockView(client.world, null), client));
        assertEquals(0, PlacedBlockModel.breakProgress(block, null));

        set(client.interactionManager, "currentBreakingProgress", 1.25f);
        assertEquals(1, PlacedBlockModel.breakProgress(block, client));
        set(client.interactionManager, "currentBreakingProgress", -0.25f);
        assertEquals(0, PlacedBlockModel.breakProgress(block, client));
        set(client.interactionManager, "currentBreakingProgress", 0.5f);
        set(client.interactionManager, "breakingBlock", false);
        assertEquals(0, PlacedBlockModel.breakProgress(block, client));
        client.interactionManager = null;
        assertEquals(0, PlacedBlockModel.breakProgress(block, client));
    }

    @Test void breakingProgressIsANonOptionalLuaNumber() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var model = PlacedBlockModel.register(api);
        api.root().value("block", model.type(), LuaDoc.NONE, () -> new CoreModels.BlockView(null, BlockPos.ORIGIN));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(type(lh.block.breakProgress) == 'number'); assert(lh.block.breakProgress == 0)", "block-progress");
        assertTrue(StubGenerator.generate(registry).contains("---@field breakProgress number"));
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
