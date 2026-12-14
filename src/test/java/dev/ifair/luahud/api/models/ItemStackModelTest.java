package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.StubGenerator;
import dev.ifair.luahud.core.CobaltRuntime;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
//? if >=1.21.2 {
/*import net.minecraft.component.type.UseCooldownComponent;
*///?}
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
//? if >=1.21.2 {
/*import net.minecraft.util.Identifier;
*///?}
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.util.List;
//? if >=1.21.2 {
/*import java.util.Optional;
*///?}

import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemStackModelTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test void contentsExposeNestedStacksAndSkipEmptySlots() throws Exception {
        var bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponentTypes.BUNDLE_CONTENTS, new BundleContentsComponent(List.of(new ItemStack(Items.GOLD_INGOT, 2))));
        var shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(List.of(
                ItemStack.EMPTY, bundle, ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16))));

        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var model = ItemStackModel.register(api, TextModel.register(api).type());
        api.root().value("shulker", model.type(), LuaDoc.NONE, () -> shulker);
        api.root().value("emptyBundle", model.type(), LuaDoc.NONE, () -> new ItemStack(Items.BUNDLE));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                local contents = lh.shulker.contents
                assert(#contents == 2 and contents[1].id == 'minecraft:bundle')
                local nested = contents[1].contents
                assert(#nested == 1 and nested[1].id == 'minecraft:gold_ingot' and nested[1].count == 2)
                assert(contents[2].id == 'minecraft:cobblestone' and contents[2].count == 16)
                assert(#contents[2].contents == 0 and #lh.emptyBundle.contents == 0)
                """, "nested-item-contents");
        assertTrue(StubGenerator.generate(registry).contains("---@field contents ItemStack[]"));
    }

    @Test void cooldownReadsTheLocalPlayersLiveCooldownForTheItemOrGroup() throws Exception {
        var registry = new ApiRegistry(ignored -> {});
        var api = registry.registrar("luahud");
        var model = ItemStackModel.register(api, TextModel.register(api).type());
        var pearl = new ItemStack(Items.ENDER_PEARL);
        //? if <1.21.2 {
        var matching = new ItemStack(Items.ENDER_PEARL);
        //?} else {
        /*var matching = new ItemStack(Items.SNOWBALL);
        var group = new UseCooldownComponent(0.1f, Optional.of(Identifier.of("luahud", "test_cooldown")));
        pearl.set(DataComponentTypes.USE_COOLDOWN, group);
        matching.set(DataComponentTypes.USE_COOLDOWN, group);
        *///?}
        api.root().value("pearl", model.type(), LuaDoc.NONE, () -> pearl);
        api.root().value("matching", model.type(), LuaDoc.NONE, () -> matching);
        api.root().value("other", model.type(), LuaDoc.NONE, () -> new ItemStack(Items.STONE));
        registry.freeze();
        var runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();

        var client = allocate(MinecraftClient.class);
        var player = allocate(ClientPlayerEntity.class);
        var manager = new ItemCooldownManager();
        var cooldownManager = PlayerEntity.class.getDeclaredField("itemCooldownManager");
        cooldownManager.setAccessible(true);
        cooldownManager.set(player, manager);
        var singleton = MinecraftClient.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        Object original = singleton.get(null);
        try {
            singleton.set(null, client);
            runtime.execute("stack = lh.pearl; assert(stack.cooldown == 0)", "no-local-player");
            client.player = player;
            //? if <1.21.2 {
            manager.set(pearl.getItem(), 2);
            //?} else {
            /*manager.set(pearl, 2);
            *///?}
            runtime.execute("assert(stack.cooldown == 1 and lh.matching.cooldown == 1 and lh.other.cooldown == 0)",
                    "cooldown-start");
            manager.update();
            runtime.execute("assert(stack.cooldown == 0.5 and lh.matching.cooldown == 0.5)", "cooldown-progress");
            manager.update();
            runtime.execute("assert(stack.cooldown == 0 and lh.matching.cooldown == 0)", "cooldown-complete");
        } finally {
            singleton.set(null, original);
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }
}
