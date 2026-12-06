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
    public void requestTakeItems(String itemId, int count) {
        NeoNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public int countExtra(net.minecraft.world.entity.player.Player player, String itemId) {
        int total = 0;
        for (ItemStack carrier : containers(player)) {
            net.neoforged.neoforge.items.IItemHandler handler = carrier.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ITEM);
            if (handler == null) {
                continue;
            }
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
        for (ItemStack carrier : containers(player)) {
            if (remaining <= 0) {
                break;
            }
            net.neoforged.neoforge.items.IItemHandler handler = carrier.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ITEM);
            if (handler == null) {
                continue;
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

    private static java.util.List<ItemStack> containers(net.minecraft.world.entity.player.Player player) {
        java.util.List<ItemStack> stacks = new java.util.ArrayList<>();
        stacks.addAll(player.getInventory().items);
        stacks.addAll(player.getInventory().armor);
        stacks.addAll(player.getInventory().offhand);
        return stacks;
    }

    @Override
    public boolean hasCraftingRemainder(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem().getCraftingRemainingItem() != null;
    }
}
