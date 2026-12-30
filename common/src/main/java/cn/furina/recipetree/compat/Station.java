package cn.furina.recipetree.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * A place where a recipe can be laid out: a crafting grid plus the slot the result appears in.
 *
 * <p>Known stations are matched by type first (vanilla crafting table, Sophisticated backpack
 * upgrade, AE2 crafting terminal). Anything else falls back to a class-name heuristic: a slot whose
 * name says "result" or "output" is the output, every other non-player slot is an input. A wrong
 * guess only costs one failed transfer, exactly like before, but a right one makes most modded
 * crafting stations work without a patch.
 */
public final class Station {

    public final List<Slot> inputs;
    public final Slot result;
    public final String kind;

    private Station(List<Slot> inputs, Slot result, String kind) {
        this.inputs = inputs;
        this.result = result;
        this.kind = kind;
    }

    public boolean empty() {
        for (Slot slot : inputs) {
            if (!slot.getItem().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public static Station of(AbstractContainerMenu menu) {
        if (menu == null) {
            return null;
        }
        SophisticatedCraftingCompat.Grid backpack = SophisticatedCraftingCompat.grid(menu);
        if (backpack != null) {
            return new Station(backpack.inputs(), backpack.result(), "backpack");
        }
        Ae2TerminalCompat.Grid terminal = Ae2TerminalCompat.grid(menu);
        if (terminal != null) {
            return new Station(terminal.inputs(), terminal.result(), "ae2terminal");
        }
        if (menu instanceof CraftingMenu) {
            List<Slot> grid = new ArrayList<>();
            for (int i = 1; i <= 9; i++) {
                grid.add(menu.getSlot(i));
            }
            return new Station(grid, menu.getSlot(0), "crafting");
        }
        return generic(menu);
    }

    private static Station generic(AbstractContainerMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Slot> others = new ArrayList<>();
        Slot readOnlyResult = null;
        Slot namedResult = null;
        for (Slot slot : menu.slots) {
            if (minecraft.player != null && slot.container == minecraft.player.getInventory()) {
                continue;
            }
            String name = slot.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
            boolean resultName = name.contains("result") || name.contains("output");
            if (!resultName) {
                others.add(slot);
                continue;
            }
            // a result slot refuses placement; some grids merely *name* an input "result"
            boolean readOnly = !slot.mayPlace(net.minecraft.world.item.ItemStack.EMPTY);
            if (namedResult == null) {
                namedResult = slot;
            }
            if (readOnly && readOnlyResult == null) {
                readOnlyResult = slot;
            }
        }
        Slot result = readOnlyResult != null ? readOnlyResult : namedResult;
        if (result == null || others.isEmpty() || others.size() > 16) {
            return null;
        }
        return new Station(others, result, "generic");
    }
}
