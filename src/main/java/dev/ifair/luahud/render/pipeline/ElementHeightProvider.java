package dev.ifair.luahud.render.pipeline;

@FunctionalInterface
interface ElementHeightProvider {
    int height(RenderElement element, float sectionScale);
}
