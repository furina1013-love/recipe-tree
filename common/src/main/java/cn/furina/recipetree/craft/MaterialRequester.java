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

    private MaterialRequester() {
    }

    /** Asks for one item by id; used by the aggregated batch pre-fetch. */
    public static void request(String itemId, int count) {
        if (itemId != null && !itemId.isEmpty() && count > 0) {
            Platform.get().requestTakeItems(itemId, count);
        }
    }

    public static void requestFor(RecipeRef ref) {
        if (ref == null) {
            return;
        }
        if (SophisticatedItemActionsCompat.restock(ref, false)) {
            return;
        }
        InventoryProbe probe = TreeClient.get().probe();
        for (IngredientSlot slot : ref.inputs) {
            ItemKey pick = pick(slot, probe);
            if (pick == null) {
                continue;
            }
            int extra = 0;
            var localPlayer = net.minecraft.client.Minecraft.getInstance().player;
            if (localPlayer != null) {
                extra = cn.furina.recipetree.platform.Platform.get().countExtra(localPlayer, pick.id);
            }
            int missing = slot.count - probe.count(pick.id) - extra;
            if (missing > 0) {
                Platform.get().requestTakeItems(pick.id, missing);
            }
        }
    }

    public static void requestFor(TreeNode node) {
        if (node == null) {
            return;
        }
        if (node.hasRecipe()) {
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
