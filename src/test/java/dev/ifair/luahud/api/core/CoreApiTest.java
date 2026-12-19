package dev.ifair.luahud.api.core;

import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.error.ErrorManager;
import dev.ifair.luahud.mixin.FishingBobberAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.StickyKeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.util.Language;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.squiddev.cobalt.LuaError;

class CoreApiTest {
    private ApiRegistry registry;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @BeforeEach
    void registerBuiltInApiWithoutAClient() {
        registry = new ApiRegistry(message -> { throw new AssertionError(message); });
        CoreApi.register(registry, null);
        registry.freeze();
    }

    @Test
    void getTranslationUsesTheCurrentLanguageOnEveryCallAndFallsBackToTheKey() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        Language original = Language.getInstance();
        try {
            Language.setInstance(language("Hello"));
            runtime.execute("first = lh.getTranslation('luahud.test.greeting')", "translation");
            assertEquals("Hello", runtime.global("first").checkString());

            Language.setInstance(language("Merhaba"));
            runtime.execute("second = lh.getTranslation('luahud.test.greeting'); missing = lh.getTranslation('luahud.test.missing')", "translation");
            assertEquals("Merhaba", runtime.global("second").checkString());
            assertEquals("luahud.test.missing", runtime.global("missing").checkString());
        } finally {
            Language.setInstance(original);
        }
    }

    @Test
    void getTranslationRequiresAKeyAndExposesItsSignatureInStubs() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        assertThrows(LuaError.class, () -> runtime.execute("lh.getTranslation()", "missing-key"));
        assertThrows(LuaError.class, () -> runtime.execute("lh.getTranslation({})", "invalid-key"));
        assertTrue(StubGenerator.generate(registry).contains("function lh.getTranslation(key) end"));
    }

    @Test
    void currentProfileAndItsMethodsAppearInStubs() {
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field profile Profile?"));
        assertTrue(stub.contains("---@field isHudPack boolean"));
        assertTrue(stub.contains("---@field getSetting fun(self: Profile, key: string)"));
        assertTrue(stub.contains("---@field setSetting fun(self: Profile, key: string, value:"));
        assertTrue(stub.contains("---@field getStored fun(self: Profile, key: string, default?:"));
        assertTrue(stub.contains("---@field setStored fun(self: Profile, key: string, value:"));
        assertTrue(stub.contains("---@field removeStored fun(self: Profile, key: string)"));
        assertFalse(registry.rootNode().children().containsKey("settings"));
        assertFalse(registry.rootNode().children().containsKey("storage"));
    }

    @Test
    void displayStatesAreExposedAsBooleanProperties() {
        var display = (ApiRegistry.NamespaceNode) registry.rootNode().children().get("display");
        for (String name : new String[]{"isPlayerListOpen", "isScreenOpen"}) {
            var property = (ApiRegistry.ValueNode) display.children().get(name);
            assertEquals(LuaType.Kind.BOOLEAN, property.type().kind());
        }
    }

    @Test
    void fishingExposesInactiveDefaultsAndAnOptionalEntity() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.fishing.isCast == false)
                assert(lh.fishing.isOpenWater == false)
                assert(lh.fishing.hasCaught == false)
                assert(lh.fishing.hooked == nil)
                """, "inactive-fishing");

        var fishing = (ApiRegistry.NamespaceNode) registry.rootNode().children().get("fishing");
        var hooked = (ApiRegistry.ValueNode) fishing.children().get("hooked");
        assertEquals(LuaType.Kind.OPTIONAL, hooked.type().kind());
        assertEquals("Entity", hooked.type().elementType().displayName());
    }

    @Test
    void fishingBobberReceivesClientMixin() {
        assertTrue(FishingBobberAccessor.class.isAssignableFrom(FishingBobberEntity.class));
    }

    @Test
    void fishingBiteCallbackReceivesNoArguments() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                lh.on("fishing-bite", function(...)
                    biteArguments = select("#", ...)
                end)
                """, "fishing-bite");
        runtime.fireEvent("fishing-bite");
        assertEquals(0, runtime.global("biteArguments").checkInteger());
    }

    @Test
    void sessionIconIsAnOptionalImageAndReturnsNilWithoutAWorld() throws Exception {
        var session = (ApiRegistry.NamespaceNode) registry.rootNode().children().get("session");
        var icon = (ApiRegistry.ValueNode) session.children().get("icon");
        assertEquals(LuaType.Kind.OPTIONAL, icon.type().kind());
        assertEquals("Image", icon.type().elementType().displayName());

        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(lh.session.icon == nil)", "session-icon");
    }

    @Test
    void sessionGetPlayersReplacesTheRootFunction() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(lh.getPlayers == nil and #lh.session.players == 0)", "session-get-players");
    }

    @Test
    void sessionModsExposeLoadedClientModMetadata() throws Exception {
        var expected = FabricLoader.getInstance().getModContainer("luahud").orElseThrow().getMetadata();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                for _, mod in ipairs(lh.session.mods) do
                    if mod.id == 'luahud' then
                        modName = mod.name
                        modVersion = mod.version
                        modDescription = mod.description
                        modAuthors = table.concat(mod.authors, '\\n')
                        break
                    end
                end
                """, "session-mods");
        assertEquals(expected.getName(), runtime.global("modName").checkString());
        assertEquals(expected.getVersion().getFriendlyString(), runtime.global("modVersion").checkString());
        assertEquals(expected.getDescription(), runtime.global("modDescription").checkString());
        assertEquals(String.join("\n", expected.getAuthors().stream().map(Person::getName).toList()),
                runtime.global("modAuthors").checkString());
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field mods Mod[]"));
        assertTrue(stub.contains("---@field description string"));
        assertTrue(stub.contains("---@field authors string[]"));
    }

    @Test
    void luaHudExtendsModAndExposesTypedErrorSnapshots() throws Exception {
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        String phase = "luahud-api-test";
        try {
            ErrorManager.withoutEvents(() -> ErrorManager.reportSystem(phase, "example error"));
            runtime.execute("""
                    local hud = lh.luahud
                    for _, mod in ipairs(lh.session.mods) do
                        if mod.id == 'luahud' then
                            assert(hud.id == mod.id and hud.name == mod.name and hud.version == mod.version)
                            assert(hud.description == mod.description)
                            assert(table.concat(hud.authors) == table.concat(mod.authors))
                        end
                    end
                    assert(type(hud.profiles) == "table")
                    function findError()
                        for _, err in ipairs(hud.errors) do
                            if err.phase == "luahud-api-test" then return err end
                        end
                    end
                    firstError = assert(findError())
                    assert(firstError.isNew and firstError.count == 1)
                    """, "luahud-api");
            ErrorManager.withoutEvents(() -> ErrorManager.reportSystem(phase, "example error"));
            runtime.execute("""
                    local err = assert(findError())
                    assert(err.id == firstError.id and err.count == 2 and not err.isNew)
                    assert(firstError.count == 1 and firstError.isNew)
                    """, "luahud-error-snapshot");
        } finally {
            ErrorManager.snapshot().stream().filter(error -> error.phase().equals(phase))
                    .forEach(error -> ErrorManager.dismiss(error.id()));
        }
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@class LuaHUD: Mod"));
        assertTrue(stub.contains("---@field luahud LuaHUD"));
        assertTrue(stub.contains("---@field profiles Profile[]"));
        assertTrue(stub.contains("---@field errors Error[]"));
        assertTrue(stub.contains("---@field loaded boolean"));
    }

    @Test
    void keybindLookupAndStubIncludeRegisteredActions() throws Exception {
        String id = "key.luahud.test";
        KeyBinding binding = new KeyBinding(id, InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_LEFT,
                //? if <1.21.9 {
                KeyBinding.INVENTORY_CATEGORY
                //?} else {
                /*KeyBinding.Category.INVENTORY
                *///?}
        );
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local binding = assert(lh.keys.getKeybind("key.luahud.test"))
                assert(binding.id == "key.luahud.test" and binding.name == lh.getTranslation(binding.id))
                assert(binding.key == "key.mouse.left" and binding.defaultKey == binding.key and binding.isDefault)
                assert(binding.keyName == lh.keys.getKeyName(binding.key))
                assert(#binding.categoryId > 0 and #binding.categoryName > 0)
                assert(lh.keys.getKeybind("key.luahud.missing") == nil)
                assert(lh.keys.getKeyName("key.keyboard") == nil)
                assert(not lh.keys.isDown(binding.key))
                """, "keybind");

        binding.setBoundKey(InputUtil.UNKNOWN_KEY);
        runtime.execute("""
                local binding = assert(lh.keys.getKeybind("key.luahud.test"))
                assert(binding.key == "key.keyboard.unknown")
                assert(binding.defaultKey == "key.mouse.left" and not binding.isDefault)
                """, "unbound-keybind");

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@alias KeybindId"));
        assertTrue(stub.contains("---| \"key.luahud.test\""));
        assertTrue(stub.contains("---@param id KeybindId"));
        assertTrue(stub.contains("function lh.keys.getKeybind(id) end"));
    }

    @Test
    void keybindActiveFollowsHoldAndToggleModes() throws Exception {
        boolean[] toggleMode = {false};
        var binding = new StickyKeyBinding("key.luahud.testActive", GLFW.GLFW_KEY_K,
                //? if <1.21.9 {
                KeyBinding.INVENTORY_CATEGORY, () -> toggleMode[0]
                //?} else {
                /*KeyBinding.Category.INVENTORY, () -> toggleMode[0], false
                *///?}
        );
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("binding = assert(lh.keys.getKeybind('key.luahud.testActive'))", "keybind-lookup");

        binding.setPressed(true);
        runtime.execute("assert(binding.active == true)", "held-keybind");
        binding.setPressed(false);
        runtime.execute("assert(binding.active == false)", "released-keybind");

        toggleMode[0] = true;
        binding.setPressed(true);
        binding.setPressed(false);
        runtime.execute("assert(binding.active == true)", "toggled-keybind");
        binding.setPressed(true);
        runtime.execute("assert(binding.active == false)", "untoggled-keybind");
    }

    @Test
    void stubSuggestsPhysicalKeysForFunctionsModelsAndEvents() {
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@alias KeyId\n"));
        assertTrue(stub.contains("---| \"key.keyboard.x\""));
        assertTrue(stub.contains("---| \"key.mouse.left\""));
        assertTrue(stub.contains("---| \"key.keyboard.unknown\""));
        assertTrue(stub.contains("---@field key KeyId"));
        assertTrue(stub.contains("---@field defaultKey KeyId"));
        for (String function : new String[]{"isDown", "getKeyName"}) {
            int end = stub.indexOf("function lh.keys." + function + "(key) end");
            assertTrue(end >= 0);
            int start = stub.lastIndexOf("\n\n", end);
            assertTrue(stub.substring(start + 2, end).contains("---@param key KeyId"));
        }
        for (String function : new String[]{"onPress", "onRelease"}) {
            int end = stub.indexOf("function lh.keys." + function + "(key, callback) end");
            assertTrue(end >= 0);
            int start = stub.lastIndexOf("\n\n", end);
            String signature = stub.substring(start + 2, end);
            assertTrue(signature.contains("---@param key KeyId"));
            assertTrue(signature.contains("---@param callback fun()"));
        }
        assertTrue(stub.contains("fun(event: \"key-press\", callback: fun(event: KeyId))"));
        assertTrue(stub.contains("fun(event: \"key-release\", callback: fun(event: KeyId))"));
    }

    private static Language language(String greeting) {
        return new Language() {
            @Override public String get(String key, String fallback) {
                return hasTranslation(key) ? greeting : fallback;
            }
            @Override public boolean hasTranslation(String key) {
                return key.equals("luahud.test.greeting");
            }
            @Override public boolean isRightToLeft() { return false; }
            @Override public OrderedText reorder(StringVisitable text) { return OrderedText.EMPTY; }
        };
    }

    @ParameterizedTest
    @CsvSource({"getTargetBlock, Block", "getTargetEntity, Entity", "getTargetFluid, Fluid"})
    void facingTargetsAreFunctionsWithOptionalBlockDistances(String name, String model) throws Exception {
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("function lh.facing." + name + "(maxDistance, xray) end"));
        assertTrue(stub.contains("---@param maxDistance? number"));
        assertTrue(stub.contains("---@param xray? boolean"));
        var facing = (ApiRegistry.NamespaceNode) registry.rootNode().children().get("facing");
        assertFalse(facing.children().containsKey("targetBlock"));
        assertFalse(facing.children().containsKey("targetEntity"));
        var function = (ApiRegistry.FunctionNode) facing.children().get(name);
        assertEquals(LuaType.Kind.OPTIONAL, function.returnType().kind());
        assertEquals(model, function.returnType().elementType().displayName());

        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(lh.facing." + name + "(0) == nil)", "zero-distance");
        for (String xray : new String[]{"nil", "false", "true"}) {
            runtime.execute("assert(lh.facing." + name + "(0, " + xray + ") == nil)", "zero-distance-xray");
        }
        assertThrows(LuaError.class, () -> runtime.execute("lh.facing." + name + "(0, {})", "invalid-xray"));
        for (String distance : new String[]{"-1", "math.huge", "-math.huge", "0/0", "{}"}) {
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.facing." + name + "(" + distance + ")", "invalid-distance"), distance);
            assertThrows(LuaError.class, () -> runtime.execute(
                    "lh.facing." + name + "(" + distance + ", true)", "invalid-distance-xray"), distance);
        }
    }

    @ParameterizedTest
    @CsvSource({"reload, Profile[]", "tick, nil", "render, nil", "item-pickup, ItemStack", "item-drop, ItemStack", "fishing-bite, nil",
            "damage, Damage", "attack, Damage", "death, Death", "kill, Death", "error, Error"})
    void builtInEventsHaveMatchingRegistryAndLuaOverloads(String name, String payload) {
        var event = registry.event(name);
        boolean hasPayload = !payload.equals("nil");

        assertEquals("luahud", event.providerId());
        assertEquals(hasPayload, event.hasPayload());
        assertEquals(name.equals("reload") ? "list" : payload, event.payloadType().displayName());
        if (hasPayload) {
            var modelType = name.equals("reload") ? event.payloadType().elementType() : event.payloadType();
            assertEquals(LuaType.Kind.MODEL, modelType.kind());
            assertTrue(registry.models().contains(modelType.model()));
        }
        String callback = hasPayload ? "fun(event: " + payload + ")" : "fun()";
        String stub = StubGenerator.generate(registry);
        if (name.equals("attack")) {
            assertTrue(stub.contains("---@param event \"attack\""));
            assertTrue(stub.contains("---@param callback " + callback));
        } else {
            assertTrue(stub.contains("---@overload fun(event: \"" + name + "\", callback: " + callback + ")"));
        }
        assertFalse(stub.contains("---@param event string"));
    }

    @ParameterizedTest
    @CsvSource({
            "Death, x, number, false", "Death, y, number, false", "Death, z, number, false",
            "Death, dimension, string, false", "Death, message, Text, false",
            "Damage, victim, Entity, true", "Death, victim, Entity, true",
            "Death, damageType, string, false", "Death, attacker, Entity, true", "Death, weapon, ItemStack, true",
            "Error, id, number, false", "Error, group, string, false", "Error, system, boolean, false",
            "Error, phase, string, false", "Error, line, integer, false", "Error, message, string, false",
            "Error, count, integer, false", "Error, isNew, boolean, false"
    })
    void eventFieldsBelongToTheExpectedModel(String model, String name, String type, boolean optional) {
        var definition = registry.models().stream().filter(value -> value.name().equals(model)).findFirst().orElseThrow();
        var field = definition.fields().stream().filter(value -> value.name().equals(name)).findFirst().orElseThrow();

        assertEquals(type, field.type().displayName());
        assertEquals(optional, field.optional());
    }
}
