package cn.furina.recipetree.forge;

import cn.furina.recipetree.config.TreeConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.List;

/** Forge config spec; values are copied into the loader-agnostic TreeConfig snapshot. */
public final class ForgeConfig {

    public static final TreeConfig TREE = new TreeConfig();
    public static final ForgeConfigSpec SPEC;

    private static final ForgeConfigSpec.BooleanValue AUTO_SINGLE;
    private static final ForgeConfigSpec.BooleanValue IGNORE_AUTO;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> IGNORED_TYPES;
    private static final ForgeConfigSpec.IntValue EXTRACT_RANGE;
    private static final ForgeConfigSpec.BooleanValue USE_SIA;
    private static final ForgeConfigSpec.IntValue MAX_DEPTH;
    private static final ForgeConfigSpec.BooleanValue AUTO_CRAFT_TABLE;
    private static final ForgeConfigSpec.BooleanValue AUTO_MACHINE;
    private static final ForgeConfigSpec.BooleanValue BUTTON_RECIPE;
    private static final ForgeConfigSpec.BooleanValue BUTTON_BOOKMARK;
    private static final ForgeConfigSpec.BooleanValue PREFER_OWNED;
    private static final ForgeConfigSpec.BooleanValue MATCH_EQUIVALENT;
    private static final ForgeConfigSpec.IntValue MACHINE_TIMEOUT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("Recipe Tree gameplay settings").push("tree");
        AUTO_SINGLE = builder.comment("Pick the only available recipe for an item automatically.")
                .define("autoAddSingleRecipe", true);
        IGNORE_AUTO = builder.comment("Ignore automatically adapted recipe types.")
                .define("ignoreAutoAdaptedRecipes", true);
        IGNORED_TYPES = builder.comment("Recipe type ids never used for planning, e.g. create:mechanical_crafting")
                .defineList("ignoredRecipeTypes", List.of("create:mechanical_crafting"), o -> o instanceof String);
        EXTRACT_RANGE = builder.comment("Radius (blocks) for pulling ingredients out of nearby containers.")
                .defineInRange("extractRange", 10, 1, 32);
        USE_SIA = builder.comment("Use Sophisticated Item Actions storage adapters for restocking when installed (works at any extractRange).")
                .define("useSophisticatedItemActions", true);
        MAX_DEPTH = builder.comment("Maximum tree depth.")
                .defineInRange("maxTreeDepth", 16, 1, 64);
        AUTO_CRAFT_TABLE = builder.comment("Automatically craft craftable tree nodes while a crafting table is open.")
                .define("autoCraftAtCraftingTable", true);
        AUTO_MACHINE = builder.comment("Automatically insert/extract for other machines while their screen is open.")
                .define("autoMachineCrafting", true);
        BUTTON_RECIPE = builder.comment("Show the recipe-tree button on JEI recipe pages.")
                .define("showRecipeTreeButton", true);
        BUTTON_BOOKMARK = builder.comment("Show the recipe-tree button next to the JEI bookmark area.")
                .define("showBookmarkButton", true);
        PREFER_OWNED = builder.comment("Prefer ingredient alternatives the player already owns.")
                .define("preferOwnedIngredients", true);
        MATCH_EQUIVALENT = builder.comment("Treat ingredient alternatives (tags like #minecraft:planks) as interchangeable.")
                .define("matchEquivalentIngredients", true);
        MACHINE_TIMEOUT = builder.comment("Seconds to wait for a machine job before giving up.")
                .defineInRange("machineTimeoutSeconds", 30, 1, 600);
        builder.pop();
        SPEC = builder.build();
    }

    private ForgeConfig() {
    }

    public static void onLoad(ModConfigEvent event) {
        copy();
    }

    public static void copy() {
        if (!SPEC.isLoaded()) {
            return;
        }
        TREE.autoAddSingleRecipe = AUTO_SINGLE.get();
        TREE.ignoreAutoAdaptedRecipes = IGNORE_AUTO.get();
        TREE.ignoredRecipeTypes.clear();
        for (Object value : IGNORED_TYPES.get()) {
            TREE.ignoredRecipeTypes.add(String.valueOf(value));
        }
        TREE.extractRange = EXTRACT_RANGE.get();
        TREE.useSophisticatedItemActions = USE_SIA.get();
        TREE.maxTreeDepth = MAX_DEPTH.get();
        TREE.autoCraftAtCraftingTable = AUTO_CRAFT_TABLE.get();
        TREE.autoMachineCrafting = AUTO_MACHINE.get();
        TREE.showRecipeTreeButton = BUTTON_RECIPE.get();
        TREE.showBookmarkButton = BUTTON_BOOKMARK.get();
        TREE.preferOwnedIngredients = PREFER_OWNED.get();
        TREE.matchEquivalentIngredients = MATCH_EQUIVALENT.get();
        TREE.machineTimeoutSeconds = MACHINE_TIMEOUT.get();
    }
}
