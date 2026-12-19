package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.CanvasTransform;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** A bounded, locally positioned display list. Published only after recording completes. */
public final class CanvasDrawing {
    final float width;
    final float height;
    final float scale;
    final boolean clip;
    final boolean visible;
    private float opacity = 1;
    private final List<Command> commands = new ArrayList<>();
    private final List<Command> view = java.util.Collections.unmodifiableList(commands);

    public CanvasDrawing(float width, float height, float scale, boolean clip, boolean visible) {
        this.width = width;
        this.height = height;
        this.scale = scale;
        this.clip = clip;
        this.visible = visible;
    }

    sealed interface Command permits Content, Mesh, Image, Faded {}
    record Faded(Command command, float opacity) implements Command {}
    record Content(RenderElement element, CanvasTransform transform) implements Command {}
    record Mesh(List<CanvasGeometry.Quad> quads) implements Command {
        Mesh { quads = List.copyOf(quads); }
    }
    record Image(Identifier texture, int sourceWidth, int sourceHeight,
                 float width, float height, int sourceX, int sourceY, int regionWidth, int regionHeight,
                 int left, int right, int top, int bottom, boolean nineSlice, boolean invertBlend,
                 CanvasTransform transform) implements Command {}

    public void addContent(RenderElement element, CanvasTransform transform) {
        commands.add(new Content(element, transform));
    }

    public void addMesh(List<CanvasGeometry.Quad> quads, float opacity) {
        add(new Mesh(quads), opacity);
    }

    public void addImage(Identifier texture, int sourceWidth, int sourceHeight, float width, float height,
                         int sourceX, int sourceY, int regionWidth, int regionHeight,
                         int left, int right, int top, int bottom, boolean nineSlice, boolean invertBlend,
                         CanvasTransform transform, float opacity) {
        add(new Image(texture, sourceWidth, sourceHeight, width, height, sourceX, sourceY,
                regionWidth, regionHeight, left, right, top, bottom, nineSlice, invertBlend, transform), opacity);
    }

    private void add(Command command, float opacity) {
        commands.add(opacity == 1 ? command : new Faded(command, opacity));
    }

    public void setOpacity(float opacity) { this.opacity = opacity; }

    float opacity() { return opacity; }

    List<Command> commands() { return view; }
}
