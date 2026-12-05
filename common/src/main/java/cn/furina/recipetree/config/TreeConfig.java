package cn.furina.recipetree.config;

import java.util.ArrayList;
import java.util.List;

/** Plain configuration snapshot; each loader fills it from its own config spec. */
public final class TreeConfig {

    /** Automatically pick the only available recipe for an item. */
    public boolean autoAddSingleRecipe = true;

    /** Skip recipes that are only "automatic/adapted" variants (Create mechanical crafting etc.). */
    public boolean ignoreAutoAdaptedRecipes = true;

    /** Recipe type ids that are never used when planning a tree. */
    public List<String> ignoredRecipeTypes = new ArrayList<>(List.of("create:mechanical_crafting"));

    /** Radius (blocks) used when pulling ingredients out of nearby containers. */
    public int extractRange = 10;

    /** Prefer Sophisticated Item Actions (精妙操作) for restocking when it is installed. */
    public boolean useSophisticatedItemActions = true;

    /** Hard depth limit for tree expansion. */
    public int maxTreeDepth = 16;

    /** Auto-craft craftable nodes while a crafting table is open. */
    public boolean autoCraftAtCraftingTable = true;

    /** Insert ingredients / take results automatically for other machines when their screen is open. */
    public boolean autoMachineCrafting = true;

    /** Show the recipe-tree button on JEI recipe pages. */
    public boolean showRecipeTreeButton = true;

    /** Show the recipe-tree button near the JEI bookmark toggle. */
    public boolean showBookmarkButton = true;

    /** Treat every alternative of a recipe ingredient (tags such as #minecraft:planks) as interchangeable. */
    public boolean matchEquivalentIngredients = true;

    /** Prefer ingredients the player already owns when expanding a node. */
    public boolean preferOwnedIngredients = true;

    /** Seconds to wait for a machine to finish before giving up on a queued job. */
    public int machineTimeoutSeconds = 30;

    public boolean isRecipeTypeIgnored(String typeId) {
        if (typeId == null) {
            return false;
        }
        if (ignoreAutoAdaptedRecipes && typeId.contains("automatic")) {
            return true;
        }
        for (String ignored : ignoredRecipeTypes) {
            if (ignored != null && ignored.equals(typeId)) {
                return true;
            }
        }
        return false;
    }
}
