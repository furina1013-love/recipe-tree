package cn.furina.recipetree.compat;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Detects the AE2 crafting terminal grid by slot class name, so no compile dependency is needed.
 *
 * <p>Verified against AE2 1.21.1: {@code appeng.menu.me.items.CraftingTermMenu} adds nine
 * {@code appeng.menu.slot.CraftingMatrixSlot} plus one {@code appeng.menu.slot.CraftingTermSlot}
 * for the result.
 */
public final class Ae2TerminalCompat {

    private static final String MATRIX = "appeng.menu.slot.CraftingMatrixSlot";
    private static final String RESULT = "appeng.menu.slot.CraftingTermSlot";

    private Ae2TerminalCompat() {
    }

    /** Grid inputs and result slot of an AE2 crafting terminal, or {@code null}. */
    public static Grid grid(AbstractContainerMenu menu) {
        if (menu == null) {
            return null;
        }
        List<Slot> inputs = new ArrayList<>();
        Slot result = null;
        for (Slot slot : menu.slots) {
            String name = slot.getClass().getName();
            if (MATRIX.equals(name)) {
                inputs.add(slot);
            } else if (RESULT.equals(name)) {
                result = slot;
            }
        }
        if (result == null || inputs.isEmpty()) {
            return null;
        }
        return new Grid(inputs, result);
    }

    public record Grid(List<Slot> inputs, Slot result) {

        public boolean empty() {
            for (Slot slot : inputs) {
                if (!slot.getItem().isEmpty()) {
                    return false;
                }
            }
            return true;
        }
    }
}
