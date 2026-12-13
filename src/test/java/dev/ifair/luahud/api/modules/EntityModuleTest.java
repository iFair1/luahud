package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.world.World;
import net.minecraft.world.entity.ClientEntityManager;
import net.minecraft.world.entity.EntityHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityModuleTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void queriesTrackedEntitiesFromLua() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        EntityModule.register(api, client, CoreModels.register(api));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("assert(#lh.getEntities() == 0)", "no-world");

        client.world = allocate(ClientWorld.class);
        var entities = new ClientEntityManager<>(Entity.class, noopEntityHandler());
        setField(ClientWorld.class, client.world, "entityManager", entities);
        //? if <1.21.2 {
        setField(World.class, client.world, "profiler",
                (Supplier<?>) () -> net.minecraft.util.profiler.DummyProfiler.INSTANCE);
        //?}
        //? if >=1.21.6 {
        /*setField(ClientWorld.class, client.world, "enderDragonParts", List.of());
        *///?}

        addCrystal(entities, 6);
        addCrystal(entities, 5);
        addCrystal(entities, 1);
        var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, null);
        stand.setPosition(3, 0, 0);
        stand.setHealth(4.5f);
        entities.addEntity(stand);

        runtime.execute("""
                local select = lh.getEntities
                local origin = { x = 0, y = 0, z = 0 }
                local crystal = 'minecraft:end_crystal'
                assert(#select() == 4)
                assert(#select({ limit = 0 }) == 0)
                assert(#select({ type = {} }) == 0)
                assert(#select({ type = { crystal }, excludeType = { crystal } }) == 0)
                assert(#select({ type = crystal }) == #select({ type = { crystal } }))
                assert(#select({ excludeType = crystal }) == #select({ excludeType = { crystal } }))
                assert(#select({ type = crystal, excludeType = crystal }) == 0)
                assert(#select({ type = { crystal, 'minecraft:player' }, health = 0 }) == 3)
                local healthy = select({ health = { min = 1 } })
                assert(#healthy == 1 and healthy[1].health == 4)
                assert(#select({ health = 4 }) == 1)
                assert(#select({ distance = { max = 5 } }) == 0)

                local near = select({
                    origin = origin, distance = { min = 5, max = 5 },
                    health = { max = 0 }, sort = 'nearest', limit = 1,
                })
                assert(#near == 1 and near[1].id == crystal and near[1].x == 5)
                local far = select({ origin = origin, distance = { min = 5 }, sort = 'furthest' })
                assert(#far == 2 and far[1].x == 6 and far[2].x == 5)
                assert(#select({ sort = 'random', limit = 2 }) == 2)

                assert(not pcall(select, { distance = 5 }))
                assert(not pcall(select, { distance = { min = 6, max = 5 } }))
                assert(not pcall(select, { health = 0.5 }))
                assert(not pcall(select, { type = { 'minecraft:unknown_entity_type' } }))
                """, "entity-query");

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@class EntityQuery"));
        assertTrue(stub.contains("---@return Entity[]\nfunction lh.getEntities(options)"));
    }

    private static void addCrystal(ClientEntityManager<Entity> entities, double x) {
        var crystal = new EndCrystalEntity(EntityType.END_CRYSTAL, null);
        crystal.setPosition(x, 0, 0);
        entities.addEntity(crystal);
    }

    @SuppressWarnings("unchecked")
    private static EntityHandler<Entity> noopEntityHandler() {
        return (EntityHandler<Entity>) Proxy.newProxyInstance(EntityHandler.class.getClassLoader(),
                new Class<?>[]{EntityHandler.class}, (proxy, method, arguments) -> null);
    }

    private static void setField(Class<?> owner, Object instance, String name, Object value) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }
}
