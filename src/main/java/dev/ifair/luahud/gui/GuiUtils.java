package dev.ifair.luahud.gui;

import dev.ifair.luahud.LuaHUD;
import net.minecraft.util.Util;

import java.net.URI;
import java.net.URISyntaxException;

public final class GuiUtils {
    private GuiUtils() {}

    public static int openInBrowser(String url) {
        try {
            Util.getOperatingSystem().open(new URI(url));
            return 1;
        } catch (URISyntaxException e) {
            LuaHUD.LOGGER.error("Error while opening \"{}\" in browser: {}", url, e.getMessage());
            return 0;
        }
    }
}
