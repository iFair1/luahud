package dev.ifair.luahud.gui.components;

import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.gui.LuaHUDScreen;
import dev.ifair.luahud.gui.hudpack.HudPackSettingsScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ElementListWidget;

public class ProfileListWidget extends ElementListWidget<ProfileListEntry> {
    public static final int MAX_ROW_WIDTH = 400;
    public static final int TOP_MARGIN = HeaderWidget.MARGIN * 2 + HeaderWidget.BUTTON_SIZE;
    public static final int BOTTOM_MARGIN = FooterWidget.MARGIN * 2 + FooterWidget.BUTTON_HEIGHT;

    private final LuaHUDScreen screen;
    private long profileRevision = -1;

   public ProfileListWidget(LuaHUDScreen screen) {
       super(
               MinecraftClient.getInstance(),
               screen.width,
               screen.height - TOP_MARGIN - BOTTOM_MARGIN,
               TOP_MARGIN,
               ProfileEntry.ROW_HEIGHT
       );
       this.screen = screen;
   }

   public void build() {
       reloadProfiles();
       screen.addWidget(this);
   }

    public void reloadProfiles() {
        long reloadedRevision = ConfigManager.getProfileRevision();
        ProfileListEntry focused = getFocused();
        if (focused != null) focused.setFocused(null);
        setFocused(null);
        clearEntries();

        boolean showHidden = ConfigManager.isShowHiddenFilesEnabled();

        ConfigManager.getProfiles().stream()
                .filter(profile -> showHidden || !profile.isHidden())
                .forEach(profile -> {
                    addEntry(new ProfileEntry(this, profile));
                });
        addEntry(new NewProfileEntry(this));
        profileRevision = reloadedRevision;
    }

    public void refreshIfChanged() {
        if (profileRevision != ConfigManager.getProfileRevision()) reloadProfiles();
    }

    public void openPackSettings(String profile) {
        MinecraftClient.getInstance().setScreen(new HudPackSettingsScreen(screen, profile));
    }

    public void selectKeybind(ProfileEntry entry) {
        screen.selectKeybind(entry);
    }

    public void createProfile() {
        ConfigManager.createProfile("New Profile");
        reloadProfiles();
    }

   public void moveProfile(String name, int offset) {
       ConfigManager.moveProfile(name, offset);
       reloadProfiles();
   }

   public boolean cancelNameEdit() {
       ProfileListEntry focused = getFocused();
       return focused instanceof ProfileEntry profile && profile.cancelNameEditIfFocused();
   }

   @Override
    public int getRowWidth() { return Math.min(MAX_ROW_WIDTH, width - 32); }

    @Override
    protected int getScrollbarX() { return getRight() - 8; }
}
