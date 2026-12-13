package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.CoreModels;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class SlotsModule {
    private SlotsModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        ModelBuilder<ItemStack> stack = models.itemStack();
        api.root().namespace("slots", slots -> slots
                .model("head", stack, "Head armor stack", () -> client.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD))
                .model("chest", stack, "Chest armor stack", () -> client.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST))
                .model("legs", stack, "Leg armor stack", () -> client.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS))
                .model("feet", stack, "Feet armor stack", () -> client.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET))
                .model("mainHand", stack, "Main-hand stack", () -> client.player.getMainHandStack())
                .model("offHand", stack, "Off-hand stack", () -> client.player.getOffHandStack())
                .integer("selectedHotbarSlot", "Selected hotbar index in slots.hotbar (1-9)",
                        () -> selectedHotbarSlot(client.player.getInventory()))
                .value("hotbar", LuaType.list(stack.type()), LuaDoc.of("Hotbar stacks at Lua indices 1-9"),
                        () -> inventoryStacks(client, 0, PlayerInventory.getHotbarSize()))
                .value("inventory", LuaType.list(stack.type()), LuaDoc.of("Main inventory stacks, excluding the hotbar, at Lua indices 1-27"),
                        () -> inventoryStacks(client, PlayerInventory.getHotbarSize(), PlayerInventory.MAIN_SIZE)));
    }

    private static int selectedHotbarSlot(PlayerInventory inventory) {
        //? if <1.21.5 {
        return inventory.selectedSlot + 1;
        //?} else {
        /*return inventory.getSelectedSlot() + 1;
        *///?}
    }

    private static List<ItemStack> inventoryStacks(MinecraftClient client, int fromIndex, int toIndex) {
        List<ItemStack> stacks = new ArrayList<>(toIndex - fromIndex);
        for (int slot = fromIndex; slot < toIndex; slot++) {
            stacks.add(client.player.getInventory().getStack(slot));
        }
        return stacks;
    }
}
