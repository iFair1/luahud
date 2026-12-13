package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaTableValue;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.EntityModel;
import dev.ifair.luahud.api.models.ModelRegistryValues;
import dev.ifair.luahud.api.models.RegistryIds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class EntityModule {
    private EntityModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        var types = LuaType.union(RegistryIds.ENTITY_TYPE, LuaType.list(RegistryIds.ENTITY_TYPE));
        var distance = LuaType.inputTable("EntityDistanceRange", fields -> fields
                .optional("min", LuaType.number(), "Inclusive minimum distance in blocks")
                .optional("max", LuaType.number(), "Inclusive maximum distance in blocks"));
        var health = LuaType.inputTable("EntityHealthRange", fields -> fields
                .optional("min", LuaType.number(), "Inclusive minimum integer health")
                .optional("max", LuaType.number(), "Inclusive maximum integer health"));
        var origin = LuaType.inputTable("EntityQueryOrigin", fields -> fields
                .field("x", LuaType.number(), "X coordinate")
                .field("y", LuaType.number(), "Y coordinate")
                .field("z", LuaType.number(), "Z coordinate"));
        var sort = LuaType.union(LuaType.literal("arbitrary"), LuaType.literal("nearest"),
                LuaType.literal("furthest"), LuaType.literal("random"));
        var query = LuaType.inputTable("EntityQuery", fields -> fields
                .optional("type", types, "Match an entity type or any type in a list. An empty list matches none. Omit to allow all types")
                .optional("excludeType", types, "Exclude an entity type or all types in a list, even if they also appear in type")
                .optional("distance", distance, "Three-dimensional distance range. Omit either bound to leave it open")
                .optional("health", LuaType.union(LuaType.number(), health),
                        "Exact integer health or an inclusive range, using Entity.health (0 for non-living entities)")
                .optional("origin", origin, "Origin for distance filtering and sorting. Defaults to the local player when present")
                .optional("sort", sort, "Result order. Defaults to arbitrary")
                .optional("limit", LuaType.number(), "Maximum result count as a non-negative integer")
                .optional("includeSelf", LuaType.bool(), "Allow the local player to match. Defaults to true"));
        var function = api.root().function("getEntities", LuaType.list(models.entity().type()),
                "Select entities tracked in the current client world. Returns an empty list without a world or when the query requires an origin and none is available.");
        var options = function.optionalParameter("options", query, "Client-side entity filters and result ordering");
        function.call(arguments -> getEntities(client, arguments.get(options)));
    }

    private static List<Entity> getEntities(MinecraftClient client, LuaTableValue options) {
        var world = client == null ? null : client.world;
        if (world == null) return List.of();

        Entity player = client.player;
        Vec3d playerPos = player == null ? null : new Vec3d(player.getX(), player.getY(), player.getZ());
        Query query = Query.parse(LuaTableValue.orEmpty(options), playerPos);
        if (query.limit == 0 || (query.types != null && query.types.isEmpty())
                || (query.needsOrigin() && query.origin == null)) return List.of();

        Box bounds = query.searchBounds();
        Iterable<Entity> candidates = bounds == null ? world.getEntities()
                : world.getEntitiesByClass(Entity.class, bounds, entity -> !entity.isRemoved());
        return query.select(candidates, player);
    }

    private record Query(Set<EntityType<?>> types, Set<EntityType<?>> excludedTypes, Range distance, Range health,
                         Vec3d origin, String sort, int limit, boolean includeSelf) {

        static Query parse(LuaTableValue options, Vec3d playerPos) {
            LuaTableValue originFields = options.table("origin");
            Vec3d origin = originFields == null ? playerPos : new Vec3d(
                    finite(originFields, "x", "origin"), finite(originFields, "y", "origin"),
                    finite(originFields, "z", "origin"));
            int limit = options.contains("limit") ? integer(options.number("limit", 0), "limit") : Integer.MAX_VALUE;

            Object health = options.get("health");
            Range healthRange;
            if (health instanceof Number number) {
                int exact = integer(number.doubleValue(), "health");
                healthRange = new Range(exact, exact);
            } else {
                healthRange = Range.parse(options.table("health"), "health");
                if (healthRange != null) {
                    integer(healthRange.min, "health.min");
                    if (Double.isFinite(healthRange.max)) integer(healthRange.max, "health.max");
                }
            }

            return new Query(options.contains("type") ? readTypes(options, "type") : null,
                    readTypes(options, "excludeType"), Range.parse(options.table("distance"), "distance"),
                    healthRange, origin, options.string("sort", "arbitrary"), limit,
                    options.bool("includeSelf", true));
        }

        private static Set<EntityType<?>> readTypes(LuaTableValue options, String field) {
            Object value = options.get(field);
            List<?> ids = value instanceof String id ? List.of(id) : (List<?>) value;
            if (ids == null || ids.isEmpty()) return Set.of();
            Set<EntityType<?>> result = new HashSet<>();
            for (Object id : ids) {
                result.add(ModelRegistryValues.registryValue(Registries.ENTITY_TYPE, (String) id, "entity type"));
            }
            return result;
        }

        boolean needsOrigin() {
            return distance != null || sort.equals("nearest") || sort.equals("furthest");
        }

        Box searchBounds() {
            // Large boxes can visit many empty sections. Scan the tracked list for those queries.
            if (distance == null || origin == null || distance.max > 128
                    || Math.abs(origin.x) >= Integer.MAX_VALUE - 130
                    || Math.abs(origin.y) >= Integer.MAX_VALUE - 130
                    || Math.abs(origin.z) >= Integer.MAX_VALUE - 130) return null;
            // Leave room for inclusive boundaries because the section lookup tests box intersection.
            double extent = distance.max + 1;
            return new Box(origin.x - extent, origin.y - extent, origin.z - extent,
                    origin.x + extent, origin.y + extent, origin.z + extent);
        }

        List<Entity> select(Iterable<Entity> candidates, Entity player) {
            if (limit == 0 || (needsOrigin() && origin == null)) return List.of();
            boolean nearest = sort.equals("nearest");
            boolean furthest = sort.equals("furthest");
            boolean sortByDistance = nearest || furthest;
            boolean measureDistance = distance != null || sortByDistance;
            boolean chooseOne = sortByDistance && limit == 1;
            Entity best = null;
            double bestDistance = 0;
            List<Entity> matches = new ArrayList<>();

            for (Entity entity : candidates) {
                if (entity.isRemoved() || (!includeSelf && entity == player)) continue;
                EntityType<?> type = entity.getType();
                if ((types != null && !types.contains(type)) || excludedTypes.contains(type)) continue;
                if (health != null && !health.contains(EntityModel.health(entity))) continue;

                double squaredDistance = measureDistance ? entity.squaredDistanceTo(origin) : 0;
                if (distance != null && !distance.containsSquared(squaredDistance)) continue;
                if (chooseOne) {
                    if (best == null || (nearest ? squaredDistance < bestDistance : squaredDistance > bestDistance)) {
                        best = entity;
                        bestDistance = squaredDistance;
                    }
                } else {
                    matches.add(entity);
                    if (sort.equals("arbitrary") && matches.size() == limit) break;
                }
            }

            if (chooseOne) return best == null ? List.of() : List.of(best);
            if (sortByDistance) {
                Comparator<Entity> order = Comparator.comparingDouble(entity -> entity.squaredDistanceTo(origin));
                matches.sort(furthest ? order.reversed() : order);
            } else if (sort.equals("random")) {
                Collections.shuffle(matches);
            }
            return matches.subList(0, Math.min(limit, matches.size()));
        }
    }

    private static int integer(double value, String field) {
        if (value < 0 || value > Integer.MAX_VALUE || value != Math.rint(value)) {
            throw new IllegalArgumentException(field + " must be a non-negative integer");
        }
        return (int) value;
    }

    private static double finite(LuaTableValue values, String field, String table) {
        double value = values.number(field, 0);
        if (!Double.isFinite(value)) throw new IllegalArgumentException(table + "." + field + " must be finite");
        return value;
    }

    private record Range(double min, double max) {
        static Range parse(LuaTableValue fields, String name) {
            if (fields == null || (!fields.contains("min") && !fields.contains("max"))) return null;
            double min = fields.contains("min") ? finite(fields, "min", name) : 0;
            double max = fields.contains("max") ? finite(fields, "max", name) : Double.POSITIVE_INFINITY;
            if (min < 0 || max < min) {
                throw new IllegalArgumentException(name + " bounds must be non-negative and min must not exceed max");
            }
            return new Range(min, max);
        }

        boolean contains(double value) {
            return value >= min && value <= max;
        }

        boolean containsSquared(double value) {
            return value >= min * min && value <= max * max;
        }
    }
}
