package cn.furina.recipetree.compat;

import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.Set;

/**
 * Soft dependency on "精妙操作" = Sophisticated Item Actions (modid {@code sophisticateditemactions}).
 *
 * <p>SIA exposes {@code ItemTransferHandler#restockRecipeItems(Player, ResourceLocation, boolean)},
 * which pulls recipe ingredients out of nearby storage (plain chests, Sophisticated Storage/Backpacks,
 * AE2/RS terminals, Create vaults...). We call it reflectively so this mod still builds and runs
 * without SIA.
 *
 * <p>SIA's reach is a compile-time constant ({@code ItemTransferHandler.INTERACTION_RANGE = 10}), so
 * the only way to honour our {@code extractRange} is our own extraction path; we use SIA when it is
 * installed and the configured range matches SIA's, otherwise we fall back to the native scanner.
 */
public final class SophisticatedItemActionsCompat {

    public static final String MODID = "sophisticateditemactions";
    /** SIA's hardcoded INTERACTION_RANGE. */
    public static final int SIA_RANGE = 10;

    private static final Set<String> SUPPORTED_RECIPE_TYPES = Set.of(
            "minecraft:crafting", "minecraft:anvil", "minecraft:stonecutting", "minecraft:smithing");

    private static Method restockMethod;
    private static boolean looked;

    private SophisticatedItemActionsCompat() {
    }

    public static boolean loaded() {
        return Platform.get().isModLoaded(MODID);
    }

    /** True when SIA is installed, enabled in our config and this recipe can be restocked by it. */
    public static boolean canHandle(RecipeRef ref) {
        if (ref == null || !loaded() || !Platform.get().config().useSophisticatedItemActions) {
            return false;
        }
        if (ref.typeId == null || ref.typeId.isEmpty() || ref.recipeId == null || ref.recipeId.isEmpty()
                || !SUPPORTED_RECIPE_TYPES.contains(ref.typeId)) {
            return false;
        }
        return Platform.get().config().extractRange == SIA_RANGE;
    }

    /** Delegates the restock to SIA. Client side only; SIA sends its own packets. */
    public static boolean restock(RecipeRef ref, boolean fullStacks) {
        if (!canHandle(ref)) {
            return false;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        ResourceLocation id = Platform.get().parseId(ref.recipeId);
        if (id == null) {
            return false;
        }
        Method method = method();
        if (method == null) {
            return false;
        }
        try {
            method.invoke(null, player, id, fullStacks);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static synchronized Method method() {
        if (looked) {
            return restockMethod;
        }
        looked = true;
        try {
            Class<?> handler = Class.forName("net.p3pp3rf1y.sophisticateditemactions.common.ItemTransferHandler");
            Method candidate = handler.getMethod("restockRecipeItems", Player.class, ResourceLocation.class, boolean.class);
            restockMethod = java.lang.reflect.Modifier.isStatic(candidate.getModifiers()) ? candidate : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            restockMethod = null;
        }
        return restockMethod;
    }
}
