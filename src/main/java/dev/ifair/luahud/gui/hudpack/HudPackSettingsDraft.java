package dev.ifair.luahud.gui.hudpack;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.profile.HudPack;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Keeps raw text, including incomplete edits, separate from the saved settings. */
final class HudPackSettingsDraft {
    enum Problem { COLOR, NUMBER, RANGE }
    sealed interface Result permits Valid, Invalid {}
    record Valid(JsonObject overrides) implements Result {}
    record Invalid(HudPack.Setting setting, Problem reason) implements Result {}

    private List<HudPack.Setting> settings = List.of();
    private JsonObject savedOverrides = new JsonObject();
    private Map<String, String> inputs = new HashMap<>();

    boolean isEmpty() {
        return settings.isEmpty() && savedOverrides.isEmpty();
    }

    boolean matchesSavedOverrides(JsonObject overrides) {
        return savedOverrides.equals(overrides);
    }

    boolean contains(HudPack.Setting setting) {
        return settings.stream().anyMatch(current -> current.key().equals(setting.key()) && current.type() == setting.type());
    }

    JsonPrimitive savedValue(HudPack.Setting setting) {
        return setting.value(savedOverrides);
    }

    String get(String key) {
        return inputs.get(key);
    }

    void update(String key, String value) {
        inputs.put(key, value);
    }

    void refresh(List<HudPack.Setting> currentSettings, JsonObject currentOverrides) {
        Map<String, HudPack.Setting> previousByKey = new HashMap<>();
        settings.forEach(setting -> previousByKey.put(setting.key(), setting));
        Map<String, String> updatedDraft = new HashMap<>();
        for (HudPack.Setting setting : currentSettings) {
            String input = inputs.get(setting.key());
            HudPack.Setting previous = previousByKey.get(setting.key());
            if (input != null && previous != null && previous.type() == setting.type()
                    && !input.equals(savedValue(previous).getAsString())
                    && (setting.equals(previous) || setting.accepts(parseValue(setting.type(), input)))) {
                updatedDraft.put(setting.key(), input);
            } else {
                updatedDraft.put(setting.key(), setting.value(currentOverrides).getAsString());
            }
        }
        inputs = updatedDraft;
        settings = currentSettings;
        savedOverrides = currentOverrides;
    }

    Result validate() {
        JsonObject overrides = new JsonObject();
        for (HudPack.Setting setting : settings) {
            JsonPrimitive value = parseValue(setting.type(), inputs.get(setting.key()));
            if (setting.type() == HudPack.SettingType.COLOR && !setting.accepts(value)) {
                return new Invalid(setting, Problem.COLOR);
            }
            if (value == null) return new Invalid(setting, Problem.NUMBER);
            if (setting.type().isNumeric() && !setting.accepts(value)) return new Invalid(setting, Problem.RANGE);
            if (!matchesDefault(setting, value)) overrides.add(setting.key(), value);
        }
        return new Valid(overrides);
    }

    static JsonPrimitive parseValue(HudPack.SettingType type, String input) {
        return switch (type) {
            case BOOLEAN -> new JsonPrimitive(Boolean.parseBoolean(input));
            case STRING, KEYBIND, CHOICE, COLOR -> new JsonPrimitive(input);
            case NUMBER, SLIDER -> number(input);
        };
    }

    static boolean matchesDefault(HudPack.Setting setting, JsonPrimitive value) {
        return setting.type() == HudPack.SettingType.COLOR
                ? value.getAsString().equalsIgnoreCase(setting.defaultValue().getAsString())
                : setting.defaultValue().equals(value);
    }

    private static JsonPrimitive number(String input) {
        try {
            JsonPrimitive value = new JsonPrimitive(new BigDecimal(input.strip()));
            return HudPack.SettingType.NUMBER.accepts(value) ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
