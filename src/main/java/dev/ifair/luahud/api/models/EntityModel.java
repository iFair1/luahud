package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class EntityModel {
    private static Text displayName(Entity entity) {
        Text name = entity.getDisplayName();
        return name == null ? Text.empty() : name;
    }

    static void register(LuaApiRegistrar api, ModelBuilder<Entity> model, ModelBuilder<StatusEffectInstance> statusEffect,
                         ModelBuilder<Entity> vehicle, ModelBuilder<ItemStack> itemStack, LuaType<Text> text) {
        model.field("id", RegistryIds.ENTITY_TYPE, "Namespaced entity type", value -> Registries.ENTITY_TYPE.getId(value.getType()).toString());
        model.number("x", "X coordinate", Entity::getX);
        model.number("y", "Y coordinate", Entity::getY);
        model.number("z", "Z coordinate", Entity::getZ);
        model.string("name", "Localized display name", value -> displayName(value).getString());
        model.field("nameText", text, "Localized display name with formatting", EntityModel::displayName);
        var uuid = model.string("uuid", "World entity UUID", Entity::getUuidAsString).inputRequired();
        model.integer("health", "Current health, or 0 for non-living entities", EntityModel::health);
        model.integer("maxHealth", "Maximum health, or 0 for non-living entities", value -> value instanceof LivingEntity living ? (int) living.getMaxHealth() : 0);
        model.field("effects", LuaType.map(RegistryIds.STATUS_EFFECT, statusEffect.type()), "Active status effects keyed by namespaced ID", EntityModel::statusEffects);
        model.bool("isLiving", "Whether the entity is a living entity", value -> value instanceof LivingEntity);
        model.bool("isBaby", "Whether the entity is a baby", value -> value instanceof LivingEntity living && living.isBaby());
        model.bool("onGround", "Whether the entity is on the ground", Entity::isOnGround);
        model.bool("sneaking", "Whether the entity is sneaking", Entity::isSneaking);
        model.bool("sprinting", "Whether the entity is sprinting", Entity::isSprinting);
        model.bool("swimming", "Whether the entity is swimming", Entity::isSwimming);
        model.bool("gliding", "Whether a living entity is elytra-gliding",
                //? if <1.21.2 {
                value -> value instanceof LivingEntity living && living.isFallFlying());
                //?} else {
                /*value -> value instanceof LivingEntity living && living.isGliding());
                *///?}
        model.optionalField("riding", vehicle.type(), "Vehicle this entity is riding, or nil", Entity::getVehicle);
        model.optionalField("armor", registerArmor(api).type(), "Client-observed armor attributes, or nil for non-living entities",
                value -> value instanceof LivingEntity living ? living : null);
        model.optionalField("equipment", registerEquipment(api, itemStack).type(), "Equipment slots, or nil for non-living entities",
                value -> value instanceof LivingEntity living ? living : null);
        model.fromFields(fields -> getEntityBy(fields.get(uuid)));

        var distanceTo = model.method("distanceTo", LuaType.number(), "Straight-line distance to another entity in blocks");
        var entity = distanceTo.parameter("entity", model.inputType(), "Target entity");
        distanceTo.call((self, arguments) -> (double) self.distanceTo(arguments.get(entity)));
        model.method("asVehicle", LuaType.optional(vehicle.type()),
                        "This entity as a Vehicle if it can be ridden or currently carries passengers, or nil")
                .call((self, arguments) -> VehicleModel.asVehicle(self));
    }

    public static int health(Entity entity) {
        return entity instanceof LivingEntity living ? (int) living.getHealth() : 0;
    }

    private static ModelBuilder<LivingEntity> registerArmor(LuaApiRegistrar api) {
        var model = api.model("EntityArmor", LivingEntity.class);
        //? if <1.21.2 {
        model.number("value", "Armor attribute", value -> value.getAttributeValue(EntityAttributes.GENERIC_ARMOR));
        model.number("toughness", "Armor toughness attribute", value -> value.getAttributeValue(EntityAttributes.GENERIC_ARMOR_TOUGHNESS));
        model.number("knockbackResistance", "Knockback resistance attribute", value -> value.getAttributeValue(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE));
        //?} else {
        /*model.number("value", "Armor attribute", value -> value.getAttributeValue(EntityAttributes.ARMOR));
        model.number("toughness", "Armor toughness attribute", value -> value.getAttributeValue(EntityAttributes.ARMOR_TOUGHNESS));
        model.number("knockbackResistance", "Knockback resistance attribute", value -> value.getAttributeValue(EntityAttributes.KNOCKBACK_RESISTANCE));
        *///?}
        return model;
    }

    private static ModelBuilder<LivingEntity> registerEquipment(LuaApiRegistrar api, ModelBuilder<ItemStack> itemStack) {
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

    private static Map<String, StatusEffectInstance> statusEffects(Entity entity) {
        Map<String, StatusEffectInstance> result = new LinkedHashMap<>();
        if (!(entity instanceof LivingEntity living)) return result;

        for (StatusEffectInstance effect : living.getStatusEffects()) {
            result.put(Registries.STATUS_EFFECT.getId(effect.getEffectType().value()).toString(), effect);
        }
        return result;
    }
}
