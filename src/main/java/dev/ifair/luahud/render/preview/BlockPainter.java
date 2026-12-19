package dev.ifair.luahud.render.preview;

import dev.ifair.luahud.render.pipeline.RenderElement;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.AffineTransformation;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;

/** Uses vanilla block displays so immediate and deferred GUI rendering share the same block model path. */
public final class BlockPainter {
    private static ClientWorld world;
    private static final Map<BlockState, GuiBlockDisplayEntity> DISPLAYS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<BlockState, GuiBlockDisplayEntity> eldest) {
            return size() > 128;
        }
    };

    private BlockPainter() {}

    public static void clearCache() {
        world = null;
        DISPLAYS.clear();
    }

    public static void paint(DrawContext context, RenderElement.Block block, float sectionScale, int x, int y) {
        GuiBlockDisplayEntity display = display(block);
        if (display == null) return;
        EntityPainter.paint(context, display, block.scale(), block.yaw(), block.pitch(), true, false,
                sectionScale, x, y, (float) Math.toRadians(block.roll()));
    }

    public static void paintCanvas(DrawContext context, RenderElement.Block block) {
        GuiBlockDisplayEntity display = display(block);
        if (display == null) return;
        EntityPainter.paintCanvas(context, new RenderElement.Entity(display, 1, block.yaw(), block.pitch(),
                true, false, 0, 0, 0, 1), (float) Math.toRadians(block.roll()));
    }

    private static GuiBlockDisplayEntity display(RenderElement.Block block) {
        BlockState state = block.value();
        ClientWorld currentWorld = MinecraftClient.getInstance().world;
        if (currentWorld != world) {
            clearCache();
            world = currentWorld;
        }
        if (world == null || state.isAir()) return null;
        GuiBlockDisplayEntity display = DISPLAYS.computeIfAbsent(state, value -> {
            // These entities are never spawned into the world or ticked by it.
            GuiBlockDisplayEntity created = new GuiBlockDisplayEntity(world);
            created.setBlockState(value);
            created.setTransformation(new AffineTransformation(new Vector3f(-0.5f, -0.5f, -0.5f), null, null, null));
            created.tick(); // Initialize the display's interpolation and model snapshots.
            return created;
        });
        var client = MinecraftClient.getInstance();
        var pos = block.sourcePos() != null ? block.sourcePos()
                : client.player == null ? BlockPos.ORIGIN : client.player.getBlockPos();
        display.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        display.breakStage = block.breakStage();
        display.icon = GuiBlockRenderData.create(world, state, pos, display.icon);
        return display;
    }
}
