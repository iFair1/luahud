package dev.ifair.luahud.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.core.HudPack;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.components.FooterWidget;
import dev.ifair.luahud.gui.components.ProfileEntry;
import dev.ifair.luahud.gui.components.ProfileListWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.ElementListWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class HudPackSettingsScreen extends Screen {
    private static final int GAP = 8;

    private final Screen parent;
    private final String profile;
    private final List<HudPack.Setting> settings;
    private final Map<String, String> draft = new HashMap<>();
    private SettingEntry keybindEntry;
    private Text error;

    public HudPackSettingsScreen(Screen parent, String profile) {
        super(Text.translatable("gui.luahud.settings.title", ConfigManager.profileDisplayName(profile)));
        this.parent = parent;
        this.profile = profile;
        settings = readSettings();
        JsonObject overrides = ConfigManager.getHudPackSettings(profile);
        settings.forEach(setting -> draft.put(setting.key(), setting.value(overrides).getAsString()));
    }

    private List<HudPack.Setting> readSettings() {
        try {
            return new HudPack(ConfigManager.getProfilePath(profile)).settings();
        } catch (IOException exception) {
            ErrorManager.reportProfile(profile, "settings", exception);
            error = Text.translatable("gui.luahud.settings.load_failed");
            return List.of();
        }
    }

    @Override
    protected void init() {
        keybindEntry = null;
        addDrawableChild(new SettingsList());
        int buttonWidth = ButtonWidget.DEFAULT_WIDTH;
        int y = height - FooterWidget.MARGIN - FooterWidget.BUTTON_HEIGHT;
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> {
            if (settings.isEmpty()) close();
            else save();
        }).dimensions((width - buttonWidth) / 2, y, buttonWidth, FooterWidget.BUTTON_HEIGHT).build());
    }

    @Override
    //? if <1.21.9 {
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
    //?} else {
    /*public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        int button = click.button();
    *///?}
        if (keybindEntry != null) {
            setSelectedKeybind(InputUtil.Type.MOUSE.createFromCode(button));
            return true;
        }
        //? if <1.21.9 {
        return super.mouseClicked(mouseX, mouseY, button);
        //?} else {
        /*return super.mouseClicked(click, doubled);
        *///?}
    }

    @Override
    //? if <1.21.9 {
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
    //?} else {
    /*public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        int keyCode = input.key();
    *///?}
        if (keybindEntry != null) {
            setSelectedKeybind(keyCode == GLFW.GLFW_KEY_ESCAPE
                    ? InputUtil.UNKNOWN_KEY
                    //? if <1.21.9 {
                    : InputUtil.fromKeyCode(keyCode, scanCode));
                    //?} else {
                    /*: InputUtil.fromKeyCode(input));
                    *///?}
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && getFocused() instanceof SettingsList list && list.getFocused() instanceof SettingEntry entry
                && entry.finishEditing(keyCode == GLFW.GLFW_KEY_ESCAPE)) {
            return true;
        }
        //? if <1.21.9 {
        return super.keyPressed(keyCode, scanCode, modifiers);
        //?} else {
        /*return super.keyPressed(input);
        *///?}
    }

    private void setSelectedKeybind(InputUtil.Key key) {
        keybindEntry.setKeybind(key);
        keybindEntry = null;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        String heading = textRenderer.trimToWidth(title.getString(), width - GAP * 2);
        context.drawCenteredTextWithShadow(textRenderer, heading, width / 2, LuaHUDScreen.TITLE_Y, 0xFFFFFFFF);
        if (settings.isEmpty() && error == null) {
            context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.luahud.settings.empty"),
                    width / 2, ProfileListWidget.TOP_MARGIN + 6, 0xFFFFFFFF);
        }
        if (error != null) {
            String message = textRenderer.trimToWidth(error.getString(), width - GAP * 2);
            context.drawCenteredTextWithShadow(textRenderer, message, width / 2, LuaHUDScreen.TITLE_Y + textRenderer.fontHeight + 2, 0xFFFFAAAA);
        }
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    private void save() {
        error = null;
        JsonObject overrides = new JsonObject();
        for (HudPack.Setting setting : settings) {
            String input = draft.get(setting.key());
            JsonPrimitive value = switch (setting.type()) {
                case BOOLEAN -> new JsonPrimitive(Boolean.parseBoolean(input));
                case STRING, KEYBIND -> new JsonPrimitive(input);
                case NUMBER -> number(input);
            };
            if (value == null) {
                error = Text.translatable("gui.luahud.settings.invalid_number", setting.label());
                return;
            }
            if (!value.equals(setting.defaultValue())) overrides.add(setting.key(), value);
        }

        if (!settings.equals(readSettings())) {
            if (error == null) error = Text.translatable("gui.luahud.settings.changed");
            return;
        }
        if (ConfigManager.saveHudPackSettings(profile, overrides)) close();
        else error = Text.translatable("gui.luahud.settings.save_failed");
    }

    private static JsonPrimitive number(String input) {
        try {
            JsonPrimitive value = new JsonPrimitive(new BigDecimal(input.strip()));
            return HudPack.SettingType.NUMBER.accepts(value) ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private final class SettingsList extends ElementListWidget<SettingEntry> {
        SettingsList() {
            super(MinecraftClient.getInstance(), HudPackSettingsScreen.this.width,
                    HudPackSettingsScreen.this.height - ProfileListWidget.TOP_MARGIN - ProfileListWidget.BOTTOM_MARGIN,
                    ProfileListWidget.TOP_MARGIN, ProfileEntry.ROW_HEIGHT);
            settings.forEach(setting -> addEntry(new SettingEntry(setting)));
        }

        @Override
        public int getRowWidth() {
            return Math.min(ProfileListWidget.MAX_ROW_WIDTH, getWidth() - 32);
        }

        @Override
        protected int getScrollbarX() {
            return getRight() - 8;
        }
    }

    private final class SettingEntry extends ElementListWidget.Entry<SettingEntry> {
        private final HudPack.Setting setting;
        private final Text label;
        private final ClickableWidget editor;
        private String textBeforeFocus;

        SettingEntry(HudPack.Setting setting) {
            this.setting = setting;
            label = Text.literal(setting.label());
            String input = draft.get(setting.key());
            if (setting.type() == HudPack.SettingType.BOOLEAN) {
                editor = CyclingButtonWidget.onOffBuilder(Boolean.parseBoolean(input)).omitKeyText()
                        .build(label, (button, value) -> update(value.toString()));
            } else if (setting.type() == HudPack.SettingType.KEYBIND) {
                Text keyName = InputUtil.fromTranslationKey(input).getLocalizedText();
                editor = ButtonWidget.builder(keyName, button -> {
                    keybindEntry = this;
                    button.setMessage(Text.literal(">")
                            .append(button.getMessage().copy().formatted(Formatting.WHITE, Formatting.UNDERLINE))
                            .append("<")
                            .formatted(Formatting.YELLOW));
                }).build();
            } else {
                TextFieldWidget field = new TextFieldWidget(textRenderer, 0, 0, label) {
                    @Override
                    public void setFocused(boolean focused) {
                        if (focused && !isFocused()) textBeforeFocus = getText();
                        super.setFocused(focused);
                    }
                };
                field.setMaxLength(Integer.MAX_VALUE);
                field.setText(input);
                field.setCursorToStart(false);
                field.setChangedListener(value -> {
                    update(value);
                    updateNumberColor(setting, field, value);
                });
                updateNumberColor(setting, field, input);
                editor = field;
            }
        }

        private void setKeybind(InputUtil.Key key) {
            update(key.getTranslationKey());
            editor.setMessage(key.getLocalizedText());
        }

        private boolean finishEditing(boolean cancel) {
            if (!(getFocused() instanceof TextFieldWidget field) || !field.isFocused()) return false;
            if (cancel) field.setText(textBeforeFocus);
            setFocused(null);
            return true;
        }

        private void update(String value) {
            draft.put(setting.key(), value);
            error = null;
        }

        private void updateNumberColor(HudPack.Setting setting, TextFieldWidget field, String value) {
            if (setting.type() == HudPack.SettingType.NUMBER) {
                field.setEditableColor(number(value) == null ? 0xFFFFAAAA : 0xFFE0E0E0);
            }
        }

        @Override
        //? if <1.21.9 {
        public void render(DrawContext context, int index, int y, int x, int entryWidth, int entryHeight,
                           int mouseX, int mouseY, boolean hovered, float delta) {
        //?} else {
        /*public void render(DrawContext context, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = getContentX();
            int y = getContentY();
            int entryWidth = getContentWidth();
        *///?}
            int editorWidth = entryWidth / 2;
            editor.setDimensionsAndPosition(editorWidth, ProfileEntry.BUTTON_SIZE, x + entryWidth - editorWidth, y);
            String visibleLabel = textRenderer.trimToWidth(label.getString(), entryWidth - editorWidth - GAP);
            int textY = y + (ProfileEntry.BUTTON_SIZE - textRenderer.fontHeight) / 2 + ProfileEntry.LABEL_Y_OFFSET;
            context.drawTextWithShadow(textRenderer, visibleLabel, x, textY, 0xFFFFFFFF);
            editor.render(context, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends Element> children() {
            return List.of(editor);
        }

        @Override
        public List<? extends Selectable> selectableChildren() {
            return List.of(editor);
        }
    }
}
