package dev.ifair.luahud;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.command.LuaHUDCommands;
import dev.ifair.luahud.config.ConfigInstaller;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.core.Engine;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.profile.ProfileKeybindManager;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.LuaHUDErrorsScreen;
import dev.ifair.luahud.gui.LuaHUDScreen;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;

//? if >=1.21.6 {
/*import dev.ifair.luahud.render.VanillaHudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
*///?}

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LuaHUD implements ClientModInitializer {
    public static final String MOD_ID = "luahud";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    //? if <1.21.9 {
    private static final String KEY_CATEGORY = "LuaHUD";
    //?} else {
    /*private static final KeyBinding.Category KEY_CATEGORY =
            KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
    *///?}
    private static KeyBinding openScreenKey;
    private static KeyBinding openErrorsKey;
    private static KeyBinding openErrorsOrConfigKey;

    @Override
    public void onInitializeClient() {
        openScreenKey = registerScreenKey("key.luahud.open_config", GLFW.GLFW_KEY_H);
        openErrorsKey = registerScreenKey("key.luahud.open_errors", GLFW.GLFW_KEY_UNKNOWN);
        openErrorsOrConfigKey = registerScreenKey("key.luahud.open_errors_or_config", GLFW.GLFW_KEY_UNKNOWN);

        ConfigManager.load();
        ConfigInstaller.generateDefaults();

        ApiRegistry api = new ApiRegistry();
        CoreApi.register(api);
        api.discoverAddons();
        api.freeze();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> generateStub(api));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            generateStub(api);
            EventDispatcher.fireEvent("world-join");
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> EventDispatcher.fireEvent("world-leave"));
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> EventDispatcher.fireEvent("chat-receive", message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) EventDispatcher.fireEvent("chat-receive", message);
        });

        Engine engine = new Engine(api);
        EventDispatcher.attach(engine);
        engine.init();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> engine.shutdown());

        //? if >=1.21.6 {
        /*for (VanillaHudElement element : VanillaHudElement.values()) {
            // Mixins handle elements that share a layer or need more granular control.
            switch (element) {
                case EXPERIENCE_BAR, CROSSHAIR, BOSS_BAR, ATTACK_INDICATOR -> { continue; }
                default -> {}
            }
            HudElementRegistry.replaceElement(Identifier.ofVanilla(element.id()), original -> (context, ticks) -> {
                if (!EventDispatcher.isHudElementHidden(element)) original.render(context, ticks);
            });
        }
        *///?}
        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES)
                .registerReloadListener(new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public Identifier getFabricId() {
                        return Identifier.of(MOD_ID, "canvas_textures");
                    }

                    @Override
                    public void reload(ResourceManager manager) {
                        MinecraftClient.getInstance().execute(() -> {
                            RenderModule.clearTextureCache();
                            engine.reloadAll();
                        });
                    }
                });

        LuaHUDCommands.register(engine, api);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            handleKeybinds(client);
            engine.checkForUpdates();
            if (!engine.isReady()) return;
            if (!client.isPaused()) RenderBuffer.tickClock();
            engine.runDueTimers();
            EventDispatcher.fireEvent("tick");
        });

        HudRenderCallback.EVENT.register(((drawContext, tickCounter) -> {
            MinecraftClient client = MinecraftClient.getInstance();

            if (!engine.isReady()) return;

            engine.runDueTimers();
            EventDispatcher.fireEvent("render");

            int width = client.getWindow().getScaledWidth();
            int height = client.getWindow().getScaledHeight();
            RenderBuffer.renderAll(drawContext, client.textRenderer, width, height);
        }));
    }

    private static void generateStub(ApiRegistry api) {
        try {
            ConfigInstaller.updateStub(api);
        } catch (Exception error) {
            ErrorManager.reportSystem("stub generation", error);
        }
    }

    private static KeyBinding registerScreenKey(String id, int defaultKey) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(id, InputUtil.Type.KEYSYM, defaultKey, KEY_CATEGORY));
    }

    private static void handleKeybinds(MinecraftClient client) {
        boolean openConfig = consumePresses(openScreenKey);
        boolean openErrors = consumePresses(openErrorsKey);
        boolean openErrorsOrConfig = consumePresses(openErrorsOrConfigKey);
        if (client.currentScreen == null && (openConfig || openErrors || openErrorsOrConfig)) {
            if (shouldOpenErrors(openErrors, openErrorsOrConfig, ErrorManager.distinctCount())) {
                client.setScreen(new LuaHUDErrorsScreen(null, null));
            } else {
                client.setScreen(new LuaHUDScreen());
            }
        }

        ProfileKeybindManager.tick(client);
    }

    static boolean shouldOpenErrors(boolean openErrors, boolean openErrorsOrConfig, int errorCount) {
        return openErrors || (openErrorsOrConfig && errorCount > 0);
    }

    private static boolean consumePresses(KeyBinding binding) {
        boolean pressed = false;
        while (binding.wasPressed()) pressed = true;
        return pressed;
    }

}
