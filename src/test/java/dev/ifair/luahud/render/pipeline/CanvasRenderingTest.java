package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.modules.RenderModule;
import dev.ifair.luahud.compat.ChatText;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.render.layout.Anchor;
import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.SectionLayout;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CanvasRenderingTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }

    @Test void itemTextKeepsItsStylesThroughAppendAndBothDrawingModes() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        RenderModule.register(registry, models);

        var item = new ItemStack(Items.STONE);
        Text styledName = ChatText.decode(Map.of("text", "Ore", "bold", false,
                "color", "#123456", "font", "minecraft:alt"), null);
        item.set(DataComponentTypes.CUSTOM_NAME, styledName);
        api.root().value("item", models.itemStack().type(), LuaDoc.NONE, () -> item);
        api.root().value("suffix", models.text().type(), LuaDoc.NONE, () -> Text.literal("!").formatted(Formatting.GOLD));

        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local name = lh.item.name
                assert(name:plain() == 'Ore' and name.color == '#123456' and not name.bold)
                assert(name.font == 'minecraft:alt' and lh.item.nameText == nil)
                name.bold = true
                local combined = name:append(' '):append(lh.suffix)
                assert(combined:plain() == 'Ore !' and name:plain() == 'Ore' and lh.suffix:plain() == '!')
                lh.drawln(combined, {color='#FF0000'})
                name.bold = nil
                assert(not lh.item.name.bold and not name.bold)
                local invalid = lh.item.name
                invalid.bold = {}
                local ok, error = pcall(lh.draw, invalid)
                assert(not ok and error:find('bold'))
                lh.draw(42)
                lh.canvas({width=100,height=40}, function(canvas)
                    canvas:text(0, 0, name)
                    name.bold = true
                    canvas:text(0, 10, name)
                end)
                """, "styled-item-name");

        var rows = RenderBuffer.sections().getFirst().rows();
        var line = (RenderElement.Text) rows.getFirst().entries().getFirst().element();
        assertEquals(0xFFFF0000, line.textColor());
        Text combined = assertInstanceOf(RenderText.Formatted.class, line.value()).value();
        Text firstPart = combined.getSiblings().getFirst();
        assertEquals(styledName.getStyle().withBold(true), firstPart.getSiblings().getFirst().getStyle());
        assertTrue(firstPart.getSiblings().get(1).getStyle().isEmpty());
        assertEquals(Formatting.GOLD.getColorValue(), combined.getSiblings().get(1).getStyle().getColor().getRgb());

        var number = (RenderElement.Text) rows.get(1).entries().getFirst().element();
        assertEquals(new RenderText.Literal("42"), number.value());
        var commands = rootCanvas(1).drawing().commands();
        var original = (CanvasDrawing.Content) commands.getFirst();
        assertEquals(new RenderText.Formatted(styledName), ((RenderElement.Text) original.element()).value());
        var edited = (CanvasDrawing.Content) commands.get(1);
        assertEquals(new RenderText.Formatted(styledName.copy().setStyle(styledName.getStyle().withBold(true))),
                ((RenderElement.Text) edited.element()).value());
    }

    @Test void opacityMultipliesAcrossSectionsAndInlineCanvases() throws Exception {
        var runtime = runtime();
        runtime.execute("lh.section({opacity=0.5}); lh.draw('a',{opacity=0.5}); lh.draw('b'); "
                + "lh.canvas({inline=true,width=20,height=20,opacity=0.5}, function(c) "
                + "c:text(0,0,'c',{opacity=0.5}); c:rect(0,0,2,2,{opacity=0.5}) "
                + "end); lh.draw('d'); lh.section(); lh.draw('e')", "opacity");
        var elements = RenderTestAssertions.elements(RenderBuffer.sections().getFirst().rows().getFirst());
        assertEquals(0.25f, elements.get(0).opacity());
        assertEquals(0.5f, elements.get(1).opacity());
        var canvas = ((RenderElement.Canvas) elements.get(2)).drawing();
        assertEquals(0.25f, canvas.opacity());
        assertEquals(0.5f, ((CanvasDrawing.Content) canvas.commands().get(0)).element().opacity());
        assertEquals(0.5f, ((CanvasDrawing.Faded) canvas.commands().get(1)).opacity());
        assertEquals(0.5f, elements.get(3).opacity());
        assertEquals(1, RenderBuffer.sections().get(1).rows().getFirst().entries().getFirst().element().opacity());
    }

    @Test void invertBlendingSurvivesRecordingSectionAndCanvasTextures() {
        var id = net.minecraft.util.Identifier.of("test", "image.png");
        RenderBuffer.add(new RenderElement.Texture(id, 1, 0, 0, 0, 0.5f, null, true),
                CanvasTransform.IDENTITY, false);
        var textures = RenderTestAssertions.elements(RenderBuffer.sections().getFirst().rows().getFirst());
        var texture = (RenderElement.Texture) textures.getFirst();
        assertTrue(texture.invertBlend());
        assertEquals(0.5f, texture.opacity());

        var layout = SectionLayout.defaults(Anchor.TOP_LEFT, 0, 0);
        var canvas = new CanvasDrawing(20, 20, 1, true, true);
        canvas.addImage(id, 2, 2, 1, 1, 0, 0, 1, 1,
                0, 0, 0, 0, false, true, CanvasTransform.IDENTITY, 0.5f);
        RenderBuffer.addCanvas(layout, canvas, false, null, null);
        var faded = (CanvasDrawing.Faded) rootCanvas(1).drawing().commands().getFirst();
        var image = (CanvasDrawing.Image) faded.command();
        assertEquals(0.5f, faded.opacity());
        assertTrue(image.invertBlend());
    }

    @Test void opacityRejectsValuesOutsideUnitInterval() throws Exception {
        var runtime = runtime();
        for (String value : List.of("-0.1", "1.1", "0/0", "math.huge")) {
            assertThrows(LuaError.class, () -> runtime.execute("lh.section({opacity=" + value + "})", "opacity"));
            assertThrows(LuaError.class, () -> runtime.execute("lh.draw('a',{opacity=" + value + "})", "opacity"));
        }
    }

    @AfterEach void clear() { RenderBuffer.clear(); RenderModule.resetSection(); }

    private static CobaltRuntime runtime() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        api.event("tick", "");
        api.event("render", "");
        registry.addEventFunctions();
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        return runtime;
    }

    private static RenderElement.Canvas rootCanvas(int index) { return RenderBuffer.sections().get(index).canvas(); }

    @Test void recordsCommandsAndSnapshotsOptions() throws Exception {
        var runtime = runtime();
        runtime.execute("""
                lh.canvas({width=100,height=40,textShadow=false}, function(c)
                    local o = {scale=2,rotation=30}
                    c:text(2.5,3,'A',o)
                    o.scale = 99
                    c:rect(0,0,20,6,{color='#80FF0000'})
                    c:text(8,0,'B',{color='#FF0000',shadow=true})
                end)
                """, "canvas");
        var canvas = rootCanvas(0).drawing();
        assertEquals(3, canvas.commands().size());
        var first = (CanvasDrawing.Content) canvas.commands().getFirst();
        assertEquals(2.5f, first.transform().x());
        assertEquals(3f, first.transform().y());
        assertEquals(2, first.transform().scale());
        assertEquals(30, first.transform().rotation());
        assertEquals(0, first.element().backgroundColor());
        assertFalse(((RenderElement.Text) first.element()).shadow());
        assertInstanceOf(CanvasDrawing.Mesh.class, canvas.commands().get(1));
        var last = (CanvasDrawing.Content) canvas.commands().get(2);
        assertEquals(8, last.transform().x());
        var lastText = (RenderElement.Text) last.element();
        assertTrue(lastText.shadow());
        assertEquals(0xFFFF0000, lastText.textColor());
    }

    @Test void sectionAndElementRotationsUseTheirOwnPivotsAfterLayout() throws Exception {
        runtime().execute("""
                lh.section({anchor='topLeft', offsetX=10, offsetY=20, scale=2,
                            rotation=90, originX=3, originY=4})
                lh.draw('A', {offsetX=1.25, offsetY=-0.5, rotation=30, originX=2, originY=3})
                lh.draw('B')
                lh.section()
                lh.draw('C')
                """, "section-rotation");

        var elements = new RenderLayoutEngine().layout(
                RenderBuffer.sections(), (element, scale) -> 10, (element, scale) -> 8, 100, 100).elements();
        var first = elements.getFirst();
        assertEquals(17, first.contentX());
        assertEquals(23, first.contentY());
        assertEquals(new CanvasTransform(0, 0, 1, 90, 16, 28), first.sectionRotation());
        assertEquals(new CanvasTransform(0, 0, 1, 30, 21, 29), first.elementRotation());

        var second = elements.get(1);
        assertEquals(24, second.contentX());
        assertEquals(first.sectionRotation(), second.sectionRotation());
        assertSame(CanvasTransform.IDENTITY, second.elementRotation());
        assertSame(CanvasTransform.IDENTITY, elements.getLast().sectionRotation());
    }

    @Test void oldCanvasCoordinatesAndNonFiniteSectionRotationsAreRejected() throws Exception {
        var runtime = runtime();
        for (String field : List.of("x", "y", "offsetX", "offsetY")) {
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.canvas({width=10,height=10}, function(c) c:text(0,0,'A',{" + field + "=1}) end)",
                    "removed-coordinate"));
        }
        for (String field : List.of("rotation", "originX", "originY")) {
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.section({" + field + "=0/0})", "invalid-section-rotation"));
        }
    }

    @Test void inlineCanvasResumesSameRowAndSectionStyle() throws Exception {
        var runtime = runtime();
        runtime.execute("lh.section({textColor='#FF00FF00'}); lh.draw('before'); "
                + "lh.canvas({inline=true,width=80,height=8,scale=2}, function(c) c:text(0,0,'inside') end); "
                + "lh.draw('after')", "inline");
        var sections = RenderBuffer.sections();
        assertEquals(1, sections.size());
        var elements = RenderTestAssertions.elements(sections.getFirst().rows().getFirst());
        assertEquals(3, elements.size());
        var canvas = (RenderElement.Canvas) elements.get(1);
        assertEquals(160, RenderElementMeasurer.width(canvas, null, 1));
        assertEquals(16, RenderElementMeasurer.height(canvas, null, 1));
        assertEquals(0xFF00FF00, ((RenderElement.Text) elements.get(2)).textColor());
        assertEquals(0xFFFFFFFF, ((RenderElement.Text) ((CanvasDrawing.Content)
                canvas.drawing().commands().getFirst()).element()).textColor());
    }

    @Test void rootCanvasUsesExactBoundsWithoutRowPadding() throws Exception {
        var runtime = runtime();
        runtime.execute("lh.canvas({anchor='bottomRight',offsetX=7,offsetY=9,width=100,height=40,scale=2}, function(c) "
                + "c:rect(-50,-50,500,500) end)", "anchor");
        var layout = new RenderLayoutEngine().layout(RenderBuffer.sections(),
                (e, s) -> RenderElementMeasurer.width(e, null, s),
                (e, s) -> RenderElementMeasurer.height(e, null, s), 400, 240);
        var positioned = layout.elements().getFirst();
        assertEquals(193, positioned.contentX());
        assertEquals(151, positioned.contentY());
        assertEquals(200, positioned.backgroundWidth());
        assertEquals(80, positioned.rowHeight());
        assertTrue(rootCanvas(0).drawing().clip);
    }

    @Test void centerRightCanvasUsesItsScaledHeightAndSignedVerticalOffset() throws Exception {
        var runtime = runtime();
        runtime.execute("lh.canvas({anchor='centerRight',offsetX=7,offsetY=-9,width=100,height=40,scale=2}, function(c) "
                + "c:rect(0,0,10,10) end)", "anchor");
        var layout = new RenderLayoutEngine().layout(RenderBuffer.sections(),
                (e, s) -> RenderElementMeasurer.width(e, null, s),
                (e, s) -> RenderElementMeasurer.height(e, null, s), 400, 240);
        var positioned = layout.elements().getFirst();

        assertEquals(193, positioned.contentX());
        assertEquals(71, positioned.contentY());
        assertEquals(80, positioned.rowHeight());
    }

    @Test void centerAnchorPlacesSectionsAndCanvasesAtTheScreenCenterWithSignedOffsets() throws Exception {
        var runtime = runtime();
        runtime.execute("""
                lh.section({anchor='center', offsetX=7, offsetY=-9})
                lh.drawItem('minecraft:stone', {newLine=true})
                lh.drawItem('minecraft:stone')
                lh.drawItem('minecraft:stone')
                lh.canvas({anchor='center', offsetX=7, offsetY=-9, width=100, height=40, scale=2}, function(c)
                    c:rect(0,0,10,10)
                end)
                """, "anchor");
        var elements = new RenderLayoutEngine().layout(RenderBuffer.sections(),
                (e, s) -> RenderElementMeasurer.width(e, null, s),
                (e, s) -> RenderElementMeasurer.height(e, null, s), 400, 240).elements();

        assertEquals(199, elements.get(0).backgroundX());
        assertEquals(97, elements.get(0).backgroundY());
        assertEquals(193, elements.get(1).backgroundX());
        assertEquals(111, elements.get(1).backgroundY());
        assertEquals(107, elements.get(3).contentX());
        assertEquals(71, elements.get(3).contentY());
    }

    @Test void invocationStateRestoresAnOpenCanvasAcrossNestedEvents() throws Exception {
        // A nested event is fired through the registry's publisher, as addons do.
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        api.event("nested", "");
        api.event("tick", "");
        var publish = api.root().function("publishNested", dev.ifair.luahud.api.LuaType.nil(), "");
        CobaltRuntime[] holder = new CobaltRuntime[1];
        publish.call(args -> { holder[0].fireEvent("nested"); return null; });
        registry.addEventFunctions();
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        holder[0] = new CobaltRuntime(registry, () -> {}, 0);
        holder[0].start();
        holder[0].execute("""
                lh.on('nested', function()
                    lh.canvas({width=5,height=5}, function(c) c:text(0,0,'nested') end)
                end)
                lh.on('tick', function()
                    lh.canvas({width=100,height=20}, function(c)
                        c:text(0,0,'before')
                        lh.publishNested()
                        c:text(0,10,'after')
                    end)
                end)
                """, "nested");
        holder[0].fireEvent("tick");
        assertEquals(2, RenderBuffer.sections().size());
        assertEquals(1, rootCanvas(0).drawing().commands().size());
        assertEquals(2, rootCanvas(1).drawing().commands().size());
    }

    @Test void canvasReceiverExpiresAndSectionDrawingKeepsItsOwnTarget() throws Exception {
        runtime().execute("""
                local saved
                lh.section()
                lh.draw('a')
                lh.canvas({width=10,height=10}, function(c)
                    saved = c
                    c:text(0,0,'canvas')
                    lh.drawln('b')
                end)
                assert(not pcall(function() saved:text(0,0,'expired') end))
                lh.draw('c')
                """, "scope");
        var sections = RenderBuffer.sections();
        assertEquals(2, sections.size());
        var rows = sections.getFirst().rows();
        assertEquals(2, rows.size());
        var firstRow = RenderTestAssertions.elements(rows.getFirst());
        assertEquals(List.of(new RenderText.Literal("a"), new RenderText.Literal("b")),
                firstRow.stream().map(e -> ((RenderElement.Text) e).value()).toList());
        assertEquals(new RenderText.Literal("c"), ((RenderElement.Text) rows.getLast().entries().getFirst().element()).value());
        assertEquals(1, rootCanvas(1).drawing().commands().size());
    }

    @Test void coroutineCanResumeDrawingDuringTheSameInvocation() throws Exception {
        runtime().execute("""
                local thread = coroutine.create(function()
                    lh.canvas({width=20,height=20}, function(c)
                        c:line(0,0,5,5)
                        coroutine.yield('drawing')
                        c:circle(8,8,4)
                        c:arc(8,8,4,0,90)
                        c:gradient(0,0,20,20,{fromColor='#000000',toColor='#FFFFFF'})
                    end)
                end)
                local ok, result = coroutine.resume(thread)
                assert(ok, result)
                assert(result == 'drawing')
                assert(coroutine.resume(thread))
                """, "coroutine");
        var commands = rootCanvas(0).drawing().commands();
        assertEquals(4, commands.size());
        commands.forEach(command -> assertInstanceOf(CanvasDrawing.Mesh.class, command));
    }

    @Test void validatesCanvasOnlyOptionsAndGeometryWithoutCorruptingFollowingInvocations() throws Exception {
        var runtime = runtime();
        runtime.execute("""
                assert(lh.endCanvas == nil)
                assert(lh.drawRect == nil and lh.drawGradient == nil and lh.drawLine == nil)
                assert(lh.drawCircle == nil and lh.drawArc == nil)
                """, "removed-functions");
        for (String script : List.of(
                "lh.canvas({width=10,height=10})",
                "lh.canvas({width=10,height=10}, true)",
                "lh.canvas({width=0,height=10}, function() end)",
                "lh.canvas({width=-1,height=10}, function() end)",
                "lh.canvas({width=0/0,height=10}, function() end)",
                "lh.canvas({width=math.huge,height=10}, function() end)",
                "lh.canvas({inline=true,width=10,height=10,id='invalid'}, function() end)",
                "lh.canvas({inline=true,width=10,height=10,anchor='topRight'}, function() end)",
                "lh.canvas({width=10,height=10}, function(c) c:text(0,0,'a',{newLine=true}) end)",
                "lh.canvas({width=10,height=10}, function(c) c:rect(0,0,-1,1) end)",
                "lh.canvas({width=10,height=10}, function(c) c:circle(0,0,-1) end)",
                "lh.canvas({width=10,height=10}, function(c) c:text(0,0,'a',{scale=0}) end)")) {
            assertThrows(LuaError.class, () -> runtime.execute(script, "invalid"), script);
        }
        runtime.execute("lh.draw('works')", "valid");
        assertEquals(1, RenderBuffer.sections().size());
    }

    @Test void callbackRefreshAndSharedIdsApplyToCanvases() throws Exception {
        var runtime = runtime();
        runtime.execute("""
                lh.on('tick', function()
                    lh.canvas({id='same',width=10,height=10}, function(c) c:text(0,0,'tick') end)
                end)
                lh.on('render', function()
                    lh.canvas({id='same',width=20,height=20}, function(c) c:text(0,0,'render') end)
                end)
                """, "callbacks");
        runtime.fireEvent("tick");
        runtime.fireEvent("render");
        assertEquals(1, RenderBuffer.sections().size());
        assertEquals(20, rootCanvas(0).drawing().width);
        runtime.fireEvent("tick");
        assertEquals(1, RenderBuffer.sections().size());
        assertEquals(10, rootCanvas(0).drawing().width);
    }

    @Test void timedCanvasKeepsItsOwnLifetimeAndInlineCanvasExpiresWithItsSection() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var queue = new RenderQueue(clock::get);
        var layout = SectionLayout.defaults(Anchor.TOP_LEFT, 0, 0);
        Object owner = new Object();
        queue.beginInvocation(owner);
        queue.beginSection(layout, "section", 2.0);
        queue.addCanvas(layout, new CanvasDrawing(20, 10, 1, true, true), true, null, null);
        queue.addCanvas(layout, new CanvasDrawing(50, 30, 1, false, true), false, "canvas", 5.0);
        queue.endInvocation();
        queue.beginInvocation(owner);
        queue.endInvocation();
        assertEquals(2, queue.sections().size());
        clock.set(2_000_000_000L);
        assertTrue(queue.expire());
        assertEquals(1, queue.sections().size());
        assertFalse(queue.sections().getFirst().canvas().drawing().clip);
        clock.set(5_000_000_000L);
        assertTrue(queue.expire());
        assertTrue(queue.sections().isEmpty());
    }

    @Test void failedCanvasDoesNotReplaceExistingIdAndItsReceiverExpires() throws Exception {
        var runtime = runtime();
        runtime.execute("""
                lh.canvas({id='hidden',width=10,height=10,visible=false}, function(c) c:text(0,0,'hidden') end)
                local saved
                local ok, reason = pcall(function()
                    lh.canvas({id='hidden',width=20,height=20}, function(c)
                        saved = c
                        c:text(0,0,'partial')
                        error('stop')
                    end)
                end)
                assert(not ok and string.find(reason, 'stop'))
                assert(not pcall(function() saved:text(0,0,'expired') end))
                lh.draw('normal')
                """, "failure");
        assertEquals(2, RenderBuffer.sections().size());
        assertFalse(rootCanvas(0).drawing().visible);
        assertEquals(10, rootCanvas(0).drawing().width);
        assertEquals(new RenderText.Literal("normal"), ((RenderElement.Text) RenderBuffer.sections().getLast().rows()
                .getFirst().entries().getFirst().element()).value());
    }

    @Test void exportsCanvasSchemasAndFunctions() {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        RenderModule.register(registry, CoreModels.register(api));
        registry.freeze();
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("function lh.canvas(options, draw)"));
        assertTrue(stub.contains("---@param draw fun(canvas: Canvas)"));
        assertTrue(stub.contains("---@class Canvas\n"));
        for (String name : List.of("text", "stack", "item", "block", "entity", "image", "rect", "gradient", "line", "circle", "arc")) {
            assertTrue(stub.contains("---@field " + name + " fun(self: Canvas, "), name);
        }
        assertFalse(stub.contains("function lh.endCanvas("));
        assertFalse(stub.contains("function lh.drawRect("));
        assertTrue(stub.contains("---@class CanvasOptions"));
        assertTrue(stub.contains("---@class TextureRegion"));
        assertTrue(stub.contains("---@class NineSlice"));
        assertTrue(stub.contains("---@return number\n---@return number\nfunction lh.measureText(text, options) end"));
        assertFalse(stub.contains("---@class TextDimensions"));
    }
}
