package dev.ifair.luahud.profile;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.compat.InputKeys;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads the same pack layout from a directory or a ZIP without extracting it. */
public final class HudPack {
    public static final String ENTRYPOINT = "main.lua";
    public static final String MANIFEST = "pack.json";

    public enum SettingType {
        BOOLEAN, NUMBER, STRING, KEYBIND, CHOICE, SLIDER, COLOR;

        private static final Pattern ARGB_HEX = Pattern.compile("[0-9a-fA-F]{8}");

        public boolean isNumeric() {
            return this == NUMBER || this == SLIDER;
        }

        public boolean accepts(JsonElement value) {
            if (value == null || !value.isJsonPrimitive()) return false;
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            return switch (this) {
                case BOOLEAN -> primitive.isBoolean();
                case NUMBER, SLIDER -> primitive.isNumber() && Double.isFinite(primitive.getAsDouble());
                case STRING, CHOICE -> primitive.isString();
                case COLOR -> primitive.isString() && ARGB_HEX.matcher(primitive.getAsString()).matches();
                case KEYBIND -> {
                    if (!primitive.isString()) yield false;
                    String id = primitive.getAsString();
                    var key = InputKeys.parse(id);
                    yield key != null && key.getTranslationKey().equals(id);
                }
            };
        }
    }

    public sealed interface SettingsEntry permits Setting, Section {}

    public record Section(String label, String description) implements SettingsEntry {}

    public record SettingsCategory(String label, List<SettingsEntry> entries) {
        public SettingsCategory {
            entries = List.copyOf(entries);
        }
    }

    public record Setting(String key, String label, SettingType type, JsonPrimitive defaultValue,
                          String tooltip, BigDecimal min, BigDecimal max, BigDecimal step,
                          List<String> choices) implements SettingsEntry {
        public boolean accepts(JsonElement value) {
            if (!type.accepts(value)) return false;
            if (type == SettingType.CHOICE) return choices.contains(value.getAsString());
            if (min == null && max == null) return true;
            try {
                BigDecimal number = value.getAsBigDecimal();
                return (min == null || number.compareTo(min) >= 0)
                        && (max == null || number.compareTo(max) <= 0)
                        && (step == null || isSliderStep(number));
            } catch (IllegalArgumentException | ArithmeticException ignored) {
                return false;
            }
        }

        private boolean isSliderStep(BigDecimal number) {
            if (number.compareTo(max) == 0) return true;
            // A step can only have as many decimal places as min or step.
            int scale = Math.max(0, Math.max(min.scale(), step.scale()));
            BigDecimal normalized = number.stripTrailingZeros();
            return normalized.scale() <= scale && normalized.subtract(min).remainder(step).signum() == 0;
        }

        public JsonPrimitive value(JsonObject overrides) {
            JsonElement saved = overrides.get(key);
            return accepts(saved) ? saved.getAsJsonPrimitive() : defaultValue;
        }
    }

    private final Path path;
    private final boolean directory;
    private final List<SettingsCategory> settingsCategories;
    private final List<Setting> settings;

    public HudPack(Path path) throws IOException {
        if (Files.isSymbolicLink(path)) throw new IOException("Hudpack cannot be a symbolic link: " + path);
        this.path = path.toRealPath();
        directory = Files.isDirectory(this.path);
        try (InputStream stream = open("", MANIFEST)) {
            if (stream == null) throw new IOException("Hudpack is missing " + MANIFEST);
            JsonElement document = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            JsonElement format = document.isJsonObject() ? document.getAsJsonObject().get("packFormat") : null;
            if (format == null || !format.isJsonPrimitive() || !format.getAsJsonPrimitive().isNumber()
                    || format.getAsBigDecimal().compareTo(BigDecimal.ONE) != 0) {
                throw new IOException("Expected packFormat 1 in " + MANIFEST);
            }
            settingsCategories = readCategories(document.getAsJsonObject().get("settings"));
            settings = settingsCategories.stream().flatMap(category -> category.entries().stream())
                    .filter(Setting.class::isInstance).map(Setting.class::cast).toList();
        } catch (JsonParseException | NumberFormatException error) {
            throw new IOException("Invalid hudpack " + MANIFEST, error);
        }
    }

