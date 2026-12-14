package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Shared model descriptors used by LuaHUD's built-in modules. */
public record CoreModels(
        ModelBuilder<Text> text,
        ModelBuilder<BlockView> block,
        ModelBuilder<FluidModel.FluidView> fluid,
        ModelBuilder<Entity> entity,
        ModelBuilder<Entity> vehicle,
        ModelBuilder<AbstractClientPlayerEntity> player,
        ModelBuilder<ItemStack> itemStack,
        ModelBuilder<StatusEffectInstance> statusEffect,
        ModelBuilder<AbstractHorseEntity> horse,
        ModelBuilder<ModMetadata> mod
) {
    public record BlockView(ClientWorld world, BlockPos pos, BlockState snapshot) {
        public BlockView {
            pos = pos == null ? null : pos.toImmutable();
        }

        public BlockView(ClientWorld world, BlockPos pos) {
            this(world, pos, null);
        }

        public BlockState state() {
            if (snapshot != null) return snapshot;
            return world == null || pos == null ? Blocks.AIR.getDefaultState() : world.getBlockState(pos);
        }
    }

    public static CoreModels register(LuaApiRegistrar api) {
        ModelBuilder<Text> text = TextModel.register(api);
        ModelBuilder<StatusEffectInstance> statusEffect = StatusEffectModel.register(api);
        ModelBuilder<ItemStack> itemStack = ItemStackModel.register(api, text.type());
        ModelBuilder<Entity> entity = api.model("Entity", Entity.class);
        ModelBuilder<Entity> vehicle = api.model("Vehicle", Entity.class);
        var player = api.model("Player", AbstractClientPlayerEntity.class);
        ModelBuilder<AbstractHorseEntity> horse = HorseModel.register(api);
        EntityModel.register(api, entity, statusEffect, vehicle, itemStack, text.type());
        entity.method("asPlayer", LuaType.optional(player.type()),
                        "This entity as a Player, or nil if it is not a client-side player")
                .call((self, arguments) -> self instanceof AbstractClientPlayerEntity value ? value : null);
        VehicleModel.register(vehicle, entity, horse);

        ModelBuilder<BlockView> block = BlockModel.register(api);

        return new CoreModels(text, block, FluidModel.register(api), entity, vehicle, player, itemStack, statusEffect, horse, ModModel.register(api));
    }
}
