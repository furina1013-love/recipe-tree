package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.List;

/** A node of the plan: one wanted item, the recipe chosen for it, and its children. */
public final class TreeNode {

    public ItemKey target;
    public RecipeRef recipe;
    public List<TreeNode> children = new ArrayList<>();
    public boolean expanded;
    public boolean reusable;
    public int depth;
    /** Raw amount this slot asks for in ONE craft of the parent (before multiplying). */
    public int slotCount = 1;
    /** The player removed the recipe of this node on purpose. */
    public boolean recipeCleared;
    /** All item ids that satisfy this node (a recipe ingredient can accept a whole tag). */
    public List<String> acceptable = new ArrayList<>();
    /** The planner closed a cycle: this item needs itself through its ancestors. */
    public boolean cycle;
    /** Placed in the recipe but never consumed (template / mold), so it is not a material. */
    public boolean catalyst;
    /** Item handed back by every craft that uses this node (empty bucket, glass bottle...). */
    public String containerId;

    public TreeNode() {
    }

    public TreeNode(ItemKey target) {
        this.target = target;
    }

    public boolean hasRecipe() {
        return recipe != null && recipe.typeId != null && !recipe.typeId.isEmpty();
    }

    public TreeNode child(int index) {
        return index >= 0 && index < children.size() ? children.get(index) : null;
    }

    /** Total amount of the target item this node is responsible for. */
    public int amount() {
        return target == null ? 0 : Math.max(1, target.count);
    }

    /** Item ids that count towards this node; falls back to the exact target. */
    public List<String> targets() {
        if (acceptable != null && !acceptable.isEmpty()) {
            return acceptable;
        }
        return target == null ? List.of() : List.of(target.id);
    }
}
