package dev.ifair.luahud.gui.hudpack;

import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.profile.HudPack;
import net.minecraft.client.gui.widget.SliderWidget;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HudPackSliderTest {
    @Test void draggingMovesTheHandleBetweenSelectableValues() throws Exception {
        var setting = new HudPack.Setting("scale", "Scale", HudPack.SettingType.SLIDER,
                new JsonPrimitive(0), null, BigDecimal.ZERO, BigDecimal.ONE, new BigDecimal("0.4"), List.of());
        var changes = new ArrayList<String>();
        var slider = new HudPackSlider(setting, BigDecimal.ZERO, changes::add);
        slider.setWidth(108);
        var position = SliderWidget.class.getDeclaredField("value");
        position.setAccessible(true);

        dragTo(slider, 34);
        assertEquals(0.30, position.getDouble(slider), 1e-9);
        assertEquals("0.4", slider.getMessage().getString());

        dragTo(slider, 48);
        assertEquals(0.44, position.getDouble(slider), 1e-9);
        assertEquals("0.4", slider.getMessage().getString());

        dragTo(slider, 70);
        assertEquals(0.66, position.getDouble(slider), 1e-9);
        assertEquals("0.8", slider.getMessage().getString());
        assertEquals(List.of("0.4", "0.8"), changes);
    }

    private static void dragTo(HudPackSlider slider, double x) {
        //? if <1.21.9 {
        slider.mouseDragged(x, 8, 0, 0, 0);
        //?} else {
        /*slider.mouseDragged(new net.minecraft.client.gui.Click(x, 8,
                new net.minecraft.client.input.MouseInput(0, 0)), 0, 0);
        *///?}
    }
}
