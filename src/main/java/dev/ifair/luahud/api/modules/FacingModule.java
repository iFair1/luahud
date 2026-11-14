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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

public final class FacingModule {
    private FacingModule() {}

    private enum TargetType { BLOCK, ENTITY, FLUID }

    private static final String XRAY_DOC = "Ignore other target types obstructing the ray; defaults to false. With xray enabled and maxDistance omitted or nil, uses the player's interaction range.";

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        api.root().namespace("facing", facing -> {
            facing.string("direction", "Horizontal facing direction", () -> client.player.getHorizontalFacing().asString())
                    .number("yaw", "Wrapped yaw in degrees", () -> (double) MathHelper.wrapDegrees(client.player.getYaw()))
                    .number("pitch", "Pitch in degrees", () -> (double) client.player.getPitch());

            var block = facing.function("getTargetBlock", LuaType.optional(models.block().type()),
                    "Block under the crosshair within maxDistance, or nil if the target is not a block.");
            var blockDistance = block.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks; must be finite and non-negative. Omitted or nil uses the current crosshair target unless xray is enabled.");
            var blockXray = block.optionalParameter("xray", LuaType.bool(), XRAY_DOC);
            block.call(args -> {
                HitResult target = target(client, args.get(blockDistance), TargetType.BLOCK, Boolean.TRUE.equals(args.get(blockXray)));
                return target instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS
                        ? new BlockView(client.world, hit.getBlockPos()) : null;
            });

            var entity = facing.function("getTargetEntity", LuaType.optional(models.entity().type()),
                    "Entity under the crosshair within maxDistance, or nil if the target is not an entity. Blocks obstruct the ray unless xray is enabled.");
            var entityDistance = entity.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks; must be finite and non-negative. Omitted or nil uses the current crosshair target unless xray is enabled.");
            var entityXray = entity.optionalParameter("xray", LuaType.bool(), XRAY_DOC);
            entity.call(args -> target(client, args.get(entityDistance), TargetType.ENTITY, Boolean.TRUE.equals(args.get(entityXray)))
                    instanceof EntityHitResult hit ? hit.getEntity() : null);

            var fluid = facing.function("getTargetFluid", LuaType.optional(models.fluid().type()),
                    "Fluid in the targeted block, including waterlogged blocks, or nil. With maxDistance, raycasts source and flowing fluids; blocks and entities obstruct the ray unless xray is enabled.");
            var fluidDistance = fluid.optionalParameter("maxDistance", LuaType.number(),
                    "Maximum distance in blocks; must be finite and non-negative. Omitted or nil uses the current crosshair target unless xray is enabled; the normal crosshair ignores fluids.");
            var fluidXray = fluid.optionalParameter("xray", LuaType.bool(), XRAY_DOC);
            fluid.call(args -> {
                HitResult target = target(client, args.get(fluidDistance), TargetType.FLUID, Boolean.TRUE.equals(args.get(fluidXray)));
                return target == null ? null : fluidAt(client.world, target);
            });
        });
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

    static BlockHitResult raycastFluid(net.minecraft.world.BlockView world, Vec3d start, Vec3d end,
                                       ShapeContext context, boolean xray) {
        if (!xray) return raycastFluid(world, start, end, context);
        // Traverse the same voxel ray as vanilla, testing only fluid shapes.
        return net.minecraft.world.BlockView.raycast(start, end, world, (view, pos) -> {
            var fluid = view.getFluidState(pos);
            return fluid.isEmpty() ? null : fluid.getShape(view, pos).raycast(start, end, pos);
        }, view -> BlockHitResult.createMissed(end,
                Direction.getFacing(start.x - end.x, start.y - end.y, start.z - end.z), BlockPos.ofFloored(end)));
    }

    private static HitResult target(MinecraftClient client, Double maxDistance, TargetType type, boolean xray) {
        if (maxDistance == null) {
            if (!xray) return client.crosshairTarget;
            if (client.player == null) return null;
            maxDistance = type == TargetType.ENTITY
                    ? client.player.getEntityInteractionRange() : client.player.getBlockInteractionRange();
        }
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
        Vec3d end = start.add(camera.getRotationVec(tickDelta).multiply(maxDistance));
        if (xray && type == TargetType.ENTITY) {
            return raycastEntity(camera, start, end, maxDistance * maxDistance);
        }
        HitResult block = type == TargetType.FLUID
                ? raycastFluid(client.world, start, end, ShapeContext.of(camera), xray)
                : camera.raycast(maxDistance, tickDelta, false);
        if (xray) return block;
        double squaredDistance = block.getType() == HitResult.Type.MISS
                ? maxDistance * maxDistance : start.squaredDistanceTo(block.getPos());
        Vec3d offset = camera.getRotationVec(tickDelta).multiply(Math.sqrt(squaredDistance));
        EntityHitResult entity = raycastEntity(camera, start, start.add(offset), squaredDistance);
        return entity != null && start.squaredDistanceTo(entity.getPos()) < start.squaredDistanceTo(block.getPos())
                ? entity : block;
    }

    private static EntityHitResult raycastEntity(Entity camera, Vec3d start, Vec3d end, double squaredDistance) {
        return ProjectileUtil.raycast(camera, start, end,
                camera.getBoundingBox().stretch(end.subtract(start)).expand(1.0),
                candidate -> !candidate.isSpectator() && candidate.canHit(), squaredDistance);
    }
}
