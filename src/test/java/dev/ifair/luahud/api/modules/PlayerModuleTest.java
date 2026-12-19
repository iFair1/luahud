package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.api.models.DeathModel;
import dev.ifair.luahud.core.CobaltRuntime;
import dev.ifair.luahud.core.DeathEvent;
import dev.ifair.luahud.render.pipeline.RenderBuffer;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
//? if >=1.21.5 {
/*import net.minecraft.entity.EntityEquipment;
*///?}
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.AttributeContainer;
import net.minecraft.entity.attribute.DefaultAttributeRegistry;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.DataTracked;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.passive.HorseEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerModuleTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void lastDeathUsesTheEventModelAndReadsCurrentConnectionStateAcrossProfileReloads() throws Exception {
        AtomicReference<DeathEvent> lastDeath = new AtomicReference<>();
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        var death = DeathModel.register(api, models);
        MinecraftClient client = allocate(MinecraftClient.class);
        client.player = allocate(ClientPlayerEntity.class);
        PlayerModule.register(api, client, models, death, lastDeath::get);
        api.event("death", death.type(), "Local player death");
        registry.addEventFunctions();
        registry.freeze();

        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("assert(lh.player.lastDeath == nil)", "before-death");
        runtime.execute("""
                lh.on('death', function(event)
                    local last = lh.player.lastDeath
                    assert(last.x == event.x and last.y == event.y and last.z == event.z)
                    assert(last.dimension == event.dimension)
                    assert(last.message:plain() == event.message:plain() and last.damageType == event.damageType)
                    assert(last.attacker == nil)
                    assert(last.weapon.id == 'minecraft:iron_sword')
                    receivedDeath = true
                end)
                """, "death-handler");

        DeathEvent first = new DeathEvent(-12.5, 64, 7.25, "minecraft:the_nether",
                "Player was slain", "minecraft:player_attack", null, new ItemStack(Items.IRON_SWORD));
        lastDeath.set(first);
        runtime.fireEvent("death", first);
        runtime.execute("assert(receivedDeath)", "after-death");

        CobaltRuntime reloaded = new CobaltRuntime(registry, () -> {}, 0);
        reloaded.start();
        reloaded.execute("assert(lh.player.lastDeath.x == -12.5); "
                + "assert(lh.player.lastDeath.dimension == 'minecraft:the_nether')", "reloaded-profile");

        lastDeath.set(new DeathEvent(100, -64, 200, "minecraft:overworld",
                "Player fell", "minecraft:fall", null, null));
        reloaded.execute("""
                local last = lh.player.lastDeath
                assert(last.x == 100 and last.y == -64 and last.z == 200)
                assert(last.dimension == 'minecraft:overworld' and last.damageType == 'minecraft:fall')
                assert(last.attacker == nil and last.weapon == nil)
                """, "next-death");

        lastDeath.set(null);
        reloaded.execute("assert(lh.player.lastDeath == nil)", "new-connection");
    }

    @Test void localAndRemotePlayersCanBeUsedAsEntities() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        client.player = allocate(ClientPlayerEntity.class);
        var remote = allocate(OtherClientPlayerEntity.class);
        var position = Entity.class.getDeclaredField("pos");
        position.setAccessible(true);
        position.set(client.player, Vec3d.ZERO);
        position.set(remote, new Vec3d(3, 4, 0));

        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        PlayerModule.register(api, client, models, DeathModel.register(api, models), () -> null);
        RenderModule.register(registry, models);
        var crystal = new EndCrystalEntity(EntityType.END_CRYSTAL, null);
        api.root().value("crystal", models.entity().type(), LuaDoc.NONE, () -> crystal);
        api.root().value("target", models.entity().type(), LuaDoc.NONE, () -> remote);
        registry.freeze();

        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                me = lh.player
                local other = lh.target:asPlayer()
                assert(other.x == 3)
                assert(me:distanceTo(other) == 5 and other:distanceTo(me) == 5)
                assert(me:asPlayer():distanceTo(other) == 5)
                assert(lh.crystal:asPlayer() == nil and lh.crystal.armor == nil)
                assert(lh.crystal.gliding == false)
                assert(other.flying == nil and other.hunger == nil and other.xp == nil)
                """, "player-subtypes");

        client.player = allocate(ClientPlayerEntity.class);
        position.set(client.player, new Vec3d(3, 4, 0));
        runtime.execute("assert(me:distanceTo(lh.target) == 0)", "player-respawn");

        RenderModule.beginInvocation(this);
        try {
            runtime.execute("lh.drawEntity(me)", "draw-local-player");
        } finally {
            RenderModule.endInvocation();
            RenderBuffer.clear();
        }

        String stub = StubGenerator.generate(registry);
        assertTrue(stub.contains("---@class Player: Entity\n"));
        assertTrue(stub.contains("---@class LocalPlayer: Player\n"));
        assertTrue(stub.contains("---@field player LocalPlayer"));
    }

    @Test void exposesLiveCombatStateAndOneBasedHotbarSelection() throws Exception {
        var client = allocate(MinecraftClient.class);
        var player = allocate(ClientPlayerEntity.class);
        client.player = player;
        //? if <1.21.5 {
        var inventory = new PlayerInventory(player);
        //?} else {
        /*var inventory = new PlayerInventory(player, new EntityEquipment());
        *///?}
        var inventoryField = PlayerEntity.class.getDeclaredField("inventory");
        inventoryField.setAccessible(true);
        inventoryField.set(player, inventory);
        var attributesField = LivingEntity.class.getDeclaredField("attributes");
        attributesField.setAccessible(true);
        attributesField.set(player, new AttributeContainer(DefaultAttributeRegistry.get(EntityType.PLAYER)));

        var tracker = new DataTracker.Builder(player);
        tracker.add(trackedData(Entity.class, "AIR"), 240);
        tracker.add(trackedData(PlayerEntity.class, "ABSORPTION_AMOUNT"), 3.5f);
        // The allocated player has no unrelated tracked data. Populate only the fields this test reads.
        var entries = DataTracker.Builder.class.getDeclaredField("entries");
        entries.setAccessible(true);
        var trackerConstructor = DataTracker.class.getDeclaredConstructor(DataTracked.class, entries.getType());
        trackerConstructor.setAccessible(true);
        var trackerField = Entity.class.getDeclaredField("dataTracker");
        trackerField.setAccessible(true);
        trackerField.set(player, trackerConstructor.newInstance(player, entries.get(tracker)));

        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        PlayerModule.register(api, client, models, DeathModel.register(api, models), () -> null);
        SlotsModule.register(api, client, models);
        registry.freeze();

        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.slots.selectedHotbarSlot == 1)
                assert(lh.player.attackCooldown == 0)
                assert(lh.player.air == 240 and lh.player.maxAir == 300)
                assert(lh.player.absorption == 3.5)
                """, "initial-player-state");

        var selectedSlot = PlayerInventory.class.getDeclaredField("selectedSlot");
        selectedSlot.setAccessible(true);
        selectedSlot.setInt(inventory, 8);
        inventory.setStack(8, new ItemStack(Items.IRON_SWORD));
        //? if <1.21.11 {
        var attackTicks = LivingEntity.class.getDeclaredField("lastAttackedTicks");
        //?} else {
        /*var attackTicks = LivingEntity.class.getDeclaredField("ticksSinceLastAttack");
        *///?}
        attackTicks.setAccessible(true);
        attackTicks.setInt(player, 20);
        player.setAir(17);
        runtime.execute("""
                local selected = lh.slots.selectedHotbarSlot
                assert(selected == 9 and lh.slots.hotbar[selected].id == 'minecraft:iron_sword')
                assert(lh.player.attackCooldown == 1 and lh.player.air == 17)
                """, "updated-player-state");
    }

    @SuppressWarnings("unchecked")
    private static <T> TrackedData<T> trackedData(Class<?> owner, String name) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return (TrackedData<T>) field.get(null);
    }

    @Test void playerRidingAndEntityCastExposeHorseDataThroughVehicle() throws Exception {
        MinecraftClient client = allocate(MinecraftClient.class);
        client.player = allocate(ClientPlayerEntity.class);
        var horse = allocate(HorseEntity.class);
        var vehicle = Entity.class.getDeclaredField("vehicle");
        vehicle.setAccessible(true);
        vehicle.set(client.player, horse);

        ApiRegistry registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var models = CoreModels.register(api);
        PlayerModule.register(api, client, models, DeathModel.register(api, models), () -> null);
        api.root().value("target", models.entity().type(), LuaDoc.NONE, () -> horse);
        registry.freeze();

        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                assert(lh.player.riding.horse ~= nil)
                assert(lh.target.horse == nil)
                local vehicle = lh.target:asVehicle()
                assert(vehicle.horse ~= nil and vehicle:asVehicle().horse ~= nil)
                assert(vehicle.horse.rider == nil)
                assert(vehicle:asPlayer() == nil)
                """, "horse-vehicle");
        vehicle.set(client.player, null);
        runtime.execute("assert(lh.player.riding == nil)", "dismounted-player");
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }
}
