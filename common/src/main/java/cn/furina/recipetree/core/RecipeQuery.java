package cn.furina.recipetree.core;

import java.util.List;

/** Recipe lookup used by the planner and by the GUI. Implemented by the JEI bridge. */
public interface RecipeQuery {

    List<RecipeRef> recipesFor(String itemId);

    /** True when the item is the output of at least one usable recipe. */
    default boolean hasRecipe(String itemId) {
        return !recipesFor(itemId).isEmpty();
    }
}
