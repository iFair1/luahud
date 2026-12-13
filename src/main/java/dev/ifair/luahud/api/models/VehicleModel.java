package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.vehicle.VehicleEntity;
//? if >=1.21.6 {
/*import net.minecraft.entity.passive.HappyGhastEntity;
*///?}
//? if >=1.21.11 {
/*import net.minecraft.entity.passive.AbstractNautilusEntity;
*///?}

final class VehicleModel {
    static void register(ModelBuilder<Entity> model, ModelBuilder<Entity> entity, ModelBuilder<AbstractHorseEntity> horse) {
        model.include(entity);
        model.optionalField("rider", entity.type(), "First passenger, or nil when unoccupied", Entity::getFirstPassenger);
        model.optionalField("horse", horse.type(), "Horse-family properties, or nil for other vehicles", HorseModel::horse);
    }

    static Entity asVehicle(Entity entity) {
        boolean rideable = entity instanceof VehicleEntity
                || entity instanceof AbstractHorseEntity
                || entity instanceof PigEntity
                || entity instanceof StriderEntity
                //? if >=1.21.6 {
                /*|| entity instanceof HappyGhastEntity
                *///?}
                //? if >=1.21.11 {
                /*|| entity instanceof AbstractNautilusEntity
                *///?}
                || entity.hasPassengers();
        return rideable ? entity : null;
    }
}
