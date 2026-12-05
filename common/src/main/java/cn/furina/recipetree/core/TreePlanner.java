package cn.furina.recipetree.core;

import cn.furina.recipetree.config.TreeConfig;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns a wanted item into a plan tree: picks a recipe for every node, chooses ingredient
 * alternatives (preferring what the player already owns), applies the auto-pick rule and
 * guards against cycles and runaway depth.
 */
public final class TreePlanner {

    public record Context(RecipeQuery query, InventoryProbe inventory, TreeConfig config) {
    }

    private TreePlanner() {
    }

    /** Expands (or re-expands) a node and all its children according to the configured rules. */
    public static void expand(TreeNode node, Context ctx) {
        if (node == null || node.target == null) {
            return;
        }
        Set<String> path = new HashSet<>();
        expandRecursive(node, ctx, 0, path);
    }

    private static void expandRecursive(TreeNode node, Context ctx, int depth, Set<String> path) {
        if (node.target == null || depth > ctx.config().maxTreeDepth) {
            return;
        }
        node.depth = depth;
        node.children.clear();

        if (!node.hasRecipe()) {
            resolveSingle(node, ctx);
        }
        if (!node.hasRecipe()) {
            node.expanded = false;
            return;
        }

        node.expanded = true;
        path.add(node.target.id);
        List<IngredientSlot> slots = node.recipe.inputs;
        for (IngredientSlot slot : slots) {
            if (slot == null || slot.isEmpty()) {
                continue;
            }
            ItemKey chosen = choose(slot, ctx, path);
            if (chosen == null) {
                continue;
            }
            TreeNode child = new TreeNode(new ItemKey(chosen.id, slot.count));
            child.reusable = slot.reusable;
            child.depth = depth + 1;
            node.children.add(child);

            if (child.reusable) {
                continue;
            }
            if (path.contains(child.target.id)) {
                continue;
            }
            resolveSingle(child, ctx);
            if (child.hasRecipe()) {
                expandRecursive(child, ctx, depth + 1, path);
            }
        }
        path.remove(node.target.id);
    }

    /** Applies the "only one recipe -> pick it automatically" rule. */
    public static boolean resolveSingle(TreeNode node, Context ctx) {
        if (node.hasRecipe() || node.target == null) {
            return false;
        }
        List<RecipeRef> recipes = ctx.query().recipesFor(node.target.id);
        int usable = 0;
        RecipeRef only = null;
        for (RecipeRef ref : recipes) {
            if (ctx.config().isRecipeTypeIgnored(ref.typeId)) {
                continue;
            }
            usable++;
            only = ref;
        }
        if (usable == 1 && ctx.config().autoAddSingleRecipe) {
            node.recipe = only;
            return true;
        }
        return false;
    }

    private static ItemKey choose(IngredientSlot slot, Context ctx, Set<String> path) {
        ItemKey first = null;
        ItemKey craftable = null;
        for (ItemKey option : slot.options) {
            if (first == null) {
                first = option;
            }
            int owned = ctx.inventory() == null ? 0 : ctx.inventory().count(option.id);
            if (owned > 0 && ctx.config().preferOwnedIngredients) {
                return new ItemKey(option.id, slot.count);
            }
            if (craftable == null && !path.contains(option.id) && ctx.query().hasRecipe(option.id)) {
                craftable = option;
            }
        }
        if (craftable != null) {
            return new ItemKey(craftable.id, slot.count);
        }
        return first == null ? null : new ItemKey(first.id, slot.count);
    }

    /** Counts nodes that still need ingredients (used for the status bar). */
    public static int countNodes(TreeNode node) {
        if (node == null) {
            return 0;
        }
        int total = 1;
        for (TreeNode child : node.children) {
            total += countNodes(child);
        }
        return total;
    }

    public static NodeStatus statusOf(TreeNode node, Context ctx) {
        if (node == null || node.target == null) {
            return NodeStatus.UNRESOLVED;
        }
        if (ctx.inventory() != null && ctx.inventory().has(node.target.id, node.target.count)) {
            return NodeStatus.AVAILABLE;
        }
        if (!node.hasRecipe()) {
            return NodeStatus.UNRESOLVED;
        }
        boolean machine = node.recipe.requiresMachine;
        for (TreeNode child : node.children) {
            NodeStatus childStatus = statusOf(child, ctx);
            if (childStatus == NodeStatus.UNRESOLVED || childStatus == NodeStatus.MISSING) {
                return machine ? NodeStatus.MISSING : NodeStatus.MISSING;
            }
        }
        return machine ? NodeStatus.MISSING : NodeStatus.CRAFTABLE;
    }
}
