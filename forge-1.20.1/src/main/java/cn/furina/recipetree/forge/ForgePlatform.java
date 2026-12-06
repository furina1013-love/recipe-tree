package cn.furina.recipetree.forge;

import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Forge 1.20.1 implementation of the small loader surface shared code needs. */
public final class ForgePlatform implements Platform {

    @Override
    public ResourceLocation id(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    @Override
    public ResourceLocation parseId(String value) {
        return ResourceLocation.tryParse(value);
    }

    @Override
    public Item item(String id) {
        ResourceLocation location = parseId(id);
        return location == null ? null : ForgeRegistries.ITEMS.getValue(location);
    }

    @Override
    public String itemId(Item item) {
        ResourceLocation location = ForgeRegistries.ITEMS.getKey(item);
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
        return ForgeConfig.TREE;
    }

    @Override
    public boolean hasServerChannel() {
        var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (connection == null || !ForgeNetwork.READY || ForgeNetwork.channel() == null) {
            return false;
        }
        try {
            return ForgeNetwork.channel().isRemotePresent(connection.getConnection());
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void requestTakeItems(String itemId, int count) {
        ForgeNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public int countExtra(net.minecraft.world.entity.player.Player player, String itemId) {
        int total = 0;
        for (ItemStack carrier : containers(player)) {
            net.minecraftforge.items.IItemHandler handler = carrier.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null);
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
            net.minecraftforge.items.IItemHandler handler = carrier.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null);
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
                    player.getInventory().placeItemBackInInventory(extracted);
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
        return stack != null && !stack.isEmpty() && !stack.getCraftingRemainingItem().isEmpty();
    }
}
