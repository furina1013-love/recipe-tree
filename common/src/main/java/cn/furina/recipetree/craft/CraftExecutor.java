package cn.furina.recipetree.craft;

import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.jei.JeiBridge;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Drives crafting for an open container: places ingredients through JEI's own transfer handler,
 * then polls for the result and quick-moves it. Only runs while a screen is open, so nothing
 * is automated behind the player's back.
 */
public final class CraftExecutor {

    private static final Deque<Job> QUEUE = new ArrayDeque<>();
    private static int cooldown;
    private static String pendingOutput;
    private static int pendingDeadline;
    private static Map<Integer, Integer> snapshot = new HashMap<>();
    private static final java.util.Map<String, Integer> ATTEMPTS = new java.util.HashMap<>();
    private static int gridStuck;
    private static int resultWarmup;
    private static Job pendingJob;
    private static int jobTransfers;
    private static int completed;
    /** True while the server is doing the crafting, so the client queue stays idle. */
    private static boolean serverMode;
    private static int deferred;
    private static final java.util.Map<String, Integer> MISSES = new java.util.HashMap<>();

    private CraftExecutor() {
    }

    public record Job(String itemId, int count, RecipeRef ref, List<String> targets) {
    }

    public static int pendingCount() {
        return QUEUE.size();
    }

    public static void enqueue(TreeNode node) {
        if (node == null || node.target == null || !node.hasRecipe()) {
            return;
        }
        enqueue(node.target.id, node.target.count, node.recipe, node.targets());
    }

    /** Batch entry point: same item merges into one job, different items form a queue. */
    public static void enqueue(String itemId, int count, RecipeRef ref, List<String> targets) {
        if (itemId == null || itemId.isEmpty() || ref == null) {
            return;
        }
        serverMode = false;
        for (Job job : QUEUE) {
            if (job.itemId().equals(itemId)) {
                // same item from another branch: add the amounts, keep one job
                Job merged = new Job(itemId, job.count() + Math.max(1, count), job.ref(), job.targets());
                QUEUE.remove(job);
                QUEUE.addFirst(merged);
                return;
            }
        }
        QUEUE.addLast(new Job(itemId, Math.max(1, count), ref, targets));
    }

    public static List<Job> snapshot() {
        return new ArrayList<>(QUEUE);
    }

    public static void clearQueue() {
        QUEUE.clear();
        jobTransfers = 0;
        completed = 0;
        deferred = 0;
    }

    public static boolean busy() {
        return pendingOutput != null || !QUEUE.isEmpty();
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            reset();
            return;
        }
        if (serverMode) {
            return;
        }
        if (cooldown > 0) {
            cooldown--;
        }

        if (pendingOutput != null) {
            if (!(minecraft.screen instanceof AbstractContainerScreen<?> screen)) {
                clearTransient();
                return;
            }
            if (resultWarmup > 0) {
                resultWarmup--;
                return;
            }
            if (takeOutput(minecraft, screen.getMenu(), pendingOutput)) {
                completeJob();
                if (screen.getMenu() instanceof CraftingMenu) {
                    clearGrid(screen.getMenu());
                }
            } else if (--pendingDeadline <= 0) {
                String failed = pendingOutput;
                String missKey = failed == null ? "" : failed;
                int misses = MISSES.merge(missKey, 1, Integer::sum);
                if (misses >= 2) {
                    MISSES.remove(missKey);
                    skipJob();
                    TreeClient.feedback("recipetree.msg.skipped", nameOf(failed));
                } else {
                    deferJob();
                    TreeClient.feedback("recipetree.msg.deferred", nameOf(failed));
                }
            }
            return;
        }

