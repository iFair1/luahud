package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.ModelBuilder;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

/** Shared model descriptors used by LuaHUD's built-in modules. */
public record CoreModels(
        ModelBuilder<BlockView> block,
        ModelBuilder<FluidModel.FluidView> fluid,
        ModelBuilder<Entity> entity,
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
        ModelBuilder<StatusEffectInstance> statusEffect = StatusEffectModel.register(api);
        ModelBuilder<ItemStack> itemStack = ItemStackModel.register(api);
        ModelBuilder<Entity> entity = api.model("Entity", Entity.class);
        ModelBuilder<AbstractHorseEntity> horse = HorseModel.register(api, entity);
        EntityModel.register(entity, statusEffect, horse, EntityModel.registerEquipment(api, itemStack));

        ModelBuilder<BlockView> block = BlockModel.register(api);

        return new CoreModels(block, FluidModel.register(api), entity, itemStack, statusEffect, horse, ModModel.register(api));
    }
}
