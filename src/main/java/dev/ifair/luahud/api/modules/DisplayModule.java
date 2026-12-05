package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;

public class DisplayModule {
    private DisplayModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client) {
        api.root()
                .namespace("display", display -> display
                        .integer("width", "GUI scaled width", () -> client.getWindow().getScaledWidth())
                        .integer("height", "GUI scaled height", () -> client.getWindow().getScaledHeight())
                        .integer("scale", "GUI Scale", () -> (int) client.getWindow().getScaleFactor())
                        .integer("windowWidth", "Window width", () -> client.getWindow().getWidth())
                        .integer("windowHeight", "Window height", () -> client.getWindow().getHeight())
                        .integer("hz", "Monitor refresh rate", () -> client.getWindow().getRefreshRate())
                        .bool("isF3Open", "Whether the debug menu is open", () -> client.getDebugHud().shouldShowDebugHud())
                        .bool("isChatOpen", "Whether the chat is open", () -> client.inGameHud.getChatHud().isChatFocused())
                        .bool("isPlayerListOpen", "Whether the player list is visible", () -> isPlayerListOn(client))
                        .bool("isScreenOpen", "Whether a GUI screen is open, including chat and menus", () -> client.currentScreen != null)
                        .bool("isHudHidden", "Whether the hud is hidden", () -> client.options.hudHidden));
    }

    private static boolean isPlayerListOn(MinecraftClient client) {
        // Match vanilla's render condition so reads before HUD rendering use the current state.
        return client.player != null && client.world != null && !client.options.hudHidden
                && client.options.playerListKey.isPressed()
                && (!client.isInSingleplayer()
                    || client.player.networkHandler.getListedPlayerListEntries().size() > 1
                    || client.world.getScoreboard().getObjectiveForSlot(ScoreboardDisplaySlot.LIST) != null);
    }
}