        if (!(minecraft.screen instanceof AbstractContainerScreen<?> screen)) {
            clearTransient();
            return;
        }
        if (!JeiBridge.available() || cooldown > 0) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu == minecraft.player.inventoryMenu) {
            return;
        }

        TreeConfig config = Platform.get().config();
        cn.furina.recipetree.compat.SophisticatedCraftingCompat.Grid backpackGrid =
                cn.furina.recipetree.compat.SophisticatedCraftingCompat.grid(menu);
        cn.furina.recipetree.compat.Ae2TerminalCompat.Grid terminalGrid =
                cn.furina.recipetree.compat.Ae2TerminalCompat.grid(menu);
        boolean craftingTable = menu instanceof CraftingMenu || backpackGrid != null || terminalGrid != null;

        Job job = null;
        while (!QUEUE.isEmpty()) {
            Job candidate = QUEUE.peekFirst();

            if (JeiBridge.get().hasTransfer(candidate.ref())) {
                job = candidate;
                break;
            }
            QUEUE.pollFirst();
        }
        if (job == null) {
            return;
        }
        if (!menu.getCarried().isEmpty()) {
            if (!clearCarried(menu, minecraft)) {
                cooldown = 5;
            }
            return;
        }
        if (craftingTable) {
            boolean empty = backpackGrid != null ? backpackGrid.empty()
                    : (terminalGrid != null ? terminalGrid.empty() : gridEmpty(menu));
            if (!empty) {
                if (gridStuck++ > 40) {
                    if (backpackGrid != null) {
                        clearSlots(menu, minecraft, backpackGrid.inputs());
                    } else if (terminalGrid != null) {
                        clearSlots(menu, minecraft, terminalGrid.inputs());
                    } else {
                        clearGrid(menu);
                    }
                    gridStuck = 0;
                }
                cooldown = 5;
                return;
            }
        }
        gridStuck = 0;
        java.util.Map<Integer, Integer> before = snapshotCounts(menu, job.itemId());
        int maxTransfers = Math.max(1,
                (job.count() + Math.max(1, job.ref().outputCount) - 1) / Math.max(1, job.ref().outputCount));
        if (jobTransfers >= maxTransfers) {
            cn.furina.recipetree.debug.DebugLog.log("job cap reached " + job.itemId() + " after " + jobTransfers);
            jobTransfers = 0;
            if (!QUEUE.isEmpty()) {
                QUEUE.pollFirst();
            }
            cooldown = 4;
            return;
        }
        if (JeiBridge.get().transfer(job.ref(), menu, true)) {
            jobTransfers++;
            cn.furina.recipetree.debug.DebugLog.log("transfer OK " + job.itemId() + " x" + job.count()
                    + " recipe=" + job.ref().recipeId + " menu=" + menu.getClass().getSimpleName());
            pendingJob = job;
            TreeClient.feedback("recipetree.msg.crafting", nameOf(job.itemId()), QUEUE.size());
            snapshot = before;
            pendingOutput = job.itemId();
            pendingDeadline = Math.max(20, config.machineTimeoutSeconds * 20);
            resultWarmup = 6;
            cooldown = 4;
        } else {
            cn.furina.recipetree.debug.DebugLog.log("transfer FAILED " + job.itemId()
                    + " recipe=" + job.ref().recipeId);
            int attempt = ATTEMPTS.merge(job.itemId(), 1, Integer::sum);
            if (attempt == 1) {
                int batches = (job.count() + Math.max(1, job.ref().outputCount) - 1)
                        / Math.max(1, job.ref().outputCount);
                MaterialRequester.requestFor(job.ref(), batches);
            } else if (attempt >= 3) {
                QUEUE.pollFirst();
                ATTEMPTS.remove(job.itemId());
                TreeClient.feedback("recipetree.msg.skipped", nameOf(job.itemId()));
                jobTransfers = 0;
            }
            cooldown = attempt >= 3 ? 10 : 20;
        }
    }

    /** Moves the cursor stack back into the player inventory using real click packets. */
    private static boolean clearCarried(AbstractContainerMenu menu, Minecraft minecraft) {
        if (minecraft.gameMode == null || minecraft.player == null) {
            return false;
        }
        for (int guard = 0; guard < 36 && !menu.getCarried().isEmpty(); guard++) {
            int target = -1;
            for (Slot slot : menu.slots) {
                if (slot.container != minecraft.player.getInventory()) {
                    continue;
                }
                ItemStack stack = slot.getItem();
                ItemStack carried = menu.getCarried();
                if (stack.isEmpty() || (stack.getItem() == carried.getItem()
                        && stack.getCount() < stack.getMaxStackSize())) {
                    target = slot.index;
                    break;
                }
            }
            if (target < 0) {
                return false;
            }
            minecraft.gameMode.handleInventoryMouseClick(menu.containerId, target, 0, ClickType.PICKUP, minecraft.player);
        }
        return menu.getCarried().isEmpty();
    }

    private static void clearSlots(AbstractContainerMenu menu, Minecraft minecraft, java.util.List<Slot> slots) {
        if (minecraft.gameMode == null || minecraft.player == null) {
            return;
        }
        for (Slot slot : slots) {
            if (!slot.getItem().isEmpty()) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, minecraft.player);
            }
        }
    }

    private static void clearTransient() {
        pendingJob = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
    }

    /** Puts a stuck crafting grid back into the inventory so the next recipe can be placed. */
    private static void clearGrid(AbstractContainerMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        for (int i = 1; i <= 9; i++) {
            if (!menu.getSlot(i).getItem().isEmpty() && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, minecraft.player);
            }
        }
    }

    /** Removes the finished job and keeps the rest of the queue running. */
    private static void completeJob() {
        jobTransfers = 0;
        String done = pendingOutput;
        Job job = pendingJob;
        pendingJob = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        int produced = job == null ? 1 : Math.max(1, job.ref().outputCount);
        if (job != null && job.count() > produced) {
            QUEUE.pollFirst();
            QUEUE.addFirst(new Job(job.itemId(), job.count() - produced, job.ref(), job.targets()));
            cooldown = 4;
            return;
        }
        if (!QUEUE.isEmpty()) {
            QUEUE.pollFirst();
        }
        if (done != null) {
            ATTEMPTS.remove(done);
            completed++;
        }
        cooldown = 4;
        if (QUEUE.isEmpty()) {
            TreeClient.feedback("recipetree.msg.done", done == null ? "" : nameOf(done));
        }
    }

    /** Drops the current job (timeout / no recipe) without touching the rest of the queue. */
    /** Moves the current job to the back of the queue instead of dropping it. */
    private static void deferJob() {
        Job job = pendingJob;
        pendingJob = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        if (!QUEUE.isEmpty()) {
            QUEUE.pollFirst();
        }
        if (job != null) {
            int tries = ATTEMPTS.merge(job.itemId(), 1, Integer::sum);
            if (tries <= 6) {
                QUEUE.addLast(job);
                deferred++;
            } else {
                ATTEMPTS.remove(job.itemId());
                TreeClient.feedback("recipetree.msg.skipped", nameOf(job.itemId()));
            }
        }
        cooldown = 10;
    }

    /** Drops every queued job that needs one of these items (materials never arrived). */
    public static void cancelJobsFor(java.util.Set<String> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return;
        }
        boolean changed = false;
        java.util.Iterator<Job> iterator = QUEUE.iterator();
        while (iterator.hasNext()) {
            Job job = iterator.next();
            if (itemIds.contains(job.itemId())) {
                iterator.remove();
                changed = true;
            }
        }
        if (changed) {
            TreeClient.feedback("recipetree.msg.cancelled");
        }
    }

    /** Hands crafting over to the server: the client queue stops until something is queued again. */
    public static void setServerMode(boolean on) {
        serverMode = on;
    }

    public static boolean serverMode() {
        return serverMode;
    }

    public static int completedCount() {
        return completed;
    }

    public static int deferredCount() {
        return deferred;
    }

    public static String currentItem() {
        return pendingOutput;
    }

    private static void skipJob() {
        jobTransfers = 0;
        pendingJob = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        if (!QUEUE.isEmpty()) {
            QUEUE.pollFirst();
        }
        cooldown = 10;
    }

    private static void reset() {
        QUEUE.clear();
        ATTEMPTS.clear();
        MISSES.clear();
        jobTransfers = 0;
        gridStuck = 0;
        resultWarmup = 0;
        pendingJob = null;
        pendingOutput = null;
        snapshot.clear();
    }

    /** A crafting table can only hold one recipe at a time; never stack two recipes into the grid. */
    private static String nameOf(String itemId) {
        return new cn.furina.recipetree.core.ItemKey(itemId, 1).displayName();
    }

    private static boolean gridEmpty(AbstractContainerMenu menu) {
        for (int i = 1; i <= 9; i++) {
            if (!menu.getSlot(i).getItem().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static Job nextTreeJob() {
        CraftTree tree = TreeClient.get().activeTree();
        if (tree == null) {
            return null;
        }
        for (TreeNode node : flatten(tree.root)) {
            if (!node.hasRecipe() || node.target == null) {
                continue;
            }
            if (TreeClient.get().probe().hasAny(node.targets(), node.target.count)) {
                continue;
            }
            boolean leaf = true;
            for (TreeNode child : node.children) {
                if (!child.reusable && !TreeClient.get().probe().hasAny(child.targets(), child.target.count)) {
                    leaf = false;
                    break;
                }
            }
            if (!leaf) {
                continue;
            }
            return new Job(node.target.id, node.target.count, node.recipe, node.targets());
        }
        return null;
    }

    private static List<TreeNode> flatten(TreeNode root) {
        List<TreeNode> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static void collect(TreeNode node, List<TreeNode> out) {
        if (node == null) {
            return;
        }
        out.add(node);
        for (TreeNode child : node.children) {
            collect(child, out);
        }
    }

    private static Map<Integer, Integer> snapshotCounts(AbstractContainerMenu menu, String itemId) {
        Map<Integer, Integer> counts = new HashMap<>();
        Minecraft minecraft = Minecraft.getInstance();
        for (Slot slot : menu.slots) {
            if (minecraft.player != null && slot.container == minecraft.player.getInventory()) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && Platform.get().itemId(stack.getItem()).equals(itemId)) {
                counts.put(slot.index, stack.getCount());
            }
        }
        return counts;
    }

    /**
     * Takes a result that appeared after our transfer: the slot must not be a player slot and its
     * count must have increased since the snapshot, so machine input slots with the same item are
     * never stolen.
     */
    private static boolean takeOutput(Minecraft minecraft, AbstractContainerMenu menu, String itemId) {
        if (minecraft.player == null) {
            return false;
        }
        cn.furina.recipetree.compat.SophisticatedCraftingCompat.Grid backpackGrid =
                cn.furina.recipetree.compat.SophisticatedCraftingCompat.grid(menu);
        if (backpackGrid != null) {
            Slot result = backpackGrid.result();
            if (result.hasItem() && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, result.index, 0, ClickType.QUICK_MOVE, minecraft.player);
                return true;
            }
            return false;
        }
        cn.furina.recipetree.compat.Ae2TerminalCompat.Grid terminalGrid =
                cn.furina.recipetree.compat.Ae2TerminalCompat.grid(menu);
        if (terminalGrid != null) {
            Slot result = terminalGrid.result();
            if (result.hasItem() && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, result.index, 0, ClickType.QUICK_MOVE, minecraft.player);
                return true;
            }
            return false;
        }
        if (menu instanceof CraftingMenu) {
            Slot result = menu.getSlot(0);
            if (result.hasItem() && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, minecraft.player);
                return true;
            }
            return false;
        }
        for (Slot slot : menu.slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !Platform.get().itemId(stack.getItem()).equals(itemId)) {
                continue;
            }
            if (slot.container == minecraft.player.getInventory()) {
                continue;
            }
            int before = snapshot.getOrDefault(slot.index, 0);
            if (stack.getCount() <= before) {
                continue;
            }
            if (minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, minecraft.player);
            }
            return true;
        }
        return false;
    }
}
