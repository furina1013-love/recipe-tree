package cn.furina.recipetree.core;

import cn.furina.recipetree.config.TreeConfig;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns a wanted item into a plan tree: picks a recipe for every node, chooses ingredient
 * alternatives (preferring what the player already owns), applies the auto-pick rule and
 * guards against cycles and runaway depth.
 *
 * <p>Re-expanding keeps the child nodes that are still used, so recipes the player picked by
 * hand are not thrown away when a parent is expanded again.
 */
public final class TreePlanner {

    public record Context(RecipeQuery query, InventoryProbe inventory, TreeConfig config, TreeSettings settings,
                          java.util.Map<String, String> defaults, java.util.Map<String, String> choices,
                          java.util.Set<String> blocked, java.util.Set<String> catalysts,
                          java.util.Map<String, Double> yields) {

        public Context(RecipeQuery query, InventoryProbe inventory, TreeConfig config, TreeSettings settings) {
            this(query, inventory, config, settings, java.util.Map.of(), java.util.Map.of(), java.util.Set.of(),
                    java.util.Set.of(), java.util.Map.of());
        }

        public Context(RecipeQuery query, InventoryProbe inventory, TreeConfig config, TreeSettings settings,
                       java.util.Map<String, String> defaults, java.util.Map<String, String> choices,
                       java.util.Set<String> blocked) {
            this(query, inventory, config, settings, defaults, choices, blocked, java.util.Set.of(),
                    java.util.Map.of());
        }
    }

    private TreePlanner() {
    }

    public static void expand(TreeNode node, Context ctx) {
        if (node == null || node.target == null) {
            return;
        }
        expandRecursive(node, ctx, 0, new HashSet<>());
    }

    private static void expandRecursive(TreeNode node, Context ctx, int depth, Set<String> path) {
        if (node.target == null || depth > ctx.config().maxTreeDepth) {
            return;
        }
        node.depth = depth;

        if (!node.hasRecipe()) {
            resolveSingle(node, ctx);
        }
        if (!node.hasRecipe()) {
            node.expanded = false;
            return;
        }
        applyLearnedYield(node, ctx);

        node.expanded = true;
        int crafts = Math.max(1, (int) Math.ceil(Math.max(1, node.target.count)
                / Math.max(1.0, node.recipe.effectiveOutput())));
        path.add(node.target.id);
        List<TreeNode> previous = new ArrayList<>(node.children);
        List<TreeNode> next = new ArrayList<>();

        for (int slotIndex = 0; slotIndex < node.recipe.inputs.size(); slotIndex++) {
            IngredientSlot slot = node.recipe.inputs.get(slotIndex);
            if (slot == null || slot.isEmpty()) {
                continue;
            }
            ItemKey chosen = choose(slot, ctx, path, previous, node.target.id, slotIndex);
            if (chosen == null) {
                continue;
            }
            int amount = Math.max(1, slot.count) * crafts;
            TreeNode child = findChild(previous, chosen.id);
            if (child == null) {
                child = new TreeNode(new ItemKey(chosen.id, amount));
            } else if (next.contains(child)) {
                // same ingredient in a second slot: add its share, never merge the node with itself
                child.target.count += amount;
                child.slotCount += Math.max(1, slot.count);
                for (String id : acceptableFor(slot, chosen, ctx)) {
                    if (!child.acceptable.contains(id)) {
                        child.acceptable.add(id);
                    }
                }
                continue;
            } else {
                child.target = new ItemKey(chosen.id, amount);
            }
            child.slotCount = Math.max(1, slot.count);
            child.reusable = slot.reusable;
            child.depth = depth + 1;
            child.acceptable = acceptableFor(slot, chosen, ctx);
            child.catalyst = ctx.catalysts() != null && ctx.catalysts().contains(child.target.id);
            child.containerId = slot.containerId;
            child.cycle = false;
            next.add(child);

            if (path.contains(child.target.id)) {
                // A needs B, B needs A: stop here and let the plan report it instead of
                // blowing the requirement up until maxTreeDepth
                child.cycle = true;
                continue;
            }
            if (child.reusable || child.catalyst) {
                continue;
            }
            resolveSingle(child, ctx);
            if (child.hasRecipe()) {
                expandRecursive(child, ctx, depth + 1, path);
            }
        }
        node.children = mergeDuplicates(next);
        path.remove(node.target.id);
    }

