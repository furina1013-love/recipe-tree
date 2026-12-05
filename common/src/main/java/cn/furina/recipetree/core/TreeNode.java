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
}
