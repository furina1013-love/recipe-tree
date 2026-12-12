package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.List;

/** One input position of a recipe, with its alternative items. */
public final class IngredientSlot {

    public final List<ItemKey> options = new ArrayList<>();
    public int count = 1;
    public boolean reusable;
    /** Item the craft gives back after consuming this ingredient (empty bucket / bottle). */
    public String containerId;

    public IngredientSlot() {
    }

    public IngredientSlot(List<ItemKey> options, int count, boolean reusable) {
        if (options != null) {
            this.options.addAll(options);
        }
        this.count = Math.max(1, count);
        this.reusable = reusable;
    }

    public boolean isEmpty() {
        return options.isEmpty();
    }

    public ItemKey first() {
        return options.isEmpty() ? null : options.get(0);
    }
}
