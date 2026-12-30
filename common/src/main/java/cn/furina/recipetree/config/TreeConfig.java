package cn.furina.recipetree.config;

import java.util.ArrayList;
import java.util.List;

/** Plain configuration snapshot; each loader fills it from its own config spec. */
public final class TreeConfig {

    /** Recipe type ids that are never used when planning a tree. */
    public List<String> ignoredRecipeTypes = new ArrayList<>(List.of("create:mechanical_crafting"));

    /** Radius (blocks) used when pulling ingredients out of nearby containers. */
    public int extractRange = 10;

    /** Prefer Sophisticated Item Actions (精妙操作) for restocking when it is installed. */
    public boolean useSophisticatedItemActions = true;

    /** Hard depth limit for tree expansion. */
    public int maxTreeDepth = 16;

    /** Config schema version; bumped when keys move or disappear. */
    public static final int CURRENT_VERSION = 3;
    public int configVersion = CURRENT_VERSION;

    /** True when the text of a saved config file already uses the current schema. */
    public static boolean isCurrentConfig(String text) {
        if (text == null) {
            return false;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("configVersion\\s*=\\s*(\\d+)").matcher(text);
        if (!matcher.find()) {
            return false;
        }
        try {
            return Integer.parseInt(matcher.group(1)) == CURRENT_VERSION;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    /** Test mode: write a debug log to config/recipetree/debug.log. */
    public boolean testMode = false;


    /** Show the recipe-tree button on JEI recipe pages. */
    public boolean showRecipeTreeButton = true;

    /** Show the recipe-tree button near the JEI bookmark toggle. */
    public boolean showBookmarkButton = true;

    /** Prefer ingredients the player already owns when expanding a node. */
    public boolean preferOwnedIngredients = true;

    /** Seconds to wait for a machine to finish before giving up on a queued job. */
    public int machineTimeoutSeconds = 30;

    public boolean isRecipeTypeIgnored(String typeId) {
        return isRecipeTypeIgnored(typeId, true);
    }

    public boolean isRecipeTypeIgnored(String typeId, boolean ignoreAutoAdapted) {
        if (typeId == null) {
            return false;
        }
        if (ignoreAutoAdapted && typeId.contains("automatic")) {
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
