package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.SectionLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RenderSection {
    private final SectionLayout layout;
    private final List<RenderRow> rows = new ArrayList<>();
    private RenderRow currentRow;
    private RenderElement.Canvas canvas;

    RenderElement.Canvas canvas() { return canvas; }
    void canvas(RenderElement.Canvas value) { canvas = value; }

    RenderSection(SectionLayout layout) {
        this.layout = layout;
    }

    SectionLayout layout() {
        return layout;
    }

    List<RenderRow> rows() {
        return Collections.unmodifiableList(rows);
    }

    void add(RenderElement element, boolean endsRow) {
        add(element, CanvasTransform.IDENTITY, endsRow);
    }

    void add(RenderElement element, CanvasTransform rotation, boolean endsRow) {
        if (currentRow == null) {
            currentRow = new RenderRow();
            rows.add(currentRow);
        }
        currentRow.add(element, rotation);
        if (endsRow) currentRow = null;
    }

    void newLine() {
        if (currentRow == null) rows.add(new RenderRow());
        currentRow = null;
    }
}
