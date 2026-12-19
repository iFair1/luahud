package dev.ifair.luahud.gui.hudpack;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.profile.HudPack.Setting;
import dev.ifair.luahud.profile.HudPack.SettingType;
import dev.ifair.luahud.gui.hudpack.HudPackSettingsDraft.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HudPackSettingsDraftTest {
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

        var model = new HudPackSettingsDraft();
        model.refresh(previous, overrides);
        draft.forEach(model::update);
        model.refresh(current, overrides);
        assertEquals("Second", model.get("kept"));
        assertEquals("First", model.get("removedChoice"));
        assertEquals("Second", model.get("untouched"));
        assertEquals("New", model.get("changedType"));
        assertEquals("Third", model.get("added"));
        assertNull(model.get("removedSetting"));
    }

    @Test void validationPreservesIncompleteEditsAndOmitsDefaults() {
        var number = new Setting("scale", "Scale", SettingType.NUMBER, new JsonPrimitive(1),
                null, BigDecimal.ZERO, BigDecimal.TEN, null, List.of());
        var color = new Setting("color", "Color", SettingType.COLOR, new JsonPrimitive("FFABCDEF"),
                null, null, null, null, List.of());
        var settings = List.of(number, color);
        var draft = new HudPackSettingsDraft();
        draft.refresh(settings, new JsonObject());
        draft.update("scale", "-");
        draft.refresh(settings, new JsonObject());
        assertEquals("-", draft.get("scale"));
        assertEquals(new Invalid(number, Problem.NUMBER), draft.validate());
        draft.update("scale", "11");
        assertEquals(new Invalid(number, Problem.RANGE), draft.validate());
        draft.update("scale", "2.5");
        draft.update("color", "FF");
        assertEquals(new Invalid(color, Problem.COLOR), draft.validate());
        draft.update("color", "ffabcdef");
        JsonObject expected = new JsonObject();
        expected.addProperty("scale", 2.5);
        assertEquals(new Valid(expected), draft.validate());
    }

    private static Setting choice(String key, String defaultValue, String... otherChoices) {
        var choices = new ArrayList<String>();
        choices.add(defaultValue);
        choices.addAll(List.of(otherChoices));
        return new Setting(key, key, SettingType.CHOICE, new JsonPrimitive(defaultValue),
                null, null, null, null, choices);
    }
}
