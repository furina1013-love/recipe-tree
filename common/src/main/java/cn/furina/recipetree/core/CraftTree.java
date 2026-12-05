package cn.furina.recipetree.core;

import java.util.UUID;

/** One named tree (one root target). Several trees can exist side by side. */
public final class CraftTree {

    public String id = UUID.randomUUID().toString();
    public String name = "New Tree";
    public int color = 0xFF4A90D9;
    public long createdAt = System.currentTimeMillis();
    public TreeNode root;

    public CraftTree() {
    }

    public CraftTree(String name, TreeNode root) {
        this.name = name;
        this.root = root;
    }

    public String title() {
        if (root != null && root.target != null) {
            return root.target.displayName();
        }
        return name;
    }
}
