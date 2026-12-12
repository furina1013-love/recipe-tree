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
    private java.util.Map<String, Integer> checkItems;
    private int checkTicks;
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
        return new TreePlanner.Context(JeiBridge.get(), get().probe(), Platform.get().config(),
                get().store.settings(), get().store.defaultRecipes, get().store.ingredientChoices,
                get().store.noRecipe);
    }

    @Nullable
    public CraftTree activeTree() {
        return store.active();
    }

    /** Creates a new tree whose root is {@code target}; optionally applies the recipe shown in JEI. */
    public CraftTree createTree(ItemKey target, @Nullable RecipeRef recipe) {
        for (CraftTree existing : store.trees) {
            if (existing.root != null && existing.root.target != null
                    && existing.root.target.id.equals(target.id)) {
                // the same tree is already open: reuse it instead of duplicating
                store.setActive(existing.id);
                if (recipe != null) {
                    existing.root.recipe = recipe;
                    existing.root.children.clear();
                    TreePlanner.expand(existing.root, context());
                }
                save();
                return existing;
            }
        }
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

    /** Remembers the recipe the player just picked for this output item. */
    public void rememberDefault(String outputId, String recipeId) {
        if (outputId == null || recipeId == null) {
            return;
        }
        store.setDefaultRecipe(outputId, recipeId);
        save();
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
        if (target.target != null) {
            store.setDefaultRecipe(target.target.id, recipe.recipeId);
        }
        TreePlanner.expand(target, context());
        save();
    }

    /** Asks the loader's client tick to (re)open the recipe-tree screen. */
    /** After a take request, re-check the inventory and report what is still missing. */
    public void scheduleMissingCheck(java.util.Map<String, Integer> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        checkItems = new java.util.LinkedHashMap<>(items);
        checkTicks = 60;
    }

    public void tick() {
        if (checkTicks <= 0 || checkItems == null) {
            return;
        }
        if (--checkTicks > 0) {
            return;
        }
        StringBuilder missing = new StringBuilder();
        int shown = 0;
        for (java.util.Map.Entry<String, Integer> entry : checkItems.entrySet()) {
            int lack = entry.getValue() - probe().count(entry.getKey());
            if (lack <= 0) {
                continue;
            }
            if (shown++ > 0) {
                missing.append("、");
            }
            missing.append(new cn.furina.recipetree.core.ItemKey(entry.getKey(), 1).displayName())
                    .append("×").append(lack);
            if (shown >= 4) {
                missing.append("…");
                break;
            }
        }
        if (shown > 0) {
            feedback("recipetree.msg.still_missing", missing.toString());
            // materials really are not coming: drop the jobs that need them
            java.util.Set<String> stuck = new java.util.HashSet<>();
            for (java.util.Map.Entry<String, Integer> entry : checkItems.entrySet()) {
                if (entry.getValue() - probe().count(entry.getKey()) > 0) {
                    stuck.add(entry.getKey());
                }
            }
            cn.furina.recipetree.craft.CraftExecutor.cancelJobsFor(stuck);
        }
        checkItems = null;
    }

    /** Pulls every missing leaf of one tree out of nearby storage. */
    public void takeTree(CraftTree tree) {
        if (tree == null || tree.root == null) {
            return;
        }
        java.util.Map<String, Integer> needs = new java.util.LinkedHashMap<>();
        collectNeeds(tree.root, needs, new java.util.HashSet<>());
        java.util.Map<String, Integer> missingItems = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<String, Integer> entry : needs.entrySet()) {
            int missing = entry.getValue() - probe().count(entry.getKey());
            if (missing > 0) {
                missingItems.put(entry.getKey(), missing);
            }
        }
        if (!missingItems.isEmpty()) {
            Platform.get().requestTakeItems(missingItems);
            scheduleMissingCheck(missingItems);
        }
        int missingTypes = missingItems.size();
        cn.furina.recipetree.core.TreePlan plan =
                cn.furina.recipetree.core.TreePlan.of(tree.root, probe());
        if (!plan.blockers.isEmpty()) {
            feedback("recipetree.msg.machine_needed", plan.blockers.size());
        }
        feedback(missingTypes > 0 ? "recipetree.msg.take_tree" : "recipetree.msg.all_owned", tree.title());
    }

    /** Queues one whole tree at its configured amount (bookmark Ctrl+click). */
    public void craftTree(CraftTree tree) {
        if (tree == null || tree.root == null) {
            return;
        }
        tree.root.target.count = Math.max(1, store.buildCount(tree.id));
        cn.furina.recipetree.core.TreePlanner.expand(tree.root, context());
        queueMissing(tree.root, new java.util.HashSet<>());
        save();
        feedback("recipetree.msg.queued_tree", tree.title());
    }

    private void collectNeeds(cn.furina.recipetree.core.TreeNode node, java.util.Map<String, Integer> needs, java.util.Set<cn.furina.recipetree.core.TreeNode> seen) {
        if (node == null || node.target == null || !seen.add(node)) {
            return;
        }
        for (cn.furina.recipetree.core.TreeNode child : node.children) {
            collectNeeds(child, needs, seen);
        }
        if (!node.hasRecipe() || node.reusable) {
            needs.merge(node.target.id, node.target.count, Integer::sum);
        }
    }

    private void queueMissing(cn.furina.recipetree.core.TreeNode node, java.util.Set<cn.furina.recipetree.core.TreeNode> unused) {
        if (node == null || node.target == null) {
            return;
        }
        cn.furina.recipetree.core.TreePlan plan =
                cn.furina.recipetree.core.TreePlan.of(node, probe());
        if (!plan.missing.isEmpty()) {
            Platform.get().requestTakeItems(new java.util.LinkedHashMap<>(plan.missing));
            scheduleMissingCheck(plan.missing);
        }
        for (cn.furina.recipetree.core.TreeNode craft : plan.order) {
            int crafts = plan.crafts.getOrDefault(craft, 0);
            if (crafts <= 0 || craft.reusable || craft.recipe == null) {
                continue;
            }
            if (!cn.furina.recipetree.jei.JeiBridge.get().hasTransfer(craft.recipe)) {
                continue;
            }
            int output = Math.max(1, craft.recipe.outputCount);
            cn.furina.recipetree.craft.CraftExecutor.enqueue(craft.target.id, crafts * output, craft.recipe, craft.targets());
        }
    }

    public void requestOpenActive() {
        openRequested = true;
    }

    public boolean batchSelected(String treeId) {
        return batchExcluded.contains(treeId);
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
