package cn.furina.recipetree.core;

/** Read-only view over the player inventory. */
public interface InventoryProbe {

    int count(String itemId);

    default boolean has(String itemId, int amount) {
        return count(itemId) >= amount;
    }

    /** Combined count of interchangeable items (tag / ingredient alternatives). */
    default int countAny(java.util.List<String> itemIds) {
        int total = 0;
        for (String itemId : itemIds) {
            total += count(itemId);
        }
        return total;
    }

    default boolean hasAny(java.util.List<String> itemIds, int amount) {
        return countAny(itemIds) >= amount;
    }
}
