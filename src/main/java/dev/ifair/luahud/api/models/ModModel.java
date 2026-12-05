package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;

public final class ModModel {
    private ModModel() {}

    static ModelBuilder<ModMetadata> register(LuaApiRegistrar api) {
        ModelBuilder<ModMetadata> model = api.model("Mod", ModMetadata.class);
        model.string("id", "Mod ID", ModMetadata::getId);
        model.string("name", "Mod display name", ModMetadata::getName);
        model.string("version", "Mod version", mod -> mod.getVersion().getFriendlyString());
        model.string("description", "Mod description, or an empty string if omitted", ModMetadata::getDescription);
        model.field("authors", LuaType.list(LuaType.string()), "Mod author names",
                mod -> mod.getAuthors().stream().map(Person::getName).toList());
        return model;
    }
}