    /**
     * Recipes whose real output is lower than JEI says (chance outputs, mods that lie about the
     * count) are planned by what the player actually got, not by the declared count.
     */
    private static void applyLearnedYield(TreeNode node, Context ctx) {
        if (node.recipe == null || ctx.yields() == null || node.recipe.recipeId == null) {
            return;
        }
        Double ratio = ctx.yields().get(node.recipe.recipeId);
        if (ratio == null || ratio <= 0) {
            return;
        }
        int out = Math.max(1, node.recipe.outputCount);
        node.recipe.outputChance = (float) Math.min(1.0, ratio / out);
    }

    /** Applies the "only one recipe -> pick it automatically" rule. */
    public static boolean resolveSingle(TreeNode node, Context ctx) {
        if (node.hasRecipe() || node.target == null) {
            return false;
        }
        if (node.recipeCleared) {
            return false;
        }
        if (ctx.blocked() != null && ctx.blocked().contains(node.target.id)) {
            return false;
        }
        List<RecipeRef> recipes = ctx.query().recipesFor(node.target.id);
        String remembered = ctx.defaults() == null ? null : ctx.defaults().get(node.target.id);
        if (remembered != null) {
            for (RecipeRef ref : recipes) {
                if (remembered.equals(ref.recipeId)
                        && !ctx.config().isRecipeTypeIgnored(ref.typeId, ctx.settings().ignoreAutoAdaptedRecipes)) {
                    node.recipe = ref;
                    return true;
                }
            }
        }
        int usable = 0;
        RecipeRef only = null;
        for (RecipeRef ref : recipes) {
            if (ctx.config().isRecipeTypeIgnored(ref.typeId, ctx.settings().ignoreAutoAdaptedRecipes)) {
                continue;
            }
            usable++;
            only = ref;
        }
        if (usable == 1 && ctx.settings().autoAddSingleRecipe) {
            node.recipe = only;
            return true;
        }
        return false;
    }

    private static List<String> acceptableFor(IngredientSlot slot, ItemKey chosen, Context ctx) {
        List<String> ids = new ArrayList<>();
        if (ctx.settings().matchEquivalentIngredients) {
            for (ItemKey option : slot.options) {
                if (!ids.contains(option.id)) {
                    ids.add(option.id);
                }
            }
        }
        if (ids.isEmpty()) {
            ids.add(chosen.id);
        }
        return ids;
    }

    /** Same ingredient used in several slots of one recipe collapses into a single node. */
    private static List<TreeNode> mergeDuplicates(List<TreeNode> children) {
        List<TreeNode> merged = new ArrayList<>();
        for (TreeNode child : children) {
            if (child.target == null) {
                continue;
            }
            TreeNode existing = findChild(merged, child.target.id);
            if (existing == null) {
                merged.add(child);
            } else {
                existing.target.count += child.target.count;
                existing.slotCount = Math.max(1, existing.slotCount + child.slotCount);
                existing.cycle |= child.cycle;
                existing.catalyst |= child.catalyst;
                for (String id : child.acceptable) {
                    if (!existing.acceptable.contains(id)) {
                        existing.acceptable.add(id);
                    }
                }
            }
        }
        return merged;
    }

    /** Flattened gross cost of the whole tree (item id -> amount), leftover-aware. */
    public static java.util.Map<String, Integer> totalMaterials(TreeNode root) {
        return TreePlan.of(root, null).total;
    }

    /** Leftover-aware plan for the current inventory. */
    public static TreePlan plan(TreeNode root, InventoryProbe probe) {
        return TreePlan.of(root, probe);
    }

    private static TreeNode findChild(List<TreeNode> previous, String id) {
        for (TreeNode child : previous) {
            if (child.target != null && id.equals(child.target.id)) {
                return child;
            }
        }
        return null;
    }

    /**
     * Picks the highest tier of a tag: an option that is not an ingredient of another option
     * (AE2 cell components, storage blocks...) instead of always taking the first one.
     */
    private static ItemKey highestTier(IngredientSlot slot, Context ctx, String parentId, Set<String> path) {
        if (slot.options.size() < 2) {
            return null;
        }
        Set<String> lower = new HashSet<>();
        for (ItemKey option : slot.options) {
            List<RecipeRef> recipes = ctx.query().recipesFor(option.id);
            for (RecipeRef ref : recipes) {
                for (IngredientSlot input : ref.inputs) {
                    for (ItemKey inner : input.options) {
                        lower.add(inner.id);
                    }
                }
            }
        }
        ItemKey best = null;
        for (ItemKey option : slot.options) {
            if (option.id.equals(parentId) || path.contains(option.id) || lower.contains(option.id)) {
                continue;
            }
            best = option;
        }
        return best;
    }

