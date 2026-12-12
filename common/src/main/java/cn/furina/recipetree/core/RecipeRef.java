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
    /** Chance of the main output (1 = always). Chance outputs are planned by expected value. */
    public float outputChance = 1f;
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

    /** Expected items per craft, with chance outputs folded in. */
    public double effectiveOutput() {
        double chance = outputChance <= 0f || outputChance > 1f ? 1.0 : outputChance;
        return Math.max(1, outputCount) * chance;
    }
}
