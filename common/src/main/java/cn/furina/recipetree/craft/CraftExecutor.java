package cn.furina.recipetree.craft;

import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.compat.Station;
import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.jei.JeiBridge;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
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
    private static Station pendingStation;
    /** The menu the running craft was transferred into; never take output from any other. */
    private static AbstractContainerMenu pendingMenu;
    private static boolean strictResult;
    private static int jobTransfers;
    private static int completed;
    /** True while the server is doing the crafting, so the client queue stays idle. */
    private static boolean serverMode;
    /** Player asked the queue to stop after the current job. */
    private static boolean paused;
    private static int deferred;
    private static final java.util.Map<String, Integer> MISSES = new java.util.HashMap<>();
    /** Items whose recipe could not be placed automatically: reported so the player can do them. */
    private static final java.util.Set<String> MANUAL = new java.util.LinkedHashSet<>();
    /** Yield sampling: one job at a time, so the inventory delta means something. */
    private static String yieldRecipeId;
    private static String yieldItemId;
    private static int yieldBefore;
    private static int yieldExpected;
    private static int yieldTicks;
    private static Job finishedJob;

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
        paused = false;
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

    /** Removes one queued job (the queue panel lets the player cancel a single entry). */
    public static boolean removeJob(int index) {
        java.util.List<Job> list = new ArrayList<>(QUEUE);
        if (index < 0 || index >= list.size()) {
            return false;
        }
        boolean head = index == 0;
        list.remove(index);
        QUEUE.clear();
        QUEUE.addAll(list);
        if (head && pendingOutput != null) {
            // the running craft lost its queue entry: drop the in-flight state too
            pendingJob = null;
            pendingStation = null;
            pendingMenu = null;
            pendingOutput = null;
            snapshot.clear();
            resultWarmup = 0;
            jobTransfers = 0;
        }
        return true;
    }

    public static List<Job> snapshot() {
        return new ArrayList<>(QUEUE);
    }

    public static void clearQueue() {
        QUEUE.clear();
        clearTransient();
        jobTransfers = 0;
        completed = 0;
        deferred = 0;
        paused = false;
        MANUAL.clear();
        if (serverMode) {
            // also stop whatever the server is crafting for us right now
            serverMode = false;
            Platform.get().cancelServerCraft();
        }
    }

    public static boolean busy() {
        return pendingOutput != null || !QUEUE.isEmpty();
    }

    public static boolean paused() {
        return paused;
    }

    /** Stops after the job that is already running, so the player can grab something mid-queue. */
    public static void setPaused(boolean value) {
        paused = value;
        if (!value) {
            cooldown = 0;
        }
    }

    /** Nodes the executor gave up on: the player has to craft those by hand. */
    public static java.util.Set<String> manualItems() {
        return new java.util.LinkedHashSet<>(MANUAL);
    }

    public static void clearManual() {
        MANUAL.clear();
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            reset();
            return;
        }
        if (yieldTicks > 0 && --yieldTicks == 0) {
            sampleYield(minecraft);
        }
        if (serverMode) {
            return;
        }
        if (cooldown > 0) {
            cooldown--;
        }

        if (pendingOutput != null) {
            if (!(minecraft.screen instanceof AbstractContainerScreen<?> screen)
                    || screen.getMenu() != pendingMenu) {
                // the container we transferred into is gone (closed, or another one opened):
                // never touch a different menu, just drop that one job and keep the queue
                skipJob();
                return;
            }
            if (resultWarmup > 0) {
                resultWarmup--;
                return;
            }
            if (takeOutput(minecraft, screen.getMenu(), pendingOutput)) {
                Station station = pendingStation;
                completeJob();
                if (station != null) {
                    clearFinished(station, screen.getMenu());
                }
            } else if (--pendingDeadline <= 0) {
                String failed = pendingOutput;
                String missKey = failed == null ? "" : failed;
                int misses = MISSES.merge(missKey, 1, Integer::sum);
                if (misses >= 2) {
                    MISSES.remove(missKey);
                    markManual(failed);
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
        if (!JeiBridge.available() || cooldown > 0 || paused) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu == minecraft.player.inventoryMenu) {
            return;
        }

        TreeConfig config = Platform.get().config();
        Station station = Station.of(menu);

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
        if (station != null && !station.empty()) {
            if (gridStuck++ > 40) {
                clearSlots(menu, minecraft, station.inputs);
                gridStuck = 0;
            }
            cooldown = 5;
            return;
        }
        gridStuck = 0;
        java.util.Map<Integer, Integer> before = snapshotCounts(menu, job.itemId());
        int maxTransfers = Math.max(1,
                (job.count() + Math.max(1, job.ref().outputCount) - 1) / Math.max(1, job.ref().outputCount));
        if (jobTransfers >= maxTransfers) {
            cn.furina.recipetree.debug.DebugLog.log("job cap reached " + job.itemId() + " after " + jobTransfers);
            jobTransfers = 0;
            markManual(job.itemId());
            if (!QUEUE.isEmpty()) {
                QUEUE.pollFirst();
            }
            cooldown = 4;
            return;
        }
        if (JeiBridge.get().transfer(job.ref(), menu, true)) {
            jobTransfers++;
            cn.furina.recipetree.debug.DebugLog.log("transfer OK " + job.itemId() + " x" + job.count()
                    + " recipe=" + job.ref().recipeId + " menu=" + menu.getClass().getSimpleName()
                    + (station == null ? " station=none" : " station=" + station.kind));
            pendingJob = job;
            pendingStation = station;
            pendingMenu = menu;
            strictResult = station != null && "generic".equals(station.kind);
            TreeClient.feedback("recipetree.msg.crafting", nameOf(job.itemId()), QUEUE.size());
            snapshot = before;
            pendingOutput = job.itemId();
            pendingDeadline = Math.max(20, config.machineTimeoutSeconds * 20);
            resultWarmup = 6;
            cooldown = 4;
            watchYield(minecraft, job);
        } else {
            cn.furina.recipetree.debug.DebugLog.log("transfer FAILED " + job.itemId()
                    + " recipe=" + job.ref().recipeId
                    + (station == null ? " station=none" : " station=" + station.kind));
            int attempt = ATTEMPTS.merge(job.itemId(), 1, Integer::sum);
            if (attempt == 1) {
                int batches = (job.count() + Math.max(1, job.ref().outputCount) - 1)
                        / Math.max(1, job.ref().outputCount);
                MaterialRequester.requestFor(job.ref(), batches);
            } else if (attempt >= 3) {
                QUEUE.pollFirst();
                ATTEMPTS.remove(job.itemId());
                markManual(job.itemId());
                TreeClient.feedback("recipetree.msg.skipped", nameOf(job.itemId()));
                jobTransfers = 0;
            }
            cooldown = attempt >= 3 ? 10 : 20;
        }
    }

    /** Remembers that the player has to make this one by hand. */
    private static void markManual(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return;
        }
        if (MANUAL.add(itemId)) {
            TreeClient.feedback("recipetree.msg.manual", nameOf(itemId));
            cn.furina.recipetree.debug.DebugLog.log("manual fallback " + itemId);
        }
    }

    /** Single-craft jobs are the only ones where the inventory delta is trustworthy. */
    private static void watchYield(Minecraft minecraft, Job job) {
        yieldRecipeId = null;
        yieldTicks = 0;
        if (minecraft.player == null || job.ref().recipeId == null || job.ref().recipeId.isEmpty()) {
            return;
        }
        if (job.count() > Math.max(1, job.ref().outputCount)) {
            return;
        }
        yieldRecipeId = job.ref().recipeId;
        yieldItemId = job.itemId();
        yieldExpected = Math.max(1, job.ref().outputCount);
        yieldBefore = countOwned(minecraft, job.itemId());
    }

    private static void sampleYield(Minecraft minecraft) {
        String recipeId = yieldRecipeId;
        String itemId = yieldItemId;
        int expected = yieldExpected;
        int before = yieldBefore;
        yieldRecipeId = null;
        if (recipeId == null || itemId == null || minecraft.player == null) {
            return;
        }
        if (pendingOutput != null || !QUEUE.isEmpty()) {
            // something else is running: the delta would be meaningless
            return;
        }
        int produced = countOwned(minecraft, itemId) - before;
        if (produced <= 0) {
            return;
        }
        if (produced != expected) {
            cn.furina.recipetree.debug.DebugLog.log("yield " + recipeId + " expected=" + expected + " got=" + produced);
        }
        TreeClient.get().store().recordYield(recipeId, produced);
        TreeClient.get().save();
    }

    private static int countOwned(Minecraft minecraft, String itemId) {
        int total = 0;
        for (int i = 0; i < minecraft.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = minecraft.player.getInventory().getItem(i);
            if (!stack.isEmpty() && Platform.get().itemId(stack.getItem()).equals(itemId)) {
                total += stack.getCount();
            }
        }
        return total;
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

    /** How often an ingredient stayed in the grid after a craft (a catalyst needs 2). */
    private static final Map<String, Integer> CATALYST_SEEN = new HashMap<>();

    private static void clearFinished(Station station, AbstractContainerMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        Job job = finishedJob;
        boolean onlyCatalysts = true;
        for (Slot slot : station.inputs) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            String id = Platform.get().itemId(stack.getItem());
            boolean isInput = job != null && job.ref() != null && job.ref().inputs.stream()
                    .anyMatch(input -> input.options.stream().anyMatch(option -> option.id.equals(id)));
            if (isInput) {
                // One craft is not enough: a grid that still holds the input can also mean
                // the recipe took less than we placed, and a material must not be lost that way
                int seen = CATALYST_SEEN.merge(id, 1, Integer::sum);
                if (seen >= 2 && !TreeClient.get().store().isCatalyst(id)) {
                    TreeClient.get().store().markCatalyst(id);
                    TreeClient.get().save();
                    cn.furina.recipetree.debug.DebugLog.log("catalyst learned " + id);
                }
            } else {
                CATALYST_SEEN.remove(id);
            }
            if (!TreeClient.get().store().isCatalyst(id)) {
                onlyCatalysts = false;
            }
        }
        if (!onlyCatalysts) {
            clearSlots(menu, minecraft, station.inputs);
        }
    }

    private static void clearTransient() {
        pendingJob = null;
        pendingStation = null;
        pendingMenu = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        strictResult = false;
    }

    /** Removes the finished job and keeps the rest of the queue running. */
    private static void completeJob() {
        jobTransfers = 0;
        String done = pendingOutput;
        Job job = pendingJob;
        finishedJob = job;
        pendingJob = null;
        pendingMenu = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        int produced = job == null ? 1 : Math.max(1, job.ref().outputCount);
        // while the craft ran, another request for the same item may have been merged into
        // the head: use that count so the extra request is not lost
        boolean sameHead = job != null && !QUEUE.isEmpty()
                && QUEUE.peekFirst().itemId().equals(job.itemId());
        int queued = sameHead ? QUEUE.peekFirst().count() : (job == null ? 0 : job.count());
        if (job != null && queued > produced) {
            if (sameHead) {
                QUEUE.pollFirst();
                QUEUE.addFirst(new Job(job.itemId(), queued - produced, job.ref(), job.targets()));
            }
            // no head to replace: the job was cancelled while running, do not bring it back
            cooldown = 4;
            return;
        }
        if (sameHead) {
            QUEUE.pollFirst();
        }
        if (done != null) {
            ATTEMPTS.remove(done);
            completed++;
        }
        cooldown = 4;
        if (QUEUE.isEmpty()) {
            yieldTicks = 8;
            TreeClient.feedback("recipetree.msg.done", done == null ? "" : nameOf(done));
        }
    }

    /** Moves the current job to the back of the queue instead of dropping it. */
    private static void deferJob() {
        Job job = pendingJob;
        pendingJob = null;
        pendingStation = null;
        pendingMenu = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        if (!QUEUE.isEmpty() && (job == null || QUEUE.peekFirst().itemId().equals(job.itemId()))) {
            QUEUE.pollFirst();
        }
        if (job != null) {
            int tries = ATTEMPTS.merge(job.itemId(), 1, Integer::sum);
            if (tries <= 6) {
                QUEUE.addLast(job);
                deferred++;
            } else {
                ATTEMPTS.remove(job.itemId());
                markManual(job.itemId());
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
        Job job = pendingJob;
        pendingJob = null;
        pendingStation = null;
        pendingMenu = null;
        pendingOutput = null;
        snapshot.clear();
        resultWarmup = 0;
        if (!QUEUE.isEmpty() && (job == null || QUEUE.peekFirst().itemId().equals(job.itemId()))) {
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
        pendingStation = null;
        pendingMenu = null;
        pendingOutput = null;
        snapshot.clear();
        strictResult = false;
        yieldTicks = 0;
        yieldRecipeId = null;
        CATALYST_SEEN.clear();
    }

    private static String nameOf(String itemId) {
        return new cn.furina.recipetree.core.ItemKey(itemId, 1).displayName();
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
     * Takes a result that appeared after our transfer. A known station hands over the exact result
     * slot; an unknown one falls back to "slot that got more of the item", and then only when the
     * slot was empty before the transfer.
     */
    private static boolean takeOutput(Minecraft minecraft, AbstractContainerMenu menu, String itemId) {
        if (minecraft.player == null || minecraft.gameMode == null) {
            return false;
        }
        Station station = Station.of(menu);
        if (station != null && !strictResult) {
            Slot result = station.result;
            if (result.hasItem()) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, result.index, 0, ClickType.QUICK_MOVE, minecraft.player);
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
            if (station != null && strictResult && slot != station.result) {
                continue;
            }
            int before = snapshot.getOrDefault(slot.index, 0);
            if (stack.getCount() <= before) {
                continue;
            }
            minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, minecraft.player);
            return true;
        }
        return false;
    }
}
