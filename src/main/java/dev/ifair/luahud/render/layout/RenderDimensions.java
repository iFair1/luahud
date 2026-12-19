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
}
