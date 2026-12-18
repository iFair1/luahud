package dev.ifair.luahud.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.core.HudPack.Setting;
import dev.ifair.luahud.core.HudPack.SettingType;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudPackSettingsScreenTest {
    @Test void refreshingSettingsKeepsCompatibleEditsAndUsesTheNewDefinitions() {
        var previous = List.of(
                choice("kept", "First", "Second"),
                choice("removedChoice", "First", "Second"),
                choice("untouched", "First", "Second"),
                choice("changedType", "First", "Second"),
                choice("removedSetting", "First", "Second"));
        var current = List.of(
                choice("kept", "First", "Second", "Third"),
                choice("removedChoice", "Third", "First"),
                choice("untouched", "Second", "First"),
                new Setting("changedType", "Changed type", SettingType.STRING, new JsonPrimitive("New"),
                        null, null, null, null, List.of()),
                choice("added", "Third", "First"));
        var draft = Map.of("kept", "Second", "removedChoice", "Second", "untouched", "First",
                "changedType", "Second", "removedSetting", "Second");
        var overrides = new JsonObject();
        overrides.addProperty("removedChoice", "First");

        assertEquals(Map.of("kept", "Second", "removedChoice", "First", "untouched", "Second",
                        "changedType", "New", "added", "Third"),
                HudPackSettingsScreen.reconcileDraft(previous, current, overrides, overrides, draft));
    }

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

    private static Setting choice(String key, String defaultValue, String... otherChoices) {
        var choices = new ArrayList<String>();
        choices.add(defaultValue);
        choices.addAll(List.of(otherChoices));
        return new Setting(key, key, SettingType.CHOICE, new JsonPrimitive(defaultValue),
                null, null, null, null, choices);
    }
}
