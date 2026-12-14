package dev.ifair.luahud.api.models;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static dev.ifair.luahud.api.models.ModelRegistryValues.*;

public final class ItemStackModel {
    private record Durability(Integer damage, Integer damageLeft, Integer maxDamage) {
        static Durability of(ItemStack stack) {
            if (!stack.isDamageable()) return null;
            int damage = stack.getDamage();
            int maxDamage = stack.getMaxDamage();
            return new Durability(damage, maxDamage - damage, maxDamage);
        }

        void applyTo(ItemStack stack) {
            if (damage != null && damage != -1) {
                stack.setDamage(damage);
            } else if (damageLeft != null && damageLeft != -1) {
                stack.setDamage(stack.getMaxDamage() - damageLeft);
            }
        }
    }

    static ModelBuilder<ItemStack> register(LuaApiRegistrar api, LuaType<Text> text) {
        var durabilityModel = api.model("ItemDurability", Durability.class);
        var damage = durabilityModel.integer("damage", "Current item damage", Durability::damage).inputOptional();
        var damageLeft = durabilityModel.integer("damageLeft", "Remaining durability", Durability::damageLeft).inputOptional();
        durabilityModel.integer("maxDamage", "Maximum durability", Durability::maxDamage);
        durabilityModel.fromFields(fields -> new Durability(
                fields.isExplicit(damageLeft) && !fields.isExplicit(damage) ? null : fields.get(damage),
                fields.get(damageLeft), null));

        ModelBuilder<ItemStack> model = api.model("ItemStack", ItemStack.class);
        var id = model.field("id", RegistryIds.ITEM, "Namespaced item ID", value -> Registries.ITEM.getId(value.getItem()).toString()).inputRequired();
        model.string("name", "Localized item name", value -> value.getName().getString());
        model.field("nameText", text, "Localized item name with formatting", ItemStack::getName);
        var count = model.integer("count", "Stack count; defaults to 1 for input tables", ItemStack::getCount).inputDefault(1);
        model.integer("maxCount", "Maximum stack count", ItemStack::getMaxCount);
        model.bool("enchantable", "Whether this stack supports enchanting at a table or an anvil using the loaded world's enchantments", stack -> {
            MinecraftClient client = MinecraftClient.getInstance();
            ClientWorld world = client == null ? null : client.world;
            return isEnchantable(stack, world == null ? null : world.getRegistryManager());
        });
        var durability = model.optionalField("durability", durabilityModel.type(),
                "Durability, or nil if this stack cannot take durability damage", Durability::of).inputOptional();
        var enchantments = model.optionalField("enchantments", LuaType.map(RegistryIds.ENCHANTMENT, LuaType.integer()), "Enchantments keyed by namespaced ID", ItemStackModel::enchantments).inputOptional();
        model.field("contents", LuaType.list(model.type()),
                "Non-empty stacks directly stored in this item's container or bundle, in storage order", ItemStackModel::contents);
        model.number("cooldown", "Local player's remaining item cooldown fraction from 0 (ready) to 1 (just started)",
                ItemStackModel::cooldown);
        model.fromFields(fields -> {
            Item item = registryValue(Registries.ITEM, fields.get(id), "item");
            ItemStack source = fields.source();
            boolean sameItem = source != null && source.isOf(item);
            ItemStack stack = sameItem ? source.copy() : new ItemStack(item);
            stack.setCount(fields.get(count));
            if (stack.isDamageable() && (!sameItem || fields.isExplicit(durability))) {
                Durability value = fields.get(durability);
                if (value != null) value.applyTo(stack);
            }
            if (!sameItem || fields.isExplicit(enchantments)) {
                if (fields.isExplicit(enchantments)) stack.set(DataComponentTypes.ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT);
                addEnchantments(stack, fields.get(enchantments));
            }
            return stack;
        });
        return model;
    }

    private static List<ItemStack> contents(ItemStack stack) {
        var container = stack.getOrDefault(DataComponentTypes.CONTAINER, ContainerComponent.DEFAULT);
        var bundle = stack.getOrDefault(DataComponentTypes.BUNDLE_CONTENTS, BundleContentsComponent.DEFAULT);
        return Stream.concat(container.streamNonEmpty(), bundle.stream()).toList();
    }

    private static double cooldown(ItemStack stack) {
        var client = MinecraftClient.getInstance();
        if (client == null || client.player == null || stack.isEmpty()) return 0.0;

        var manager = client.player.getItemCooldownManager();
        //? if <1.21.2 {
        return manager.getCooldownProgress(stack.getItem(), 0.0f);
        //?} else {
        /*return manager.getCooldownProgress(stack, 0.0f);
        *///?}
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
