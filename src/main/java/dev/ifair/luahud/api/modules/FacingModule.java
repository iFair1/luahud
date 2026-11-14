package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.CoreModels.BlockView;
import dev.ifair.luahud.api.models.FluidModel.FluidView;
import net.minecraft.block.ShapeContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public final class FacingModule {
    private FacingModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        api.root().namespace("facing", facing -> {
            facing.string("direction", "Horizontal facing direction", () -> client.player.getHorizontalFacing().asString())
                    .number("yaw", "Wrapped yaw in degrees", () -> (double) MathHelper.wrapDegrees(client.player.getYaw()))
                    .number("pitch", "Pitch in degrees", () -> (double) client.player.getPitch());

            var block = facing.function("getTargetBlock", LuaType.optional(models.block().type()),
                    "Block under the crosshair within maxDistance, or nil if the target is not a block.");
            var blockDistance = block.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks (1 block = 1 metre); must be finite and non-negative. Omitted or nil uses the current crosshair target.");
            block.call(args -> {
                HitResult target = target(client, args.get(blockDistance));
                return target instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS
                        ? new BlockView(client.world, hit.getBlockPos()) : null;
            });

            var entity = facing.function("getTargetEntity", LuaType.optional(models.entity().type()),
                    "Entity under the crosshair within maxDistance, or nil if the target is not an entity. Blocks obstruct the ray.");
            var entityDistance = entity.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks (1 block = 1 metre); must be finite and non-negative. Omitted or nil uses the current crosshair target.");
            entity.call(args -> target(client, args.get(entityDistance)) instanceof EntityHitResult hit ? hit.getEntity() : null);

            var fluid = facing.function("getTargetFluid", LuaType.optional(models.fluid().type()),
                    "Fluid in the targeted block, including waterlogged blocks, or nil. With maxDistance, raycasts source and flowing fluids; blocks and entities obstruct the ray.");
            var fluidDistance = fluid.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks (1 block = 1 metre); must be finite and non-negative. Omitted or nil uses the current crosshair target, which normally ignores fluids.");
            fluid.call(args -> {
                HitResult target = target(client, args.get(fluidDistance), true);
                return target == null ? null : fluidAt(client.world, target);
            });
        });
    }

    private static HitResult target(MinecraftClient client, Double maxDistance) {
        return target(client, maxDistance, false);
    }

    static FluidView fluidAt(net.minecraft.world.BlockView world, HitResult target) {
        return target instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS
                && world != null && !world.getFluidState(hit.getBlockPos()).isEmpty()
                ? new FluidView(world, hit.getBlockPos()) : null;
    }

    static BlockHitResult raycastFluid(net.minecraft.world.BlockView world, Vec3d start, Vec3d end, ShapeContext context) {
        return world.raycast(new RaycastContext(start, end,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, context));
    }

    private static HitResult target(MinecraftClient client, Double maxDistance, boolean includeFluids) {
        if (maxDistance == null) return client.crosshairTarget;
        if (!Double.isFinite(maxDistance) || maxDistance < 0) {
            throw new IllegalArgumentException("maxDistance must be finite and non-negative");
        }
        if (maxDistance == 0) return null;
        Entity camera = client.getCameraEntity();
        if (camera == null) return null;

        // Use the same interpolated camera position as the rendered crosshair.
        //? if <1.21.5 {
        float tickDelta = client.getRenderTickCounter().getTickDelta(true);
        //?} else {
        /*float tickDelta = client.getRenderTickCounter().getTickProgress(true);
        *///?}
        Vec3d start = camera.getCameraPosVec(tickDelta);
        HitResult block = includeFluids
                ? raycastFluid(client.world, start,
                        start.add(camera.getRotationVec(tickDelta).multiply(maxDistance)),
                        ShapeContext.of(camera))
                : camera.raycast(maxDistance, tickDelta, false);
        double squaredDistance = block.getType() == HitResult.Type.MISS
                ? maxDistance * maxDistance : start.squaredDistanceTo(block.getPos());
        Vec3d offset = camera.getRotationVec(tickDelta).multiply(Math.sqrt(squaredDistance));
        EntityHitResult entity = ProjectileUtil.raycast(camera, start, start.add(offset),
                camera.getBoundingBox().stretch(offset).expand(1.0),
                candidate -> !candidate.isSpectator() && candidate.canHit(), squaredDistance);
        return entity != null && start.squaredDistanceTo(entity.getPos()) < start.squaredDistanceTo(block.getPos())
                ? entity : block;
    }
}