    public List<Setting> settings() {
        return settings;
    }

    public List<SettingsCategory> settingsCategories() {
        return settingsCategories;
    }

    private static List<SettingsCategory> readCategories(JsonElement entries) throws IOException {
        if (entries == null) return List.of(new SettingsCategory(null, List.of()));
        if (!entries.isJsonArray()) throw new IOException("settings must be an array in " + MANIFEST);
        List<SettingsCategory> categories = new ArrayList<>();
        Set<String> categoryLabels = new HashSet<>();
        String categoryLabel = null;
        List<SettingsEntry> settings = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        int index = 0;
        for (JsonElement entry : entries.getAsJsonArray()) {
            String location = "settings[" + (++index) + "]";
            if (!entry.isJsonObject()) throw new IOException(location + " must be an object");
            JsonObject definition = entry.getAsJsonObject();
            String label = settingText(definition, "label", location);
            String typeName = settingText(definition, "type", location);
            if (typeName.equals("category")) {
                if (!categoryLabels.add(label)) throw new IOException("Duplicate hudpack category label: " + label);
                if (categoryLabel != null || !settings.isEmpty()) {
                    categories.add(new SettingsCategory(categoryLabel, settings));
                    settings.clear();
                }
                categoryLabel = label;
                continue;
            }
            if (typeName.equals("section")) {
                String description = definition.has("description") ? settingText(definition, "description", location) : null;
                settings.add(new Section(label, description));
                continue;
            }

            String key = settingText(definition, "key", location);
            if (!keys.add(key)) throw new IOException("Duplicate hudpack setting key: " + key);
            SettingType type = switch (typeName) {
                case "boolean" -> SettingType.BOOLEAN;
                case "number" -> SettingType.NUMBER;
                case "string" -> SettingType.STRING;
                case "keybind" -> SettingType.KEYBIND;
                case "choice" -> SettingType.CHOICE;
                case "slider" -> SettingType.SLIDER;
                case "color" -> SettingType.COLOR;
                default -> throw new IOException(location + ".type must be boolean, number, string, keybind, choice, slider, color, section or category");
            };
            JsonElement defaultValue = definition.get("default");
            if (!type.accepts(defaultValue)) throw new IOException("Invalid default value for hudpack setting: " + key);
            String tooltip = definition.has("tooltip") ? settingText(definition, "tooltip", location) : null;
            if (!type.isNumeric() && (definition.has("min") || definition.has("max"))) {
                throw new IOException(location + " may only declare min or max for a number or slider setting");
            }
            BigDecimal min = settingNumber(definition, "min", location);
            BigDecimal max = settingNumber(definition, "max", location);
            if (min != null && max != null && min.compareTo(max) > 0) {
                throw new IOException(location + ".min must be less than or equal to max");
            }
            if (type == SettingType.SLIDER && (min == null || max == null || min.compareTo(max) == 0
                    || !isRepresentable(min) || !isRepresentable(max))) {
                throw new IOException(location + " requires min and max in the supported numeric range, with min less than max");
            }
            if (type != SettingType.SLIDER && definition.has("step")) {
                throw new IOException(location + " may only declare step for a slider setting");
            }
            BigDecimal step = settingNumber(definition, "step", location);
            if (step != null && (step.signum() <= 0 || !isRepresentable(step))) {
                throw new IOException(location + ".step must be a positive number in the supported numeric range");
            }
            if (type == SettingType.SLIDER) {
                min = min.stripTrailingZeros();
                max = max.stripTrailingZeros();
                if (step != null) step = step.stripTrailingZeros();
            }
            List<String> choices = type == SettingType.CHOICE ? readChoices(definition.get("choices"), location) : List.of();
            Setting setting = new Setting(key, label, type, defaultValue.getAsJsonPrimitive(), tooltip, min, max, step, choices);
            if (!setting.accepts(defaultValue)) {
                throw new IOException(location + switch (type) {
                    case CHOICE -> ".default must be one of its choices";
                    case SLIDER -> ".default must be a selectable slider value";
                    default -> ".default must be within min and max";
                });
            }
            settings.add(setting);
        }
        categories.add(new SettingsCategory(categoryLabel, settings));
        return List.copyOf(categories);
    }

