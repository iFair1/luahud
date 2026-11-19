package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.KeybindModel;
import dev.ifair.luahud.api.models.RegistryIds;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.mixin.KeyBindingAccessor;
import net.minecraft.client.util.InputUtil;

public final class KeysModule {
    private static final String INPUT_ID = "Input ID as used by key-press and key-release, such as key.keyboard.k or key.mouse.left";

    private KeysModule() {}

    public static void register(LuaApiRegistrar api) {
        var model = KeybindModel.register(api);
        api.root().namespace("keys", keys -> {
            var getKeybind = keys.function("getKeybind", LuaType.optional(model.type()),
                    "Read a registered Minecraft keybind by action ID. Returns nil if the ID is not registered.");
            var id = getKeybind.parameter("id", KeybindModel.ID, "Keybind ID, such as key.inventory");
            getKeybind.call(args -> KeyBindingAccessor.luahud$getBindingsById().get(args.get(id)));

            var isDown = keys.function("isDown", LuaType.bool(),
                    "Check whether a keyboard key or mouse button is held in the focused Minecraft window.");
            var heldKey = isDown.parameter("key", RegistryIds.KEY, INPUT_ID);
            isDown.call(args -> EventDispatcher.isKeyDown(args.get(heldKey)));

            var getKeyName = keys.function("getKeyName", LuaType.optional(LuaType.string()),
                    "Get the Controls label for an input, using the current keyboard layout where available. Returns nil for an invalid input ID.");
            var namedKey = getKeyName.parameter("key", RegistryIds.KEY, INPUT_ID);
            getKeyName.call(args -> getKeyName(args.get(namedKey)));
        });
    }

    private static String getKeyName(String id) {
        InputUtil.Key key;
        try {
            key = InputUtil.fromTranslationKey(id);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
            return null;
        }
        return key.getTranslationKey().equals(id) ? key.getLocalizedText().getString() : null;
    }
}
