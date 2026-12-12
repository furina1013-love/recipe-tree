package cn.furina.recipetree.craft;

import cn.furina.recipetree.core.IngredientSlot;
import cn.furina.recipetree.core.InventoryProbe;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.compat.SophisticatedItemActionsCompat;
import cn.furina.recipetree.platform.Platform;

/** Asks the server to pull the missing ingredients of a recipe/node out of nearby containers. */
public final class MaterialRequester {

    private static final java.util.Map<String, Long> LAST = new java.util.HashMap<>();

    private MaterialRequester() {
    }

    /** True when this item was asked for very recently; keeps SIA from spamming its toast. */
    private static boolean throttled(String itemId) {
        long now = System.currentTimeMillis();
        Long last = LAST.get(itemId);
        if (last != null && now - last < 1500) {
            return true;
        }
        LAST.put(itemId, now);
        return false;
    }

    /** Asks for one item by id; used by the aggregated batch pre-fetch. */
    public static void request(String itemId, int count) {
        if (itemId != null && !itemId.isEmpty() && count > 0 && !throttled(itemId)) {
            Platform.get().requestTakeItems(itemId, count);
        }
    }

    public static void requestFor(RecipeRef ref) {
        requestFor(ref, 1);
    }

    /** Asks for the ingredients of {@code crafts} batches, not just one. */
    public static void requestFor(RecipeRef ref, int crafts) {
        if (ref == null) {
            return;
        }
        int batches = Math.max(1, crafts);
        SophisticatedItemActionsCompat.restock(ref, false);
        InventoryProbe probe = TreeClient.get().probe();
        for (IngredientSlot slot : ref.inputs) {
            ItemKey pick = pick(slot, probe);
            if (pick == null) {
                continue;
            }
            int missing = slot.count * batches - probe.count(pick.id);
            if (missing > 0) {
                request(pick.id, missing);
            }
        }
    }

    public static void requestFor(TreeNode node) {
        if (node == null) {
            return;
        }
        if (node.hasRecipe()) {
            SophisticatedItemActionsCompat.restock(node.recipe, node.target != null && node.target.count > 1);
            requestFor(node.recipe);
            return;
        }
        if (node.target != null) {
            int missing = node.target.count - TreeClient.get().probe().countAny(node.targets());
            if (missing > 0) {
                Platform.get().requestTakeItems(node.target.id, missing);
            }
        }
    }

    private static ItemKey pick(IngredientSlot slot, InventoryProbe probe) {
        ItemKey best = null;
        for (ItemKey option : slot.options) {
            if (best == null) {
                best = option;
            }
            if (probe.count(option.id) > 0) {
                return option;
            }
        }
        return best;
    }
}
