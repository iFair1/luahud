package dev.ifair.luahud.render.pipeline;

@FunctionalInterface
interface ElementWidthProvider {
    int width(RenderElement element, float sectionScale);
}
