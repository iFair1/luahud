package dev.ifair.luahud;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.config.ConfigInstaller;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.command.LuaHUDCommands;
import dev.ifair.luahud.core.Engine;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.core.ProfileKeybindManager;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.LuaHUDScreen;
import dev.ifair.luahud.render.RenderBuffer;
import net.fabricmc.api.ClientModInitializer;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
//? if >=1.21.6 {
/*import dev.ifair.luahud.render.VanillaHudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.util.Identifier;
*///?}

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LuaHUD implements ClientModInitializer {
	public static final String MOD_ID = "luahud";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static KeyBinding openScreenKey;

	@Override
	public void onInitializeClient() {
		openScreenKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"Open Config Screen", // These are translation keys, but I'm very lazy now so ill put literal text like this
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_H,
				//? if <1.21.9 {
				"LuaHUD"
				//?} else {
				/*KeyBinding.Category.create(net.minecraft.util.Identifier.of(MOD_ID, "main"))
				*///?}
		));

		ConfigManager.load();
		ConfigInstaller.generateDefaults();

		ApiRegistry api = new ApiRegistry();
		CoreApi.register(api);
		api.discoverAddons();
		api.freeze();
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> generateStub(api));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> generateStub(api));

		Engine engine = new Engine(api);
		EventDispatcher.attach(engine);
		engine.init();

		//? if >=1.21.6 {
		/*for (VanillaHudElement element : VanillaHudElement.values()) {
			// XP progress shares Fabric's info-bar layer with mount jump and the locator bar.
			if (element == VanillaHudElement.EXPERIENCE_BAR) continue;
			HudElementRegistry.replaceElement(Identifier.ofVanilla(element.id()), original -> (context, ticks) -> {
				if (!EventDispatcher.isHudElementHidden(element)) original.render(context, ticks);
			});
		}
		*///?}
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.resource.ResourceType.CLIENT_RESOURCES)
                .registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                    @Override public net.minecraft.util.Identifier getFabricId() {
                        return net.minecraft.util.Identifier.of(MOD_ID, "canvas_textures");
                    }
                    @Override public void reload(net.minecraft.resource.ResourceManager manager) {
                        MinecraftClient.getInstance().execute(() -> {
                            dev.ifair.luahud.api.modules.RenderModule.clearTextureCache();
                            engine.reloadAll();
                        });
                    }
                });

		LuaHUDCommands.register(engine);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			handleKeybinds(client);
			engine.checkForUpdates();
			if (!engine.isReady()) return;
			if (!client.isPaused()) RenderBuffer.tickClock();
			EventDispatcher.fireEvent("tick");
		});

		HudRenderCallback.EVENT.register(((drawContext, tickCounter) -> {
			MinecraftClient client = MinecraftClient.getInstance();

			if (!engine.isReady()) return;

			EventDispatcher.fireEvent("render");

			// Java does the drawing
			int width = client.getWindow().getScaledWidth();
			int height = client.getWindow().getScaledHeight();
			RenderBuffer.renderAll(drawContext, client.textRenderer, width, height);
		}));
	}

    private static void generateStub(ApiRegistry api) {
        try {
            StubGenerator.writeIfChanged(ConfigManager.getApiDir().resolve("lh.lua"), StubGenerator.generate(api, true));
        } catch (Exception error) {
            ErrorManager.reportSystem("stub generation", error);
        }
    }

	private static void handleKeybinds(MinecraftClient client) {
		boolean openScreen = false;
		while (openScreenKey.wasPressed()) openScreen = true;
		if (openScreen && client.currentScreen == null) {
			client.setScreen(new LuaHUDScreen(null));
		}

		ProfileKeybindManager.tick(client);
	}

}
