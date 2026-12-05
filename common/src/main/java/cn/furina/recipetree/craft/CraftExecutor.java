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
import java.util.List;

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

    private CraftExecutor() {
    }

    public record Job(String itemId, int count, RecipeRef ref) {
    }

    public static void enqueue(TreeNode node) {
        if (node == null || node.target == null || !node.hasRecipe()) {
            return;
        }
        QUEUE.addLast(new Job(node.target.id, node.target.count, node.recipe));
    }

    public static boolean busy() {
        return pendingOutput != null || !QUEUE.isEmpty();
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (cooldown > 0) {
            cooldown--;
        }

        // Poll for a previously transferred result (machines may take a while).
        if (pendingOutput != null) {
            if (minecraft.player == null || !(minecraft.screen instanceof AbstractContainerScreen<?> screen)) {
                pendingOutput = null;
                return;
            }
            if (takeOutput(minecraft, screen.getMenu(), pendingOutput)) {
                pendingOutput = null;
            } else if (--pendingDeadline <= 0) {
                pendingOutput = null;
                cooldown = 20;
            }
            return;
        }

        if (minecraft.player == null || !(minecraft.screen instanceof AbstractContainerScreen<?> screen)) {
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
        boolean craftingTable = menu instanceof CraftingMenu;
        if (craftingTable && !config.autoCraftAtCraftingTable) {
            return;
        }
        if (!craftingTable && !config.autoMachineCrafting) {
            return;
        }

        Job job = null;
        while (!QUEUE.isEmpty()) {
            Job candidate = QUEUE.peekFirst();
            if (TreeClient.get().probe().count(candidate.itemId()) >= candidate.count()) {
                QUEUE.pollFirst();
                continue;
            }
            if (JeiBridge.get().hasTransfer(candidate.ref())) {
                job = candidate;
                break;
            }
            QUEUE.pollFirst();
        }
        boolean fromQueue = job != null;
        if (job == null && craftingTable) {
            job = nextTreeJob();
        }
        if (job == null) {
            return;
        }
        if (JeiBridge.get().transfer(job.ref(), menu, true)) {
            pendingOutput = job.itemId();
            pendingDeadline = Math.max(20, config.machineTimeoutSeconds * 20);
            cooldown = 8;
            if (fromQueue) {
                QUEUE.pollFirst();
            }
        } else {
            cooldown = 20;
        }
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
            if (TreeClient.get().probe().count(node.target.id) >= node.target.count) {
                continue;
            }
            // Only queue leaves first so deeper steps are crafted before their parents.
            boolean leaf = true;
            for (TreeNode child : node.children) {
                if (!child.reusable && TreeClient.get().probe().count(child.target.id) < child.target.count) {
                    leaf = false;
                    break;
                }
            }
            if (!leaf) {
                continue;
            }
            return new Job(node.target.id, node.target.count, node.recipe);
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

    private static boolean takeOutput(Minecraft minecraft, AbstractContainerMenu menu, String itemId) {
        if (minecraft.player == null) {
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
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, minecraft.player);
            return true;
        }
        return false;
    }
}
