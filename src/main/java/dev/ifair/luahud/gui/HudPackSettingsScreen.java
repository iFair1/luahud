package dev.ifair.luahud.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.compat.GuiCompat;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.core.HudPack;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.gui.components.FooterWidget;
import dev.ifair.luahud.gui.components.ProfileEntry;
import dev.ifair.luahud.gui.components.ProfileListWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.tab.GridScreenTab;
import net.minecraft.client.gui.tab.Tab;
import net.minecraft.client.gui.tab.TabManager;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.ElementListWidget;
import net.minecraft.client.gui.widget.TabNavigationWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

public final class HudPackSettingsScreen extends Screen {
    private static final int GAP = 8;
    private static final int RESET_GAP = 4;
    private static final int ROW_HEIGHT = ButtonWidget.DEFAULT_HEIGHT + 4;
    private static final int MIN_CATEGORY_TAB_WIDTH = 48;

    private final Screen parent;
    private final String profile;
    private List<HudPack.SettingsCategory> categories = List.of(new HudPack.SettingsCategory(null, List.of()));
    private List<HudPack.Setting> settings = List.of();
    private int categoryIndex;
    private JsonObject savedOverrides = new JsonObject();
    private Map<String, String> draft = new HashMap<>();
    private long profileFilesRevision;
    private boolean manifestReadFailed;
    private SettingsList settingsList;
    private TabNavigationWidget categoryTabs;
    private CyclingButtonWidget<Integer> categoryPicker;
    private SettingEntry keybindEntry;
    private Text error;

    public HudPackSettingsScreen(Screen parent, String profile) {
        super(Text.translatable("gui.luahud.settings.title", ConfigManager.profileDisplayName(profile)));
        this.parent = parent;
        this.profile = profile;
        refreshSettings();
    }

    private boolean refreshSettings() {
        profileFilesRevision = ConfigManager.getProfileFilesRevision();
        HudPack pack;
        try {
            pack = new HudPack(ConfigManager.getProfilePath(profile));
        } catch (IOException exception) {
            ErrorManager.reportProfile(profile, "settings", exception);
            manifestReadFailed = true;
            return false;
        }

        manifestReadFailed = false;
        JsonObject currentOverrides = ConfigManager.getHudPackSettings(profile);
        if (!categories.equals(pack.settingsCategories()) || !savedOverrides.equals(currentOverrides)) {
            List<String> previousLabels = categories.stream().map(HudPack.SettingsCategory::label).toList();
            List<String> currentLabels = pack.settingsCategories().stream().map(HudPack.SettingsCategory::label).toList();
            draft = reconcileDraft(settings, pack.settings(), savedOverrides, currentOverrides, draft);
            categoryIndex = Math.max(0, currentLabels.indexOf(previousLabels.get(categoryIndex)));
            categories = pack.settingsCategories();
            settings = pack.settings();
            savedOverrides = currentOverrides;
            error = null;
            keybindEntry = null;
            if (settingsList != null) {
                if (!previousLabels.equals(currentLabels)) clearAndInit();
                else settingsList.reloadEntries(true);
            }
        }
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (profileFilesRevision != ConfigManager.getProfileFilesRevision()) refreshSettings();
    }

