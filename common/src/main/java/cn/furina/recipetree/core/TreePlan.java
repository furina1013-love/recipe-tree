package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cost / progress calculation for one expanded tree.
 *
 * <p>Walks the tree top-down with a running pool of what the player already owns:
 * inventory first, then leftovers produced by sibling branches (surplus of an intermediate
 * craft is fed back so it is never counted twice). Only what is still uncovered becomes
 * "missing". Craft counts use {@code ceil(remaining / expected output)}, which is what keeps the
 * last craft from being dropped and handles chance outputs.
 */
public final class TreePlan {

    /** Gross amount of each base material the tree needs. */
    public final Map<String, Integer> total = new LinkedHashMap<>();
    /** Amount still uncovered after inventory and leftovers. */
    public final Map<String, Integer> missing = new LinkedHashMap<>();
    /** How many crafts each node needs (0 = already covered). */
    public final Map<TreeNode, Integer> crafts = new IdentityHashMap<>();
    /** How much of each node is still uncovered. */
    public final Map<TreeNode, Integer> remaining = new IdentityHashMap<>();
    /** Item id -> reason key when a branch cannot be crafted automatically. */
    public final Map<String, String> blockers = new LinkedHashMap<>();
    /** Items given back by the crafts (empty buckets, glass bottles...). */
    public final Map<String, Integer> returns = new LinkedHashMap<>();
    /** Children before parents, so intermediate products are crafted first. */
    public final List<TreeNode> order = new ArrayList<>();

    private final Map<String, Integer> pool = new LinkedHashMap<>();
    private final InventoryProbe probe;

    private TreePlan(InventoryProbe probe) {
        this.probe = probe;
    }

    public static TreePlan of(TreeNode root, InventoryProbe probe) {
        TreePlan plan = new TreePlan(probe);
        if (root != null && root.target != null) {
            plan.walk(root, Math.max(1, root.target.count));
        }
        return plan;
    }

    private void walk(TreeNode node, int desired) {
        if (node == null || node.target == null) {
            return;
        }
        if (node.catalyst) {
            // sits in the recipe but is never consumed: not a material, not a missing item
            crafts.put(node, 0);
            remaining.put(node, 0);
            return;
        }
        int left = take(node.targets(), Math.max(1, desired));
        remaining.put(node, left);
        if (!node.hasRecipe() || node.children.isEmpty()) {
            crafts.put(node, 0);
            // total is the gross requirement, missing is only the uncovered part
            add(total, node.target.id, Math.max(1, desired));
            add(missing, node.target.id, left);
            if (node.cycle) {
                blockers.put(node.target.id, "cycle");
            } else if (node.hasRecipe()) {
                // the planner could not expand it: smelting / machine / unsupported layout
                blockers.put(node.target.id, "machine");
            }
            return;
        }
        if (left <= 0) {
            crafts.put(node, 0);
            return;
        }
        if (node.recipe != null && node.recipe.requiresMachine) {
            blockers.put(node.target.id, "machine");
        }
        double output = Math.max(1.0, node.recipe.effectiveOutput());
        int count = Math.max(1, (int) Math.ceil(left / output));
        crafts.put(node, count);
        for (TreeNode child : node.children) {
            // the slot amount is the raw per-craft cost; the craft count is applied here only
            int perCraft = Math.max(1, child.slotCount);
            int wanted = (child.reusable || child.catalyst) ? perCraft : perCraft * count;
            walk(child, wanted);
            if (child.containerId != null && !child.containerId.isEmpty() && !child.catalyst) {
                // only what was actually covered hands a container back
                int uncovered = remaining.getOrDefault(child, 0);
                int given = wanted - uncovered;
                if (given > 0) {
                    add(pool, child.containerId, given);
                    add(returns, child.containerId, given);
                }
            }
        }
        order.add(node);
        int surplus = (int) Math.round(count * output) - left;
        if (surplus > 0) {
            add(pool, node.target.id, surplus);
        }
    }

    /** Draws up to {@code want} items of the node from inventory / leftover pool. */
    private int take(List<String> ids, int want) {
        if (ids == null || ids.isEmpty() || want <= 0) {
            return want;
        }
        int left = want;
        for (String id : ids) {
            if (left <= 0) {
                break;
            }
            int have = pool.containsKey(id) ? pool.get(id) : (probe == null ? 0 : probe.count(id));
            if (have <= 0) {
                pool.put(id, 0);
                continue;
            }
            int used = Math.min(have, left);
            pool.put(id, have - used);
            left -= used;
        }
        return left;
    }

    /** One line per node: item, per-craft slot amount, crafts, still needed. */
    public void dump(String title) {
        if (!cn.furina.recipetree.debug.DebugLog.enabled()) {
            return;
        }
        StringBuilder sb = new StringBuilder("plan " + title);
        for (Map.Entry<TreeNode, Integer> entry : remaining.entrySet()) {
            TreeNode node = entry.getKey();
            sb.append("\n  ").append(node.depth).append(' ')
                    .append(node.target == null ? "?" : node.target.id)
                    .append(" slot=").append(node.slotCount)
                    .append(" want=").append(node.target == null ? 0 : node.target.count)
                    .append(" crafts=").append(crafts.getOrDefault(node, 0))
                    .append(" left=").append(entry.getValue())
                    .append(node.catalyst ? " catalyst" : "")
                    .append(node.cycle ? " cycle" : "")
                    .append(node.hasRecipe() ? " out=" + Math.max(1, node.recipe.outputCount) : " leaf");
        }
        sb.append("\n  total=").append(total).append(" missing=").append(missing);
        if (!returns.isEmpty()) {
            sb.append(" returns=").append(returns);
        }
        cn.furina.recipetree.debug.DebugLog.log(sb.toString());
    }

    private static void add(Map<String, Integer> map, String id, int amount) {
        if (id != null && amount > 0) {
            map.merge(id, amount, Integer::sum);
        }
    }
}
