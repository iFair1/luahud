package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.mixin.KeyBindingAccessor;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;

public final class KeybindModel {
    public static final LuaType<String> ID = LuaType.stringAlias("KeybindId", "Registered Minecraft keybind ID.",
            () -> KeyBindingAccessor.luahud$getBindingsById().keySet());

    private KeybindModel() {}

    public static ModelBuilder<KeyBinding> register(LuaApiRegistrar api) {
        var model = api.model("Keybind", KeyBinding.class);
        model.field("id", ID, "Registered keybind ID", KeybindModel::id);
        model.string("name", "Localized action name", binding -> Text.translatable(id(binding)).getString());
        model.field("key", RegistryIds.KEY, "Assigned input ID, or key.keyboard.unknown when unbound", KeyBinding::getBoundKeyTranslationKey);
        model.string("keyName", "Assigned input label as shown in Controls", binding -> binding.getBoundKeyLocalizedText().getString());
        model.field("defaultKey", RegistryIds.KEY, "Default input ID, or key.keyboard.unknown when unbound",
                binding -> binding.getDefaultKey().getTranslationKey());
        model.bool("isDefault", "Whether the current assignment equals the default", KeyBinding::isDefault);
        model.bool("active", "Whether Minecraft considers the binding pressed, including when toggled on",
                KeyBinding::isPressed);
        model.string("categoryId", "Minecraft category ID or legacy category translation key", KeybindModel::categoryId);
        model.string("categoryName", "Localized category name", KeybindModel::categoryName);
        return model;
    }

    private static String id(KeyBinding binding) {
        //? if <1.21.9 {
        return binding.getTranslationKey();
        //?} else {
        /*return binding.getId();
        *///?}
    }

    private static String categoryId(KeyBinding binding) {
        //? if <1.21.9 {
        return binding.getCategory();
        //?} else {
        /*return binding.getCategory().id().toString();
        *///?}
    }

    private static String categoryName(KeyBinding binding) {
        //? if <1.21.9 {
        return Text.translatable(binding.getCategory()).getString();
        //?} else {
        /*return binding.getCategory().getLabel().getString();
        *///?}
    }
}
