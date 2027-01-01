package cn.furina.recipetree.platform;

import cn.furina.recipetree.config.TreeConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The only loader-specific surface shared code is allowed to touch.
 * Everything here has an identical implementation cost on Forge 1.20.1 and NeoForge 1.21.1.
 */
public interface Platform {

    ResourceLocation id(String namespace, String path);

    ResourceLocation parseId(String value);

    Item item(String id);

    String itemId(Item item);

    ItemStack stack(String itemId, int count);

    boolean isModLoaded(String modid);

    TreeConfig config();

    /** True when the client is connected to a server running this mod (extraction requests work). */
    boolean hasServerChannel();

    /** Server side: pull these items out of nearby storage into the player inventory. */
    default void serverTake(net.minecraft.server.level.ServerPlayer player, java.util.Map<String, Integer> items) {
    }

    /** Ask the server to craft these recipes directly (needs the mod on the server). */
    default boolean requestServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        return false;
    }

    /** Server -> client: progress of the server-side crafting job (made so far, finished?). */
    default void sendServerCraftResult(net.minecraft.server.level.ServerPlayer player, int made, boolean done) {
    }

    /** Client -> server: stop the server-side crafting job. */
    default void cancelServerCraft() {
    }

    /** Ask the server how many of these items exist in nearby storage. */
    default void requestAvailability(java.util.Set<String> itemIds) {
    }

    /** Ask the server to pull {@code count} of the given item out of nearby containers. */
    void requestTakeItems(String itemId, int count);

    /** Tries to put what the inventory could not take into nearby containers; returns the rest. */
    default ItemStack stash(net.minecraft.server.level.ServerPlayer player, ItemStack stack) {
        return stack;
    }

    /** Asks the server to hand this item to the ME network for auto-crafting. */
    default boolean requestAe2Craft(String itemId, int amount) {
        return false;
    }

    /** Bulk variant: one packet for many items. */
    default void requestTakeItems(java.util.Map<String, Integer> items) {
        items.forEach(this::requestTakeItems);
    }



    /** Places a vanilla crafting recipe like the recipe book does; loaders without support return false. */
    default boolean placeRecipe(net.minecraft.world.inventory.AbstractContainerMenu menu, String recipeId, boolean maxItems) {
        return false;
    }

    /** True when using the stack in a crafting recipe leaves a reusable remainder (tools, buckets...). */
    boolean hasCraftingRemainder(net.minecraft.world.item.ItemStack stack);

    /** Item id handed back after using this stack in a craft (empty bucket...), or null. */
    String craftingRemainderId(net.minecraft.world.item.ItemStack stack);

    final class Holder {
        private static Platform instance;

        private Holder() {
        }

        public static void set(Platform platform) {
            instance = platform;
        }

        public static Platform get() {
            if (instance == null) {
                throw new IllegalStateException("Recipe Tree platform not initialised");
            }
            return instance;
        }

        public static boolean ready() {
            return instance != null;
        }
    }

    static Platform get() {
        return Holder.get();
    }
}
