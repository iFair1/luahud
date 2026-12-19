package dev.ifair.luahud.core;

import dev.ifair.luahud.config.ProfileId;
import dev.ifair.luahud.profile.HudPack;
import dev.ifair.luahud.profile.ProfileAccess;
import dev.ifair.luahud.profile.ProfileSource;
import dev.ifair.luahud.render.VanillaHudElement;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import dev.ifair.luahud.render.resource.HudPackTextures;
import org.squiddev.cobalt.LuaState;

import java.util.EnumSet;
import java.util.function.Consumer;

/** Resources owned by a single load, even when a later load reuses the same ID. */
final class ProfileRuntime implements AutoCloseable {
    record Environment(LuaState state, LuaValueConverter converter) {}

    final ProfileId id;
    final Environment environment;
    final EnumSet<VanillaHudElement> hidden = EnumSet.noneOf(VanillaHudElement.class);
    final HudPackTextures textures;
    ProfileSource source;
    final ProfileAccess access;
    final HudPack pack;
    boolean loaded;
    private final Consumer<ProfileRuntime> unregister;

    ProfileRuntime(ProfileId id, Environment environment, ProfileSource source, ProfileAccess access, HudPack pack,
                   Consumer<ProfileRuntime> unregister) {
        this.id = id;
        this.environment = environment;
        this.unregister = unregister;
        this.source = source;
        this.access = access;
        this.pack = pack;
        textures = pack == null ? null : new HudPackTextures(pack);
    }

    @Override
    public void close() {
        unregister.accept(this);
        RenderBuffer.removeOwner(this);
        hidden.clear();
        if (textures != null) textures.close();
    }
}
