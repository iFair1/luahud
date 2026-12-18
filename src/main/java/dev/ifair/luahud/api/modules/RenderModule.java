package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.models.BlockModel;
import dev.ifair.luahud.api.models.ColorType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.ImageModel;
import dev.ifair.luahud.api.models.RegistryIds;
import dev.ifair.luahud.render.Anchor;
import dev.ifair.luahud.render.CanvasDrawing;
import dev.ifair.luahud.render.CanvasTransform;
import dev.ifair.luahud.render.HudPackTextures;
import dev.ifair.luahud.render.InlineAlignment;
import dev.ifair.luahud.render.InlineDirection;
import dev.ifair.luahud.render.RenderBuffer;
import dev.ifair.luahud.render.RenderElement;
import dev.ifair.luahud.render.RenderText;
import dev.ifair.luahud.render.RowAlignment;
import dev.ifair.luahud.render.RowDirection;
import dev.ifair.luahud.render.SectionLayout;
import dev.ifair.luahud.render.SectionState;
import dev.ifair.luahud.render.TextureImage;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static dev.ifair.luahud.api.models.ColorType.COLOR;

public final class RenderModule {
    private static final LuaType<String> TEXTURE_PATH = LuaType.alias("TexturePath", LuaType.string(),
            "Namespaced Minecraft resource path or path relative to the current hudpack's assets directory");
    private static final Map<Identifier, TextureImage> RESOURCE_IMAGES = new HashMap<>();
    private static final int ENTITY_CACHE_SIZE = 128;
    private static final Map<UUID, Integer> ENTITY_IDS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, Integer> eldest) {
            return size() > ENTITY_CACHE_SIZE;
        }
    };
    private static final Map<EntityType<?>, Entity> ENTITY_PREVIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<EntityType<?>, Entity> eldest) {
            return size() > ENTITY_CACHE_SIZE;
        }
    };
    private static SectionState currentState = SectionState.defaults();
    private static HudPackTextures packTextures;
    private record InvocationState(SectionState section, HudPackTextures packTextures) {}
    private static final Deque<InvocationState> INVOCATION_STATES = new ArrayDeque<>();
    private static ClientWorld entityCacheWorld;

    private RenderModule() {}

    public static void resetSection() {
        currentState = SectionState.defaults();
        RenderBuffer.selectDefault(currentState.layout());
    }

    public static void beginInvocation(Object owner) {
        beginInvocation(owner, null);
    }

    public static void beginInvocation(Object owner, HudPackTextures textures) {
        INVOCATION_STATES.push(new InvocationState(currentState, packTextures));
        packTextures = textures;
        RenderBuffer.beginInvocation(owner);
        resetSection();
    }

    public static void endInvocation() {
        RenderBuffer.endInvocation();
        InvocationState previous = INVOCATION_STATES.pop();
        currentState = previous.section();
        packTextures = previous.packTextures();
    }

    static SectionState currentSectionState() { return currentState; }

    public static LuaType<TextureImage> register(ApiRegistry registry, CoreModels models) {
        return register(registry, models, () -> MinecraftClient.getInstance().getResourceManager());
    }

    static LuaType<TextureImage> register(ApiRegistry registry, CoreModels models, Supplier<ResourceFactory> resources) {
        var api = registry.registrar("luahud");
        var placementOptions = sectionPlacementOptions();
        var sectionOptions = sectionOptions(placementOptions);
        var drawOptions = drawOptions();
        var textOptions = textOptions("TextOptions", drawOptions);
        var iconOptions = LuaType.inputTable("IconOptions", drawOptions, fields -> fields
                .optional("newLine", LuaType.bool(), "Advance to the next line after drawing; defaults to false"));
        var textureOptions = LuaType.inputTable("TextureOptions", iconOptions, RenderModule::blendOption);
        var stackOptions = stackOptions("StackOptions", iconOptions);
        var blockOptions = blockOptions("BlockOptions", iconOptions);
        var entityOptions = entityOptions("EntityOptions", iconOptions);

        FunctionBuilder<Void> section = api.root().function(
                "section", LuaType.nil(), "Start an independent drawing section with fresh options.");
        LuaParameter<LuaTableValue> sectionArg = section.optionalParameter("options", sectionOptions, "Section options");
        section.call(arguments -> {
            applySection(arguments.get(sectionArg));
            return null;
        });

        FunctionBuilder<Void> newline = api.root().function(
                "newline", LuaType.nil(), "End the current row, optionally repeating the line break.");
        LuaParameter<Integer> newlineCount = newline.optionalParameter(
                "count", LuaType.integer(), "Number of line breaks; defaults to 1");
        newline.call(arguments -> {
            Integer count = arguments.get(newlineCount);
            RenderBuffer.newLine(count == null ? 1 : count);
            return null;
        });

        registerDraw(api, "draw", false, textOptions, models.text().type());
        registerDraw(api, "drawln", true, textOptions, models.text().type());

        var stackType = models.itemStack().inputType();
        LuaType<Object> itemType = LuaType.union(RegistryIds.ITEM, stackType);
        LuaType<Object> blockType = LuaType.union(RegistryIds.BLOCK, models.block().inputType());
        LuaType<Object> entityType = LuaType.union(RegistryIds.ENTITY_TYPE, LuaType.string(), models.entity().inputType());

        FunctionBuilder<Void> drawStack = api.root().function("drawStack", LuaType.nil(), "Draw an item stack.");
        LuaParameter<ItemStack> stackArg = drawStack.parameter("stack", stackType, "Item stack");
        LuaParameter<LuaTableValue> stackOpts = drawStack.optionalParameter("options", stackOptions, "Rendering options");
        drawStack.call(arguments -> {
            drawStack(arguments.get(stackArg), arguments.get(stackOpts), null, 0, 0);
            return null;
        });

        FunctionBuilder<Void> drawItem = api.root().function(
                "drawItem", LuaType.nil(), "Draw an item by namespaced ID or ItemStack model.");
        LuaParameter<Object> itemId = drawItem.parameter(
                "id", itemType, "Namespaced item ID or ItemStack model");
        LuaParameter<LuaTableValue> itemOpts = drawItem.optionalParameter("options", iconOptions, "Rendering options");
        drawItem.call(arguments -> {
            drawItem(arguments.get(itemId), arguments.get(itemOpts), null, 0, 0);
            return null;
        });

        FunctionBuilder<Void> drawBlock = api.root().function(
                "drawBlock", LuaType.nil(), "Draw a full-bright block model by namespaced ID or Block model, preserving its block state.");
        LuaParameter<Object> blockId = drawBlock.parameter(
                "block", blockType, "Namespaced block ID or Block model");
        LuaParameter<LuaTableValue> blockOpts = drawBlock.optionalParameter("options", blockOptions, "Rendering options");
        drawBlock.call(arguments -> {
            drawBlock(arguments.get(blockId), arguments.get(blockOpts), null, 0, 0);
            return null;
        });

        FunctionBuilder<Void> drawEntity = api.root().function(
                "drawEntity", LuaType.nil(), "Draw a default entity model by type ID without spawning it, or draw a loaded entity by UUID.");
        LuaParameter<Object> entityArg = drawEntity.parameter(
                "entity", entityType,
                "Entity type ID, UUID, or a table with a string uuid field (including lh.player)");
        LuaParameter<LuaTableValue> entityOpts = drawEntity.optionalParameter("options", entityOptions, "Rendering options");
        drawEntity.call(arguments -> {
            drawEntity(arguments.get(entityArg), arguments.get(entityOpts), null, 0, 0);
            return null;
        });

        var image = ImageModel.register(api);
        FunctionBuilder<TextureImage> loadTexture = api.root().function("loadTexture", image.type(),
                "Load a PNG from Minecraft resources or the current hudpack as an Image.");
        LuaParameter<String> texturePath = loadTexture.parameter("path", TEXTURE_PATH, "Texture to load");
        loadTexture.call(arguments -> loadTexture(arguments.get(texturePath), resources));

        LuaType<Object> imageType = LuaType.union(TEXTURE_PATH, image.type());
        FunctionBuilder<Void> drawTexture = api.root().function("drawTexture", LuaType.nil(), "Draw a texture or a loaded Image.");
        LuaParameter<Object> textureArg = drawTexture.parameter("texture", imageType,
                "Texture path or Image");
        LuaParameter<LuaTableValue> textureOpts = drawTexture.optionalParameter("options", textureOptions, "Rendering options");
        drawTexture.call(arguments -> {
            drawTexture(arguments.get(textureArg), arguments.get(textureOpts), resources, null, 0, 0);
            return null;
        });
        var canvasDraw = LuaType.inputTable("CanvasDrawOptions", fields -> {
            opacityOption(fields);
            transformOptions(fields);
        });
        var canvasContent = LuaType.inputTable("CanvasContentOptions", canvasDraw, RenderModule::backgroundOption);
        var canvas = api.model("Canvas", Canvas.class);
        registerCanvasDraw(canvas, "text", "Draw text.", "text", LuaType.union(models.text().type(), LuaType.any()),
                textOptions("CanvasTextOptions", canvasContent), (c, x, y, text, options) ->
                        drawText(RenderText.of(text), options, false, c, x, y));
        registerCanvasDraw(canvas, "stack", "Draw an item stack.", "stack", stackType,
                stackOptions("CanvasStackOptions", canvasContent),
                (c, x, y, stack, options) -> drawStack(stack, options, c, x, y));
        registerCanvasDraw(canvas, "item", "Draw an item.", "id", itemType, canvasContent,
                (c, x, y, item, options) -> drawItem(item, options, c, x, y));
        registerCanvasDraw(canvas, "block", "Draw a block model.", "block", blockType,
                blockOptions("CanvasBlockOptions", canvasContent),
                (c, x, y, block, options) -> drawBlock(block, options, c, x, y));
        registerCanvasDraw(canvas, "entity", "Draw an entity model.", "entity", entityType,
                entityOptions("CanvasEntityOptions", canvasContent),
                (c, x, y, entity, options) -> drawEntity(entity, options, c, x, y));
        registerCanvasDraw(canvas, "image", "Draw a texture or loaded Image.", "image", imageType,
                canvasImageOptions(canvasDraw),
                (c, x, y, source, options) -> drawTexture(source, options, resources, c, x, y));
        CanvasModule.register(api, canvas, models.text().type());
        var canvasOptions = LuaType.inputTable("CanvasOptions", placementOptions, fields -> fields
                .field("width", LuaType.number(), "Positive local width")
                .field("height", LuaType.number(), "Positive local height")
                .optional("inline", LuaType.bool(), "Insert into the current section; defaults to false")
                .optional("clip", LuaType.bool(), "Clip to the canvas bounds; defaults to true"));
        registry.addCanvasFunction(canvasOptions, canvas.type());
        return image.type();
    }

    public static void clearTextureCache() {
        RESOURCE_IMAGES.clear();
        CanvasModule.clearImageSizes();
    }

    private static LuaType<LuaTableValue> canvasImageOptions(LuaType<LuaTableValue> canvasDraw) {
        var region = LuaType.inputTable("TextureRegion", fields -> fields
                .field("x", LuaType.integer(), "Source X in pixels")
                .field("y", LuaType.integer(), "Source Y in pixels")
                .field("width", LuaType.integer(), "Source width in pixels")
                .field("height", LuaType.integer(), "Source height in pixels"));
        var slice = LuaType.inputTable("NineSlice", fields -> fields
                .field("left", LuaType.integer(), "Left source border in pixels")
                .field("right", LuaType.integer(), "Right source border in pixels")
                .field("top", LuaType.integer(), "Top source border in pixels")
                .field("bottom", LuaType.integer(), "Bottom source border in pixels"));
        return LuaType.inputTable("CanvasImageOptions", canvasDraw, fields -> blendOption(fields)
                .optional("width", LuaType.number(), "Canvas target width; defaults to source region width")
                .optional("height", LuaType.number(), "Canvas target height; defaults to source region height")
                .optional("region", region, "Source rectangle relative to the supplied image")
                .optional("nineSlice", slice, "Nine-slice borders; incompatible with region"));
    }

    public static final class Canvas implements AutoCloseable {
        private final InvocationState invocation = INVOCATION_STATES.peek();
        private final SectionState style;
        private final boolean inline;
        private final String id;
        private final Double duration;
        private CanvasDrawing drawing;

        private Canvas(LuaTableValue options) {
            float width = CanvasModule.length(options, "width", 0);
            float height = CanvasModule.length(options, "height", 0);
            if (width == 0 || height == 0) throw new IllegalArgumentException("Canvas dimensions must be greater than zero");
            inline = options.bool("inline", false);
            if (inline) {
                for (String key : List.of("anchor", "offsetX", "offsetY", "id", "duration", "visible")) {
                    if (options.contains(key)) throw new IllegalArgumentException(key + " is not supported by inline canvases");
                }
            }
            id = options.string("id", null);
            duration = options.contains("duration") ? options.number("duration", 0) : null;
            RenderBuffer.validateOptions(id, duration);
            SectionState settings = sectionState(options);
            style = new SectionState(settings.layout(), settings.textShadow(), settings.textColor(), 0, 1, 1, settings.opacity());
            drawing = new CanvasDrawing(width, height, inline ? style.layout().scale() : 1,
                    options.bool("clip", true), options.bool("visible", true));
        }

        CanvasDrawing drawing() {
            if (drawing == null || INVOCATION_STATES.peek() != invocation) {
                throw new IllegalStateException("Canvas methods are only available during its drawing callback");
            }
            return drawing;
        }

        public void publish() {
            CanvasDrawing completed = drawing();
            completed.setOpacity(style.opacity() * (inline ? currentState.opacity() : 1));
            RenderBuffer.addCanvas(style.layout(), completed, inline, id, duration);
        }

        @Override public void close() { drawing = null; }
    }

    public static Canvas createCanvas(LuaTableValue options) { return new Canvas(options); }

    @FunctionalInterface
    private interface CanvasDraw<T> {
        void draw(Canvas canvas, float x, float y, T value, LuaTableValue options);
    }

    private static <T> void registerCanvasDraw(ModelBuilder<Canvas> canvas, String name, String description,
                                                String valueName, LuaType<T> type, LuaType<LuaTableValue> options,
                                                CanvasDraw<T> action) {
        var method = canvas.method(name, LuaType.nil(), description);
        var x = method.parameter("x", LuaType.number(), "Local X");
        var y = method.parameter("y", LuaType.number(), "Local Y");
        var value = method.parameter(valueName, type, "Value to draw");
        var opts = method.optionalParameter("options", options, "Rendering options");
        method.call((self, args) -> {
            action.draw(self, CanvasModule.coordinate(args.get(x), "x"), CanvasModule.coordinate(args.get(y), "y"),
                    args.get(value), args.get(opts));
            return null;
        });
    }

    private record Draw(CanvasDrawing canvas, SectionState style, CanvasTransform transform, float opacity) {
        float textScale(LuaTableValue options) { return canvas == null ? scale(options, "scale", 1) * style.textScale() : 1; }
        float iconScale(LuaTableValue options) { return canvas == null ? scale(options, "scale", 1) * style.iconScale() : 1; }
        int background(LuaTableValue options) { return resolveColor(options, "backgroundColor", style.backgroundColor()); }

        void add(RenderElement element, boolean newLine) {
            if (canvas == null) RenderBuffer.add(element, transform, newLine);
            else canvas.addContent(element, transform);
        }
    }

    private static Draw prepareDraw(LuaTableValue options, Canvas canvas, float x, float y) {
        if (canvas != null) {
            return new Draw(canvas.drawing(), canvas.style, transform(options, x, y, CanvasModule.number(options, "scale", 1)),
                    opacity(options));
        }
        return new Draw(null, currentState, transform(options, offset(options, "offsetX"), offset(options, "offsetY"), 1),
                currentState.opacity() * opacity(options));
    }

    private static CanvasTransform transform(LuaTableValue options, float x, float y, float scale) {
        return new CanvasTransform(x, y, scale, CanvasModule.number(options, "rotation", 0),
                CanvasModule.number(options, "originX", 0), CanvasModule.number(options, "originY", 0));
    }

    private static void registerDraw(LuaApiRegistrar api, String name, boolean newline,
                                     LuaType<LuaTableValue> optionsType, LuaType<Text> textType) {
        FunctionBuilder<Void> draw = api.root().function(name, LuaType.nil(),
                newline ? "Draw text and advance to the next line." : "Draw text.");
        LuaParameter<Object> text = draw.parameter("text", LuaType.union(textType, LuaType.any()),
                "Text with formatting, or any value converted to a string");
        LuaParameter<LuaTableValue> options = draw.optionalParameter("options", optionsType, "Text options");
        draw.call(arguments -> {
            drawText(RenderText.of(arguments.get(text)), arguments.get(options), newline, null, 0, 0);
            return null;
        });
    }

    private static LuaType<LuaTableValue> drawOptions() {
        return LuaType.inputTable("DrawOptions", fields -> {
            opacityOption(fields);
            backgroundOption(fields);
            fields.optional("offsetX", LuaType.number(), "Horizontal offset from the row position; defaults to 0")
                    .optional("offsetY", LuaType.number(), "Vertical offset from the row position; defaults to 0");
            transformOptions(fields);
        });
    }

    private static void opacityOption(LuaType.InputTableBuilder fields) {
        fields.optional("opacity", LuaType.number(), "Opacity from 0 to 1; multiplies parent opacity and color alpha; defaults to 1");
    }

    private static void backgroundOption(LuaType.InputTableBuilder fields) {
        fields.optional("backgroundColor", COLOR, "Background color");
    }

    private static void transformOptions(LuaType.InputTableBuilder fields) {
        fields.optional("rotation", LuaType.number(), "Clockwise 2D rotation in degrees; defaults to 0")
                .optional("originX", LuaType.number(), "Rotation pivot X from the element's unscaled top-left; defaults to 0")
                .optional("originY", LuaType.number(), "Rotation pivot Y from the element's unscaled top-left; defaults to 0")
                .optional("scale", LuaType.number(), "Element scale; defaults to 1");
    }

    private static LuaType.InputTableBuilder blendOption(LuaType.InputTableBuilder fields) {
        return fields.optional("blend", LuaType.union(LuaType.literal("normal"), LuaType.literal("invert")),
                "Texture blending mode; invert uses Minecraft crosshair blending (default: normal)");
    }

    private static LuaType<LuaTableValue> textOptions(String name, LuaType<LuaTableValue> parent) {
        return LuaType.inputTable(name, parent, fields -> fields
                .optional("color", COLOR, "Default color for text without a component color; defaults to the section or canvas setting")
                .optional("shadow", LuaType.bool(), "Draw text shadow; defaults to the section or canvas setting"));
    }

    private static LuaType<LuaTableValue> stackOptions(String name, LuaType<LuaTableValue> parent) {
        return LuaType.inputTable(name, parent, fields -> fields
                .optional("showDurabilityBar", LuaType.bool(), "Show durability bar")
                .optional("showCount", LuaType.bool(), "Show stack count")
                .optional("showGlint", LuaType.bool(), "Show enchantment glint")
                .optional("drawAir", LuaType.bool(), "Reserve one item width for an empty stack"));
    }

    private static LuaType<LuaTableValue> blockOptions(String name, LuaType<LuaTableValue> parent) {
        return LuaType.inputTable(name, parent, fields -> fields
                .optional("yaw", LuaType.number(), "Horizontal viewing angle in degrees; defaults to 45")
                .optional("pitch", LuaType.number(), "Vertical viewing angle in degrees; defaults to -30")
                .optional("roll", LuaType.number(), "Clockwise rotation around the viewing axis in degrees; defaults to 0")
                .optional("drawAir", LuaType.bool(), "Reserve one block width for air")
                .optional("showBreakOverlay", LuaType.bool(), "Show the local player's breaking cracks on a placed Block; defaults to false"));
    }

    private static LuaType<LuaTableValue> entityOptions(String name, LuaType<LuaTableValue> parent) {
        return LuaType.inputTable(name, parent, fields -> fields
                .optional("yaw", LuaType.number(), "Horizontal viewing angle offset in degrees")
                .optional("pitch", LuaType.number(), "Vertical viewing angle offset in degrees")
                .optional("fullBright", LuaType.bool(), "Use maximum lighting; defaults to true")
                .optional("useEntityRotation", LuaType.bool(), "Use the entity's current rotation as the base for yaw and pitch offsets"));
    }

    private static LuaType<LuaTableValue> sectionPlacementOptions() {
        return LuaType.inputTable("SectionPlacementOptions", fields -> fields
                .optional("opacity", LuaType.number(), "Opacity from 0 to 1; multiplies section opacity and color alpha; defaults to 1")
                .optional("offsetX", LuaType.integer(),
                        "Horizontal inset from the left or right edge, or signed shift from the horizontal center")
                .optional("offsetY", LuaType.integer(),
                        "Vertical inset from the top or bottom edge, or signed shift from the vertical center")
                .optional("id", LuaType.string(), "Shared section ID; replaces any existing section with this ID")
                .optional("visible", LuaType.bool(), "Whether this section is drawn; defaults to true")
                .optional("duration", LuaType.number(), "Positive lifetime in seconds; omitted sections last until this callback runs again")
                .optional("anchor", LuaType.union(
                        LuaType.literal("topLeft"), LuaType.literal("topCenter"), LuaType.literal("topRight"),
                        LuaType.literal("centerLeft"), LuaType.literal("center"), LuaType.literal("centerRight"),
                        LuaType.literal("bottomLeft"), LuaType.literal("bottomCenter"), LuaType.literal("bottomRight")),
                        "Screen anchor")
                .optional("textColor", COLOR, "Default color for text without a component color")
                .optional("textShadow", LuaType.bool(), "Draw text shadow by default; defaults to true")
                .optional("scale", LuaType.number(), "Scale applied to the entire section"));
    }

    private static LuaType<LuaTableValue> sectionOptions(LuaType<LuaTableValue> placementOptions) {
        return LuaType.inputTable("SectionOptions", placementOptions, fields -> fields
                .optional("backgroundColor", COLOR, "Background color")
                .optional("rotation", LuaType.number(), "Clockwise 2D rotation in degrees after layout; defaults to 0")
                .optional("originX", LuaType.number(),
                        "Rotation pivot X in unscaled pixels from the section's top-left; defaults to 0")
                .optional("originY", LuaType.number(),
                        "Rotation pivot Y in unscaled pixels from the section's top-left; defaults to 0")
                .optional("rowAlign", LuaType.union(
                        LuaType.literal("left"), LuaType.literal("center"), LuaType.literal("right")),
                        "Alignment of rows within the widest row; defaults from the anchor")
                .optional("inlineAlign", LuaType.union(
                        LuaType.literal("top"), LuaType.literal("center"), LuaType.literal("bottom")),
                        "Vertical alignment of elements within a row; defaults to center")
                .optional("inlineDirection", LuaType.union(
                        LuaType.literal("leftToRight"), LuaType.literal("rightToLeft")),
                        "Visual order of elements within a row; defaults to leftToRight")
                .optional("rowDirection", LuaType.union(
                        LuaType.literal("topToBottom"), LuaType.literal("bottomToTop")),
                        "Visual order of rows within the section; defaults to topToBottom")
                .optional("textScale", LuaType.number(),
                        "Text scale multiplier; defaults to 1")
                .optional("iconScale", LuaType.number(),
                        "Item, stack, block, entity, and texture scale multiplier; defaults to 1")
                .optional("rowHeight", LuaType.union(LuaType.integer(), LuaType.literal("auto")),
                        "Fixed unscaled row height, or auto to fit the tallest element; defaults to auto")
                .optional("rowSpacing", LuaType.integer(),
                        "Unscaled background spacing around each row, favoring the top edge; defaults to 2")
                .optional("rowGap", LuaType.integer(),
                        "Unscaled transparent gap between rows; defaults to 0")
                .optional("inlineSpacing", LuaType.integer(),
                        "Unscaled background spacing between visible elements; defaults to 0")
                .optional("inlineGap", LuaType.integer(),
                        "Unscaled transparent gap between visible elements; defaults to 0"));
    }

    private static void applySection(LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        SectionState state = sectionState(options);
        String id = options.string("id", null);
        Double duration = options.contains("duration") ? options.number("duration", 0) : null;
        if (!options.bool("visible", true)) {
            RenderBuffer.hideSection(id);
            currentState = state;
            return;
        }
        RenderBuffer.beginSection(state.layout(), id, duration);
        currentState = state;
    }

    static SectionState sectionState(LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        SectionState defaults = SectionState.defaults();
        SectionLayout defaultLayout = defaults.layout();
        Anchor anchor = Anchor.fromString(options.string("anchor", null));
        int offsetX = options.integer("offsetX", anchor.defaultOffsetX());
        int offsetY = options.integer("offsetY", defaultLayout.offsetY());
        RowAlignment rowAlignment = !options.contains("rowAlign")
                ? anchor.defaultRowAlignment()
                : RowAlignment.fromString(options.string("rowAlign", null));
        InlineAlignment inlineAlignment = !options.contains("inlineAlign")
                ? defaultLayout.inlineAlignment()
                : InlineAlignment.fromString(options.string("inlineAlign", null));
        InlineDirection inlineDirection = !options.contains("inlineDirection")
                ? defaultLayout.inlineDirection()
                : InlineDirection.fromString(options.string("inlineDirection", null));
        RowDirection rowDirection = !options.contains("rowDirection")
                ? defaultLayout.rowDirection()
                : RowDirection.fromString(options.string("rowDirection", null));
        RowHeight rowHeight = rowHeight(options, defaultLayout);

        SectionLayout layout = new SectionLayout(
                anchor, offsetX, offsetY, rowAlignment, inlineAlignment, inlineDirection, rowDirection,
                scale(options, "scale", defaultLayout.scale()), rowHeight.value(), rowHeight.auto(),
                options.integer("rowSpacing", defaultLayout.rowSpacing()),
                options.integer("inlineSpacing", defaultLayout.inlineSpacing()),
                options.integer("rowGap", defaultLayout.rowGap()),
                options.integer("inlineGap", defaultLayout.inlineGap()),
                transform(options, 0, 0, 1));
        return new SectionState(
                layout,
                options.bool("textShadow", defaults.textShadow()),
                resolveColor(options, "textColor", defaults.textColor()),
                resolveColor(options, "backgroundColor", defaults.backgroundColor()),
                scale(options, "iconScale", defaults.iconScale()),
                scale(options, "textScale", defaults.textScale()),
                opacity(options));
    }

    private record RowHeight(int value, boolean auto) {}

    private static RowHeight rowHeight(LuaTableValue options, SectionLayout defaults) {
        if (!options.contains("rowHeight")) {
            return new RowHeight(defaults.rowHeight(), defaults.autoRowHeight());
        }
        Object requested = options.get("rowHeight");
        if ("auto".equals(requested)) return new RowHeight(defaults.rowHeight(), true);
        if (requested instanceof Number number) return new RowHeight(number.intValue(), false);
        throw new IllegalArgumentException("Row height must be a positive integer or 'auto'");
    }

    private static void drawText(RenderText text, LuaTableValue options, boolean newline, Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        draw.add(new RenderElement.Text(text, resolveColor(options, "color", draw.style().textColor()),
                draw.background(options), options.bool("shadow", draw.style().textShadow()),
                transform.x(), transform.y(), draw.opacity(), draw.textScale(options)), newline);
    }

    private static void drawStack(ItemStack stack, LuaTableValue options, Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        boolean showCount = options.bool("showCount", true);
        boolean showDurability = options.bool("showDurabilityBar", true);
        boolean drawAir = options.bool("drawAir", false);
        ItemStack value = stack.copy();
        if (!showCount) value.setCount(1);
        if (!showDurability) value.setDamage(0);
        if (options.contains("showGlint")) {
            value.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, options.bool("showGlint", true));
        }
        draw.add(new RenderElement.Stack(value, draw.iconScale(options), draw.background(options),
                transform.x(), transform.y(), drawAir, draw.opacity()), newLine(options));
    }

    private static void drawItem(Object reference, LuaTableValue options, Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        Item item = reference instanceof ItemStack stack
                ? stack.getItem()
                : Registries.ITEM.get(itemIdentifier((String) reference, Registries.ITEM::containsId));
        draw.add(new RenderElement.Item(new ItemStack(item), draw.iconScale(options), draw.background(options),
                transform.x(), transform.y(), draw.opacity()), newLine(options));
    }

    private static void drawBlock(Object reference, LuaTableValue options, Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        BlockState state;
        if (reference instanceof CoreModels.BlockView block) {
            state = block.state();
        } else {
            String id = (String) reference;
            Identifier identifier = Identifier.tryParse(id);
            if (identifier == null) throw new IllegalArgumentException("Invalid block ID: " + id);
            if (!Registries.BLOCK.containsId(identifier)) throw new IllegalArgumentException("Block not found: " + id);
            state = Registries.BLOCK.get(identifier).getDefaultState();
        }
        CoreModels.BlockView block = reference instanceof CoreModels.BlockView value ? value : null;
        double progress = block != null && options.bool("showBreakOverlay", false)
                ? BlockModel.breakProgress(block, MinecraftClient.getInstance()) : 0;
        draw.add(new RenderElement.Block(state, draw.iconScale(options), angle(options, "yaw", 45), angle(options, "pitch", -30),
                angle(options, "roll"), block == null ? null : block.pos(), breakStage(progress),
                options.bool("drawAir", false), draw.background(options), transform.x(), transform.y(), draw.opacity()), newLine(options));
    }

    static Identifier itemIdentifier(String id, Predicate<Identifier> itemExists) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            throw new IllegalArgumentException("Invalid item ID: " + id);
        }
        if (!itemExists.test(identifier)) {
            throw new IllegalArgumentException("Item not found: " + id);
        }
        return identifier;
    }

    private static void drawEntity(Object reference, LuaTableValue options, Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        Entity entity = reference instanceof Entity value ? value : resolveEntity((String) reference);
        draw.add(new RenderElement.Entity(entity, draw.iconScale(options), angle(options, "yaw"), angle(options, "pitch"),
                bool(options, "fullBright", true), bool(options, "useEntityRotation", false),
                draw.background(options), transform.x(), transform.y(), draw.opacity()), newLine(options));
    }

    private static Entity resolveEntity(String value) {
        UUID uuid;
        try {
            uuid = UUID.fromString(value);
        } catch (IllegalArgumentException error) {
            return previewEntity(value);
        }
        return findEntity(uuid, entityWorld());
    }

    public static void clearEntityCache() {
        entityCacheWorld = null;
        ENTITY_IDS.clear();
        ENTITY_PREVIEWS.clear();
    }

    private static ClientWorld entityWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client == null ? null : client.world;
        if (entityCacheWorld != world) {
            clearEntityCache();
            entityCacheWorld = world;
        }
        if (world == null) throw new IllegalStateException("Cannot draw an entity without a loaded world");
        return world;
    }

    private static Entity previewEntity(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) throw new IllegalArgumentException("Invalid entity type ID or UUID: " + id);
        if (!Registries.ENTITY_TYPE.containsId(identifier)) {
            throw new IllegalArgumentException("Entity type not found: " + id);
        }
        EntityType<?> type = Registries.ENTITY_TYPE.get(identifier);
        ClientWorld world = entityWorld();
        Entity preview = ENTITY_PREVIEWS.computeIfAbsent(type, value ->
                //? if <1.21.2 {
                value.create(world)
                //?} else {
                /*value.create(world, net.minecraft.entity.SpawnReason.LOAD)
                *///?}
        );
        if (preview == null) throw new IllegalArgumentException("Entity type cannot be drawn by ID: " + id);
        var player = MinecraftClient.getInstance().player;
        if (player != null) preview.setPosition(player.getX(), player.getY(), player.getZ());
        return preview;
    }

    private static Entity findEntity(UUID uuid, ClientWorld world) {
        Integer entityId = ENTITY_IDS.get(uuid);
        if (entityId != null) {
            Entity cached = world.getEntityById(entityId);
            if (cached != null && cached.getUuid().equals(uuid)) return cached;
            ENTITY_IDS.remove(uuid);
        }
        for (Entity entity : world.getEntities()) {
            if (entity.getUuid().equals(uuid)) {
                ENTITY_IDS.put(uuid, entity.getId());
                return entity;
            }
        }
        throw new IllegalArgumentException("No loaded entity found for UUID: " + uuid);
    }

    private static TextureImage loadTexture(String path, Supplier<ResourceFactory> resources) {
        TextureImage asset = hudPackImage(path);
        if (asset != null) return asset;
        return RESOURCE_IMAGES.computeIfAbsent(parseTexturePath(path), id -> {
            var resource = resources.get().getResource(id)
                    .orElseThrow(() -> new IllegalArgumentException("Texture not found: " + path));
            try (var stream = resource.getInputStream(); NativeImage pixels = NativeImage.read(stream)) {
                return TextureImage.fromPixels(id, pixels);
            } catch (IOException error) {
                throw new IllegalArgumentException("Cannot read texture: " + path, error);
            }
        });
    }

    private static TextureImage hudPackImage(String path) {
        return packTextures != null && path.indexOf(':') < 0 ? packTextures.get(path) : null;
    }

    private static void drawTexture(Object source, LuaTableValue options, Supplier<ResourceFactory> resources,
                                    Canvas canvas, float x, float y) {
        options = LuaTableValue.orEmpty(options);
        Draw draw = prepareDraw(options, canvas, x, y);
        CanvasTransform transform = draw.transform();
        TextureImage image = source instanceof TextureImage loaded ? loaded : hudPackImage((String) source);
        Identifier texture = image == null ? textureIdentifier((String) source,
                id -> resources.get().getResource(id).isPresent()) : image.id();
        if (draw.canvas() != null) {
            if (image == null) CanvasModule.drawImage(draw.canvas(), texture, options, transform, draw.opacity());
            else CanvasModule.drawImage(draw.canvas(), image, options, transform, draw.opacity());
            return;
        }
        draw.add(new RenderElement.Texture(texture, draw.iconScale(options), draw.background(options),
                transform.x(), transform.y(), draw.opacity(), image, invertTextureBlend(options)), newLine(options));
    }

    static boolean invertTextureBlend(LuaTableValue options) {
        return "invert".equals(options.string("blend", "normal"));
    }

    static Identifier textureIdentifier(String path, Predicate<Identifier> resourceExists) {
        Identifier texture = parseTexturePath(path);
        if (!resourceExists.test(texture)) {
            throw new IllegalArgumentException("Texture not found: " + path);
        }
        return texture;
    }

    private static Identifier parseTexturePath(String path) {
        Identifier texture = Identifier.tryParse(path);
        if (texture == null) throw new IllegalArgumentException("Invalid texture path: " + path);
        return texture;
    }

    public static int breakStage(double progress) {
        return !Double.isFinite(progress) || progress <= 0 ? -1 : Math.min(9, (int) (progress * 10));
    }

    static float angle(LuaTableValue options, String key) {
        return angle(options, key, 0);
    }

    private static float angle(LuaTableValue options, String key, double fallback) {
        double requested = LuaTableValue.orEmpty(options).number(key, fallback);
        if (!Double.isFinite(requested)) throw new IllegalArgumentException("Angle must be finite");
        return (float) (requested % 360);
    }

    static boolean bool(LuaTableValue options, String key, boolean fallback) {
        return LuaTableValue.orEmpty(options).bool(key, fallback);
    }

    static boolean newLine(LuaTableValue options) {
        return bool(options, "newLine", false);
    }

    static float opacity(LuaTableValue options) {
        double value = LuaTableValue.orEmpty(options).number("opacity", 1);
        if (!Double.isFinite(value) || value < 0 || value > 1)
            throw new IllegalArgumentException("Opacity must be finite and between 0 and 1");
        return (float) value;
    }

    private static float scale(LuaTableValue options, String key, float fallback) {
        double requested = options.number(key, fallback);
        if (!Double.isFinite(requested) || requested <= 0 || requested > Float.MAX_VALUE) {
            throw new IllegalArgumentException("Scale must be finite and greater than zero");
        }
        return (float) requested;
    }

    private static float offset(LuaTableValue options, String key) {
        double value = options.number(key, 0);
        if (!Double.isFinite(value) || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " must be finite and within the integer coordinate range");
        }
        return (float) value;
    }

    private static int resolveColor(LuaTableValue options, String key, int fallback) {
        return options.contains(key) ? ColorType.toArgb(options.get(key)) : fallback;
    }
}
