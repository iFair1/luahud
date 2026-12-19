package dev.ifair.luahud.render.resource;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Resolves loaded entities and keeps previews scoped to the current client world. */
public final class EntityResolver {
    private static ClientWorld entityCacheWorld;
    private static final int ENTITY_CACHE_SIZE = 128;
    private static final Map<UUID, Integer> ENTITY_IDS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, Integer> eldest) {
            return size() > ENTITY_CACHE_SIZE;
        }
    };
    private static final Map<EntityType<?>, Entity> ENTITY_PREVIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<EntityType<?>, Entity> eldest) {
            return size() > ENTITY_CACHE_SIZE;
        }
    };

    private EntityResolver() {}

    public static Entity resolve(String value) {
        UUID uuid;
        try {
            uuid = UUID.fromString(value);
        } catch (IllegalArgumentException error) {
            return previewEntity(value);
        }
        return findEntity(uuid, entityWorld());
    }

    public static void clearEntityCache() {
        entityCacheWorld = null;
        ENTITY_IDS.clear();
        ENTITY_PREVIEWS.clear();
    }

    private static ClientWorld entityWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client == null ? null : client.world;
        if (entityCacheWorld != world) {
            clearEntityCache();
            entityCacheWorld = world;
        }
        if (world == null) throw new IllegalStateException("Cannot draw an entity without a loaded world");
        return world;
    }

    private static Entity previewEntity(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) throw new IllegalArgumentException("Invalid entity type ID or UUID: " + id);
        if (!Registries.ENTITY_TYPE.containsId(identifier)) {
            throw new IllegalArgumentException("Entity type not found: " + id);
        }
        EntityType<?> type = Registries.ENTITY_TYPE.get(identifier);
        ClientWorld world = entityWorld();
        Entity preview = ENTITY_PREVIEWS.computeIfAbsent(type, value ->
                //? if <1.21.2 {
                value.create(world)
                //?} else {
                /*value.create(world, net.minecraft.entity.SpawnReason.LOAD)
                *///?}
        );
        if (preview == null) throw new IllegalArgumentException("Entity type cannot be drawn by ID: " + id);
        var player = MinecraftClient.getInstance().player;
        if (player != null) preview.setPosition(player.getX(), player.getY(), player.getZ());
        return preview;
    }

    private static Entity findEntity(UUID uuid, ClientWorld world) {
        Integer entityId = ENTITY_IDS.get(uuid);
        if (entityId != null) {
            Entity cached = world.getEntityById(entityId);
            if (cached != null && cached.getUuid().equals(uuid)) return cached;
            ENTITY_IDS.remove(uuid);
        }
        for (Entity entity : world.getEntities()) {
            if (entity.getUuid().equals(uuid)) {
                ENTITY_IDS.put(uuid, entity.getId());
                return entity;
            }
        }
        throw new IllegalArgumentException("No loaded entity found for UUID: " + uuid);
    }
}
