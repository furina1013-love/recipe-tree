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
    public ItemStack stash(net.minecraft.server.level.ServerPlayer player, ItemStack stack) {
        return ServerExtraction.stash(player, stack);
    }

    @Override
    public void sendServerCraftResult(net.minecraft.server.level.ServerPlayer player, int made, boolean done) {
        NeoNetwork.sendServerCraftResult(player, made, done);
    }

    @Override
    public void cancelServerCraft() {
        NeoNetwork.cancelServerCraft();
    }

    @Override
    public boolean requestAe2Craft(String itemId, int amount) {
        return NeoNetwork.sendAe2Craft(itemId, amount);
    }

    @Override
    public void requestTakeItems(String itemId, int count) {
        NeoNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public boolean hasCraftingRemainder(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem().getCraftingRemainingItem() != null;
    }

    @Override
    public String craftingRemainderId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        net.minecraft.world.item.Item remainder = stack.getItem().getCraftingRemainingItem();
        return remainder == null ? null : itemId(remainder);
    }
}