    private static List<String> readChoices(JsonElement value, String location) throws IOException {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().isEmpty()) {
            throw new IOException(location + ".choices must be a nonempty array of strings");
        }
        Set<String> choices = new LinkedHashSet<>();
        for (JsonElement choice : value.getAsJsonArray()) {
            if (!SettingType.STRING.accepts(choice) || choice.getAsString().isBlank()) {
                throw new IOException(location + ".choices must contain nonblank strings");
            }
            if (!choices.add(choice.getAsString())) {
                throw new IOException(location + ".choices contains a duplicate value: " + choice.getAsString());
            }
        }
        return List.copyOf(choices);
    }

    private static boolean isRepresentable(BigDecimal number) {
        return number.signum() == 0 || number.doubleValue() != 0;
    }

    private static BigDecimal settingNumber(JsonObject definition, String field, String location) throws IOException {
        JsonElement value = definition.get(field);
        if (value == null) return null;
        if (!SettingType.NUMBER.accepts(value)) throw new IOException(location + "." + field + " must be a finite number");
        return value.getAsBigDecimal();
    }

    private static String settingText(JsonObject definition, String field, String location) throws IOException {
        JsonElement value = definition.get(field);
        if (!SettingType.STRING.accepts(value) || value.getAsString().isBlank()) {
            throw new IOException(location + "." + field + " must be a nonblank string");
        }
        return value.getAsString();
    }

    public static boolean hasRequiredFiles(Path candidate) {
        try {
            if (Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                Path root = candidate.toRealPath();
                return resolveFile(root, MANIFEST) != null && resolveFile(root, ENTRYPOINT) != null;
            }
            if (!candidate.getFileName().toString().endsWith(".zip")
                    || !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) return false;
            try (ZipFile zip = new ZipFile(candidate.toFile())) {
                return fileEntry(zip, MANIFEST) != null && fileEntry(zip, ENTRYPOINT) != null;
            }
        } catch (IOException ignored) {
            return false;
        }
    }

    public InputStream openAsset(String requested) throws IOException {
        for (String component : requested.split("/", -1)) {
            if (component.isEmpty() || component.equals(".") || component.equals("..")) {
                throw new IOException("Invalid hudpack texture path: " + requested);
            }
        }
        return open("assets", requested);
    }

    public InputStream openScript(String requested) throws IOException {
        return open("", requested);
    }

    private InputStream open(String subdirectory, String requested) throws IOException {
        if (requested.isEmpty() || requested.startsWith("/") || requested.indexOf('\\') >= 0
                || requested.indexOf(':') >= 0) return null;
        Path relative = Path.of(requested).normalize();
        if (relative.isAbsolute() || relative.startsWith("..") || relative.toString().isEmpty()) return null;
        if (!directory) {
            String entry = relative.toString().replace(File.separatorChar, '/');
            return openZip(subdirectory.isEmpty() ? entry : subdirectory + "/" + entry);
        }
        Path file = resolveFile(path.resolve(subdirectory), relative.toString());
        return file == null ? null : Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
    }

    private static Path resolveFile(Path root, String relative) throws IOException {
        Path file = root.resolve(relative);
        if (!Files.isRegularFile(file)) return null;
        Path real = file.toRealPath();
        return real.startsWith(root) ? real : null;
    }

    private static ZipEntry fileEntry(ZipFile zip, String name) {
        ZipEntry entry = zip.getEntry(name);
        return entry != null && !entry.isDirectory() ? entry : null;
    }

    private InputStream openZip(String name) throws IOException {
        ZipFile zip = new ZipFile(path.toFile());
        try {
            ZipEntry entry = fileEntry(zip, name);
            if (entry != null) {
                return new FilterInputStream(zip.getInputStream(entry)) {
                    @Override public void close() throws IOException {
                        try {
                            super.close();
                        } finally {
                            zip.close();
                        }
                    }
                };
            }
        } catch (IOException | RuntimeException error) {
            try {
                zip.close();
            } catch (IOException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
        zip.close();
        return null;
    }
}
