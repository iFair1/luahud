package dev.ifair.luahud.api.models;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

import static dev.ifair.luahud.api.models.ModelRegistryValues.*;

public final class ItemStackModel {
    static ModelBuilder<ItemStack> register(LuaApiRegistrar api) {
        ModelBuilder<ItemStack> model = api.model("ItemStack", ItemStack.class);
        var id = model.field("id", RegistryIds.ITEM, "Namespaced item ID", value -> Registries.ITEM.getId(value.getItem()).toString()).inputRequired();
        model.string("name", "Localized item name", value -> value.getName().getString());
        var count = model.integer("count", "Stack count; defaults to 1 for input tables", ItemStack::getCount).inputDefault(1);
        model.integer("maxCount", "Maximum stack count", ItemStack::getMaxCount);
        model.bool("breakable", "Whether this stack can take durability damage", ItemStack::isDamageable);
        model.bool("enchantable", "Whether this stack supports enchanting at a table or an anvil using the loaded world's enchantments", stack -> {
            MinecraftClient client = MinecraftClient.getInstance();
            ClientWorld world = client == null ? null : client.world;
            return isEnchantable(stack, world == null ? null : world.getRegistryManager());
        });
        var damage = model.integer("damage", "Current item damage, or -1 if unbreakable", value -> value.isDamageable() ? value.getDamage() : -1).inputOptional();
        var damageLeft = model.integer("damageLeft", "Remaining durability, or -1 if unbreakable", value -> value.isDamageable() ? value.getMaxDamage() - value.getDamage() : -1).inputOptional();
        model.integer("maxDamage", "Maximum durability, or -1 if unbreakable", value -> value.isDamageable() ? value.getMaxDamage() : -1);
        var enchantments = model.optionalField("enchantments", LuaType.map(RegistryIds.ENCHANTMENT, LuaType.integer()), "Enchantments keyed by namespaced ID", ItemStackModel::enchantments).inputOptional();
        model.fromFields(fields -> {
            Item item = registryValue(Registries.ITEM, fields.get(id), "item");
            ItemStack source = fields.source();
            boolean sameItem = source != null && source.isOf(item);
            ItemStack stack = sameItem ? source.copy() : new ItemStack(item);
            stack.setCount(fields.get(count));
            if (stack.isDamageable()) {
                boolean explicitRemaining = fields.isExplicit(damageLeft);
                Integer itemDamage = fields.isExplicit(damage) || (!sameItem && !explicitRemaining) ? fields.get(damage) : null;
                if (itemDamage != null && itemDamage != -1) {
                    stack.setDamage(itemDamage);
                } else if (explicitRemaining || !sameItem) {
                    Integer remaining = fields.get(damageLeft);
                    if (remaining != null && remaining != -1) stack.setDamage(stack.getMaxDamage() - remaining);
                }
            }
            if (!sameItem || fields.isExplicit(enchantments)) {
                if (fields.isExplicit(enchantments)) stack.set(DataComponentTypes.ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT);
                addEnchantments(stack, fields.get(enchantments));
            }
            return stack;
        });
        return model;
    }

    static boolean isEnchantable(ItemStack stack, RegistryWrapper.WrapperLookup registries) {
        if (stack.isEmpty() || !EnchantmentHelper.canHaveEnchantments(stack)) return false;
        if (stack.isOf(Items.ENCHANTED_BOOK) || (stack.isOf(Items.BOOK) && stack.isEnchantable())) return true;
        if (registries == null) return stack.isEnchantable();
        return registries
                //? if <1.21.2 {
                .getWrapperOrThrow(RegistryKeys.ENCHANTMENT)
                //?} else {
                /*.getOrThrow(RegistryKeys.ENCHANTMENT)
                *///?}
                .streamEntries().anyMatch(entry -> entry.value().isAcceptableItem(stack));
    }

    static void addEnchantments(ItemStack stack, Map<String, Integer> enchantments) {
        if (enchantments == null || enchantments.isEmpty()) return;
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) throw new IllegalStateException("Cannot resolve enchantments without a loaded world");
        //? if <1.21.2 {
        Registry<Enchantment> registry = world.getRegistryManager().get(RegistryKeys.ENCHANTMENT);
        //?} else {
        /*Registry<Enchantment> registry = world.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
        *///?}
        for (Map.Entry<String, Integer> entry : enchantments.entrySet()) {
            String id = entry.getKey();
            Identifier identifier = identifier(id, "enchantment");
            RegistryEntry.Reference<Enchantment> enchantment = registry.getEntry(identifier)
                    .orElseThrow(() -> new IllegalArgumentException("Enchantment not found: " + id));
            stack.addEnchantment(enchantment, entry.getValue());
        }
    }

    static Map<String, Integer> enchantments(ItemStack stack) {
        ItemEnchantmentsComponent component = stack.getEnchantments();
        if (component.isEmpty()) return null;

        Map<String, Integer> result = new LinkedHashMap<>();
        for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : component.getEnchantmentEntries()) {
            entry.getKey().getKey().ifPresent(key -> result.put(key.getValue().toString(), entry.getIntValue()));
        }
        return result;
    }
}
