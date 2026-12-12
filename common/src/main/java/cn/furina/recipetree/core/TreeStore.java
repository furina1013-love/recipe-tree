package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.List;

/** All trees of the current player plus the active tab. */
public final class TreeStore {

    public List<CraftTree> trees = new ArrayList<>();
    public String activeId;
    public TreeSettings settings = new TreeSettings();
    public java.util.Map<String, Integer> buildCounts = new java.util.HashMap<>();
    /** output item id -> recipe id the player last chose for it. */
    public java.util.Map<String, String> defaultRecipes = new java.util.HashMap<>();
    /** "parentItemId#slotIndex" -> chosen alternative item id. */
    public java.util.Map<String, String> ingredientChoices = new java.util.HashMap<>();
    /** Items the player explicitly turned back into plain materials. */
    public java.util.Set<String> noRecipe = new java.util.HashSet<>();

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

    public String defaultRecipe(String outputId) {
        return outputId == null ? null : defaultRecipes.get(outputId);
    }

    public void setDefaultRecipe(String outputId, String recipeId) {
        if (outputId == null || outputId.isEmpty()) {
            return;
        }
        if (recipeId == null || recipeId.isEmpty()) {
            defaultRecipes.remove(outputId);
        } else {
            defaultRecipes.put(outputId, recipeId);
        }
    }

    public String ingredientChoice(String parentId, int slot) {
        return parentId == null ? null : ingredientChoices.get(parentId + "#" + slot);
    }

    public void setIngredientChoice(String parentId, int slot, String itemId) {
        if (parentId == null || parentId.isEmpty() || itemId == null || itemId.isEmpty()) {
            return;
        }
        ingredientChoices.put(parentId + "#" + slot, itemId);
    }

    public boolean recipeBlocked(String itemId) {
        return itemId != null && noRecipe.contains(itemId);
    }

    public void blockRecipe(String itemId) {
        if (itemId != null && !itemId.isEmpty()) {
            noRecipe.add(itemId);
        }
    }

    public void unblockRecipe(String itemId) {
        if (itemId != null) {
            noRecipe.remove(itemId);
        }
    }

    public int buildCount(String treeId) {
        Integer value = buildCounts.get(treeId);
        return value == null ? 1 : Math.max(1, value);
    }

    public void setBuildCount(String treeId, int count) {
        buildCounts.put(treeId, Math.max(1, count));
    }

    public TreeSettings settings() {
        if (settings == null) {
            settings = new TreeSettings();
        }
        return settings;
    }
}
