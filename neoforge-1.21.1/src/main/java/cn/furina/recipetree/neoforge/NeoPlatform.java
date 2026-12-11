package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** NeoForge 1.21.1 implementation of the shared loader surface. */
public final class NeoPlatform implements Platform {

    @Override
    public ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    @Override
    public ResourceLocation parseId(String value) {
        return ResourceLocation.tryParse(value);
    }

    @Override
    public Item item(String id) {
        ResourceLocation location = parseId(id);
        if (location == null) {
            return null;
        }
        return BuiltInRegistries.ITEM.get(location);
    }

    @Override
    public String itemId(Item item) {
        ResourceLocation location = BuiltInRegistries.ITEM.getKey(item);
        return location == null ? "minecraft:air" : location.toString();
    }

    @Override
    public ItemStack stack(String itemId, int count) {
        Item item = item(itemId);
        return item == null ? ItemStack.EMPTY : new ItemStack(item, Math.max(1, count));
    }

    @Override
    public boolean isModLoaded(String modid) {
        return ModList.get().isLoaded(modid);
    }

    @Override
    public TreeConfig config() {
        return NeoConfig.TREE;
    }

    @Override
    public boolean hasServerChannel() {
        return NeoNetwork.serverHasChannel();
    }

    @Override
    public void serverTake(net.minecraft.server.level.ServerPlayer player, java.util.Map<String, Integer> items) {
        ServerExtraction.takeAll(player, items);
    }

    @Override
    public boolean requestServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        return NeoNetwork.sendServerCraft(recipeIds, times);
    }

    @Override
    public void requestAvailability(java.util.Set<String> itemIds) {
        NeoNetwork.sendAvailabilityRequest(itemIds);
    }

    @Override
    public void requestTakeItems(java.util.Map<String, Integer> items) {
        NeoNetwork.sendTakeRequest(items);
    }

    @Override
    public void requestTakeItems(String itemId, int count) {
        NeoNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public int countExtra(net.minecraft.world.entity.player.Player player, String itemId) {
        int total = 0;
        for (net.neoforged.neoforge.items.IItemHandler handler : handlers(player)) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && itemId.equals(itemId(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    @Override
    public int extractExtra(net.minecraft.world.entity.player.Player player, String itemId, int count) {
        int remaining = count;
        for (net.neoforged.neoforge.items.IItemHandler handler : handlers(player)) {
            if (remaining <= 0) {
                break;
            }
            for (int slot = 0; slot < handler.getSlots() && remaining > 0; slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty() || !itemId.equals(itemId(stack.getItem()))) {
                    continue;
                }
                ItemStack extracted = handler.extractItem(slot, remaining, false);
                if (!extracted.isEmpty()) {
                    remaining -= extracted.getCount();
                    if (!player.getInventory().add(extracted)) {
                        player.drop(extracted, false);
                    }
                }
            }
        }
        return count - remaining;
    }


    /** Curios equipped slots via reflection so the mod works with or without Curios. */
    private static net.neoforged.neoforge.items.IItemHandler curiosHandler(net.minecraft.world.entity.player.Player player) {
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            java.lang.reflect.Method getter = api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class);
            Object result = getter.invoke(null, player);
            Object inventory = null;
            if (result instanceof java.util.Optional<?> optional) {
                inventory = optional.orElse(null);
            } else if (result != null) {
                try {
                    Object resolved = result.getClass().getMethod("resolve").invoke(result);
                    if (resolved instanceof java.util.Optional<?> optional) {
                        inventory = optional.orElse(null);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
            if (inventory == null) {
                return null;
            }
            Object equipped = inventory.getClass().getMethod("getEquippedCurios").invoke(inventory);
            return (net.neoforged.neoforge.items.IItemHandler) equipped;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** Backpacks in the inventory plus the Curios slots. */
    private static java.util.List<net.neoforged.neoforge.items.IItemHandler> handlers(net.minecraft.world.entity.player.Player player) {
        java.util.List<net.neoforged.neoforge.items.IItemHandler> handlers = new java.util.ArrayList<>();
        net.neoforged.neoforge.items.IItemHandler curios = curiosHandler(player);
        if (curios != null) {
            handlers.add(curios);
            for (int slot = 0; slot < curios.getSlots(); slot++) {
                ItemStack worn = curios.getStackInSlot(slot);
                if (!worn.isEmpty()) {
                    net.neoforged.neoforge.items.IItemHandler inner = worn.getCapability(
                            net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ITEM);
                    if (inner != null) {
                        handlers.add(inner);
                    }
                }
            }
        }
        java.util.List<ItemStack> carriers = new java.util.ArrayList<>();
        carriers.addAll(player.getInventory().items);
        carriers.addAll(player.getInventory().armor);
        carriers.addAll(player.getInventory().offhand);
        for (ItemStack carrier : carriers) {
            net.neoforged.neoforge.items.IItemHandler handler = carrier.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ITEM);
            if (handler != null) {
                handlers.add(handler);
            }
        }
        return handlers;
    }
    @Override
    public boolean hasCraftingRemainder(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem().getCraftingRemainingItem() != null;
    }
}
