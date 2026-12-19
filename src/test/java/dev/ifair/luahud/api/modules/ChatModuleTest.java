package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.core.DocumentationGenerator;
import com.google.gson.JsonParser;
import dev.ifair.luahud.compat.ChatText;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.TextModel;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import dev.ifair.luahud.render.pipeline.RenderTestAssertions;
import org.junit.jupiter.api.AfterEach;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.squiddev.cobalt.LuaError;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChatModuleTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }

    @AfterEach void clearRenderBuffer() { RenderBuffer.clear(); RenderModule.resetSection(); }

    private final List<Text> messages = new ArrayList<>();

    private ApiRegistry registry() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        ChatModule.register(api, messages::add, () -> null, TextModel.register(api).type());
        registry.freeze();
        return registry;
    }

    private CobaltRuntime runtime() throws LuaError {
        CobaltRuntime runtime = new CobaltRuntime(registry(), () -> {}, 0);
        runtime.start();
        return runtime;
    }

    @Test void bundledNotificationsUseNormalEventsAndClickableChat() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        ChatModule.register(api, messages::add, () -> null, models.text().type());
        RenderModule.register(registry, models);
        api.event("error", dev.ifair.luahud.api.models.ErrorModel.register(api).type(), "");
        api.event("reload", dev.ifair.luahud.api.LuaType.list(
                dev.ifair.luahud.api.models.ProfileModel.register(api).type()), "");
        registry.addEventFunctions();
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        try (var script = getClass().getResourceAsStream("/assets/luahud/lua/system/notifications.lua")) {
            assertNotNull(script);
            runtime.execute(script, "notifications.lua");
        }
        runtime.fireEvent("reload", List.of(new dev.ifair.luahud.profile.Profile("example", true, false, "")));
        runtime.fireEvent("error", new dev.ifair.luahud.error.ErrorEntry(42, "example", false, "tick", "oops", 1, 0, 0));
        runtime.fireEvent("error", new dev.ifair.luahud.error.ErrorEntry(42, "example", false, "tick", "oops", 2, 0, 0));
        assertEquals(1, messages.size());
        RenderTestAssertions.assertFirstText("example reloaded successfully!");
        Text view = messages.getFirst().getSiblings().get(1);
        assertNotNull(view.getStyle().getClickEvent());
        assertNotNull(view.getStyle().getHoverEvent());
    }

    @Test void modelValuesReachLocalChatWithTheirStyles() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var text = TextModel.register(api);
        var source = Text.literal("Player").formatted(Formatting.AQUA);
        api.root().value("styledName", text.type(), LuaDoc.NONE, () -> source);
        ChatModule.register(api, messages::add, () -> null, text.type());
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("""
                local name = lh.styledName
                name.bold = true
                lh.sendMessage(name:append(' joined'))
                """, "styled-model-chat");

        Text message = messages.getFirst();
        assertEquals("Player joined", message.getString());
        assertEquals(source.getStyle().withBold(true), message.getSiblings().getFirst().getStyle());
        assertTrue(message.getSiblings().get(1).getStyle().isEmpty());
    }

    @Test void stringsRemainLiteralIncludingJsonLookingTextAndSectionCodes() throws Exception {
        runtime().execute("lh.sendMessage('§aMerhaba'); lh.sendMessage('{\"text\":\"literal\"}')", "literal-chat");
        assertEquals("§aMerhaba", messages.getFirst().getString());
        assertEquals("{\"text\":\"literal\"}", messages.get(1).getString());
    }

    @Test void tablesPreserveNestedComponentsColorsAndStyleOverrides() throws Exception {
        runtime().execute("""
                lh.sendMessage({text='[LuaHUD] ', color='#12AB34', bold=true, extra={
                    {text='Hazır', bold=false, italic=true},
                    {text='!', color='gold'}
                }})
                """, "styled-chat");
        Text text = messages.getFirst();
        assertEquals("[LuaHUD] Hazır!", text.getString());
        assertEquals(0x12AB34, text.getStyle().getColor().getRgb());
        assertTrue(text.getStyle().isBold());
        assertFalse(text.getSiblings().getFirst().getStyle().isBold());
        assertTrue(text.getSiblings().getFirst().getStyle().isItalic());
        assertEquals(0xFFAA00, text.getSiblings().get(1).getStyle().getColor().getRgb());
    }

    @Test void modernEventsWorkInsideNestedTextOnEveryTarget() throws Exception {
        runtime().execute("""
                lh.sendMessage({text='', extra={{text='Kopyala',
                    click_event={action='copy_to_clipboard', value='örnek'},
                    hover_event={action='show_text', value={text='Açıklama', extra={{text='!'}}}}
                }}})
                """, "interactive-chat");
        Text text = messages.getFirst().getSiblings().getFirst();
        assertNotNull(text.getStyle().getClickEvent());
        assertNotNull(text.getStyle().getHoverEvent());
        //? if <1.21.5 {
        assertEquals("örnek", text.getStyle().getClickEvent().getValue());
        assertEquals("Açıklama!", text.getStyle().getHoverEvent()
                .getValue(net.minecraft.text.HoverEvent.Action.SHOW_TEXT).getString());
        //?} else {
        /*assertEquals("örnek", ((net.minecraft.text.ClickEvent.CopyToClipboard) text.getStyle().getClickEvent()).value());
        assertEquals("Açıklama!", ((net.minecraft.text.HoverEvent.ShowText) text.getStyle().getHoverEvent()).value().getString());
        *///?}
    }

    @Test void clickingNestedTextRunsItsOriginalLuaClosureUntilReload() throws Exception {
        CobaltRuntime runtime = runtime();
        runtime.execute("""
                local count = 0
                lh.sendMessage({text='', extra={
                    {text='First', click_event={action='run_lua', callback=function()
                        count = count + 1
                        lh.sendMessage('Clicked ' .. count)
                    end}},
                    {text='Second', click_event={action='run_lua', callback=function()
                        lh.sendMessage('Second callback')
                    end}}
                }})
                """, "lua-click");
        var children = messages.getFirst().getSiblings();
        var first = children.getFirst().getStyle();
        var second = children.get(1).getStyle();
        assertEquals(1, messages.size());
        assertNotEquals(first, second);
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var codec = net.minecraft.text.TextCodecs.CODEC;
        String encoded = codec.encodeStart(ops, children.getFirst()).getOrThrow().toString();
        var decodedCopy = codec.parse(ops, JsonParser.parseString(encoded)).getOrThrow();
        assertFalse(ChatText.runClickCallback(decodedCopy.getStyle()));
        assertTrue(ChatText.runClickCallback(first));
        assertTrue(ChatText.runClickCallback(second));
        assertTrue(ChatText.runClickCallback(first));
        assertEquals(List.of("FirstSecond", "Clicked 1", "Second callback", "Clicked 2"),
                messages.stream().map(Text::getString).toList());

        runtime.start();
        assertTrue(ChatText.runClickCallback(first));
        assertEquals(4, messages.size());
    }

    @Test void translationArgumentsRetainNumericAndBooleanTypes() throws Exception {
        runtime().execute("lh.sendMessage({translate='luahud.test.missing', fallback='%s / %s', with={42, true}})", "translated-chat");
        assertEquals("42 / true", messages.getFirst().getString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"nil", "42", "true", "{}", "{color='red'}",
                "{text='x', extra={[2]={text='gap'}}}",
                "{text='x', clickEvent={action='copy_to_clipboard', value='x'}}"})
    void invalidMessagesFailWithoutAddingChatEntries(String value) throws Exception {
        CobaltRuntime runtime = runtime();
        assertThrows(LuaError.class, () -> runtime.execute("lh.sendMessage(" + value + ")", "invalid-chat"), value);
        assertTrue(messages.isEmpty());
    }

    @Test void stubsExposeTheMessageTypeAndLocalOnlyBehavior() {
        String stub = StubGenerator.generate(registry());
        assertTrue(stub.contains("---@class ChatText"));
        assertTrue(stub.contains("---@field text? string Literal text"));
        assertTrue(stub.contains("---@field extra? (string | ChatText)[]"));
        assertTrue(stub.contains("---@field with? (string | ChatText | number | boolean)[]"));
        assertTrue(stub.contains("---@field click_event? ChatClickEvent"));
        assertTrue(stub.contains("---@field hover_event? ChatHoverEvent"));
        assertTrue(stub.contains("---@class ChatRunLua"));
        assertTrue(stub.contains("---@field callback function"));
        assertTrue(stub.contains("---@class ChatOpenUrl"));
        assertTrue(stub.contains("---@field url string HTTP or HTTPS URL"));
        assertTrue(stub.contains("---@class ChatShowText"));
        assertTrue(stub.contains("---@field value string | ChatText Tooltip text component"));
        assertTrue(stub.contains("---@param message string | Text | ChatText"));
        assertTrue(stub.contains("function lh.sendMessage(message) end"));
        assertTrue(stub.contains("never sends it to the server"));
    }

    @Test void documentationReferencesChatTextAndItsSchemaRetainsRecursiveFields() {
        var children = JsonParser.parseString(DocumentationGenerator.generate(registry()))
                .getAsJsonObject().getAsJsonObject("root").getAsJsonArray("children");
        var sendMessage = java.util.stream.StreamSupport.stream(children.spliterator(), false)
                .map(value -> value.getAsJsonObject())
                .filter(value -> value.get("name").getAsString().equals("sendMessage"))
                .findFirst().orElseThrow();
        assertEquals(JsonParser.parseString(
                "{kind:'union',alternatives:[{kind:'primitive',name:'string'},{kind:'reference',id:'Text'},{kind:'reference',id:'ChatText'}]}"),
                sendMessage.getAsJsonArray("parameters").get(0).getAsJsonObject().getAsJsonObject("type"));

        var text = dev.ifair.luahud.api.models.ChatTypes.text();
        var extra = text.inputFields().get("extra");
        assertEquals(dev.ifair.luahud.api.LuaType.Kind.LIST, extra.type().kind());
        assertEquals(dev.ifair.luahud.api.LuaType.Kind.UNION, extra.type().elementType().kind());
        assertEquals("string", extra.type().elementType().alternatives().get(0).displayName());
        assertSame(text, extra.type().elementType().alternatives().get(1));
        assertTrue(extra.optional());
    }

    @ParameterizedTest
    @ValueSource(strings = {
                "{text='x', colour='red'}",
                "{text='x', click_event={action='run_lua'}}",
                "{text='x', click_event={action='run_lua', callback='not a function'}}",
                "{text='x', extra={{text='y', colour='red'}}}",
                "{text='x', click_event={action='open_url', value='https://example.com'}}",
                "{text='x', hover_event={action='show_text', value={text='y', typo=true}}}",
                "{text='x', hover_event={action='show_entity', id='minecraft:pig'}}"})
    void schemasRejectInvalidNestedFieldsAndEventPayloads(String value) throws Exception {
        CobaltRuntime runtime = runtime();
        assertThrows(LuaError.class, () -> runtime.execute("lh.sendMessage(" + value + ")", "invalid-schema"), value);
        assertTrue(messages.isEmpty());
    }

    @Test void serverDependentContentAndActionsAreAbsentFromGeneratedTypes() {
        var fields = dev.ifair.luahud.api.models.ChatTypes.text().inputFields();
        String stub = StubGenerator.generate(registry());
        String docs = DocumentationGenerator.generate(registry());
        for (String name : List.of("score", "selector", "separator", "nbt", "interpret", "block", "entity", "storage")) {
            assertFalse(fields.containsKey(name), name);
        }
        for (String name : List.of("ChatScore", "ChatRunCommand", "ChatCustomClick", "ChatShowDialog")) {
            assertFalse(stub.contains(name), name);
            assertFalse(docs.contains(name), name);
        }
        assertTrue(stub.contains("ChatSuggestCommand"));
        assertTrue(stub.contains("ChatShowItem"));
        assertTrue(stub.contains("ChatShowEntity"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
                "{score={name='player', objective='test'}}",
                "{selector='@a'}",
                "{nbt='name', storage='minecraft:test'}",
                "{text='x', separator=' / '}",
                "{type='score', text='x'}",
                "{type='selector', text='x'}",
                "{type='nbt', text='x'}",
                "{text='x', click_event={action='run_command', command='/say test'}}",
                "{text='x', click_event={action='custom', id='minecraft:test'}}",
                "{text='x', click_event={action='show_dialog', dialog='minecraft:test'}}",
                "{text='x', extra={{selector='@a'}}}",
                "{text='x', hover_event={action='show_text', value={selector='@a'}}}"})
    void serverDependentContentAndActionsAreRejectedRecursively(String value) throws Exception {
        CobaltRuntime runtime = runtime();
        assertThrows(LuaError.class, () -> runtime.execute("lh.sendMessage(" + value + ")", "server-content"), value);
        assertTrue(messages.isEmpty());
    }

    @Test void suggestingACommandOnlyCreatesALocalClickAction() throws Exception {
        runtime().execute("lh.sendMessage({text='Öner', click_event={action='suggest_command', command='/help'}})", "local-suggestion");
        assertEquals(1, messages.size());
        assertNotNull(messages.getFirst().getStyle().getClickEvent());
    }
}