    @Override
    protected void init() {
        keybindEntry = null;
        categoryTabs = null;
        categoryPicker = null;
        if (hasCategories()) addCategoryNavigation();
        settingsList = addDrawableChild(new SettingsList());
        int buttonWidth = ButtonWidget.DEFAULT_WIDTH;
        int y = height - FooterWidget.MARGIN - FooterWidget.BUTTON_HEIGHT;
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> save())
                .dimensions((width - buttonWidth) / 2, y, buttonWidth, FooterWidget.BUTTON_HEIGHT).build());
    }

    private boolean hasCategories() {
        return categories.size() > 1 || categories.getFirst().label() != null;
    }

    private int listTop() {
        if (categoryTabs != null) return categoryTabs.getNavigationFocus().getBottom();
        if (categoryPicker != null) return categoryPicker.getBottom() + 2;
        return ProfileListWidget.TOP_MARGIN;
    }

    private Text categoryTitle(int index) {
        String label = categories.get(index).label();
        return label == null ? Text.translatable("gui.luahud.settings.category.general") : Text.literal(label);
    }

    private void addCategoryNavigation() {
        if (categories.size() > Math.max(1, (Math.min(width, 400) - 28) / MIN_CATEGORY_TAB_WIDTH)) {
            List<Integer> indices = IntStream.range(0, categories.size()).boxed().toList();
            int pickerWidth = Math.min(ButtonWidget.DEFAULT_WIDTH, width - 2 * GAP);
            //? if <1.21.11 {
            var builder = CyclingButtonWidget.<Integer>builder(this::categoryTitle).values(indices).initially(categoryIndex);
            //?} else {
            /*var builder = CyclingButtonWidget.<Integer>builder(this::categoryTitle, categoryIndex).values(indices);
            *///?}
            categoryPicker = addDrawableChild(builder.omitKeyText().build((width - pickerWidth) / 2, 2, pickerWidth,
                    ButtonWidget.DEFAULT_HEIGHT, Text.translatable("gui.luahud.settings.category"),
                    (button, index) -> showCategory(index)));
            return;
        }

        TabManager manager = new TabManager(this::addDrawableChild, this::remove);
        Tab[] tabs = IntStream.range(0, categories.size()).mapToObj(CategoryTab::new).toArray(Tab[]::new);
        categoryTabs = addDrawableChild(TabNavigationWidget.builder(manager, width).tabs(tabs).build());
        categoryTabs.init();
        int top = listTop();
        manager.setTabArea(new ScreenRect(0, top, width, Math.max(0, height - ProfileListWidget.BOTTOM_MARGIN - top)));
        categoryTabs.selectTab(categoryIndex, false);
    }

    private void showCategory(int index) {
        if (categoryIndex == index) return;
        categoryIndex = index;
        settingsList.reloadEntries(false);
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
        if (categoryTabs != null && categoryTabs.trySwitchTabsWithKey(keyCode)) return true;
        //?} else {
        /*if (categoryTabs != null && getFocused() != categoryTabs && categoryTabs.keyPressed(input)) return true;
        *///?}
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
    protected void renderDarkening(DrawContext context) {
        if (categoryTabs == null) {
            super.renderDarkening(context);
            return;
        }
        int top = listTop();
        GuiCompat.drawTexture(context, CreateWorldScreen.TAB_HEADER_BACKGROUND_TEXTURE, 0, 0,
                0, 0, width, top, 16, 16);
        renderDarkening(context, 0, top, width, height - top);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        boolean categorized = hasCategories();
        Text status = manifestReadFailed ? Text.translatable("gui.luahud.settings.load_failed") : error;
        int statusSpace = categorized && status != null ? textRenderer.fontHeight + 4 : 0;
        settingsList.updateHeight(height - listTop() - ProfileListWidget.BOTTOM_MARGIN - statusSpace);
        super.render(context, mouseX, mouseY, delta);
        if (!categorized) {
            String heading = textRenderer.trimToWidth(title.getString(), width - GAP * 2);
            context.drawCenteredTextWithShadow(textRenderer, heading, width / 2, LuaHUDScreen.TITLE_Y, 0xFFFFFFFF);
        }
        if (categories.get(categoryIndex).entries().isEmpty() && status == null) {
            Text empty = Text.translatable(categorized ? "gui.luahud.settings.category.empty" : "gui.luahud.settings.empty");
            context.drawCenteredTextWithShadow(textRenderer, empty, width / 2, listTop() + 6, 0xFFFFFFFF);
        }
        if (status != null) {
            String message = textRenderer.trimToWidth(status.getString(), width - GAP * 2);
            int statusY = categorized ? settingsList.getBottom() + 2 : LuaHUDScreen.TITLE_Y + textRenderer.fontHeight + 2;
            context.drawCenteredTextWithShadow(textRenderer, message, width / 2, statusY, 0xFFFFAAAA);
        }
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    private void save() {
        error = null;
        // The file watcher may still be waiting for the editor to finish saving.
        if (!refreshSettings()) return;
        if (settings.isEmpty() && savedOverrides.isEmpty()) {
            close();
            return;
        }

        JsonObject overrides = new JsonObject();
        for (HudPack.Setting setting : settings) {
            JsonPrimitive value = parseValue(setting.type(), draft.get(setting.key()));
            if (setting.type() == HudPack.SettingType.COLOR && !setting.accepts(value)) {
                showSettingError(setting, Text.translatable("gui.luahud.settings.invalid_color", setting.label()));
                return;
            }
            if (value == null) {
                showSettingError(setting, Text.translatable("gui.luahud.settings.invalid_number", setting.label()));
                return;
            }
            if (setting.type().isNumeric() && !setting.accepts(value)) {
                showSettingError(setting, rangeError(setting));
                return;
            }
            if (!matchesDefault(setting, value)) overrides.add(setting.key(), value);
        }

        if (ConfigManager.saveHudPackSettings(profile, overrides)) close();
        else error = Text.translatable("gui.luahud.settings.save_failed");
    }

    private void showSettingError(HudPack.Setting setting, Text message) {
        for (int index = 0; index < categories.size(); index++) {
            if (!categories.get(index).entries().contains(setting)) continue;
            if (categoryTabs != null) categoryTabs.selectTab(index, false);
            else if (categoryPicker != null) {
                categoryPicker.setValue(index);
                showCategory(index);
            }
            break;
        }
        error = message;
    }

    static Map<String, String> reconcileDraft(List<HudPack.Setting> previousSettings,
                                               List<HudPack.Setting> currentSettings,
                                               JsonObject previousOverrides, JsonObject currentOverrides,
                                               Map<String, String> previousDraft) {
        Map<String, HudPack.Setting> previousByKey = new HashMap<>();
        previousSettings.forEach(setting -> previousByKey.put(setting.key(), setting));
        Map<String, String> updatedDraft = new HashMap<>();
        for (HudPack.Setting setting : currentSettings) {
            String input = previousDraft.get(setting.key());
            HudPack.Setting previous = previousByKey.get(setting.key());
            if (input != null && previous != null && previous.type() == setting.type()
                    && !input.equals(previous.value(previousOverrides).getAsString())
                    && (setting.equals(previous) || setting.accepts(parseValue(setting.type(), input)))) {
                updatedDraft.put(setting.key(), input);
            } else {
                updatedDraft.put(setting.key(), setting.value(currentOverrides).getAsString());
            }
        }
        return updatedDraft;
    }

    private static Text rangeError(HudPack.Setting setting) {
        if (setting.type() == HudPack.SettingType.SLIDER) {
            return Text.translatable("gui.luahud.settings.invalid_slider", setting.label());
        }
        if (setting.min() == null) {
            return Text.translatable("gui.luahud.settings.above_max", setting.label(), setting.max().toString());
        }
        if (setting.max() == null) {
            return Text.translatable("gui.luahud.settings.below_min", setting.label(), setting.min().toString());
        }
        return Text.translatable("gui.luahud.settings.out_of_range",
                setting.label(), setting.min().toString(), setting.max().toString());
    }

    private static JsonPrimitive parseValue(HudPack.SettingType type, String input) {
        return switch (type) {
            case BOOLEAN -> new JsonPrimitive(Boolean.parseBoolean(input));
            case STRING, KEYBIND, CHOICE, COLOR -> new JsonPrimitive(input);
            case NUMBER, SLIDER -> number(input);
        };
    }

    private static boolean matchesDefault(HudPack.Setting setting, JsonPrimitive value) {
        return setting.type() == HudPack.SettingType.COLOR
                ? value.getAsString().equalsIgnoreCase(setting.defaultValue().getAsString())
                : setting.defaultValue().equals(value);
    }

    private static JsonPrimitive number(String input) {
        try {
            JsonPrimitive value = new JsonPrimitive(new BigDecimal(input.strip()));
            return HudPack.SettingType.NUMBER.accepts(value) ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static <T> CyclingButtonWidget<T> buildSettingCycleButton(CyclingButtonWidget.Builder<T> builder,
            Text label, Tooltip tooltip, CyclingButtonWidget.UpdateCallback<T> onChange) {
        return builder.tooltip(value -> tooltip).omitKeyText().build(label, onChange);
    }

    static boolean cycleChoiceBackward(HudPack.SettingType type, ClickableWidget editor, double mouseX, double mouseY) {
        if (type != HudPack.SettingType.CHOICE || !editor.isMouseOver(mouseX, mouseY)) return false;
        // CyclingButtonWidget scrolls up to the previous value and invokes its change callback.
        return editor.mouseScrolled(mouseX, mouseY, 0, 1);
    }

    private final class SettingsList extends ElementListWidget<SettingsRow> {
        SettingsList() {
            super(MinecraftClient.getInstance(), HudPackSettingsScreen.this.width,
                    HudPackSettingsScreen.this.height - listTop() - ProfileListWidget.BOTTOM_MARGIN,
                    listTop(), ROW_HEIGHT);
            reloadEntries(false);
        }

        void updateHeight(int height) {
            if (height == getHeight()) return;
            setHeight(height);
            //? if <1.21.4 {
            setScrollAmount(getScrollAmount());
            //?} else {
            /*refreshScroll();
            *///?}
        }

        @Override
        protected void drawMenuListBackground(DrawContext context) {
            if (categoryTabs == null) super.drawMenuListBackground(context);
        }

        @Override
        protected void drawHeaderAndFooterSeparators(DrawContext context) {
            if (categoryTabs == null) {
                super.drawHeaderAndFooterSeparators(context);
                return;
            }
            // The tab bar draws the upper separator with an opening under the selected tab.
            Identifier footer = MinecraftClient.getInstance().world == null
                    ? FOOTER_SEPARATOR_TEXTURE : INWORLD_FOOTER_SEPARATOR_TEXTURE;
            //? if <1.21.2 {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            //?}
            GuiCompat.drawTexture(context, footer, getX(), getBottom(), 0, 0, getWidth(), 2, 32, 2);
            //? if <1.21.2 {
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
            //?}
        }

        private SettingsRow createRow(HudPack.SettingsEntry entry) {
            return switch (entry) {
                case HudPack.Setting setting -> new SettingEntry(setting);
                case HudPack.Section section -> new SectionEntry(section);
            };
        }

        void reloadEntries(boolean preserveScroll) {
            if (getFocused() != null) getFocused().setFocused(null);
            setFocused(null);
            setDragging(false);
            //? if <1.21.4 {
            double scroll = preserveScroll ? getScrollAmount() : 0;
            //?} else {
            /*double scroll = preserveScroll ? getScrollY() : 0;
            *///?}
            replaceEntries(categories.get(categoryIndex).entries().stream().map(this::createRow).toList());
            //? if <1.21.4 {
            setScrollAmount(scroll);
            //?} else {
            /*setScrollY(scroll);
            *///?}
        }

        @Override
        //? if <1.21.9 {
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
        //?} else {
        /*public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
            double mouseX = click.x();
            double mouseY = click.y();
            int button = click.button();
        *///?}
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && isMouseOver(mouseX, mouseY)) {
                if (getEntryAtPosition(mouseX, mouseY) instanceof SettingEntry entry
                        && cycleChoiceBackward(entry.setting.type(), entry.editor, mouseX, mouseY)) {
                    entry.editor.playDownSound(MinecraftClient.getInstance().getSoundManager());
                    return true;
                }
            }
            //? if <1.21.9 {
            return super.mouseClicked(mouseX, mouseY, button);
            //?} else {
            /*return super.mouseClicked(click, doubled);
            *///?}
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

    private final class CategoryTab extends GridScreenTab {
        private final int index;

        CategoryTab(int index) {
            super(categoryTitle(index));
            this.index = index;
        }

        @Override
        public void refreshGrid(ScreenRect tabArea) {
            showCategory(index);
        }
    }

    private abstract static class SettingsRow extends ElementListWidget.Entry<SettingsRow> {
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
            renderRow(context, x, y, entryWidth, mouseX, mouseY, delta);
        }

        abstract void renderRow(DrawContext context, int x, int y, int entryWidth, int mouseX, int mouseY, float delta);

        @Override
        public List<? extends Element> children() {
            return selectableChildren();
        }

        @Override
        public abstract List<? extends ClickableWidget> selectableChildren();
    }

    private final class SectionEntry extends SettingsRow {
        private final HudPack.Section section;

        SectionEntry(HudPack.Section section) {
            this.section = section;
        }

        @Override
        void renderRow(DrawContext context, int x, int y, int entryWidth, int mouseX, int mouseY, float delta) {
            int centerX = x + entryWidth / 2;
            int textWidth = entryWidth - GAP * 2;
            String title = textRenderer.trimToWidth(section.label(), textWidth);
            int lineHeight = textRenderer.fontHeight;
            int textY = y + (ButtonWidget.DEFAULT_HEIGHT - lineHeight) / 2 + ProfileEntry.LABEL_Y_OFFSET;
            if (section.description() != null) textY -= (lineHeight + 1) / 2;

            int lineY = textY + lineHeight / 2;
            int titleWidth = textRenderer.getWidth(title);
            int lineEnd = centerX - titleWidth / 2 - GAP;
            int lineStart = centerX - titleWidth / 2 + titleWidth + GAP;
            if (lineEnd > x) context.fill(x, lineY, lineEnd, lineY + 1, 0xFF666666);
            if (lineStart < x + entryWidth) context.fill(lineStart, lineY, x + entryWidth, lineY + 1, 0xFF666666);
            context.drawCenteredTextWithShadow(textRenderer, title, centerX, textY, 0xFFFFFFFF);

            if (section.description() != null) {
                String description = textRenderer.trimToWidth(section.description(), textWidth);
                context.drawCenteredTextWithShadow(textRenderer, description, centerX, textY + lineHeight + 1, 0xFFAAAAAA);
            }
        }

        @Override
        public List<? extends ClickableWidget> selectableChildren() {
            return List.of();
        }
    }

    private final class SettingEntry extends SettingsRow {
        private final HudPack.Setting setting;
        private final Text label;
        private final ClickableWidget editor;
        private final ButtonWidget resetButton;
        private final ColorSwatchButton colorButton;
        private final List<ClickableWidget> controls;
        private int previewColor;
        private String textBeforeFocus;

        SettingEntry(HudPack.Setting setting) {
            this.setting = setting;
            label = Text.literal(setting.label());
            String input = draft.get(setting.key());
            JsonPrimitive defaultValue = setting.defaultValue();
            Tooltip tooltip = setting.tooltip() == null ? null : Tooltip.of(Text.literal(setting.tooltip()));
            Runnable resetEditor;
            if (setting.type() == HudPack.SettingType.BOOLEAN) {
                Text yes = ScreenTexts.YES.copy().formatted(Formatting.GREEN);
                Text no = ScreenTexts.NO.copy().formatted(Formatting.RED);
                boolean enabled = Boolean.parseBoolean(input);
                //? if <1.21.11 {
                var builder = CyclingButtonWidget.onOffBuilder(yes, no).initially(enabled);
                //?} else {
                /*var builder = CyclingButtonWidget.onOffBuilder(yes, no, enabled);
                *///?}
                var button = buildSettingCycleButton(builder, label, tooltip, (widget, value) -> update(value.toString()));
                editor = button;
                resetEditor = () -> button.setValue(defaultValue.getAsBoolean());
            } else if (setting.type() == HudPack.SettingType.CHOICE) {
                //? if <1.21.11 {
                var builder = CyclingButtonWidget.builder(Text::literal).values(setting.choices()).initially(input);
                //?} else {
                /*var builder = CyclingButtonWidget.builder(Text::literal, input).values(setting.choices());
                *///?}
                var button = buildSettingCycleButton(builder, label, tooltip, (widget, value) -> update(value));
                editor = button;
                resetEditor = () -> button.setValue(defaultValue.getAsString());
            } else if (setting.type() == HudPack.SettingType.SLIDER) {
                var slider = new HudPackSlider(setting, new BigDecimal(input), this::update);
                editor = slider;
                resetEditor = () -> slider.showValue(defaultValue.getAsBigDecimal());
            } else if (setting.type() == HudPack.SettingType.KEYBIND) {
                Text keyName = InputUtil.fromTranslationKey(input).getLocalizedText();
                var button = ButtonWidget.builder(keyName, widget -> {
                    keybindEntry = this;
                    widget.setMessage(Text.literal(">")
                            .append(widget.getMessage().copy().formatted(Formatting.WHITE, Formatting.UNDERLINE))
                            .append("<")
                            .formatted(Formatting.YELLOW));
                }).build();
                editor = button;
                resetEditor = () -> button.setMessage(InputUtil.fromTranslationKey(defaultValue.getAsString()).getLocalizedText());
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
                field.setChangedListener(this::update);
                editor = field;
                resetEditor = () -> {
                    field.setText(defaultValue.getAsString());
                    field.setCursorToStart(false);
                };
            }

            if (tooltip != null && !(editor instanceof CyclingButtonWidget<?>)) editor.setTooltip(tooltip);
            var resetLabel = Text.translatable("gui.luahud.settings.reset");
            resetButton = new IconButtonWidget(0, 0, ButtonWidget.DEFAULT_HEIGHT, ButtonWidget.DEFAULT_HEIGHT,
                    GuiTextures.RESET_TO_DEFAULT, resetLabel, button -> {
                        resetEditor.run();
                        update(defaultValue.getAsString());
                    }, ignored -> resetLabel.copy());
            if (setting.type() == HudPack.SettingType.COLOR) {
                colorButton = new ColorSwatchButton(button -> openColorPicker());
                controls = List.of(colorButton, editor, resetButton);
                previewColor = Integer.parseUnsignedInt(setting.value(savedOverrides).getAsString(), 16);
                colorButton.setColor(previewColor);
            } else {
                colorButton = null;
                controls = List.of(editor, resetButton);
            }
            updateEditorState(input);
        }

        private void openColorPicker() {
            MinecraftClient.getInstance().setScreen(new HudPackColorScreen(HudPackSettingsScreen.this, label,
                    previewColor, color -> {
                        refreshSettings();
                        if (settings.stream().anyMatch(current -> current.key().equals(setting.key())
                                && current.type() == HudPack.SettingType.COLOR)) {
                            draft.put(setting.key(), HexFormat.of().withUpperCase().toHexDigits(color));
                            error = null;
                            settingsList.reloadEntries(true);
                        }
                    }));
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
            updateEditorState(value);
        }

        private void updateEditorState(String input) {
            JsonPrimitive value = parseValue(setting.type(), input);
            boolean valid = setting.accepts(value);
            resetButton.active = !valid || !matchesDefault(setting, value);
            if (setting.type() == HudPack.SettingType.NUMBER || colorButton != null) {
                ((TextFieldWidget) editor).setEditableColor(valid ? 0xFFE0E0E0 : 0xFFFFAAAA);
            }
            if (colorButton != null && valid) {
                previewColor = Integer.parseUnsignedInt(value.getAsString(), 16);
                colorButton.setColor(previewColor);
            }
        }

        @Override
        void renderRow(DrawContext context, int x, int y, int entryWidth, int mouseX, int mouseY, float delta) {
            int controlHeight = ButtonWidget.DEFAULT_HEIGHT;
            int controlsWidth = entryWidth / 2;
            int resetX = x + entryWidth - controlHeight;
            int editorX = x + entryWidth - controlsWidth;
            if (colorButton != null) {
                colorButton.setDimensionsAndPosition(controlHeight, controlHeight, editorX, y);
                editorX += controlHeight + RESET_GAP;
            }
            editor.setDimensionsAndPosition(resetX - RESET_GAP - editorX, controlHeight, editorX, y);
            resetButton.setDimensionsAndPosition(controlHeight, controlHeight, resetX, y);
            String visibleLabel = textRenderer.trimToWidth(label.getString(), entryWidth - controlsWidth - GAP);
            int textY = y + (ButtonWidget.DEFAULT_HEIGHT - textRenderer.fontHeight) / 2 + ProfileEntry.LABEL_Y_OFFSET;
            context.drawTextWithShadow(textRenderer, visibleLabel, x, textY, 0xFFFFFFFF);
            for (ClickableWidget control : controls) control.render(context, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends ClickableWidget> selectableChildren() {
            return controls;
        }
    }
}
