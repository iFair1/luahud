package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.SectionLayout;
import dev.ifair.luahud.render.preview.BlockPainter;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.List;
import java.util.function.Predicate;

public final class RenderBuffer {
    private static final RenderQueue QUEUE = new RenderQueue();
    private static final RenderLayoutEngine LAYOUT_ENGINE = new RenderLayoutEngine();
    private static RenderLayout cachedLayout;
    private static TextRenderer cachedTextRenderer;
    private static int cachedScreenWidth;
    private static int cachedScreenHeight;

    private RenderBuffer() {}

    public static void removeOwner(Object owner) {
        QUEUE.removeOwner(owner);
        invalidateLayout();
    }

    public static void removeOwners(Predicate<Object> matches) {
        QUEUE.removeOwners(matches);
        invalidateLayout();
    }

    public static void clear() {
        QUEUE.clear();
        BlockPainter.clearCache();
        invalidateLayout();
    }

    public static void configureClock(boolean gameTime) {
        QUEUE.configureClock(gameTime);
        invalidateLayout();
    }

    public static void tickClock() { QUEUE.tickClock(); }

    public static void beginInvocation(Object owner) {
        QUEUE.beginInvocation(owner);
        invalidateLayout();
    }

    public static void endInvocation() { QUEUE.endInvocation(); }

    public static void selectDefault(SectionLayout layout) { QUEUE.selectDefault(layout); }

    public static void beginSection(SectionLayout layout, String id, Double duration) {
        QUEUE.beginSection(layout, id, duration);
        invalidateLayout();
    }

    public static void hideSection(String id) {
        QUEUE.hideSection(id);
        invalidateLayout();
    }

    public static void beginSection(SectionLayout layout) {
        QUEUE.beginSection(layout);
        invalidateLayout();
    }

    public static void validateOptions(String id, Double duration) {
        RenderQueue.validateOptions(id, duration);
    }

    public static void addCanvas(SectionLayout layout, CanvasDrawing drawing, boolean inline, String id, Double duration) {
        QUEUE.addCanvas(layout, drawing, inline, id, duration);
        invalidateLayout();
    }

    public static void add(RenderElement element, CanvasTransform transform, boolean newLine) {
        QUEUE.add(element, transform, newLine);
        invalidateLayout();
    }

    public static void newLine(int count) {
        if (count <= 0) throw new IllegalArgumentException("Newline count must be greater than zero");
        for (int i = 0; i < count; i++) QUEUE.newLine();
        invalidateLayout();
    }

    public static void renderAll(DrawContext context, TextRenderer textRenderer, int screenWidth, int screenHeight) {
        if (QUEUE.expire()) invalidateLayout();
        if (cachedLayout == null
                || cachedTextRenderer != textRenderer
                || cachedScreenWidth != screenWidth
                || cachedScreenHeight != screenHeight) {
            cachedLayout = LAYOUT_ENGINE.layout(
                    QUEUE.sections(),
                    (element, sectionScale) -> RenderElementMeasurer.width(element, textRenderer, sectionScale),
                    (element, sectionScale) -> RenderElementMeasurer.height(element, textRenderer, sectionScale),
                    screenWidth,
                    screenHeight);
            cachedTextRenderer = textRenderer;
            cachedScreenWidth = screenWidth;
            cachedScreenHeight = screenHeight;
        }
        RenderPainter.paint(context, textRenderer, cachedLayout);
    }

    static List<RenderSection> sections() { return QUEUE.sections(); }

    private static void invalidateLayout() {
        cachedLayout = null;
        cachedTextRenderer = null;
    }

}
