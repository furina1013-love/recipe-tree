package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.InventoryProbe;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeJson;
import cn.furina.recipetree.core.TreePlanner;
import cn.furina.recipetree.core.TreeStore;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.jei.JeiBridge;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.nio.file.Path;

/** Client-side singleton: the trees, the player's inventory probe and deferred screen openings. */
public final class TreeClient {

    private static final TreeClient INSTANCE = new TreeClient();

    private final TreeStore store = new TreeStore();
    private Path storageFile;
    private boolean openRequested;
    private boolean returnToTree;
    private final java.util.Set<String> batchExcluded = new java.util.HashSet<>();

    private TreeClient() {
    }

    public static TreeClient get() {
        return INSTANCE;
    }

    public void init(Path file) {
        storageFile = file;
        TreeStore loaded = TreeJson.load(file);
        store.trees.clear();
        store.trees.addAll(loaded.trees);
        store.activeId = loaded.activeId;
        TreeSelection.clear();
        if (JeiBridge.available()) {
            JeiBridge.get().restoreBookmarks(store.trees);
        }
    }

    public TreeStore store() {
        return store;
    }

    public void save() {
        if (storageFile != null) {
            TreeJson.save(storageFile, store);
        }
    }

    public InventoryProbe probe() {
        return itemId -> {
            var player = Minecraft.getInstance().player;
            if (player == null) {
                return 0;
            }
            int total = 0;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (!stack.isEmpty() && Platform.get().itemId(stack.getItem()).equals(itemId)) {
                    total += stack.getCount();
                }
            }
            total += Platform.get().countExtra(player, itemId);
            return total;
        };
    }

    public static void feedback(String key, Object... args) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key, args), true);
        }
    }

    public static TreePlanner.Context context() {
        return new TreePlanner.Context(JeiBridge.get(), get().probe(), Platform.get().config(), get().store.settings());
    }

    @Nullable
    public CraftTree activeTree() {
        return store.active();
    }

    /** Creates a new tree whose root is {@code target}; optionally applies the recipe shown in JEI. */
    public CraftTree createTree(ItemKey target, @Nullable RecipeRef recipe) {
        TreeNode root = new TreeNode(new ItemKey(target.id, target.count));
        if (recipe != null) {
            root.recipe = recipe;
        }
        CraftTree tree = new CraftTree(target.displayName(), root);
        store.add(tree);
        if (recipe == null) {
            TreePlanner.resolveSingle(root, context());
        }
        if (root.hasRecipe()) {
            TreePlanner.expand(root, context());
        }
        save();
        JeiBridge.get().bookmark(tree);
        return tree;
    }

    /** Applies a recipe chosen from a JEI page to the node the player is working on. */
    /** True when the player opened JEI from the tree editor, so closing JEI should return there. */
    public void markReturnToTree() {
        returnToTree = true;
    }

    public boolean consumeReturnToTree() {
        boolean value = returnToTree;
        returnToTree = false;
        return value;
    }

    /** Applies the recipe shown on the JEI page, or starts a new tree when nothing is selected. */
    public void applyOrCreate(RecipeRef recipe, boolean forceNewTree) {
        if (recipe == null) {
            return;
        }
        TreeNode selected = TreeSelection.node();
        CraftTree tree = TreeSelection.tree();
        boolean compatible = selected != null && selected.target != null
                && selected.targets().contains(recipe.outputId);
        if (forceNewTree || tree == null || selected == null || !compatible) {
            ItemKey target = new ItemKey(recipe.outputId, Math.max(1, recipe.outputCount));
            createTree(target, recipe);
        } else {
            applyRecipeToCurrent(recipe);
        }
        requestOpenActive();
    }

    public void applyRecipeToCurrent(RecipeRef recipe) {
        TreeNode target = TreeSelection.node();
        CraftTree tree = TreeSelection.tree();
        if (tree != null && store.find(tree.id) == null) {
            TreeSelection.clear();
            target = null;
            tree = null;
        }
        if (target == null || tree == null) {
            if (recipe.outputId != null && !recipe.outputId.isEmpty()) {
                createTree(new ItemKey(recipe.outputId, Math.max(1, recipe.outputCount)), recipe);
            }
            return;
        }
        target.recipe = recipe;
        target.children.clear();
        target.expanded = false;
        TreePlanner.expand(target, context());
        save();
    }

    /** Asks the loader's client tick to (re)open the recipe-tree screen. */
    public void requestOpenActive() {
        openRequested = true;
    }

    public boolean batchSelected(String treeId) {
        return !batchExcluded.contains(treeId);
    }

    public void toggleBatch(String treeId) {
        if (!batchExcluded.remove(treeId)) {
            batchExcluded.add(treeId);
        }
    }

    public boolean allSelected() {
        for (var tree : store.trees) {
            if (batchExcluded.contains(tree.id)) {
                return false;
            }
        }
        return !store.trees.isEmpty();
    }

    public void toggleAllBatch() {
        if (allSelected()) {
            for (var tree : store.trees) {
                batchExcluded.add(tree.id);
            }
        } else {
            batchExcluded.clear();
        }
    }

    public boolean takeOpenRequest() {
        boolean value = openRequested;
        openRequested = false;
        return value;
    }
}
