package dev.ifair.luahud.render.layout;

public final class RenderDimensions {
    static final int DEFAULT_ROW_HEIGHT = 12;
    static final int DEFAULT_ROW_SPACING = 2;
    public static final int BASE_ICON_SIZE = 12;
    public static final int PADDING_LEFT = 2;
    public static final int PADDING_RIGHT = 2;

    private RenderDimensions() {}

    public static int scaleLength(int length, float scale) {
        if (length == 0) return 0;
        return Math.max(1, Math.round(length * scale));
    }

    public static int scaleOffset(float offset, float scale) {
        return Math.round(offset * scale);
    }

    public static int scaledIconSize(float iconScale, float sectionScale) {
        return scaleLength(BASE_ICON_SIZE, effectiveScale(iconScale, sectionScale));
    }

    public static float effectiveScale(float elementScale, float sectionScale) {
        if (!Float.isFinite(elementScale) || elementScale <= 0
                || !Float.isFinite(sectionScale) || sectionScale <= 0) {
            throw new IllegalArgumentException("Scale must be finite and greater than zero");
        }
        float effective = elementScale * sectionScale;
        if (!Float.isFinite(effective)) throw new IllegalArgumentException("Combined scale is too large");
        return effective;
    }
}
