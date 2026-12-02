package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.AbstractDonkeyEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.CamelEntity;

public final class HorseModel {
    private static final double VERTICAL_DRAG = 0.98F;
    private static final double MIN_VERTICAL_SPEED = 0.003;

    static ModelBuilder<AbstractHorseEntity> register(LuaApiRegistrar api, ModelBuilder<Entity> entity) {
        ModelBuilder<AbstractHorseEntity> model = api.model("Horse", AbstractHorseEntity.class);
        model.number("movementSpeed", "Steady forward speed on ordinary flat ground in blocks per second",
                //? if <1.21.2 {
                value -> movementSpeed(value.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED)));
                //?} else {
                /*value -> movementSpeed(value.getAttributeValue(EntityAttributes.MOVEMENT_SPEED)));
                *///?}
        model.number("jumpHeight", "Full-charge jump height on ordinary ground in blocks (vertical rise for camels)",
                HorseModel::jumpHeight);
        //? if <1.21.5 {
        model.bool("isSaddled", "Whether a saddle is equipped", value -> value.isSaddled());
        //?} else {
        /*model.bool("isSaddled", "Whether a saddle is equipped", value -> !value.getEquippedStack(net.minecraft.entity.EquipmentSlot.SADDLE).isEmpty());
        *///?}
        model.bool("isTamed", "Whether the animal is tamed", value -> value.isTame());
        model.optionalField("rider", entity.type(), "First passenger, or nil when unoccupied", Entity::getFirstPassenger);
        model.bool("hasChest", "Whether a chest is attached", value -> value instanceof AbstractDonkeyEntity donkey && donkey.hasChest());
        return model;
    }

    static double movementSpeed(double attribute) {
        // Ordinary blocks have slipperiness 0.6. Each tick retains slipperiness times 0.91 of the speed.
        return 20 * 0.98F * attribute / (1 - 0.6F * 0.91F);
    }

    private static double jumpHeight(AbstractHorseEntity horse) {
        //? if <1.21.2 {
        float strength = (float) horse.getAttributeValue(EntityAttributes.GENERIC_JUMP_STRENGTH);
        //?} else {
        /*float strength = (float) horse.getAttributeValue(EntityAttributes.JUMP_STRENGTH);
        *///?}
        double velocity = strength + horse.getJumpBoostVelocityModifier();
        if (horse instanceof CamelEntity) {
            velocity *= 1.4285F;
        }
        return jumpHeight(velocity, horse.getFinalGravity());
    }

    static double jumpHeight(double velocity, double gravity) {
        if (velocity <= 0) {
            return 0;
        }
        double height = velocity;
        velocity = (velocity - gravity) * VERTICAL_DRAG;
        if (velocity >= MIN_VERTICAL_SPEED && -gravity * VERTICAL_DRAG >= MIN_VERTICAL_SPEED * (1 - VERTICAL_DRAG)) {
            return Double.POSITIVE_INFINITY;
        }
        // The launch moves immediately. Later ticks discard tiny velocities before moving.
        while (velocity >= MIN_VERTICAL_SPEED) {
            height += velocity;
            velocity = (velocity - gravity) * VERTICAL_DRAG;
        }
        return height;
    }

    public static AbstractHorseEntity horse(Entity entity) {
        return entity instanceof AbstractHorseEntity horse ? horse : null;
    }
}
