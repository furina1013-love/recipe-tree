package cn.furina.recipetree.core;

/** Read-only view over the player inventory. */
public interface InventoryProbe {

    int count(String itemId);

    default boolean has(String itemId, int amount) {
        return count(itemId) >= amount;
    }
}
