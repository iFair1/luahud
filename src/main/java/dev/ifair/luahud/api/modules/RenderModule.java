package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.*;
import dev.ifair.luahud.api.models.BlockModel;
import dev.ifair.luahud.api.models.ColorType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.ImageModel;
import dev.ifair.luahud.api.models.RegistryIds;
import dev.ifair.luahud.render.Anchor;
import dev.ifair.luahud.render.CanvasTransform;
import dev.ifair.luahud.render.HudPackTextures;
import dev.ifair.luahud.render.InlineAlignment;
import dev.ifair.luahud.render.InlineDirection;
import dev.ifair.luahud.render.RenderBuffer;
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
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
    private static SectionState canvasPreviousState;
    private static HudPackTextures packTextures;
    private record InvocationState(SectionState section, SectionState canvasPrevious, HudPackTextures packTextures) {}
    private static final Deque<InvocationState> INVOCATION_STATES = new ArrayDeque<>();
    private static ClientWorld entityCacheWorld;

    private RenderModule() {}

    public static void resetSection() {
        currentState = SectionState.defaults();
        canvasPreviousState = null;
        RenderBuffer.selectDefault(currentState.layout());
    }

    public static void beginInvocation(Object owner) {
        beginInvocation(owner, null);
    }

    public static void beginInvocation(Object owner, HudPackTextures textures) {
        INVOCATION_STATES.push(new InvocationState(currentState, canvasPreviousState, packTextures));
        packTextures = textures;
        RenderBuffer.beginInvocation(owner);
        resetSection();
    }

    public static void endInvocation() {
        RenderBuffer.endInvocation();
        InvocationState previous = INVOCATION_STATES.pop();
        currentState = previous.section();
        canvasPreviousState = previous.canvasPrevious();
        packTextures = previous.packTextures();
    }

    static SectionState currentSectionState() {
        return currentState;
    }

    public static LuaType<TextureImage> register(LuaApiRegistrar api, CoreModels models) {
        return register(api, models, () -> MinecraftClient.getInstance().getResourceManager());
    }

    static LuaType<TextureImage> register(LuaApiRegistrar api, CoreModels models, Supplier<ResourceFactory> resources) {
        LuaType<LuaTableValue> sectionOptions = optionsType("SectionOptions", true, true, false, false);
        LuaType<LuaTableValue> textOptions = optionsType("TextOptions", false, true, false, false);
        LuaType<LuaTableValue> iconOptions = optionsType("IconOptions", false, false, false, false);
        LuaType<LuaTableValue> textureOptions = textureOptions();
        LuaType<LuaTableValue> stackOptions = optionsType("StackOptions", false, false, true, false);
        LuaType<LuaTableValue> blockOptions = LuaType.inputTable("BlockOptions", fields -> {
            optionsType("BlockBase", false, false, false, false).inputFields().values()
                    .forEach(field -> fields.field(field.name(), field.type(), field.doc(), field.optional()));
            fields.optional("yaw", LuaType.number(), "Horizontal viewing angle in degrees; defaults to 45")
                    .optional("pitch", LuaType.number(), "Vertical viewing angle in degrees; defaults to -30")
                    .optional("roll", LuaType.number(), "Clockwise rotation around the viewing axis in degrees; defaults to 0")
                    .optional("drawAir", LuaType.bool(), "Reserve one block width for air")
                    .optional("showBreakOverlay", LuaType.bool(), "Show the local player's breaking cracks on a placed Block; defaults to false");
        });
        LuaType<LuaTableValue> entityOptions = optionsType("EntityOptions", false, false, false, true);

        registerCanvas(api);
        CanvasModule.register(api);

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

        registerDraw(api, "draw", false, textOptions);
        registerDraw(api, "drawln", true, textOptions);

        FunctionBuilder<Void> drawStack = api.root().function("drawStack", LuaType.nil(), "Draw an item stack.");
        LuaParameter<ItemStack> stackArg = drawStack.parameter("stack", models.itemStack().inputType(), "Item stack");
        LuaParameter<LuaTableValue> stackOpts = drawStack.optionalParameter("options", stackOptions, "Rendering options");
        drawStack.call(arguments -> {
            drawStack(arguments.get(stackArg), arguments.get(stackOpts));
            return null;
        });

        FunctionBuilder<Void> drawItem = api.root().function(
                "drawItem", LuaType.nil(), "Draw an item by namespaced ID or ItemStack model.");
        LuaParameter<Object> itemId = drawItem.parameter(
                "id", LuaType.union(RegistryIds.ITEM, models.itemStack().inputType()), "Namespaced item ID or ItemStack model");
        LuaParameter<LuaTableValue> itemOpts = drawItem.optionalParameter("options", iconOptions, "Rendering options");
        drawItem.call(arguments -> {
            drawItem(arguments.get(itemId), arguments.get(itemOpts));
            return null;
        });

        FunctionBuilder<Void> drawBlock = api.root().function(
                "drawBlock", LuaType.nil(), "Draw a full-bright block model by namespaced ID or Block model, preserving its block state.");
        LuaParameter<Object> blockId = drawBlock.parameter(
                "block", LuaType.union(RegistryIds.BLOCK, models.block().inputType()), "Namespaced block ID or Block model");
        LuaParameter<LuaTableValue> blockOpts = drawBlock.optionalParameter("options", blockOptions, "Rendering options");
        drawBlock.call(arguments -> {
            drawBlock(arguments.get(blockId), arguments.get(blockOpts));
            return null;
        });

        FunctionBuilder<Void> drawEntity = api.root().function(
                "drawEntity", LuaType.nil(), "Draw a default entity model by type ID without spawning it, or draw a loaded entity by UUID.");
        LuaParameter<Object> entityArg = drawEntity.parameter(
                "entity", LuaType.union(RegistryIds.ENTITY_TYPE, LuaType.string(), models.entity().inputType()),
                "Entity type ID, UUID, or a table with a string uuid field (including lh.player)");
        LuaParameter<LuaTableValue> entityOpts = drawEntity.optionalParameter("options", entityOptions, "Rendering options");
        drawEntity.call(arguments -> {
            drawEntity(arguments.get(entityArg), arguments.get(entityOpts));
            return null;
        });

        var image = ImageModel.register(api);
        FunctionBuilder<TextureImage> loadTexture = api.root().function("loadTexture", image.type(),
                "Load a PNG from Minecraft resources or the current hudpack as an Image.");
        LuaParameter<String> texturePath = loadTexture.parameter("path", TEXTURE_PATH, "Texture to load");
        loadTexture.call(arguments -> loadTexture(arguments.get(texturePath), resources));

        FunctionBuilder<Void> drawTexture = api.root().function("drawTexture", LuaType.nil(), "Draw a texture or a loaded Image.");
        LuaParameter<Object> textureArg = drawTexture.parameter("texture", LuaType.union(TEXTURE_PATH, image.type()),
                "Texture path or Image");
        LuaParameter<LuaTableValue> textureOpts = drawTexture.optionalParameter("options", textureOptions, "Rendering options");
        drawTexture.call(arguments -> {
            drawTexture(arguments.get(textureArg), arguments.get(textureOpts), resources);
            return null;
        });
        return image.type();
    }

    public static void clearTextureCache() {
        RESOURCE_IMAGES.clear();
        CanvasModule.clearImageSizes();
    }

    private static LuaType<LuaTableValue> textureOptions() {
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
        return LuaType.inputTable("TextureOptions", fields -> {
            optionsType("TextureBase", false, false, false, false).inputFields().values()
                    .forEach(field -> fields.field(field.name(), field.type(), field.doc(), field.optional()));
            fields.optional("blend", LuaType.union(LuaType.literal("normal"), LuaType.literal("invert")),
                    "Texture blending mode; invert uses Minecraft crosshair blending (default: normal)")
                    .optional("width", LuaType.number(), "Canvas target width; defaults to source region width")
                    .optional("height", LuaType.number(), "Canvas target height; defaults to source region height")
                    .optional("region", region, "Canvas-only source rectangle relative to the supplied image")
                    .optional("nineSlice", slice, "Canvas-only nine-slice borders; incompatible with region");
        });
    }

    private static void registerCanvas(LuaApiRegistrar api) {
        var options = LuaType.inputTable("CanvasOptions", fields -> {
            fields.field("width", LuaType.number(), "Positive local width")
                    .field("height", LuaType.number(), "Positive local height")
                    .optional("inline", LuaType.bool(), "Insert into the current section; defaults to false")
                    .optional("clip", LuaType.bool(), "Clip to the canvas bounds; defaults to true");
            var sectionFields = optionsType("CanvasSectionBase", true, true, false, false).inputFields();
            for (String key : java.util.List.of("anchor", "offsetX", "offsetY", "scale", "opacity", "id", "duration", "visible",
                    "textColor", "textShadow")) {
                var field = sectionFields.get(key);
                fields.field(field.name(), field.type(), field.doc(), field.optional());
            }
        });
        var canvas = api.root().function("canvas", LuaType.nil(),
                "Select a fixed-size 2D canvas. A new canvas closes the previous one; nesting is not supported.");
        var opts = canvas.parameter("options", options, "Canvas placement and dimensions");
        canvas.call(args -> {
            LuaTableValue o = args.get(opts);
            float width = CanvasModule.length(o, "width", 0);
            float height = CanvasModule.length(o, "height", 0);
            if (width == 0 || height == 0) throw new IllegalArgumentException("Canvas dimensions must be greater than zero");
            boolean inline = o.bool("inline", false);
            if (inline) {
                for (String key : java.util.List.of("anchor", "offsetX", "offsetY", "id", "duration", "visible")) {
                    if (o.contains(key)) throw new IllegalArgumentException(key + " is not supported by inline canvases");
                }
            }
            SectionState canvasState = sectionState(o);
            closeCanvas();
            SectionState previous = currentState;
            RenderBuffer.beginCanvas(canvasState.layout(), width, height, inline ? canvasState.layout().scale() : 1,
                    o.bool("clip", true), o.bool("visible", true), inline,
                    o.string("id", null), o.contains("duration") ? o.number("duration", 0) : null);
            canvasPreviousState = previous;
            // Canvas content has no implicit row background or icon scale.
            currentState = sectionState(new LuaTableValue(java.util.Map.of(
                    "backgroundColor", 0, "textColor", canvasState.textColor(), "textShadow", canvasState.textShadow(),
                    "opacity", canvasState.opacity() * (inline ? previous.opacity() : 1))));
            return null;
        });
        var end = api.root().function("endCanvas", LuaType.nil(), "Close the canvas and resume the previous section.");
        end.call(args -> {
            if (!RenderBuffer.isCanvas()) throw new IllegalStateException("No canvas is selected");
            closeCanvas();
            return null;
        });
    }

    private static void closeCanvas() {
        if (!RenderBuffer.isCanvas()) return;
        RenderBuffer.endCanvas();
        currentState = canvasPreviousState;
        canvasPreviousState = null;
    }

    private static CanvasTransform prepareDraw(LuaTableValue options) {
        RenderBuffer.opacity(currentState.opacity() * opacity(options));
        boolean canvas = RenderBuffer.isCanvas();
        if (canvas && newLine(options)) throw new IllegalArgumentException("Canvas does not support automatic line breaks");

        CanvasTransform transform = transform(options, offset(options, "offsetX"), offset(options, "offsetY"),
                canvas ? CanvasModule.number(options, "scale", 1) : 1);
        RenderBuffer.drawTransform(transform);
        return transform;
    }

    private static CanvasTransform transform(LuaTableValue options, float x, float y, float scale) {
        return new CanvasTransform(x, y, scale, CanvasModule.number(options, "rotation", 0),
                CanvasModule.number(options, "originX", 0), CanvasModule.number(options, "originY", 0));
    }

    private static void registerDraw(LuaApiRegistrar api, String name, boolean newline, LuaType<LuaTableValue> type) {
        FunctionBuilder<Void> draw = api.root().function(name, LuaType.nil(),
                newline ? "Draw text and advance to the next line." : "Draw text.");
        LuaParameter<Object> text = draw.parameter("text", LuaType.any(), "Value converted to text");
        LuaParameter<LuaTableValue> options = draw.optionalParameter("options", type, "Text options");
        draw.call(arguments -> {
            drawText(String.valueOf(arguments.get(text)), arguments.get(options), newline);
            return null;
        });
    }

    private static LuaType<LuaTableValue> optionsType(
            String name,
            boolean section,
            boolean text,
            boolean stack,
            boolean entity
    ) {
        return LuaType.inputTable(name, fields -> {
            fields.optional("opacity", LuaType.number(), "Opacity from 0 to 1; multiplies section opacity and color alpha; defaults to 1")
                    .optional("backgroundColor", COLOR, "Background color")
                    .optional("offsetX", section ? LuaType.integer() : LuaType.number(), section
                            ? "Horizontal inset from the left or right edge, or signed shift from the horizontal center"
                            : "Horizontal offset from the canvas origin or row position; defaults to 0")
                    .optional("offsetY", section ? LuaType.integer() : LuaType.number(), section
                            ? "Vertical inset from the top or bottom edge, or signed shift from the vertical center; defaults to 0"
                            : "Vertical offset from the canvas origin or row position; defaults to 0")
                    .optional("rotation", LuaType.number(), "Clockwise 2D rotation in degrees after layout; defaults to 0")
                    .optional("originX", LuaType.number(), section
                            ? "Rotation pivot X in unscaled pixels from the section's top-left; defaults to 0"
                            : "Rotation pivot X in unscaled pixels from the element's top-left; defaults to 0")
                    .optional("originY", LuaType.number(), section
                            ? "Rotation pivot Y in unscaled pixels from the section's top-left; defaults to 0"
                            : "Rotation pivot Y in unscaled pixels from the element's top-left; defaults to 0");
            if (section) {
                fields.optional("id", LuaType.string(), "Shared section ID; replaces any existing section with this ID")
                        .optional("visible", LuaType.bool(), "Whether this section is drawn; defaults to true")
                        .optional("duration", LuaType.number(), "Positive lifetime in seconds; omitted sections last until this callback runs again")
                        .optional("anchor", LuaType.union(
                                LuaType.literal("topLeft"), LuaType.literal("topCenter"), LuaType.literal("topRight"),
                                LuaType.literal("centerLeft"), LuaType.literal("center"), LuaType.literal("centerRight"),
                                LuaType.literal("bottomLeft"), LuaType.literal("bottomCenter"), LuaType.literal("bottomRight")),
                                "Screen anchor")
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
                                "Unscaled transparent gap between visible elements; defaults to 0");
            }
            if (section) {
                fields.optional("textColor", COLOR, "Text color")
                        .optional("textShadow", LuaType.bool(), "Draw text shadow by default; defaults to true");
            } else if (text) {
                fields.optional("color", COLOR, "Text color; defaults to the current section or canvas setting")
                        .optional("shadow", LuaType.bool(), "Draw text shadow; defaults to the current section or canvas setting");
            }
            fields.optional("scale", LuaType.number(),
                    section ? "Scale applied to the entire section" : "Scale multiplied by the section scale and the applicable text or icon scale");
            if (!section && !text) {
                fields.optional("newLine", LuaType.bool(), "Advance to the next line after drawing; defaults to false");
            }
            if (stack) {
                fields.optional("showDurabilityBar", LuaType.bool(), "Show durability bar")
                        .optional("showCount", LuaType.bool(), "Show stack count")
                        .optional("showGlint", LuaType.bool(), "Show enchantment glint")
                        .optional("drawAir", LuaType.bool(), "Reserve one item width for an empty stack");
            }
            if (entity) {
                fields.optional("yaw", LuaType.number(), "Horizontal viewing angle offset in degrees")
                        .optional("pitch", LuaType.number(), "Vertical viewing angle offset in degrees")
                        .optional("fullBright", LuaType.bool(), "Use maximum lighting; defaults to true")
                        .optional("useEntityRotation", LuaType.bool(),
                                "Use the entity's current rotation as the base for yaw and pitch offsets");
            }
        });
    }

    private static void applySection(LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        closeCanvas();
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

    private static void drawText(String text, LuaTableValue options, boolean newline) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
        if (RenderBuffer.isCanvas() && newline) throw new IllegalArgumentException("Canvas does not support line breaks");
        RenderBuffer.addText(text, RenderBuffer.isCanvas() ? 1 : scale(options, "scale", 1) * currentState.textScale(),
                resolveColor(options, "color", currentState.textColor()),
                resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                options.bool("shadow", currentState.textShadow()),
                transform.x(), transform.y(), newline);
    }

    private static void drawStack(ItemStack stack, LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
        boolean showCount = options.bool("showCount", true);
        boolean showDurability = options.bool("showDurabilityBar", true);
        boolean drawAir = options.bool("drawAir", false);
        ItemStack value = stack.copy();
        if (!showCount) value.setCount(1);
        if (!showDurability) value.setDamage(0);
        if (options.contains("showGlint")) {
            value.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, options.bool("showGlint", true));
        }
        RenderBuffer.addStack(value, iconScale(options), resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                transform.x(), transform.y(), newLine(options), drawAir);
    }

    private static void drawItem(Object reference, LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
        Item item = reference instanceof ItemStack stack
                ? stack.getItem()
                : Registries.ITEM.get(itemIdentifier((String) reference, Registries.ITEM::containsId));
        RenderBuffer.addItem(new ItemStack(item), iconScale(options), resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                transform.x(), transform.y(), newLine(options));
    }

    private static void drawBlock(Object reference, LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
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
        RenderBuffer.addBlock(state, iconScale(options), angle(options, "yaw", 45), angle(options, "pitch", -30),
                angle(options, "roll"), block == null ? null : block.pos(),
                breakStage(progress), resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                transform.x(), transform.y(), newLine(options), options.bool("drawAir", false));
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

    private static void drawEntity(Object reference, LuaTableValue options) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
        Entity entity = reference instanceof Entity value ? value : resolveEntity((String) reference);
        RenderBuffer.addEntity(entity, iconScale(options), angle(options, "yaw"), angle(options, "pitch"),
                bool(options, "fullBright", true), bool(options, "useEntityRotation", false),
                resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                transform.x(), transform.y(), newLine(options));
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

    private static ClientWorld entityWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client == null ? null : client.world;
        if (entityCacheWorld != world) {
            entityCacheWorld = world;
            ENTITY_IDS.clear();
            ENTITY_PREVIEWS.clear();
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

    private static void drawTexture(Object source, LuaTableValue options, Supplier<ResourceFactory> resources) {
        options = LuaTableValue.orEmpty(options);
        CanvasTransform transform = prepareDraw(options);
        TextureImage image = source instanceof TextureImage loaded ? loaded : hudPackImage((String) source);
        Identifier texture = image == null ? textureIdentifier((String) source,
                id -> resources.get().getResource(id).isPresent()) : image.id();
        if (RenderBuffer.isCanvas()) {
            if (image == null) CanvasModule.drawImage(texture, options, transform);
            else CanvasModule.drawImage(image, options, transform);
            return;
        }
        if (options.contains("width") || options.contains("height")
                || options.contains("region") || options.contains("nineSlice")) {
            throw new IllegalArgumentException("Texture size, region and nineSlice require a canvas");
        }
        RenderBuffer.addTexture(texture, image, iconScale(options), resolveColor(options, "backgroundColor", currentState.backgroundColor()),
                transform.x(), transform.y(), invertTextureBlend(options), newLine(options));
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

    private static float iconScale(LuaTableValue options) {
        return RenderBuffer.isCanvas() ? 1 : scale(options, "scale", 1) * currentState.iconScale();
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
