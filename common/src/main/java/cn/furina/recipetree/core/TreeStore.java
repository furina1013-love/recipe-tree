package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.List;

/** All trees of the current player plus the active tab. */
public final class TreeStore {

    public List<CraftTree> trees = new ArrayList<>();
    public String activeId;
    public TreeSettings settings = new TreeSettings();

    public CraftTree active() {
        if (trees.isEmpty()) {
            return null;
        }
        for (CraftTree tree : trees) {
            if (tree.id.equals(activeId)) {
                return tree;
            }
        }
        return trees.get(0);
    }

    public CraftTree find(String id) {
        for (CraftTree tree : trees) {
            if (tree.id.equals(id)) {
                return tree;
            }
        }
        return null;
    }

    public CraftTree add(CraftTree tree) {
        trees.add(tree);
        activeId = tree.id;
        return tree;
    }

    public boolean remove(String id) {
        CraftTree tree = find(id);
        if (tree == null) {
            return false;
        }
        trees.remove(tree);
        if (id.equals(activeId)) {
            activeId = trees.isEmpty() ? null : trees.get(0).id;
        }
        return true;
    }

    public void setActive(String id) {
        if (find(id) != null) {
            activeId = id;
        }
    }

    public boolean isEmpty() {
        return trees.isEmpty();
    }

    public TreeSettings settings() {
        if (settings == null) {
            settings = new TreeSettings();
        }
        return settings;
    }
}
