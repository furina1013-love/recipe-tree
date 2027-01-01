package cn.furina.recipetree.craft;

import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.compat.SophisticatedItemActionsCompat;
import cn.furina.recipetree.core.IngredientSlot;
import cn.furina.recipetree.core.InventoryProbe;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.platform.Platform;

/** Asks the server to pull the missing ingredients of a recipe/node out of nearby containers. */
public final class MaterialRequester {

    /** How long an asked amount stays credited as "on its way" before it may be asked again. */
    private static final long IN_FLIGHT_MS = 3000L;

    /** item id -> {asked count, expire time}: asked for, not visible in the inventory yet. */
    private static final java.util.Map<String, long[]> ASKED = new java.util.HashMap<>();

    private MaterialRequester() {
    }

    /**
     * Asks the server for {@code missing} more of an item, minus whatever was already asked for
     * and has not arrived yet. Without the credit every caller (queue, executor retry, buttons)
     * subtracted only the inventory and the server ended up taking the same items several times.
     */
    public static void request(String itemId, int missing) {
        if (itemId == null || itemId.isEmpty() || missing <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        long[] entry = ASKED.get(itemId);
        int pending = 0;
        if (entry != null && entry[1] > now) {
            pending = (int) entry[0];
        } else if (entry != null) {
            ASKED.remove(itemId);
        }
        int ask = missing - pending;
        if (ask <= 0) {
            return;
        }
        ASKED.put(itemId, new long[]{pending + ask, now + IN_FLIGHT_MS});
        Platform.get().requestTakeItems(itemId, ask);
    }

    public static void requestFor(RecipeRef ref) {
        requestFor(ref, 1);
    }

    /** Asks for the ingredients of {@code crafts} batches, not just one. */
    public static void requestFor(RecipeRef ref, int crafts) {
        if (ref == null) {
            return;
        }
        if (viaSiaOnly()) {
            // the server does not run this mod: SIA's own recipe restock is the only take path
            SophisticatedItemActionsCompat.restock(ref, false);
            return;
        }
        int batches = Math.max(1, crafts);
        InventoryProbe probe = TreeClient.get().probe();
        java.util.Map<String, Integer> need = new java.util.LinkedHashMap<>();
        for (IngredientSlot slot : ref.inputs) {
            ItemKey pick = pick(slot, probe);
            if (pick == null) {
                continue;
            }
            // the same item can fill several slots: sum them before subtracting the inventory
            need.merge(pick.id, Math.max(1, slot.count) * batches, Integer::sum);
        }
        need.forEach((id, total) -> {
            int missing = total - probe.count(id);
            if (missing > 0) {
                request(id, missing);
            }
        });
    }

    public static void requestFor(TreeNode node) {
        if (node == null) {
            return;
        }
        if (node.hasRecipe()) {
            if (viaSiaOnly()) {
                SophisticatedItemActionsCompat.restock(node.recipe, node.target != null && node.target.count > 1);
                return;
            }
            // the node's whole amount, not a fixed full stack
            int output = Math.max(1, node.recipe.outputCount);
            int crafts = Math.max(1, (node.target.count + output - 1) / output);
            requestFor(node.recipe, crafts);
            return;
        }
        if (node.target != null) {
            int missing = node.target.count - TreeClient.get().probe().countAny(node.targets());
            if (missing > 0) {
                request(node.target.id, missing);
            }
        }
    }

    /**
     * True when the take has to go through SIA's own client packet: our pipeline needs the
     * server half of this mod, SIA does not.
     */
    private static boolean viaSiaOnly() {
        return !Platform.get().hasServerChannel() && SophisticatedItemActionsCompat.loaded();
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
