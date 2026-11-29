package dev.ifair.luahud.gui.components;

import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.gui.LuaHUDScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

public class FooterWidget {
    private static final int GAP = 8;
    public static final int MARGIN = 8;
    private static final int BUTTON_WIDTH = ButtonWidget.DEFAULT_WIDTH;
    public static final int BUTTON_HEIGHT = ButtonWidget.DEFAULT_HEIGHT;

    private final LuaHUDScreen screen;

    public FooterWidget(LuaHUDScreen screen) { this.screen = screen; }

    public void build() {

        int y = screen.height - MARGIN - BUTTON_HEIGHT;

        int x1 = (screen.width - (BUTTON_WIDTH * 2 + GAP)) / 2;
        int x2 = x1 + BUTTON_WIDTH + GAP;

        screen.addWidget(
                ButtonWidget.builder(Text.translatable("gui.luahud.open_folder"), ignored -> {
                            Util.getOperatingSystem().open(ConfigManager.getModConfigDir());
                        })
                        .dimensions(x1, y, BUTTON_WIDTH, BUTTON_HEIGHT)
                        .build()
        );

        screen.addWidget(
                ButtonWidget.builder(ScreenTexts.DONE, ignored -> { screen.close(); })
                        .dimensions(x2,y,BUTTON_WIDTH, BUTTON_HEIGHT)
                        .build()
        );
    }
}
