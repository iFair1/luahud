package dev.ifair.luahud.render.layout;

import java.util.Objects;

public record SectionLayout(
        Anchor anchor,
        int offsetX,
        int offsetY,
        RowAlignment rowAlignment,
        InlineAlignment inlineAlignment,
        InlineDirection inlineDirection,
        RowDirection rowDirection,
        float scale,
        int rowHeight,
        boolean autoRowHeight,
        int rowSpacing,
        int inlineSpacing,
        int rowGap,
        int inlineGap,
        CanvasTransform rotation
) {
    public SectionLayout {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(rowAlignment, "rowAlignment");
        Objects.requireNonNull(inlineAlignment, "inlineAlignment");
        Objects.requireNonNull(inlineDirection, "inlineDirection");
        Objects.requireNonNull(rowDirection, "rowDirection");
        Objects.requireNonNull(rotation, "rotation");
        if (!Float.isFinite(scale) || scale <= 0) {
            throw new IllegalArgumentException("Scale must be finite and greater than zero");
        }
        if (rowHeight <= 0) throw new IllegalArgumentException("Row height must be greater than zero");
        if (rowSpacing < 0) throw new IllegalArgumentException("Row spacing cannot be negative");
        if (inlineSpacing < 0) throw new IllegalArgumentException("Inline spacing cannot be negative");
        if (rowGap < 0) throw new IllegalArgumentException("Row gap cannot be negative");
        if (inlineGap < 0) throw new IllegalArgumentException("Inline gap cannot be negative");
    }

    public SectionLayout(
            Anchor anchor, int offsetX, int offsetY, RowAlignment rowAlignment,
            InlineAlignment inlineAlignment, InlineDirection inlineDirection, RowDirection rowDirection,
            float scale, int rowHeight, boolean autoRowHeight, int rowSpacing, int inlineSpacing,
            int rowGap, int inlineGap
    ) {
        this(anchor, offsetX, offsetY, rowAlignment, inlineAlignment, inlineDirection, rowDirection,
                scale, rowHeight, autoRowHeight, rowSpacing, inlineSpacing, rowGap, inlineGap, CanvasTransform.IDENTITY);
    }

    public SectionLayout(
            Anchor anchor, int offsetX, int offsetY, RowAlignment rowAlignment,
            InlineAlignment inlineAlignment, InlineDirection inlineDirection, RowDirection rowDirection,
            float scale, int rowHeight, boolean autoRowHeight, int rowSpacing, int inlineSpacing
    ) {
        this(anchor, offsetX, offsetY, rowAlignment, inlineAlignment, inlineDirection, rowDirection,
                scale, rowHeight, autoRowHeight, rowSpacing, inlineSpacing, 0, 0);
    }

    public SectionLayout(
            Anchor anchor, int offsetX, int offsetY, RowAlignment rowAlignment,
            InlineAlignment inlineAlignment, InlineDirection inlineDirection, RowDirection rowDirection,
            float scale, int rowHeight, boolean autoRowHeight, int rowSpacing
    ) {
        this(anchor, offsetX, offsetY, rowAlignment, inlineAlignment, inlineDirection, rowDirection,
                scale, rowHeight, autoRowHeight, rowSpacing, 0);
    }

    public static SectionLayout defaults(Anchor anchor, int offsetX, int offsetY) {
        return new SectionLayout(
                anchor,
                offsetX,
                offsetY,
                anchor.defaultRowAlignment(),
                InlineAlignment.CENTER,
                InlineDirection.LEFT_TO_RIGHT,
                RowDirection.TOP_TO_BOTTOM,
                1.0f,
                RenderDimensions.DEFAULT_ROW_HEIGHT,
                true,
                RenderDimensions.DEFAULT_ROW_SPACING,
                0
        );
    }

    public int scaledRowGap() {
        return RenderDimensions.scaleLength(rowGap, scale);
    }

    public int scaledInlineGap() {
        return RenderDimensions.scaleLength(inlineGap, scale);
    }

    public int scaledInlineSpacing() {
        return RenderDimensions.scaleLength(inlineSpacing, scale);
    }

    public int scaledRowHeight() {
        return RenderDimensions.scaleLength(rowHeight, scale);
    }

    public int spacingAbove() {
        int unscaled = Math.min(rowSpacing, rowSpacing / 2 + 1);
        return RenderDimensions.scaleLength(unscaled, scale);
    }

    public int spacingBelow() {
        int unscaled = rowSpacing - Math.min(rowSpacing, rowSpacing / 2 + 1);
        return RenderDimensions.scaleLength(unscaled, scale);
    }

    public int scaledRowSpacing() {
        return spacingAbove() + spacingBelow();
    }
}
