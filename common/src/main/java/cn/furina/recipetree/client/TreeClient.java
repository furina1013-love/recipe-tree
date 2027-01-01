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
    /** Snapshots of the active tree, newest first (Ctrl+Z). */
    private final java.util.Deque<String> undoStack = new java.util.ArrayDeque<>();
    /** States removed by undo, newest first (Ctrl+Y). */
    private final java.util.Deque<String> redoStack = new java.util.ArrayDeque<>();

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
        // everything else has to come back too, otherwise remembered recipes and the
        // 'turned back into material' marks are lost on every restart
        store.settings = loaded.settings == null ? new cn.furina.recipetree.core.TreeSettings() : loaded.settings;
        store.defaultRecipes = loaded.defaultRecipes == null ? new java.util.HashMap<>() : loaded.defaultRecipes;
        store.ingredientChoices = loaded.ingredientChoices == null ? new java.util.HashMap<>() : loaded.ingredientChoices;
        store.noRecipe = loaded.noRecipe == null ? new java.util.HashSet<>() : loaded.noRecipe;
        store.catalysts = loaded.catalysts == null ? new java.util.HashSet<>() : loaded.catalysts;
        store.buildCounts = loaded.buildCounts == null ? new java.util.HashMap<>() : loaded.buildCounts;
        store.yields = loaded.yields == null ? new java.util.HashMap<>() : loaded.yields;
        store.containerReturns = loaded.containerReturns == null ? new java.util.HashMap<>() : loaded.containerReturns;
        cn.furina.recipetree.core.ContainerCache.load(store.containerReturns);
        TreeSelection.clear();
        if (JeiBridge.available()) {
            JeiBridge.get().restoreBookmarks(store.trees);
        }
    }

    public TreeStore store() {
        return store;
    }

    public void save() {
        if (!cn.furina.recipetree.core.ContainerCache.isEmpty()) {
            store.containerReturns = cn.furina.recipetree.core.ContainerCache.snapshot();
        }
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

    /** Inventory plus what the server reported in nearby containers (chests, ME network). */
    public InventoryProbe probeWithStorage() {
        InventoryProbe base = probe();
        return itemId -> {
            int owned = base.count(itemId);
            int nearby = cn.furina.recipetree.craft.Availability.fresh()
                    ? cn.furina.recipetree.craft.Availability.count(itemId) : 0;
            return Math.max(owned, nearby);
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
                get().store.noRecipe, get().store.catalysts, get().store.yieldRatios());
    }

    /** Same as {@link #context()} but counts nearby storage as owned (node colours). */
    public static TreePlanner.Context contextWithStorage() {
        return new TreePlanner.Context(JeiBridge.get(), get().probeWithStorage(), Platform.get().config(),
                get().store.settings(), get().store.defaultRecipes, get().store.ingredientChoices,
                get().store.noRecipe, get().store.catalysts, get().store.yieldRatios());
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
        pushUndo();
        target.recipe = recipe;
        target.children.clear();
        target.expanded = false;
        target.recipeCleared = false;
        if (target.target != null) {
            store.setDefaultRecipe(target.target.id, recipe.recipeId);
            store.unblockRecipe(target.target.id);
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
            missingItems.forEach((id, count) -> cn.furina.recipetree.craft.MaterialRequester.request(id, count));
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

    /** Remembers the tree as it is right now, before a structural change. */
    public void pushUndo() {
        CraftTree tree = activeTree();
        if (tree == null) {
            return;
        }
        String json = TreeJson.toJson(tree);
        if (json == null || json.equals(undoStack.peek())) {
            return;
        }
        undoStack.push(json);
        redoStack.clear();
        while (undoStack.size() > 24) {
            undoStack.removeLast();
        }
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /** Puts the previous version of the active tree back. */
    public boolean undo() {
        return step(undoStack, redoStack);
    }

    /** Re-applies what the last undo took away. */
    public boolean redo() {
        return step(redoStack, undoStack);
    }

    private boolean step(java.util.Deque<String> from, java.util.Deque<String> to) {
        CraftTree current = activeTree();
        if (current == null || from.isEmpty()) {
            return false;
        }
        CraftTree restored = TreeJson.fromJson(from.pop(), CraftTree.class);
        if (restored == null || restored.root == null) {
            return false;
        }
        restored.id = current.id;
        int index = store.trees.indexOf(current);
        if (index < 0) {
            return false;
        }
        String previous = TreeJson.toJson(current);
        if (previous != null) {
            to.push(previous);
            while (to.size() > 24) {
                to.removeLast();
            }
        }
        store.trees.set(index, restored);
        store.activeId = restored.id;
        TreeSelection.clear();
        save();
        return true;
    }

    /**
     * Asks the ME network around the player to craft the materials this tree is still missing.
     * Returns how many items were requested.
     */
    public int requestAe2(CraftTree tree) {
        if (tree == null || tree.root == null || tree.root.target == null) {
            return 0;
        }
        if (Minecraft.getInstance().player == null) {
            return 0;
        }
        if (!Platform.get().isModLoaded("ae2")) {
            feedback("recipetree.msg.no_ae2");
            return 0;
        }
        // Send the finished item, not its leaves: AE2 plans the whole chain itself, so
        // sub-levels with their own recipes get crafted too.
        int amount = Math.max(1, Math.max(tree.root.target.count, store.buildCount(tree.id)));
        if (!Platform.get().requestAe2Craft(tree.root.target.id, amount)) {
            feedback("recipetree.msg.ae2_none");
            return 0;
        }
        feedback("recipetree.msg.ae2_sent", amount);
        return amount;
    }

    /** Writes a plain-text shopping list next to the tree file and copies it to the clipboard. */
    public String exportTree(CraftTree tree) {
        if (tree == null || tree.root == null) {
            return null;
        }
        cn.furina.recipetree.core.TreePlan plan = cn.furina.recipetree.core.TreePlan.of(tree.root, probe());
        StringBuilder text = new StringBuilder();
        text.append(tree.title()).append(" x").append(Math.max(1, tree.root.target == null ? 1 : tree.root.target.count)).append('\n');
        text.append("--- materials ---\n");
        for (java.util.Map.Entry<String, Integer> entry : plan.total.entrySet()) {
            int have = Math.max(0, entry.getValue() - plan.missing.getOrDefault(entry.getKey(), 0));
            text.append(new cn.furina.recipetree.core.ItemKey(entry.getKey(), 1).displayName())
                    .append(" x").append(entry.getValue())
                    .append("  have ").append(have)
                    .append("  missing ").append(plan.missing.getOrDefault(entry.getKey(), 0)).append('\n');
        }
        if (!plan.returns.isEmpty()) {
            text.append("--- returned ---\n");
            for (java.util.Map.Entry<String, Integer> entry : plan.returns.entrySet()) {
                text.append(new cn.furina.recipetree.core.ItemKey(entry.getKey(), 1).displayName())
                        .append(" x").append(entry.getValue()).append('\n');
            }
        }
        text.append("--- steps ---\n");
        int step = 1;
        for (TreeNode node : plan.order) {
            int crafts = plan.crafts.getOrDefault(node, 0);
            if (crafts <= 0 || node.target == null) {
                continue;
            }
            text.append(step++).append(". ").append(node.target.displayName())
                    .append(" x").append(crafts * Math.max(1, node.recipe == null ? 1 : node.recipe.outputCount))
                    .append(" (").append(crafts).append(" crafts)\n");
        }
        String body = text.toString();
        try {
            java.nio.file.Path dir = storageFile == null ? null : storageFile.getParent();
            if (dir != null) {
                dir = dir.resolve("exports");
                java.nio.file.Files.createDirectories(dir);
                String safe = tree.title().replaceAll("[^\\p{L}\\p{N}_-]", "_");
                java.nio.file.Files.writeString(dir.resolve(safe + ".txt"), body);
            }
        } catch (java.io.IOException ignored) {
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(body);
        return body;
    }

    /** Queues one whole tree at its configured amount (bookmark Ctrl+click). */
    public void craftTree(CraftTree tree) {
        if (tree == null || tree.root == null) {
            return;
        }
        int wanted = Math.max(1, store.buildCount(tree.id));
        tree.root.target.count = wanted;
        if (Platform.get().hasServerChannel()) {
            int serverSteps = craftOnServer(java.util.List.of(tree));
            if (serverSteps > 0) {
                feedback("recipetree.msg.server_sent", serverSteps);
                return;
            }
        }
        cn.furina.recipetree.core.TreePlanner.expand(tree.root, context());
        int allowed = fitBatches(tree.root, wanted);
        if (allowed <= 0) {
            tree.root.target.count = wanted;
            feedback("recipetree.msg.partial", 0, wanted);
            return;
        }
        if (allowed < wanted) {
            tree.root.target.count = allowed;
            cn.furina.recipetree.core.TreePlanner.expand(tree.root, context());
            feedback("recipetree.msg.partial", allowed, wanted);
        }
        queueMissing(tree.root, new java.util.HashSet<>());
        save();
        feedback("recipetree.msg.queued_tree", tree.title());
    }

    /** Largest batch count the current inventory can actually cover (0 = nothing). */
    public int fitBatches(TreeNode root, int wanted) {
        cn.furina.recipetree.core.TreePlan plan = cn.furina.recipetree.core.TreePlan.of(root, probe());
        if (plan.missing.isEmpty()) {
            return wanted;
        }
        int best = wanted;
        for (java.util.Map.Entry<String, Integer> entry : plan.missing.entrySet()) {
            int total = plan.total.getOrDefault(entry.getKey(), 0);
            if (total <= 0) {
                continue;
            }
            int owned = Math.max(0, total - entry.getValue());
            int fit = (int) Math.floor(owned * (double) wanted / total);
            best = Math.min(best, fit);
        }
        return Math.max(0, best);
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
            plan.missing.forEach((id, count) -> cn.furina.recipetree.craft.MaterialRequester.request(id, count));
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

    /**
     * Sends the craft plan of these trees to the server, which then crafts it step by step on
     * its own tick with no crafting menu involved. Returns the number of steps sent
     * (0 when the server cannot take it, so the caller falls back to the menu queue).
     */
    public int craftOnServer(java.util.List<CraftTree> trees) {
        if (trees == null || trees.isEmpty() || !Platform.get().hasServerChannel()) {
            return 0;
        }
        java.util.List<String> ids = new java.util.ArrayList<>();
        java.util.List<Integer> times = new java.util.ArrayList<>();
        for (CraftTree tree : trees) {
            if (tree == null || tree.root == null || tree.root.target == null) {
                continue;
            }
            TreePlanner.expand(tree.root, context());
            cn.furina.recipetree.core.TreePlan plan =
                    cn.furina.recipetree.core.TreePlan.of(tree.root, probe());
            for (TreeNode node : plan.order) {
                int crafts = plan.crafts.getOrDefault(node, 0);
                if (crafts <= 0 || node.recipe == null || node.recipe.recipeId == null
                        || node.recipe.recipeId.isEmpty() || node.recipe.requiresMachine) {
                    continue;
                }
                ids.add(node.recipe.recipeId);
                times.add(crafts);
            }
        }
        return sendServerCraft(ids, times) ? ids.size() : 0;
    }

    /** Sends this node's own craft step to the server (limitCrafts <= 0: its whole amount). */
    public int craftNodeOnServer(TreeNode node, int limitCrafts) {
        if (node == null || node.target == null || !node.hasRecipe() || !Platform.get().hasServerChannel()) {
            return 0;
        }
        String recipeId = node.recipe.recipeId;
        if (recipeId == null || recipeId.isEmpty()) {
            return 0;
        }
        int output = Math.max(1, node.recipe.outputCount);
        int crafts = limitCrafts > 0 ? limitCrafts : Math.max(1, (node.target.count + output - 1) / output);
        return sendServerCraft(java.util.List.of(recipeId), java.util.List.of(crafts)) ? 1 : 0;
    }

    private boolean sendServerCraft(java.util.List<String> ids, java.util.List<Integer> times) {
        if (ids.isEmpty() || !Platform.get().hasServerChannel()) {
            return false;
        }
        // drops the menu queue and cancels a running server job before the new one replaces it
        cn.furina.recipetree.craft.CraftExecutor.clearQueue();
        if (!Platform.get().requestServerCraft(ids, times)) {
            return false;
        }
        cn.furina.recipetree.craft.CraftExecutor.setServerMode(true);
        cn.furina.recipetree.craft.ServerCraftStatus.sent(ids.size());
        return true;
    }

    public void requestOpenActive() {
        openRequested = true;
    }

    public boolean batchSelected(String treeId) {
        // the set holds the trees the player unticked, so selected = not excluded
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
