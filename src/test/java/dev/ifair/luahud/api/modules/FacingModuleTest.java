package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaArguments;
import dev.ifair.luahud.api.LuaParameter;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.models.CoreModels;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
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
}
