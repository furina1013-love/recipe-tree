package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.TreeNode;

import javax.annotation.Nullable;

/** Current tree/node picked in the editor. Plain state so it is safe to touch from any side. */
public final class TreeSelection {

    @Nullable
    private static CraftTree tree;
    @Nullable
    private static TreeNode node;

    private TreeSelection() {
    }

    @Nullable
    public static CraftTree tree() {
        return tree;
    }

    @Nullable
    public static TreeNode node() {
        return node;
    }

    public static void select(CraftTree selectedTree, TreeNode selectedNode) {
        tree = selectedTree;
        node = selectedNode;
    }

    public static void clear() {
        tree = null;
        node = null;
    }
}