    private static ItemKey choose(IngredientSlot slot, Context ctx, Set<String> path, List<TreeNode> previous,
                                  String parentId, int slotIndex) {
        String remembered = ctx.choices() == null ? null : ctx.choices().get(parentId + "#" + slotIndex);
        if (remembered != null) {
            for (ItemKey option : slot.options) {
                if (remembered.equals(option.id)) {
                    return new ItemKey(option.id, slot.count);
                }
            }
        }
        ItemKey first = null;
        ItemKey craftable = null;
        ItemKey insideTree = null;
        ItemKey mostOwned = null;
        int ownedCount = 0;
        for (ItemKey option : slot.options) {
            if (first == null) {
                first = option;
            }
            if (insideTree == null && findChild(previous, option.id) != null) {
                insideTree = option;
            }
            int have = ctx.inventory() == null ? 0 : ctx.inventory().count(option.id);
            if (have > ownedCount) {
                ownedCount = have;
                mostOwned = option;
            }
            if (craftable == null && !path.contains(option.id) && ctx.query().hasRecipe(option.id)) {
                craftable = option;
            }
        }
        if (insideTree != null && ctx.settings().matchEquivalentIngredients) {
            // the material the player already picked for this slot wins over auto-picking
            return new ItemKey(insideTree.id, slot.count);
        }
        if (mostOwned != null && ctx.config().preferOwnedIngredients) {
            // the alternative the player has the most of: mixing materials then actually helps
            return new ItemKey(mostOwned.id, slot.count);
        }
        if (insideTree != null) {
            return new ItemKey(insideTree.id, slot.count);
        }
        ItemKey tier = highestTier(slot, ctx, parentId, path);
        if (tier != null) {
            return new ItemKey(tier.id, slot.count);
        }
        if (craftable != null) {
            return new ItemKey(craftable.id, slot.count);
        }
        return first == null ? null : new ItemKey(first.id, slot.count);
    }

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

    /**
     * Every node status in one post-order pass. Calling {@link #statusOf} per node walks the
     * subtree again each time, which is quadratic and shows up on big trees every frame.
     */
    public static java.util.Map<TreeNode, NodeStatus> statuses(TreeNode root, Context ctx) {
        java.util.Map<TreeNode, NodeStatus> out = new java.util.IdentityHashMap<>();
        fillStatus(root, ctx, out);
        return out;
    }

    private static NodeStatus fillStatus(TreeNode node, Context ctx, java.util.Map<TreeNode, NodeStatus> out) {
        if (node == null) {
            return NodeStatus.UNRESOLVED;
        }
        if (node.target == null) {
            out.put(node, NodeStatus.UNRESOLVED);
            return NodeStatus.UNRESOLVED;
        }
        if (ctx.inventory() != null && ctx.inventory().hasAny(node.targets(), node.target.count)) {
            out.put(node, NodeStatus.AVAILABLE);
            return NodeStatus.AVAILABLE;
        }
        if (!node.hasRecipe()) {
            out.put(node, NodeStatus.UNRESOLVED);
            return NodeStatus.UNRESOLVED;
        }
        NodeStatus result = node.recipe.requiresMachine ? NodeStatus.MISSING : NodeStatus.CRAFTABLE;
        for (TreeNode child : node.children) {
            NodeStatus childStatus = fillStatus(child, ctx, out);
            if (childStatus == NodeStatus.UNRESOLVED || childStatus == NodeStatus.MISSING) {
                result = NodeStatus.MISSING;
            }
        }
        out.put(node, result);
        return result;
    }

    public static NodeStatus statusOf(TreeNode node, Context ctx) {
        if (node == null || node.target == null) {
            return NodeStatus.UNRESOLVED;
        }
        if (ctx.inventory() != null && ctx.inventory().hasAny(node.targets(), node.target.count)) {
            return NodeStatus.AVAILABLE;
        }
        if (!node.hasRecipe()) {
            return NodeStatus.UNRESOLVED;
        }
        for (TreeNode child : node.children) {
            NodeStatus childStatus = statusOf(child, ctx);
            if (childStatus == NodeStatus.UNRESOLVED || childStatus == NodeStatus.MISSING) {
                return NodeStatus.MISSING;
            }
        }
        return node.recipe.requiresMachine ? NodeStatus.MISSING : NodeStatus.CRAFTABLE;
    }
}
