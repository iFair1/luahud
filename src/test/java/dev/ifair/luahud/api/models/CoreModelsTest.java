package dev.ifair.luahud.api.models;

import com.google.gson.JsonParser;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.DocumentationGenerator;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.modules.PlayerModule;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.passive.HorseEntity;
import net.minecraft.entity.passive.DonkeyEntity;
import net.minecraft.entity.passive.MuleEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.mob.SkeletonHorseEntity;
import net.minecraft.entity.mob.ZombieHorseEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryBuilder;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.text.Text;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.squiddev.cobalt.LuaError;

import java.util.EnumMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CoreModelsTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void registryIdAliasesAppearOnModelsPlayerAndInputs() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        PlayerModule.register(api, null, models, DeathModel.register(api, models));
        var capture = api.root().function("capture", LuaType.nil(), "");
        capture.parameter("effect", models.statusEffect().inputType(), "");
        capture.call(args -> null);
        registry.freeze();
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@alias ItemId\n"));
        assertTrue(stub.contains("---| \"minecraft:diamond\"\n"));
        assertTrue(stub.contains("---@alias BlockId\n"));
        assertTrue(stub.contains("---@alias EntityTypeId\n"));
        assertTrue(stub.contains("---@alias StatusEffectId\n"));
        assertTrue(stub.contains("---@alias EnchantmentId\n"));
        assertTrue(stub.contains("---| \"minecraft:sharpness\"\n"));
        assertTrue(stub.contains("---@field enchantments? table<EnchantmentId, integer>"));
        assertTrue(stub.contains("---@field effects table<StatusEffectId, StatusEffect>"));
        for (var effectId : net.minecraft.registry.Registries.STATUS_EFFECT.getIds()) {
            assertTrue(stub.contains("---| \"" + effectId + "\"\n"));
        }
        assertTrue(stub.contains("---@field id StatusEffectId Namespaced status effect ID"));
        String effectInput = stub.substring(stub.indexOf("---@class StatusEffectInput\n"));
        effectInput = effectInput.substring(0, effectInput.indexOf("\n\n"));
        assertTrue(effectInput.contains("---@field id StatusEffectId Namespaced status effect ID"));
        assertTrue(stub.contains("---@field id ItemId Namespaced item ID"));
        assertTrue(stub.contains("---@field id BlockId Namespaced block ID"));
        assertTrue(stub.contains("---@field id EntityTypeId Namespaced entity type"));
        assertTrue(stub.contains("---@class Player: Entity"));
        var enchantmentIds = net.minecraft.registry.BuiltinRegistries.createWrapperLookup()
                //? if <1.21.2 {
                .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
                //?} else {
                /*.getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
                *///?}
                .streamKeys()
                .map(key -> key.getValue().toString()).sorted().toList();
        assertEquals(enchantmentIds, RegistryIds.ENCHANTMENT.stringValues());
        assertEquals(net.minecraft.registry.Registries.ITEM.getIds().size(), RegistryIds.ITEM.stringValues().size());
        assertEquals(net.minecraft.registry.Registries.STATUS_EFFECT.getIds().size(), RegistryIds.STATUS_EFFECT.stringValues().size());
    }

    @Test void statusEffectUsesDeclaredDurationNamesAndPreservesInfinity() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        AtomicReference<StatusEffectInstance> result = new AtomicReference<>();
        var capture = api.root().function("capture", LuaType.nil(), "");
        var argument = capture.parameter("effect", models.statusEffect().inputType(), "");
        capture.call(args -> { result.set(args.get(argument)); return null; });
        api.root().value("effect", models.statusEffect().type(), LuaDoc.NONE,
                () -> new StatusEffectInstance(StatusEffects.SPEED, -1, 2));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("lh.capture({id='minecraft:speed', durationInSeconds=3})", "seconds");
        assertEquals(60, result.get().getDuration());
        assertEquals(0, result.get().getAmplifier());
        runtime.execute("lh.capture({id='minecraft:speed', durationInTicks=31, durationInSeconds=3, level=2})", "ticks");
        assertEquals(31, result.get().getDuration());
        assertEquals(1, result.get().getAmplifier());
        runtime.execute("seconds=lh.effect.durationInSeconds; lh.capture({id='minecraft:speed', durationInSeconds=-1})", "infinite");
        assertEquals(-1, runtime.global("seconds").checkInteger());
        assertEquals(-1, result.get().getDuration());
        runtime.execute("lh.capture({id='minecraft:speed', name='Speed', extra=true})", "wide-effect");
        assertEquals(0, result.get().getDuration());
    }

    @Test void statusEffectExposesAndAcceptsShownParticles() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        AtomicReference<StatusEffectInstance> result = new AtomicReference<>();
        var capture = api.root().function("capture", LuaType.nil(), "");
        var argument = capture.parameter("effect", models.statusEffect().inputType(), "");
        capture.call(args -> { result.set(args.get(argument)); return null; });
        api.root().value("effect", models.statusEffect().type(), LuaDoc.NONE,
                () -> new StatusEffectInstance(StatusEffects.SPEED, 200, 0, true, false, false));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("assert(lh.effect.showParticles == false); lh.capture({id='minecraft:speed'})", "default-particles");
        assertTrue(result.get().shouldShowParticles());
        runtime.execute("lh.capture({id='minecraft:speed', showParticles=false})", "hidden-particles");
        assertFalse(result.get().shouldShowParticles());
        runtime.execute("effect=lh.effect; effect.durationInSeconds=3; lh.capture(effect)", "preserved-particles");
        assertFalse(result.get().shouldShowParticles());
        runtime.execute("effect.showParticles=true; assert(effect.showParticles == true); lh.capture(effect)", "visible-particles");
        assertTrue(result.get().shouldShowParticles());
        assertTrue(result.get().isAmbient());
        assertFalse(result.get().shouldShowIcon());
        assertTrue(StubGenerator.generate(registry).contains("---@field showParticles boolean"));
    }

    @Test void explicitSecondsOverrideLazySourceTicks() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        AtomicReference<StatusEffectInstance> result = new AtomicReference<>();
        var capture = api.root().function("capture", LuaType.nil(), "");
        var argument = capture.parameter("effect", models.statusEffect().inputType(), "");
        capture.call(args -> { result.set(args.get(argument)); return null; });
        api.root().value("effect", models.statusEffect().type(), LuaDoc.NONE,
                () -> new StatusEffectInstance(StatusEffects.SPEED, 200));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("effect=lh.effect; effect.durationInSeconds=3; lh.capture(effect)", "override");
        assertEquals(60, result.get().getDuration());
    }

    @Test void itemTablesNeedOnlyIdAndOverridesPreserveNativeComponents() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        AtomicReference<ItemStack> result = new AtomicReference<>();
        var capture = api.root().function("capture", LuaType.nil(), "");
        var argument = capture.parameter("stack", models.itemStack().inputType(), "");
        capture.call(args -> { result.set(args.get(argument)); return null; });
        ItemStack source = new ItemStack(Items.DIAMOND_PICKAXE);
        source.setDamage(100);
        source.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Custom pickaxe"));
        api.root().value("stack", models.itemStack().type(), LuaDoc.NONE, () -> source);
        api.root().value("stone", models.itemStack().type(), LuaDoc.NONE, () -> new ItemStack(Items.STONE));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("assert(lh.stone.durability == nil); lh.capture({id='minecraft:stone'})", "minimal-stack");
        assertEquals(Items.STONE, result.get().getItem());
        assertEquals(1, result.get().getCount());
        runtime.execute("""
                assert(lh.stack.enchantable and lh.stack.breakable == nil)
                assert(lh.stack.damage == nil and lh.stack.damageLeft == nil and lh.stack.maxDamage == nil)
                local durability=lh.stack.durability
                assert(durability.damage == 100 and durability.maxDamage > durability.damage)
                assert(durability.damageLeft == durability.maxDamage - durability.damage)
                lh.capture({id='minecraft:diamond_pickaxe', durability={damageLeft=-1}})
                """, "durability-sentinel-input");
        assertEquals(0, result.get().getDamage());
        runtime.execute("""
                lh.capture({id='minecraft:diamond_pickaxe', durability={damage=7, damageLeft=10}})
                """, "explicit-damage");
        assertEquals(7, result.get().getDamage());
        runtime.execute("stack=lh.stack; stack.durability={damageLeft=10}; lh.capture(stack)", "remaining-durability");
        assertEquals(source.getMaxDamage() - 10, result.get().getDamage());
        assertEquals(source.get(DataComponentTypes.CUSTOM_NAME), result.get().get(DataComponentTypes.CUSTOM_NAME));
        assertEquals(100, source.getDamage());
        runtime.execute("lh.capture(lh.stack)", "unchanged");
        assertSame(source, result.get());
        runtime.execute("stack=lh.stack; stack.id='minecraft:iron_pickaxe'; lh.capture(stack)", "copy-durability");
        assertEquals(Items.IRON_PICKAXE, result.get().getItem());
        assertEquals(100, result.get().getDamage());

        //? if <1.21.5 {
        source.set(DataComponentTypes.UNBREAKABLE, new net.minecraft.component.type.UnbreakableComponent(true));
        //?} else {
        /*source.set(DataComponentTypes.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
        *///?}
        runtime.execute("""
                assert(lh.stack.durability == nil)
                stack=lh.stack; stack.id='minecraft:iron_pickaxe'; lh.capture(stack)
                """, "unbreakable-stack");
        assertEquals(Items.IRON_PICKAXE, result.get().getItem());
        assertEquals(0, result.get().getDamage());
    }

    @Test void enchantingIncludesAnvilOnlyItemsAndRespectsStackComponents() {
        var bindingCurse = Enchantment.builder(Enchantment.definition(
                RegistryEntryList.of(Items.CARVED_PUMPKIN.getRegistryEntry()),
                1, 1, Enchantment.constantCost(25), Enchantment.constantCost(50), 8))
                .build(Enchantments.BINDING_CURSE.getValue());
        var registries = new RegistryBuilder()
                .addRegistry(RegistryKeys.ENCHANTMENT, entries -> entries.register(Enchantments.BINDING_CURSE, bindingCurse))
                .createWrapperLookup(DynamicRegistryManager.of(Registries.REGISTRIES));
        ItemStack pumpkin = new ItemStack(Items.CARVED_PUMPKIN);
        assertFalse(pumpkin.isDamageable());
        assertFalse(pumpkin.isEnchantable());
        assertTrue(ItemStackModel.isEnchantable(pumpkin, registries));
        ItemStack log = new ItemStack(Items.OAK_LOG);
        assertFalse(log.isDamageable());
        assertFalse(ItemStackModel.isEnchantable(log, registries));
        pumpkin.remove(DataComponentTypes.ENCHANTMENTS);
        assertFalse(ItemStackModel.isEnchantable(pumpkin, registries));
    }

    @Test void entityEquipmentExposesClientStacksInLua() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        var stacks = new EnumMap<EquipmentSlot, ItemStack>(EquipmentSlot.class);
        stacks.put(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        stacks.put(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        stacks.put(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        stacks.put(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        stacks.put(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        stacks.put(EquipmentSlot.BODY, new ItemStack(Items.WOLF_ARMOR));
        //? if >=1.21.5 {
        /*stacks.put(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        *///?}
        var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, null) {
            @Override
            public ItemStack getEquippedStack(EquipmentSlot slot) {
                return stacks.getOrDefault(slot, ItemStack.EMPTY);
            }
        };
        api.root().value("stand", models.entity().type(), LuaDoc.NONE, () -> stand);
        api.root().value("crystal", models.entity().type(), LuaDoc.NONE, () -> new EndCrystalEntity(EntityType.END_CRYSTAL, null));
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("""
                equipment = lh.stand.equipment
                assert(equipment.head.id == 'minecraft:iron_helmet')
                assert(equipment.chest.id == 'minecraft:iron_chestplate')
                assert(equipment.legs.id == 'minecraft:iron_leggings')
                assert(equipment.feet.id == 'minecraft:air' and equipment.feet.count == 0)
                assert(equipment.mainHand.id == 'minecraft:iron_sword')
                assert(equipment.offHand.id == 'minecraft:shield')
                assert(equipment.body.id == 'minecraft:wolf_armor')
                assert(lh.crystal.equipment == nil)
                local armor = lh.stand.armor
                assert(type(armor.value) == 'number' and type(armor.toughness) == 'number')
                assert(type(armor.knockbackResistance) == 'number' and lh.crystal.armor == nil)
                """, "entity-equipment");
        //? if <1.21.5 {
        runtime.execute("assert(equipment.saddle == nil)", "entity-saddle");
        //?} else {
        /*runtime.execute("assert(equipment.saddle.id == 'minecraft:saddle')", "entity-saddle");
        *///?}
        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field equipment? EntityEquipment"));
        assertTrue(stub.contains("---@field armor? EntityArmor"));
        assertTrue(stub.contains("---@field saddle? ItemStack"));
    }

    @Test void entityDistanceUsesCurrentPositionsAndTheLuaReceiver() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var entity = CoreModels.register(api).entity();
        var origin = new EndCrystalEntity(EntityType.END_CRYSTAL, null);
        var target = new EndCrystalEntity(EntityType.END_CRYSTAL, null);
        target.setPosition(1, 2, 2);
        api.root().value("origin", entity.type(), LuaDoc.NONE, () -> origin);
        api.root().value("target", entity.type(), LuaDoc.NONE, () -> target);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("""
                origin, target = lh.origin, lh.target
                assert(origin:distanceTo(target) == 3)
                assert(origin:distanceTo(origin) == 0)
                distanceTo = origin.distanceTo
                assert(distanceTo(target, origin) == 3)
                assert(distanceTo(target, target) == 0)
                """, "entity-distance");
        target.setPosition(0, 0, 0.5);
        runtime.execute("assert(origin:distanceTo(target) == 0.5)", "moving-target");
        LuaError error = assertThrows(LuaError.class, () -> runtime.execute("origin:distanceTo()", "missing-target"));
        assertTrue(error.getMessage().contains("bad argument #1 ('entity')"));
    }

    @Test void entityDistanceAppearsInStubsAndApiDocumentation() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreModels.register(registry.registrar("luahud"));
        registry.freeze();

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@field distanceTo fun(self: Entity, entity: Entity | EntityInput): number"));
        var types = JsonParser.parseString(DocumentationGenerator.generate(registry)).getAsJsonObject().getAsJsonArray("types");
        var definitions = types.asList().stream().map(value -> value.getAsJsonObject()).toList();
        var entity = definitions.stream().filter(value -> value.get("id").getAsString().equals("Entity")).findFirst().orElseThrow();
        var distanceTo = entity.getAsJsonArray("methods").asList().stream()
                .map(value -> value.getAsJsonObject())
                .filter(method -> method.get("name").getAsString().equals("distanceTo"))
                .findFirst().orElseThrow();
        assertEquals("entity", distanceTo.getAsJsonArray("parameters").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("number", distanceTo.getAsJsonObject("returnType").get("name").getAsString());
        var input = definitions.stream().filter(value -> value.get("id").getAsString().equals("EntityInput")).findFirst().orElseThrow();
        assertFalse(input.has("methods"));
    }

    @Test void entityRidingReturnsTheVehicleModelAndFollowsDismounts() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        var vehicle = new AtomicReference<Entity>();
        var rider = new ArmorStandEntity(EntityType.ARMOR_STAND, null) {
            @Override
            public Entity getVehicle() {
                return vehicle.get();
            }
        };
        vehicle.set(new EndCrystalEntity(EntityType.END_CRYSTAL, null) {
            @Override
            public Entity getFirstPassenger() {
                return rider.getVehicle() == this ? rider : null;
            }
        });
        api.root().value("rider", models.entity().type(), LuaDoc.NONE, () -> rider);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        runtime.execute("""
                rider = lh.rider
                vehicle = rider.riding
                assert(vehicle.id == 'minecraft:end_crystal')
                assert(vehicle.riding == nil)
                assert(vehicle.horse == nil)
                assert(vehicle.rider.uuid == rider.uuid)
                assert(vehicle:distanceTo(vehicle) == 0)
                assert(rider:asVehicle() == nil)
                """, "mounted-entity");
        vehicle.set(null);
        runtime.execute("assert(rider.riding == nil and vehicle.rider == nil)", "dismounted-entity");
    }

    @Test void horseFamilyUsesClientTrackedAttributesAndIncludesDonkeysAndMules() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreModels models = CoreModels.register(registry.registrar("luahud"));
        for (Class<?> species : new Class<?>[] {HorseEntity.class, DonkeyEntity.class, MuleEntity.class,
                LlamaEntity.class, CamelEntity.class, SkeletonHorseEntity.class, ZombieHorseEntity.class}) {
            assertTrue(models.horse().javaType().isAssignableFrom(species), species.getSimpleName());
        }
        //? if <1.21.2 {
        assertTrue(EntityAttributes.GENERIC_MOVEMENT_SPEED.value().isTracked());
        assertTrue(EntityAttributes.GENERIC_JUMP_STRENGTH.value().isTracked());
        //?} else {
        /*assertTrue(EntityAttributes.MOVEMENT_SPEED.value().isTracked());
        assertTrue(EntityAttributes.JUMP_STRENGTH.value().isTracked());
        *///?}
        assertNull(HorseModel.horse(null));
        assertFalse(models.horse().javaType().isAssignableFrom(PigEntity.class));
    }

    @Test void horseAndRiderCyclesHaveCompleteStubsAndSeparateInputFields() {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        PlayerModule.register(api, null, models, DeathModel.register(api, models));
        var capture = api.root().function("capture", LuaType.nil(), "");
        capture.parameter("entity", models.entity().inputType(), "");
        capture.call(args -> null);
        registry.freeze();
        String stub = StubGenerator.generate(registry);
        assertFalse(models.entity().fields().stream().anyMatch(field -> field.name().equals("horse")));
        assertTrue(stub.contains("---@class Vehicle: Entity\n"));
        assertTrue(stub.contains("---@field asVehicle fun(self: Entity): Vehicle?"));
        assertTrue(stub.contains("---@field horse? Horse"));
        assertTrue(stub.contains("---@field riding? Vehicle"));
        assertTrue(stub.contains("---@class Player: Entity"));
        assertFalse(stub.contains("---@field horse Entity?"));
        assertTrue(stub.contains("---@field rider? Entity"));
        assertTrue(stub.contains("---@field movementSpeed number Steady forward speed on ordinary flat ground in blocks per second"));
        assertTrue(stub.contains("---@field jumpHeight number Full-charge jump height on ordinary ground in blocks"));
        assertFalse(stub.contains("---@field jumpStrength "));
        for (String name : new String[] {"isSaddled", "isTamed", "hasChest"}) {
            assertTrue(stub.contains("---@field " + name + " boolean"));
        }
        String input = stub.substring(stub.indexOf("---@class EntityInput"));
        input = input.substring(0, input.indexOf("\n\n"));
        assertTrue(input.contains("---@field uuid string"));
        assertFalse(input.contains("health"));
        assertFalse(input.contains("riding"));
        assertEquals(stub, StubGenerator.generate(registry));
    }
}
