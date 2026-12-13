package dev.ifair.luahud.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Objects;

/** Lazily loads a profile's data and commits each changed value before exposing it to Lua. */
final class ProfileStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private JsonObject values;

    ProfileStorage(Path file) {
        this.file = file;
    }

    Object get(String key, Object fallback) throws IOException {
        JsonElement value = values().get(key);
        return value == null ? fallback : unpack(value);
    }

    void set(String key, Object value) throws IOException {
        if (value instanceof Double number && !Double.isFinite(number)) {
            throw new IllegalArgumentException("Storage numbers must be finite");
        }
        JsonPrimitive saved = switch (value) {
            case Boolean flag -> new JsonPrimitive(flag);
            case Double number -> new JsonPrimitive(number);
            case String string -> new JsonPrimitive(string);
            default -> throw new IllegalArgumentException("Unsupported storage value");
        };
        if (Objects.equals(values().get(key), saved)) return;
        JsonObject updated = values.deepCopy();
        updated.add(key, saved);
        write(updated);
    }

    void remove(String key) throws IOException {
        if (!values().has(key)) return;
        JsonObject updated = values.deepCopy();
        updated.remove(key);
        write(updated);
    }

    private JsonObject values() throws IOException {
        if (values != null) return values;
        try (var reader = Files.newBufferedReader(file)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) throw new IOException("Profile storage must be a JSON object");
            JsonObject loaded = parsed.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : loaded.entrySet()) {
                unpack(entry.getValue());
            }
            values = loaded;
        } catch (NoSuchFileException ignored) {
            values = new JsonObject();
        } catch (JsonParseException error) {
            throw new IOException("Invalid profile storage JSON", error);
        }
        return values;
    }

    private static Object unpack(JsonElement value) throws IOException {
        if (value instanceof JsonPrimitive primitive) {
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            if (primitive.isString()) return primitive.getAsString();
            double number = primitive.getAsDouble();
            if (Double.isFinite(number)) return number;
        }
        throw new IOException("Profile storage values must be strings, booleans, or finite numbers");
    }

    private void write(JsonObject updated) throws IOException {
        Path directory = file.getParent();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "storage-", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(updated));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException error) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
        values = updated;
    }
}
