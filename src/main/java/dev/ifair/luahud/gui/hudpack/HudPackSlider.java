package dev.ifair.luahud.gui.hudpack;

import dev.ifair.luahud.profile.HudPack;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.function.Consumer;

final class HudPackSlider extends SliderWidget {
    private static final MathContext DISPLAY_PRECISION = new MathContext(6);

    private final BigDecimal min;
    private final BigDecimal max;
    private final BigDecimal range;
    private final BigDecimal step;
    private final Consumer<String> onChange;
    private BigDecimal selected;
    private int arrowDirection;

    HudPackSlider(HudPack.Setting setting, BigDecimal initial, Consumer<String> onChange) {
        super(0, 0, ButtonWidget.DEFAULT_WIDTH, ButtonWidget.DEFAULT_HEIGHT, Text.empty(), 0);
        min = setting.min();
        max = setting.max();
        range = max.subtract(min);
        step = setting.step();
        this.onChange = onChange;
        showValue(initial);
    }

    void showValue(BigDecimal selected) {
        this.selected = selected.stripTrailingZeros();
        updatePosition();
        updateMessage();
    }

    private void updatePosition() {
        value = selected.subtract(min, MathContext.DECIMAL128)
                .divide(range, MathContext.DECIMAL128).doubleValue();
    }

    @Override
    protected void updateMessage() {
        BigDecimal display = step == null ? selected.round(DISPLAY_PRECISION) : selected;
        display = display.stripTrailingZeros();
        String text = Math.abs((long) display.scale()) <= 12 ? display.toPlainString() : display.toString();
        setMessage(Text.literal(text));
    }

    @Override
    protected void applyValue() {
        BigDecimal target = min.add(range.multiply(BigDecimal.valueOf(value)));
        if (step != null) {
            target = switch (arrowDirection) {
                case 1 -> selected.add(step).min(max);
                case -1 -> {
                    BigDecimal index = selected.subtract(min).divide(step, 0, RoundingMode.CEILING);
                    yield min.add(index.subtract(BigDecimal.ONE).multiply(step)).max(min);
                }
                default -> snap(target);
            };
        }
        BigDecimal previous = selected;
        selected = target.stripTrailingZeros();
        if (step != null && arrowDirection != 0) updatePosition();
        if (!selected.equals(previous)) onChange.accept(selected.toString());
    }

    private BigDecimal snap(BigDecimal target) {
        BigDecimal index = target.subtract(min).divide(step, 0, RoundingMode.FLOOR);
        BigDecimal lower = min.add(index.multiply(step));
        BigDecimal upper = lower.add(step).min(max);
        return target.subtract(lower).compareTo(upper.subtract(target)) < 0 ? lower : upper;
    }

    @Override
    //? if <1.21.9 {
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
    //?} else {
    /*public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        int keyCode = input.key();
    *///?}
        arrowDirection = switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_LEFT -> -1;
            default -> 0;
        };
        try {
            //? if <1.21.9 {
            return super.keyPressed(keyCode, scanCode, modifiers);
            //?} else {
            /*return super.keyPressed(input);
            *///?}
        } finally {
            arrowDirection = 0;
        }
    }
}
