package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.CanvasTransform;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RenderRow {
    record Entry(RenderElement element, CanvasTransform rotation) {}

    private final List<Entry> entries = new ArrayList<>();

    void add(RenderElement element, CanvasTransform rotation) {
        entries.add(new Entry(element, rotation));
    }

    List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }
}
