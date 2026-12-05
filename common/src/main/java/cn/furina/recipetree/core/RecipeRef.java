package cn.furina.recipetree.core;

import java.util.ArrayList;
import java.util.List;

/** A serialisable reference to a JEI recipe (type + recipe id + snapshot of its inputs). */
public final class RecipeRef {

    public String typeId = "";
    public String recipeId = "";
    public String label = "";
    public String outputId = "";
    public int outputCount = 1;
    public String catalystId = "";
    public boolean requiresMachine;
    public List<IngredientSlot> inputs = new ArrayList<>();

    public RecipeRef() {
    }

    public IngredientSlot slot(int index) {
        return index >= 0 && index < inputs.size() ? inputs.get(index) : null;
    }

    public int slotCount() {
        return inputs.size();
    }
}
