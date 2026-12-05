package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.config.TreeConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/** NeoForge config spec mirrored into the loader-agnostic TreeConfig snapshot. */
public final class NeoConfig {

    public static final TreeConfig TREE = new TreeConfig();
    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.BooleanValue AUTO_SINGLE;
    private static final ModConfigSpec.BooleanValue IGNORE_AUTO;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> IGNORED_TYPES;
    private static final ModConfigSpec.IntValue EXTRACT_RANGE;
    private static final ModConfigSpec.BooleanValue USE_SIA;
    private static final ModConfigSpec.IntValue MAX_DEPTH;
    private static final ModConfigSpec.BooleanValue AUTO_CRAFT_TABLE;
    private static final ModConfigSpec.BooleanValue AUTO_MACHINE;
    private static final ModConfigSpec.BooleanValue BUTTON_RECIPE;
    private static final ModConfigSpec.BooleanValue BUTTON_BOOKMARK;
    private static final ModConfigSpec.BooleanValue PREFER_OWNED;
    private static final ModConfigSpec.BooleanValue MATCH_EQUIVALENT;
    private static final ModConfigSpec.IntValue MACHINE_TIMEOUT;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("配方树玩法设置 / Recipe Tree gameplay settings").push("tree");
        AUTO_SINGLE = builder.comment("唯一配方自动展开 / Pick the only available recipe for an item automatically.")
                .define("autoAddSingleRecipe", true);
        IGNORE_AUTO = builder.comment("忽略自动适配类配方 / Ignore automatically adapted recipe types.")
                .define("ignoreAutoAdaptedRecipes", true);
        IGNORED_TYPES = builder.comment("永不参与规划的配方类型 id，例如 create:mechanical_crafting / Recipe type ids never used for planning")
                .defineList("ignoredRecipeTypes", List.of("create:mechanical_crafting"), o -> o instanceof String);
        EXTRACT_RANGE = builder.comment("取材料半径（格）/ Radius for pulling ingredients out of nearby containers")
                .defineInRange("extractRange", 10, 1, 32);
        USE_SIA = builder.comment("装了精妙操作时复用其存储适配器取材料（任意半径）/ Use SIA storage adapters when installed")
                .define("useSophisticatedItemActions", true);
        MAX_DEPTH = builder.comment("配方树最大深度 / Maximum tree depth")
                .defineInRange("maxTreeDepth", 16, 1, 64);
        AUTO_CRAFT_TABLE = builder.comment("工作台打开时自动合成可合成的节点 / Auto-craft at open crafting tables")
                .define("autoCraftAtCraftingTable", true);
        AUTO_MACHINE = builder.comment("其它机器界面打开时自动放料/取结果 / Auto insert and extract for other machines")
                .define("autoMachineCrafting", true);
        BUTTON_RECIPE = builder.comment("JEI 配方页显示配方树按钮 / Show the recipe-tree button on JEI recipe pages")
                .define("showRecipeTreeButton", true);
        BUTTON_BOOKMARK = builder.comment("JEI 书签区显示配方树入口 / Show the button near the JEI bookmark area")
                .define("showBookmarkButton", true);
        PREFER_OWNED = builder.comment("优先使用已拥有的材料 / Prefer ingredient alternatives the player already owns")
                .define("preferOwnedIngredients", true);
        MATCH_EQUIVALENT = builder.comment("同标签材料可互换（木板混搭）/ Treat tag alternatives as interchangeable")
                .define("matchEquivalentIngredients", true);
        MACHINE_TIMEOUT = builder.comment("机器制作等待秒数 / Seconds to wait for a machine job")
                .defineInRange("machineTimeoutSeconds", 30, 1, 600);
        builder.pop();
        SPEC = builder.build();
    }

    private NeoConfig() {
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
