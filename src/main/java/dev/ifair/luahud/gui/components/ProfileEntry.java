package dev.ifair.luahud.gui.components;

import dev.ifair.luahud.config.ConfigData;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.gui.GuiTextures;
import dev.ifair.luahud.gui.IconButtonWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public class ProfileEntry extends ProfileListEntry {
    public static final int ROW_HEIGHT = 20;
    public static final int BUTTON_SIZE = 16;
    private static final int GAP = ROW_HEIGHT - BUTTON_SIZE;
    public static final int LABEL_Y_OFFSET = 1;

    private static final int KEYBIND_WIDTH = 72;

    private final ProfileListWidget list;
    private final MinecraftClient client = MinecraftClient.getInstance();

    private final IconButtonWidget activeButton;
    private final TextFieldWidget nameField;
    private final ButtonWidget keybindButton;
    private final IconButtonWidget settingsButton;
    private final List<ClickableWidget> widgets;
    private final IconButtonWidget visibilityButton;
    private final IconButtonWidget moveUpButton;
    private final IconButtonWidget moveDownButton;
    private final IconButtonWidget deleteButton;

    private boolean deleteConfirmation;
    private boolean finishingNameEdit;

    // Separate values so I can do an O(1) access
    private final String profileName;
    private String keybind;
    private boolean active;
    private boolean hidden;

    public ProfileEntry(ProfileListWidget list, ConfigData.ProfileData profile) {
        this.list = list;
        this.profileName = profile.getName();
        this.keybind = profile.getKeybind();
        this.active = profile.isActive();
        this.hidden = profile.isHidden();

        this.activeButton = iconButton(
                profile.isActive() ? GuiTextures.ENABLED : GuiTextures.DISABLED,
                Text.translatable(active ? "gui.luahud.profile.disable" : "gui.luahud.profile.enable"),
                ignored -> toggleActive()
        );

        this.nameField = new TextFieldWidget(client.textRenderer, 0, 0, Text.translatable("gui.luahud.profile.name")) {
            @Override
            //? if <1.21.9 {
            public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            //?} else {
            /*public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
                int keyCode = input.key();
            *///?}
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    cancelNameEdit();
                    return true;
                }

                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    applyNameEdit();
                    return true;
                }
                //? if <1.21.9 {
                return super.keyPressed(keyCode, scanCode, modifiers);
                //?} else {
                /*return super.keyPressed(input);
                *///?}
            }

            @Override
            public void setFocused(boolean focused) {
                boolean wasFocused = isFocused();
                super.setFocused(focused);
                if (wasFocused && !isFocused() && !finishingNameEdit) {
                    setText(ConfigManager.profileDisplayName(profileName));
                }
            }
        };

        this.nameField.setTooltip(Tooltip.of(Text.translatable("gui.luahud.profile.rename")));
        this.nameField.setText(ConfigManager.profileDisplayName(profileName));
        this.nameField.setVisible(false);

        this.visibilityButton = iconButton(
                hidden ? GuiTextures.HIDDEN : GuiTextures.SHOWN,
                Text.translatable(hidden ? "gui.luahud.profile.show" : "gui.luahud.profile.hide"),
                ignored -> toggleHidden()
        );

        this.keybindButton = ButtonWidget.builder(getKeybindText(), ignored -> list.selectKeybind(this))
                .tooltip(Tooltip.of(Text.translatable("gui.luahud.profile.keybind")))
                .dimensions(0, 0, KEYBIND_WIDTH, BUTTON_SIZE)
                .build();

        this.settingsButton = ConfigManager.isHudPack(profileName)
                ? iconButton(GuiTextures.SETTINGS, Text.translatable("gui.luahud.settings.button"),
                        ignored -> list.openPackSettings(profileName))
                : null;

        this.moveUpButton = iconButton(
                GuiTextures.MOVE_UP,
                Text.translatable("gui.luahud.profile.move_up"),
                ignored -> list.moveProfile(profileName, -1)
        );

        this.moveDownButton = iconButton(
                GuiTextures.MOVE_DOWN,
                Text.translatable("gui.luahud.profile.move_down"),
                ignored -> list.moveProfile(profileName, 1)
        );

        this.deleteButton = iconButton(
                GuiTextures.DELETE, Text.translatable("gui.luahud.profile.delete"), ignored -> deleteProfile()
        );

        List<ClickableWidget> controls = new ArrayList<>(List.of(activeButton, nameField));
        if (settingsButton != null) controls.add(settingsButton);
        controls.addAll(List.of(visibilityButton, keybindButton, moveUpButton, moveDownButton, deleteButton));
        widgets = List.copyOf(controls);
    }

    @Override
    //? if <1.21.9 {
    public void render(
            DrawContext context,
            int index,
            int y,
            int x,
            int entryWidth,
            int entryHeight,
            int mouseX,
            int mouseY,
            boolean hovered,
            float tickDelta
    ) {
    //?} else {
    /*public void render(DrawContext context, int mouseX, int mouseY, boolean hovered, float tickDelta) {
        int x = getContentX();
        int y = getContentY();
        int entryWidth = getContentWidth();
        int entryHeight = getContentHeight();
    *///?}
        int deleteX = x + entryWidth - BUTTON_SIZE;
        int downX = deleteX - GAP - BUTTON_SIZE;
        int upX = downX - GAP - BUTTON_SIZE;
        int keybindX = upX - GAP - KEYBIND_WIDTH;
        int visibilityX = keybindX - GAP - BUTTON_SIZE;
        int nameX = x + BUTTON_SIZE + GAP;
        int settingsX = visibilityX - GAP - BUTTON_SIZE;
        int nameWidth = (settingsButton == null ? visibilityX : settingsX) - GAP - nameX;

        activeButton.setPosition(x, y);
        nameField.setDimensionsAndPosition(nameWidth, BUTTON_SIZE, nameX, y);
        if (settingsButton != null) settingsButton.setPosition(settingsX, y);
        visibilityButton.setPosition(visibilityX, y);
        keybindButton.setPosition(keybindX, y);
        moveUpButton.setPosition(upX, y);
        moveDownButton.setPosition(downX, y);
        deleteButton.setPosition(deleteX, y);

        if (!nameField.isFocused()) {
            nameField.setCursorToStart(false);
            nameField.setSelectionEnd(0);
        }

        boolean hoveringName = mouseX >= nameField.getX()
                && mouseX < nameField.getRight()
                && mouseY >= nameField.getY()
                && mouseY < nameField.getBottom();
        nameField.setVisible(hoveringName || nameField.isFocused());

        activeButton.render(context, mouseX, mouseY, tickDelta);
        if (nameField.isVisible()) {
            nameField.render(context, mouseX, mouseY, tickDelta);
        } else {
            String name = client.textRenderer.trimToWidth(ConfigManager.profileDisplayName(profileName), nameField.getInnerWidth());
            int textY = y + (BUTTON_SIZE - client.textRenderer.fontHeight) / 2 + LABEL_Y_OFFSET;
            context.drawTextWithShadow(client.textRenderer, name, nameX + 4, textY, 0xFFFFFFFF);
        }
        if (settingsButton != null) settingsButton.render(context, mouseX, mouseY, tickDelta);
        visibilityButton.render(context, mouseX, mouseY, tickDelta);
        keybindButton.render(context, mouseX, mouseY, tickDelta);
        moveUpButton.render(context, mouseX, mouseY, tickDelta);
        moveDownButton.render(context, mouseX, mouseY, tickDelta);
        deleteButton.render(context, mouseX, mouseY, tickDelta);
    }

    @Override
    public List<? extends Element> children() {
        return widgets;
    }

    @Override
    public List<? extends Selectable> selectableChildren() {
        return widgets;
    }

    public void setKeybind(InputUtil.Key key) {
        ConfigManager.setProfileKeybind(profileName, key.getTranslationKey());
        this.keybind = key.getTranslationKey();
        keybindButton.setMessage(getKeybindText());
    }

    public void setKeybindSelected(boolean selected) {
        Text text = getKeybindText();
        keybindButton.setMessage(selected
                ? Text.literal("> ")
                .append(text.copy().formatted(Formatting.WHITE, Formatting.UNDERLINE))
                .append(" <")
                .formatted(Formatting.YELLOW)
                : text);
    }

    private void toggleActive() {
        boolean newValue = !active;
        active = newValue;
        activeButton.setIcon(newValue ? GuiTextures.ENABLED : GuiTextures.DISABLED);
        ConfigManager.setProfileActive(profileName, newValue);
        list.reloadProfiles();
    }

    private void toggleHidden() {
        boolean newValue = !hidden;
        hidden = newValue;
        visibilityButton.setIcon(newValue ? GuiTextures.HIDDEN : GuiTextures.SHOWN);
        ConfigManager.setProfileHidden(profileName, newValue);
        list.reloadProfiles();
    }

    private void deleteProfile() {
        if (!deleteConfirmation) {
            deleteConfirmation = true;
            deleteButton.setIcon(GuiTextures.DELETE_CONFIRM);
            deleteButton.setLabel(Text.translatable("gui.luahud.profile.delete.confirm"));
            return;
        }

        ConfigManager.deleteProfile(profileName);
        list.reloadProfiles();
    }

    private void cancelNameEdit() {
        finishingNameEdit = true;
        nameField.setText(ConfigManager.profileDisplayName(profileName));
        nameField.setFocused(false);
        finishingNameEdit = false;
    }

    public boolean cancelNameEditIfFocused() {
        if (!nameField.isFocused()) return false;
        cancelNameEdit();
        return true;
    }

    private void applyNameEdit() {
        String newName = nameField.getText();
        ConfigManager.renameProfile(profileName, newName);
        finishingNameEdit = true;
        nameField.setText(ConfigManager.profileDisplayName(profileName));
        nameField.setFocused(false);
        finishingNameEdit = false;
        list.reloadProfiles();
    }

    private Text getKeybindText() {
        return InputUtil.fromTranslationKey(this.keybind).getLocalizedText();
    }

    private static IconButtonWidget iconButton(Identifier icon, Text tooltip, ButtonWidget.PressAction onPress) {
        return new IconButtonWidget(
                0,
                0,
                BUTTON_SIZE,
                BUTTON_SIZE,
                icon,
                tooltip,
                onPress
        );
    }
}
