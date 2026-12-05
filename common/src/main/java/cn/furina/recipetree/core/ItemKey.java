package cn.furina.recipetree.core;

import cn.furina.recipetree.platform.Platform;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** An item identity plus a count. Equality is by item id only. */
public final class ItemKey {

    public String id;
    public int count;

    public ItemKey() {
        this.id = "";
        this.count = 1;
    }

    public ItemKey(String id, int count) {
        this.id = id;
        this.count = Math.max(1, count);
    }

    public static ItemKey of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return new ItemKey(Platform.get().itemId(stack.getItem()), stack.getCount());
    }

    public ItemStack stack() {
        return Platform.get().stack(id, count);
    }

    public ItemStack stack(int amount) {
        return Platform.get().stack(id, amount);
    }

    public boolean isEmpty() {
        return id == null || id.isEmpty();
    }

    public String displayName() {
        ItemStack stack = stack(1);
        return stack.isEmpty() ? id : stack.getHoverName().getString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ItemKey other)) {
            return false;
        }
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        return id + " x" + count;
    }
}
