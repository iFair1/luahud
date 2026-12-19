package dev.ifair.luahud.gui.hudpack;

import dev.ifair.luahud.profile.HudPack.SettingType;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudPackSettingsScreenTest {
    @Test void cyclingBackwardWrapsAndUpdatesTheDraftThroughTheCallback() {
        var changes = new ArrayList<String>();
        var choices = List.of("First", "Second", "Third");
        //? if <1.21.11 {
        var builder = CyclingButtonWidget.builder(Text::literal).values(choices).initially("First");
        //?} else {
        /*var builder = CyclingButtonWidget.builder(Text::literal, "First").values(choices);
        *///?}
        var editor = builder.omitKeyText().build(Text.literal("Choice"), (widget, value) -> changes.add(value));
        editor.setDimensionsAndPosition(100, 20, 0, 0);

        assertFalse(HudPackSettingsScreen.cycleChoiceBackward(SettingType.CHOICE, editor, 101, 10));
        assertFalse(HudPackSettingsScreen.cycleChoiceBackward(SettingType.BOOLEAN, editor, 10, 10));
        assertTrue(changes.isEmpty());

        assertTrue(HudPackSettingsScreen.cycleChoiceBackward(SettingType.CHOICE, editor, 10, 10));
        assertEquals("Third", editor.getMessage().getString());
        assertTrue(HudPackSettingsScreen.cycleChoiceBackward(SettingType.CHOICE, editor, 10, 10));
        assertEquals("Second", editor.getMessage().getString());
        assertEquals(List.of("Third", "Second"), changes);
    }

    //? if <1.21.6 {
    @Test void choiceTooltipSurvivesCyclingAndResetting() {
        var tooltip = Tooltip.of(Text.literal("Choose a HUD layout"));
        var builder = CyclingButtonWidget.builder(Text::literal).values("First", "Second").initially("First");
        var editor = HudPackSettingsScreen.buildSettingCycleButton(builder, Text.literal("Choice"), tooltip,
                (widget, value) -> {});
        assertSame(tooltip, editor.getTooltip());

        editor.mouseScrolled(0, 0, 0, -1);
        assertEquals("Second", editor.getValue());
        assertSame(tooltip, editor.getTooltip());

        editor.setValue("First");
        assertEquals("First", editor.getValue());
        assertSame(tooltip, editor.getTooltip());
    }
    //?}
}
