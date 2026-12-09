package cn.furina.recipetree.compat;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Soft dependency on the Sophisticated Storage / Backpacks crafting upgrade.
 *
 * <p>A backpack (also one worn in a Curios slot) can expose a 3x3 crafting grid through its
 * "crafting upgrade". When that grid is open we can treat the backpack menu like a crafting
 * table: fill it, take the result, and the items never have to be pulled out of the backpack
 * first. Everything is reflective so the mod still runs without Sophisticated Core.
 */
public final class SophisticatedCraftingCompat {

    private static final String MENU_CLASS = "net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase";
    private static final String UPGRADE_CLASS = "net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer";

    private SophisticatedCraftingCompat() {
    }

    /** The crafting grid of an open backpack / storage menu, or {@code null} when there is none. */
    public static Grid grid(AbstractContainerMenu menu) {
        if (menu == null || !isType(menu.getClass(), MENU_CLASS)) {
            return null;
        }
        try {
            Method getUpgrades = menu.getClass().getMethod("getUpgradeContainers");
            Object value = getUpgrades.invoke(menu);
            if (!(value instanceof Map<?, ?> upgrades)) {
                return null;
            }
            for (Object upgrade : upgrades.values()) {
                if (!isType(upgrade.getClass(), UPGRADE_CLASS)) {
                    continue;
                }
                Method isOpen = upgrade.getClass().getMethod("isOpen");
                if (!Boolean.TRUE.equals(isOpen.invoke(upgrade))) {
                    continue;
                }
                Method getRecipeSlots = upgrade.getClass().getMethod("getRecipeSlots");
                Method getSlots = upgrade.getClass().getMethod("getSlots");
                if (!(getRecipeSlots.invoke(upgrade) instanceof List<?> inputs)
                        || !(getSlots.invoke(upgrade) instanceof List<?> slots)) {
                    continue;
                }
                List<Slot> grid = new ArrayList<>();
                for (Object input : inputs) {
                    if (input instanceof Slot slot) {
                        grid.add(slot);
                    }
                }
                for (Object candidate : slots) {
                    if (candidate instanceof ResultSlot result && menu.getSlot(result.index) == result) {
                        return new Grid(grid, result);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
        return null;
    }

    private static boolean isType(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (current.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Input slots plus the result slot of a backpack crafting grid. */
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
