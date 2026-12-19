package dev.ifair.luahud.core;

import com.google.gson.JsonObject;
import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.render.RenderBuffer;
import dev.ifair.luahud.render.VanillaHudElement;
import dev.ifair.luahud.render.resource.HudPackTextures;
import org.squiddev.cobalt.LuaState;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Resources owned by a single load, even when a later load reuses the same ID. */
final class ProfileRuntime implements AutoCloseable {
    record Environment(LuaState state, LuaValueConverter converter, ProfileStorage storage) {}

    final ProfileId id;
    final Environment environment;
    final EnumSet<VanillaHudElement> hidden = EnumSet.noneOf(VanillaHudElement.class);
    final HudPackTextures textures;
    final Map<String, Object> settings;
    boolean loaded;
    private final Consumer<ProfileRuntime> unregister;

    ProfileRuntime(ProfileId id, Environment environment, HudPack pack, JsonObject overrides,
                   Consumer<ProfileRuntime> unregister) {
        this.id = id;
        this.environment = environment;
        this.unregister = unregister;
        settings = pack == null ? Map.of() : readSettings(pack, overrides);
        textures = pack == null ? null : new HudPackTextures(pack);
    }

    private static Map<String, Object> readSettings(HudPack pack, JsonObject overrides) {
        Map<String, Object> values = new HashMap<>();
        for (HudPack.Setting setting : pack.settings()) {
            var value = setting.value(overrides);
            values.put(setting.key(), switch (setting.type()) {
                case BOOLEAN -> value.getAsBoolean();
                case NUMBER, SLIDER -> value.getAsDouble();
                case COLOR -> Long.parseLong(value.getAsString(), 16);
                case STRING, KEYBIND, CHOICE -> value.getAsString();
            });
        }
        return values;
    }

    @Override
    public void close() {
        unregister.accept(this);
        RenderBuffer.removeOwner(this);
        hidden.clear();
        if (textures != null) textures.close();
    }
}
