package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaTableValue;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import dev.ifair.luahud.render.layout.Anchor;
import dev.ifair.luahud.render.layout.InlineAlignment;
import dev.ifair.luahud.render.layout.InlineDirection;
import dev.ifair.luahud.render.layout.RowAlignment;
import dev.ifair.luahud.render.layout.RowDirection;
import dev.ifair.luahud.render.layout.SectionState;
import dev.ifair.luahud.render.resource.TextureResolver;
import javax.imageio.ImageIO;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderModuleTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }

    @Test void sectionStateDoesNotLeakBetweenProfileCallbacks() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        registry.registrar("luahud").event("reload", "");
        registry.registrar("luahud").event("tick", "");
        registry.registrar("luahud").event("render", "");
        registry.addEventFunctions();
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, RenderModule::resetSection, 0);
        runtime.start();

        try {
            runtime.execute("lh.on('tick', function() lh.section({anchor='topRight'}) end)", "profile-a");
            runtime.execute("lh.on('tick', function() lh.draw('B') end)", "profile-b");
            runtime.fireEvent("tick");

            SectionState state = RenderModule.currentSectionState();
            assertEquals(Anchor.TOP_LEFT, state.layout().anchor());
            assertEquals(RowAlignment.LEFT, state.layout().rowAlignment());
        } finally {
            RenderBuffer.clear();
            RenderModule.resetSection();
        }
    }

    @Test void itemAndEntityDrawFunctionsAcceptIdsOrModels() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        RenderModule.register(registry, models);
        registry.freeze();

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@alias Color string | integer | \"transparent\""));
        assertTrue(stub.contains("---@param id ItemId | ItemStack | ItemStackInput Namespaced item ID or ItemStack model"));
        assertTrue(stub.contains("---@param entity EntityTypeId | string | Entity | EntityInput "
                + "Entity type ID, UUID, or a table with a string uuid field (including lh.player)"));
        assertTrue(stub.contains("---@param options? EntityOptions Rendering options"));
        assertTrue(stub.contains("---@field pitch? number Vertical viewing angle offset in degrees"));
        assertTrue(stub.contains("---@field yaw? number Horizontal viewing angle offset in degrees"));
        assertTrue(stub.contains("---@field fullBright? boolean Use maximum lighting; defaults to true"));
        assertTrue(stub.contains("---@field useEntityRotation? boolean "
                + "Use the entity's current rotation as the base for yaw and pitch offsets"));
        assertTrue(stub.contains("function lh.drawEntity(entity, options) end"));
        assertTrue(stub.contains("---@field textScale? number Text scale multiplier; defaults to 1"));
        assertFalse(stub.contains("Canvas-only text scale"));
        assertTrue(stub.contains("---@field rowHeight? integer | \"auto\" Fixed unscaled row height"));
        assertTrue(stub.contains("---@field rowSpacing? integer Unscaled background spacing around each row, favoring the top edge; defaults to 2"));
        assertTrue(stub.contains("---@field rowGap? integer Unscaled transparent gap between rows; defaults to 0"));
        assertTrue(stub.contains("---@field inlineSpacing? integer "
                + "Unscaled background spacing between visible elements; defaults to 0"));
        assertTrue(stub.contains("---@field inlineGap? integer Unscaled transparent gap between visible elements; defaults to 0"));
        assertTrue(stub.contains("---@field inlineAlign? \"top\" | \"center\" | \"bottom\" "
                + "Vertical alignment of elements within a row; defaults to center"));
        assertTrue(stub.contains("---@param count? integer Number of line breaks; defaults to 1"));
        assertTrue(stub.contains("function lh.newline(count) end"));
        assertTrue(stub.contains("---@field id ItemId Namespaced item ID"));
        assertTrue(stub.contains("---@field count? integer Stack count; defaults to 1 for input tables"));
        assertTrue(stub.contains("---@field durability? ItemDurability Durability"));
        assertTrue(stub.contains("---@field durability? ItemDurability | ItemDurabilityInput Durability"));
        assertTrue(stub.contains("---@field damage? integer Current item damage"));
        assertTrue(stub.contains("---@field damageLeft? integer Remaining durability"));
        assertTrue(stub.contains("---@field enchantments? table<EnchantmentId, integer>"));
        assertTrue(stub.contains("---@field damage integer Current item damage"));
        assertTrue(stub.contains("---@field damageLeft integer Remaining durability"));
        assertTrue(stub.contains("---@field maxDamage integer Maximum durability"));
        assertFalse(stub.contains("---@field breakable "));
        assertTrue(stub.contains("---@field enchantable boolean"));
        assertTrue(stub.contains("---@class IconOptions: DrawOptions\n"
                + "---@field newLine? boolean Advance to the next line after drawing; defaults to false\n"));
        assertTrue(stub.contains("---@class EntityOptions: IconOptions\n"));
        assertTrue(stub.contains("---@class BlockOptions: IconOptions\n"));
        assertTrue(stub.contains("---@class StackOptions: IconOptions\n"));
        assertTrue(stub.contains("---@class TextureOptions: IconOptions\n"));
        assertTrue(stub.contains("---@class TextOptions: DrawOptions\n"));
        assertTrue(stub.contains("---@class SectionOptions: SectionPlacementOptions\n"));
        assertTrue(stub.contains("---@class CanvasOptions: SectionPlacementOptions\n"));
    }

    @Test void entityDrawValidatesTypeIdsAndStillAcceptsUuidStrings() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        var malformed = assertThrows(LuaError.class,
                () -> runtime.execute("lh.drawEntity('minecraft:Invalid ID')", "invalid-entity"));
        assertTrue(malformed.getMessage().contains("Invalid entity type ID or UUID"));
        var missing = assertThrows(LuaError.class,
                () -> runtime.execute("lh.drawEntity('minecraft:doesntexist')", "missing-entity"));
        assertTrue(missing.getMessage().contains("Entity type not found"));

        for (String reference : List.of("minecraft:pig", "pig", "12345678-1234-1234-1234-123456789abc")) {
            var noWorld = assertThrows(LuaError.class,
                    () -> runtime.execute("lh.drawEntity('" + reference + "')", "no-world"));
            assertTrue(noWorld.getMessage().contains("Cannot draw an entity without a loaded world"), reference);
        }
    }

    @Test void drawingOptionsRejectMisspelledFields() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        LuaError error = assertThrows(LuaError.class,
                () -> runtime.execute("lh.section({inlineSpcing=2})", "misspelled-options"));
        assertTrue(error.getMessage().contains("unknown field 'inlineSpcing' in SectionOptions"));
    }

    @Test void entityAnglesDefaultNormalizeAndRejectNonFiniteValues() {
        assertEquals(0f, RenderModule.angle(null, "yaw"));
        assertEquals(45f, RenderModule.angle(new LuaTableValue(Map.of("yaw", 405)), "yaw"));
        assertEquals(-45f, RenderModule.angle(new LuaTableValue(Map.of("pitch", -405)), "pitch"));
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.angle(new LuaTableValue(Map.of("yaw", Double.NaN)), "yaw"));
    }

    @Test void entityBooleanOptionsHaveStableDefaults() {
        assertTrue(RenderModule.bool(null, "fullBright", true));
        assertFalse(RenderModule.bool(null, "useEntityRotation", false));
        LuaTableValue options = new LuaTableValue(Map.of(
                "fullBright", false,
                "useEntityRotation", true
        ));
        assertFalse(RenderModule.bool(options, "fullBright", true));
        assertTrue(RenderModule.bool(options, "useEntityRotation", false));
    }

    @Test void iconNewLineDefaultsToFalseAndCanBeEnabled() {
        assertFalse(RenderModule.newLine(null));
        assertFalse(RenderModule.newLine(new LuaTableValue(Map.of())));
        assertTrue(RenderModule.newLine(new LuaTableValue(Map.of("newLine", true))));
    }

    @Test void texturePathsMustBeValidAndReferToAnExistingResource() {
        Identifier expected = Identifier.of("minecraft", "textures/gui/icon.png");

        assertEquals(expected, TextureResolver.textureIdentifier(expected.toString(), expected::equals));
        IllegalArgumentException malformed = assertThrows(IllegalArgumentException.class,
                () -> TextureResolver.textureIdentifier("minecraft:Invalid Path", ignored -> true));
        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> TextureResolver.textureIdentifier("minecraft:textures/gui/missing.png", ignored -> false));

        assertTrue(malformed.getMessage().contains("Invalid texture path"));
        assertTrue(missing.getMessage().contains("Texture not found"));
    }

    @Test void invalidTexturePathSurfacesAsALuaError() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        LuaError error = assertThrows(LuaError.class,
                () -> runtime.execute("lh.drawTexture('minecraft:Invalid Path')", "invalid-texture"));

        assertTrue(error.getMessage().contains("Invalid texture path: minecraft:Invalid Path"));
    }

    @Test void loadedImagesExposePixelsAndCanBeCroppedAndDrawn() throws Exception {
        Identifier id = Identifier.of("test", "image.png");
        var pixels = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        pixels.setRGB(0, 0, 0xFFFF0000);
        pixels.setRGB(1, 1, 0x000000FF);
        pixels.setRGB(2, 1, 0x80402010);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(pixels, "png", bytes);
        byte[] png = bytes.toByteArray();
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var resources = ResourceFactory.fromMap(Map.of(id, new Resource(null, () -> {
            reads.incrementAndGet();
            return new ByteArrayInputStream(png);
        })));

        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api), () -> resources);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        try {
            runtime.execute("""
                    local image = lh.loadTexture('test:image.png')
                    assert(image.width == 3 and image.height == 2)
                    redPixel = image:getPixel(0, 0)
                    color = image:subImage(0, 0, 2, 1).averageColor
                    local strip = image:subImage(1, 1, 2, 1)
                    crop = strip:subImage(1, 0, 1, 1)
                    assert(crop.width == 1 and crop.height == 1)
                    bluePixel = strip:getPixel(0, 0)
                    cropPixel = crop:getPixel(0, 0)
                    cropAverage = crop.averageColor

                    assert(not pcall(function() return image:getPixel(-1, 0) end))
                    assert(not pcall(function() return crop:getPixel(1, 0) end))
                    assert(not pcall(function() return strip:getPixel(0, 1) end))
                    assert(not pcall(function() return crop:subImage(0, 0, 2, 1) end))
                    assert(not pcall(function() return image:subImage(0, 0, 1, 0) end))
                    assert(not pcall(function() return image:subImage(2147483647, 0, 2147483647, 1) end))

                    lh.drawTexture('test:image.png')
                    assert(not pcall(function() lh.drawTexture(image, {blend = 'add'}) end))
                    lh.drawTexture(image, {blend = 'normal'})
                    lh.drawTexture(crop, {opacity = 0.5, blend = 'invert'})
                    lh.canvas({width = 10, height = 10}, function(c)
                        c:image(0, 0, 'test:image.png')
                        c:image(0, 0, crop, {blend = 'normal'})
                        c:image(0, 0, strip, {blend = 'invert', region = {x = 1, y = 0, width = 1, height = 1}})
                        c:image(0, 0, strip, {width = 10, nineSlice = {left = 1, right = 0, top = 0, bottom = 0}})
                        assert(not pcall(function()
                            c:image(0, 0, strip, {region = {x = 1, y = 0, width = 2, height = 1}})
                        end))
                    end)
                    """, "texture-image");
            assertEquals(1, reads.get(), "Canvas should reuse dimensions from the decoded image");
            RenderModule.clearTextureCache();
            assertEquals(new TextureResolver.ImageSize(3, 2), TextureResolver.size(id, () -> resources));
            assertEquals(2, reads.get());
            assertEquals(0x80FF0000, runtime.global("color").checkInteger());
            assertEquals(0xFFFF0000, runtime.global("redPixel").checkInteger());
            assertEquals(0x000000FF, runtime.global("bluePixel").checkInteger());
            assertEquals(0x80402010, runtime.global("cropPixel").checkInteger());
            assertEquals(0x80402010, runtime.global("cropAverage").checkInteger());
            assertThrows(LuaError.class, () -> runtime.execute("lh.drawTexture({width = 2, height = 1})", "fake-image"));
        } finally {
            RenderBuffer.clear();
            RenderModule.resetSection();
            RenderModule.clearTextureCache();
        }
    }

    @Test void itemIdsMustBeValidAndReferToARegisteredItem() {
        Identifier expected = Identifier.of("minecraft", "stone");

        assertEquals(expected, RenderModule.itemIdentifier(expected.toString(), expected::equals));
        IllegalArgumentException malformed = assertThrows(IllegalArgumentException.class,
                () -> RenderModule.itemIdentifier("minecraft:Invalid ID", ignored -> true));
        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> RenderModule.itemIdentifier("minecraft:doesntexist", ignored -> false));

        assertTrue(malformed.getMessage().contains("Invalid item ID: minecraft:Invalid ID"));
        assertTrue(missing.getMessage().contains("Item not found: minecraft:doesntexist"));
    }

    @Test void renderOptionsAcceptPackedHexAndTransparentColors() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        RenderModule.register(registry, models);
        var states = new java.util.ArrayList<SectionState>();
        api.root().function("captureState", dev.ifair.luahud.api.LuaType.nil(), "Capture rendering state")
                .call(args -> { states.add(RenderModule.currentSectionState()); return null; });
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        try {
            runtime.execute("""
                    local color = 0x8078B4FF
                    lh.section({textColor = color, backgroundColor = '#112233'})
                    lh.captureState()
                    lh.section({textColor = '8000b4ff', backgroundColor = 0})
                    lh.captureState()
                    lh.canvas({width = 10, height = 10, textColor = color}, function(c)
                        c:rect(0, 0, 10, 10, {color = color, borderColor = '#FFFFFF'})
                    end)
                    lh.section({textColor = 0xFF010203})
                    lh.captureState()
                    lh.section({textColor = 'transparent', backgroundColor = 'transparent'})
                    lh.captureState()
                    lh.canvas({width = 10, height = 10}, function(c)
                        c:rect(0, 0, 10, 10, {color = 'transparent', borderColor = 'transparent'})
                    end)
                    """, "color-render");
            assertEquals(0x8078B4FF, states.get(0).textColor());
            assertEquals(0xFF112233, states.get(0).backgroundColor());
            assertEquals(0x8000B4FF, states.get(1).textColor());
            assertEquals(0, states.get(1).backgroundColor());
            assertEquals(0xFF010203, states.get(2).textColor());
            assertEquals(0, states.get(3).textColor());
            assertEquals(0, states.get(3).backgroundColor());
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.section({textColor = {r = 1, g = 2, b = 3}})", "invalid-color-table"));
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.section({textColor = '#123'})", "invalid-hex-color"));
        } finally {
            RenderBuffer.clear();
            RenderModule.resetSection();
        }
    }

    @Test void sectionsDefaultToZeroOffsetsForEveryAnchor() {
        SectionState defaults = RenderModule.sectionState(null);
        assertEquals(0, defaults.layout().offsetX());
        assertEquals(0, defaults.layout().offsetY());

        for (String anchor : List.of("topLeft", "topCenter", "topRight", "centerLeft", "center", "centerRight",
                "bottomLeft", "bottomCenter", "bottomRight")) {
            SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of("anchor", anchor)));
            assertEquals(0, state.layout().offsetX(), anchor);
            assertEquals(0, state.layout().offsetY(), anchor);
        }
    }

    @Test void verticallyCenteredSectionsDefaultToZeroOffsetsAndAlignRowsToTheirEdge() {
        SectionState left = RenderModule.sectionState(new LuaTableValue(Map.of("anchor", "centerLeft")));
        SectionState right = RenderModule.sectionState(new LuaTableValue(Map.of("anchor", "centerRight")));

        assertEquals(Anchor.CENTER_LEFT, left.layout().anchor());
        assertEquals(0, left.layout().offsetX());
        assertEquals(0, left.layout().offsetY());
        assertEquals(RowAlignment.LEFT, left.layout().rowAlignment());
        assertEquals(Anchor.CENTER_RIGHT, right.layout().anchor());
        assertEquals(0, right.layout().offsetX());
        assertEquals(0, right.layout().offsetY());
        assertEquals(RowAlignment.RIGHT, right.layout().rowAlignment());
    }

    @Test void centerAnchorsDefaultToZeroHorizontalOffsetAndCenteredRows() {
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of("anchor", "topCenter")));

        assertEquals(Anchor.TOP_CENTER, state.layout().anchor());
        assertEquals(0, state.layout().offsetX());
        assertEquals(RowAlignment.CENTER, state.layout().rowAlignment());
        assertEquals(InlineAlignment.CENTER, state.layout().inlineAlignment());
        assertEquals(RowDirection.TOP_TO_BOTTOM, state.layout().rowDirection());
        assertTrue(state.layout().autoRowHeight());
        assertEquals(2, state.layout().rowSpacing());
        assertEquals(0, state.layout().inlineSpacing());
        assertEquals(0, state.layout().scaledInlineSpacing());
    }

    @Test void rightAnchorsDefaultToZeroHorizontalOffsetAndDeriveRightRowAlignment() {
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of("anchor", "bottomRight")));

        assertEquals(0, state.layout().offsetX());
        assertEquals(0, state.layout().offsetY());
        assertEquals(RowAlignment.RIGHT, state.layout().rowAlignment());
    }

    @Test void sectionDirectionsAndAlignmentCanBeOverridden() {
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of(
                "anchor", "bottomCenter",
                "rowAlign", "left",
                "inlineAlign", "bottom",
                "inlineDirection", "rightToLeft",
                "rowDirection", "bottomToTop"
        )));

        assertEquals(RowAlignment.LEFT, state.layout().rowAlignment());
        assertEquals(InlineAlignment.BOTTOM, state.layout().inlineAlignment());
        assertEquals(InlineDirection.RIGHT_TO_LEFT, state.layout().inlineDirection());
        assertEquals(RowDirection.BOTTOM_TO_TOP, state.layout().rowDirection());
    }

    @Test void sectionScaleMustBePositiveAndFinite() {
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("scale", 0))));
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("scale", Double.POSITIVE_INFINITY))));
    }

    @Test void sectionScaleIconScaleRowHeightAndSpacingAreIndependentOptions() {
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of(
                "scale", 2,
                "iconScale", 1.5,
                "rowHeight", 10,
                "rowSpacing", 3,
                "inlineSpacing", 2
        )));

        assertEquals(2f, state.layout().scale());
        assertEquals(1.5f, state.iconScale());
        assertEquals(10, state.layout().rowHeight());
        assertFalse(state.layout().autoRowHeight());
        assertEquals(20, state.layout().scaledRowHeight());
        assertEquals(3, state.layout().rowSpacing());
        assertEquals(4, state.layout().spacingAbove());
        assertEquals(2, state.layout().spacingBelow());
        assertEquals(6, state.layout().scaledRowSpacing());
        assertEquals(2, state.layout().inlineSpacing());
        assertEquals(4, state.layout().scaledInlineSpacing());
    }

    @Test void rowGapDefaultsToZeroAndCannotBeNegative() {
        assertEquals(0, RenderModule.sectionState(null).layout().rowGap());
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of("rowGap", 3)));
        assertEquals(3, state.layout().rowGap());
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("rowGap", -1))));
    }

    @Test void inlineGapDefaultsToZeroAndCannotBeNegative() {
        assertEquals(0, RenderModule.sectionState(null).layout().inlineGap());
        SectionState state = RenderModule.sectionState(new LuaTableValue(Map.of("inlineGap", 3)));
        assertEquals(3, state.layout().inlineGap());
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("inlineGap", -1))));
    }

    @Test void inlineSpacingDefaultsToZeroAndCannotBeNegative() {
        assertEquals(0, RenderModule.sectionState(null).layout().inlineSpacing());
        assertEquals(0, RenderModule.sectionState(new LuaTableValue(Map.of())).layout().inlineSpacing());
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("inlineSpacing", -1))));
    }

    @Test void automaticRowHeightIsTheDefaultAndCanBeRequestedExplicitly() {
        SectionState defaults = RenderModule.sectionState(null);
        SectionState explicit = RenderModule.sectionState(new LuaTableValue(Map.of("rowHeight", "auto")));

        assertTrue(defaults.layout().autoRowHeight());
        assertTrue(explicit.layout().autoRowHeight());
        assertEquals(12, explicit.layout().rowHeight());
    }

    @Test void iconScaleAndRowHeightMustBePositiveAndRowSpacingCannotBeNegative() {
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("iconScale", 0))));
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("rowHeight", 0))));
        assertThrows(IllegalArgumentException.class,
                () -> RenderModule.sectionState(new LuaTableValue(Map.of("rowSpacing", -1))));
    }
}
