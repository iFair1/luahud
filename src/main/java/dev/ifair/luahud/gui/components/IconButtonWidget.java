package dev.ifair.luahud.gui.components;

import dev.ifair.luahud.compat.GuiCompat;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.util.Identifier;

public class IconButtonWidget extends ButtonWidget {
    // Qualify Minecraft text because ButtonWidget.Text shadows Text since 1.21.11.
    private Identifier icon;
    private net.minecraft.text.Text label;

    public IconButtonWidget(
            int x,
            int y,
            int width,
            int height,
            Identifier icon,
            net.minecraft.text.Text tooltip,
            PressAction onPress
    ) {
        this(x, y, width, height, icon, tooltip, onPress, DEFAULT_NARRATION_SUPPLIER);
    }

    public IconButtonWidget(
            int x,
            int y,
            int width,
            int height,
            Identifier icon,
            net.minecraft.text.Text tooltip,
            PressAction onPress,
            NarrationSupplier narrationSupplier
    ) {
        super(
                x,
                y,
                width,
                height,
                net.minecraft.text.Text.empty(),
                onPress,
                narrationSupplier
        );

        this.icon = icon;
        this.label = tooltip;
        setTooltip(Tooltip.of(tooltip));
    }

    @Override
    //? if <1.21.11 {
    protected void renderWidget(
    //?} else {
    /*protected void drawIcon(
    *///?}
            DrawContext context,
            int mouseX,
            int mouseY,
            float delta
    ) {
        //? if <1.21.11 {
        super.renderWidget(context, mouseX, mouseY, delta);
        //?} else {
        /*// Since 1.21.11, drawIcon must also draw the button background.
        drawButton(context);
        *///?}

        GuiCompat.drawTexture(context,
                icon,
                getX(),
                getY(),
                0.0F,
                0.0F,
                getWidth(),
                getHeight(),
                getWidth(),
                getHeight()
        );
    }

    public void setLabel(net.minecraft.text.Text label) {
        if (this.label.equals(label)) return;
        this.label = label;
        setTooltip(Tooltip.of(label));
    }

    public void setIcon(Identifier icon) {
        this.icon = icon;
    }
}
