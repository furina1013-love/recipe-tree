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
    public void serverTake(net.minecraft.server.level.ServerPlayer player, java.util.Map<String, Integer> items) {
        ServerExtraction.takeAll(player, items);
    }

    @Override
    public boolean requestServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        return ForgeNetwork.sendServerCraft(recipeIds, times);
    }

    @Override
    public void requestAvailability(java.util.Set<String> itemIds) {
        ForgeNetwork.sendAvailabilityRequest(itemIds);
    }

    @Override
    public void requestTakeItems(java.util.Map<String, Integer> items) {
        ForgeNetwork.sendTakeRequest(items);
    }

    @Override
    public ItemStack stash(net.minecraft.server.level.ServerPlayer player, ItemStack stack) {
        return ServerExtraction.stash(player, stack);
    }

    @Override
    public void sendServerCraftResult(net.minecraft.server.level.ServerPlayer player, int made, boolean done) {
        ForgeNetwork.sendServerCraftResult(player, made, done);
    }

    @Override
    public void cancelServerCraft() {
        ForgeNetwork.cancelServerCraft();
    }

    @Override
    public boolean requestAe2Craft(String itemId, int amount) {
        return ForgeNetwork.sendAe2Craft(itemId, amount);
    }

    @Override
    public void requestTakeItems(String itemId, int count) {
        ForgeNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public boolean hasCraftingRemainder(ItemStack stack) {
        return stack != null && !stack.isEmpty() && !stack.getCraftingRemainingItem().isEmpty();
    }

    @Override
    public String craftingRemainderId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        ItemStack remainder = stack.getCraftingRemainingItem();
        return remainder.isEmpty() ? null : itemId(remainder.getItem());
    }
}
