package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class EntityModel {
    static void register(ModelBuilder<Entity> model, ModelBuilder<StatusEffectInstance> statusEffect,
                         ModelBuilder<AbstractHorseEntity> horse, ModelBuilder<LivingEntity> equipment) {
        model.field("id", RegistryIds.ENTITY_TYPE, "Namespaced entity type", value -> Registries.ENTITY_TYPE.getId(value.getType()).toString());
        model.number("x", "X coordinate", Entity::getX);
        model.number("y", "Y coordinate", Entity::getY);
        model.number("z", "Z coordinate", Entity::getZ);
        model.string("name", "Localized display name", value -> value.getDisplayName() == null ? "" : value.getDisplayName().getString());
        var uuid = model.string("uuid", "World entity UUID", Entity::getUuidAsString).inputRequired();
        model.integer("health", "Current health, or 0 for non-living entities", value -> value instanceof LivingEntity living ? (int) living.getHealth() : 0);
        model.integer("maxHealth", "Maximum health, or 0 for non-living entities", value -> value instanceof LivingEntity living ? (int) living.getMaxHealth() : 0);
        model.field("effects", LuaType.map(RegistryIds.STATUS_EFFECT, statusEffect.type()), "Active status effects keyed by namespaced ID", EntityModel::statusEffects);
        model.bool("isLiving", "Whether the entity is a living entity", value -> value instanceof LivingEntity);
        model.bool("isBaby", "Whether the entity is a baby", value -> value instanceof LivingEntity living && living.isBaby());
        model.optionalField("riding", model.type(), "Entity this entity is riding, or nil", Entity::getVehicle);
        model.optionalField("equipment", equipment.type(), "Equipment slots, or nil for non-living entities",
                value -> value instanceof LivingEntity living ? living : null);
        model.optionalField("horse", horse.type(), "Horse-family properties, or nil for other entities", HorseModel::horse);
        model.fromFields(fields -> getEntityBy(fields.get(uuid)));

        var distanceTo = model.method("distanceTo", LuaType.number(), "Straight-line distance to another entity in blocks");
        var entity = distanceTo.parameter("entity", model.inputType(), "Target entity");
        distanceTo.call((self, arguments) -> (double) self.distanceTo(arguments.get(entity)));
    }

    static ModelBuilder<LivingEntity> registerEquipment(LuaApiRegistrar api, ModelBuilder<ItemStack> itemStack) {
        var model = api.model("EntityEquipment", LivingEntity.class);
        var stack = itemStack.type();
        model.field("head", stack, "Head armor stack", value -> value.getEquippedStack(EquipmentSlot.HEAD));
        model.field("chest", stack, "Chest armor stack", value -> value.getEquippedStack(EquipmentSlot.CHEST));
        model.field("legs", stack, "Leg armor stack", value -> value.getEquippedStack(EquipmentSlot.LEGS));
        model.field("feet", stack, "Feet armor stack", value -> value.getEquippedStack(EquipmentSlot.FEET));
        model.field("mainHand", stack, "Main-hand stack", LivingEntity::getMainHandStack);
        model.field("offHand", stack, "Off-hand stack", LivingEntity::getOffHandStack);
        model.field("body", stack, "Body armor stack", value -> value.getEquippedStack(EquipmentSlot.BODY));
        model.optionalField("saddle", stack, "Saddle stack, or nil before Minecraft 1.21.5",
                //? if <1.21.5 {
                value -> null);
                //?} else {
                /*value -> value.getEquippedStack(EquipmentSlot.SADDLE));
                *///?}
        return model;
    }

    static Entity getEntityBy(String uuidValue) {
        UUID uuid;
        try {
            uuid = UUID.fromString(uuidValue);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Invalid entity UUID: " + uuidValue, error);
        }
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) throw new IllegalStateException("Cannot use an entity model without a loaded world");
        for (Entity candidate : world.getEntities()) {
            if (candidate.getUuid().equals(uuid)) return candidate;
        }
        throw new IllegalArgumentException("No loaded entity found for UUID: " + uuidValue);
    }

    public static Map<String, StatusEffectInstance> statusEffects(Entity entity) {
        Map<String, StatusEffectInstance> result = new LinkedHashMap<>();
        if (!(entity instanceof LivingEntity living)) return result;

        for (StatusEffectInstance effect : living.getStatusEffects()) {
            result.put(Registries.STATUS_EFFECT.getId(effect.getEffectType().value()).toString(), effect);
        }
        return result;
    }
}
