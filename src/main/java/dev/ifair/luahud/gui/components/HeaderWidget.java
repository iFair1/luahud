package dev.ifair.luahud.gui.components;

import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.GuiTextures;
import dev.ifair.luahud.gui.GuiUtils;
import dev.ifair.luahud.gui.IconButtonWidget;
import dev.ifair.luahud.gui.LuaHUDScreen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class HeaderWidget {
    private static final String GITHUB_URL = "https://github.com/iFair1/luahud";
    private static final String MODRINTH_URL = "https://modrinth.com/mod/luahud";
    private static final String DISCORD_URL = "https://discord.gg/usVs5wyKTG";
    public static final String DOCS_URL = "https://luahud.ifair.dev";

    public static final int MARGIN = 8;
    private static final int GAP = 4;
    public static final int BUTTON_SIZE = 20; // You should change the assets too. Else, bad things will happen

    private final LuaHUDScreen screen;
    private IconButtonWidget visibilityButton;
    private IconButtonWidget errorButton;

    public HeaderWidget(LuaHUDScreen screen) {
        this.screen = screen;
    }

    public void build() {
        int y = MARGIN;

        int left1 = MARGIN;
        int left2 = left1 + BUTTON_SIZE + GAP;
        int left3 = left2 + BUTTON_SIZE + GAP;
        int left4 = left3 + BUTTON_SIZE + GAP;

        int right1 = screen.width - MARGIN - BUTTON_SIZE;
        int right2 = right1 - GAP - BUTTON_SIZE;

        // Left
        screen.addWidget(
                new IconButtonWidget(
                        left1,
                        y,
                        BUTTON_SIZE,
                        BUTTON_SIZE,
                        GuiTextures.GITHUB,
                        Text.literal("GitHub"),
                        ignored -> GuiUtils.openInBrowser(GITHUB_URL)
                )
        );
        screen.addWidget(
                new IconButtonWidget(
                        left2,
                        y,
                        BUTTON_SIZE,
                        BUTTON_SIZE,
                        GuiTextures.MODRINTH,
                        Text.literal("Modrinth"),
                        ignored -> GuiUtils.openInBrowser(MODRINTH_URL)
                )
        );

        screen.addWidget(
                new IconButtonWidget(
                        left3,
                        y,
                        BUTTON_SIZE,
                        BUTTON_SIZE,
                        GuiTextures.DISCORD,
                        Text.literal("Discord"),
                        ignored -> GuiUtils.openInBrowser(DISCORD_URL)
                )
        );

        screen.addWidget(
                new IconButtonWidget(
                left4,
                y,
                BUTTON_SIZE,
                BUTTON_SIZE,
                GuiTextures.DOCUMENTATION,
                Text.translatable("gui.luahud.documentation"),
                ignored -> GuiUtils.openInBrowser(DOCS_URL)
                )
        );


        // Right
        this.errorButton = screen.addWidget(
                new IconButtonWidget(
                        right1,
                        y,
                        BUTTON_SIZE,
                        BUTTON_SIZE,
                        errorIcon(),
                        errorLabel(),
                        ignored -> screen.openErrors()
                )
        );
        this.visibilityButton = screen.addWidget(
                new IconButtonWidget(
                        right2,
                        y,
                        BUTTON_SIZE,
                        BUTTON_SIZE,
                        ConfigManager.isShowHiddenFilesEnabled()
                                ? GuiTextures.HIDE_HIDDEN
                                : GuiTextures.SHOW_HIDDEN,
                        visibilityLabel(),
                        button -> {
                            boolean showHidden = !ConfigManager.isShowHiddenFilesEnabled();

                            ConfigManager.setShowHiddenFiles(showHidden);
                            this.visibilityButton.setIcon(
                                    showHidden ? GuiTextures.HIDE_HIDDEN : GuiTextures.SHOW_HIDDEN
                            );
                            this.visibilityButton.setLabel(visibilityLabel());
                            screen.reloadProfiles();
                        }
                )
        );
    }

    public void tick() {
        if (this.errorButton != null) {
            this.errorButton.setIcon(errorIcon());
            this.errorButton.setLabel(errorLabel());
        }
    }

    private static Text visibilityLabel() {
        return Text.translatable(ConfigManager.isShowHiddenFilesEnabled()
                ? "gui.luahud.profiles.hide_hidden" : "gui.luahud.profiles.show_hidden");
    }

    private static Text errorLabel() {
        int count = ErrorManager.distinctCount();
        return count == 0 ? Text.translatable("gui.luahud.errors")
                : Text.translatable("gui.luahud.errors.with_count", count);
    }

    private static Identifier errorIcon() {
        return ErrorManager.distinctCount() == 0 ? GuiTextures.NO_ERRORS : GuiTextures.ERRORS;
    }
}
