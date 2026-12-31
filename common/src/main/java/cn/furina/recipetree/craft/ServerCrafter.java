package cn.furina.recipetree.craft;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

/**
 * Server side crafting: consumes the ingredients from the player inventory and hands over the
 * result, without needing an open crafting menu. Only used when the server also runs this mod.
 */
public final class ServerCrafter {

    private ServerCrafter() {
    }

    /** Crafts {@code times} copies of {@code recipeId}; returns how many succeeded. */
    public static int craft(ServerPlayer player, String recipeId, int times) {
        ResourceLocation id = ResourceLocation.tryParse(recipeId == null ? "" : recipeId);
        if (id == null || player == null) {
            return 0;
        }
        Object raw = player.level().getRecipeManager().byKey(id).orElse(null);
        Object value = raw;
        if (raw != null && !(raw instanceof Recipe<?>)) {
            try {
                value = raw.getClass().getMethod("value").invoke(raw);
            } catch (ReflectiveOperationException ignored) {
                return 0;
            }
        }
        if (!(value instanceof CraftingRecipe recipe)) {
            return 0;
        }
        cn.furina.recipetree.debug.DebugLog.log("server craft " + recipeId + " x" + times);
        int done = 0;
        for (int i = 0; i < Math.max(1, times); i++) {
            if (!hasAll(player, recipe)) {
                // ask the server side extractor to fetch what is missing from storage
                java.util.Map<String, Integer> missing = new java.util.LinkedHashMap<>();
                for (Ingredient ingredient : recipe.getIngredients()) {
                    if (ingredient.isEmpty()) {
                        continue;
                    }
                    ItemStack sample = ingredient.getItems().length > 0 ? ingredient.getItems()[0] : ItemStack.EMPTY;
                    if (sample.isEmpty()) {
                        continue;
                    }
                    String key = net.minecraft.core.registries.BuiltInRegistries.ITEM
                            .getKey(sample.getItem()).toString();
                    missing.merge(key, 1, Integer::sum);
                }
                cn.furina.recipetree.platform.Platform.get().serverTake(player, missing);
            }
            if (!hasAll(player, recipe)) {
                break;
            }
            consumeAll(player, recipe);
            giveRemainders(player, recipe);
            ItemStack out = recipe.getResultItem(player.level().registryAccess()).copy();
            if (!out.isEmpty() && !player.getInventory().add(out)) {
                ItemStack left = cn.furina.recipetree.platform.Platform.get().stash(player, out);
                if (!left.isEmpty()) {
                    player.drop(left, false);
                }
            }
            done++;
        }
        cn.furina.recipetree.debug.DebugLog.log("server craft done " + done + "/" + times);
        return done;
    }

    /** Empty buckets / bottles the recipe hands back after consuming an ingredient. */
    private static void giveRemainders(ServerPlayer player, CraftingRecipe recipe) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack sample = ingredient.getItems().length > 0 ? ingredient.getItems()[0] : ItemStack.EMPTY;
            if (sample.isEmpty()) {
                continue;
            }
            String id = cn.furina.recipetree.platform.Platform.get().craftingRemainderId(sample);
            if (id == null || id.isEmpty()) {
                continue;
            }
            ItemStack remainder = cn.furina.recipetree.platform.Platform.get().stack(id, 1);
            if (remainder.isEmpty()) {
                continue;
            }
            if (!player.getInventory().add(remainder)) {
                ItemStack left = cn.furina.recipetree.platform.Platform.get().stash(player, remainder);
                if (!left.isEmpty()) {
                    player.drop(left, false);
                }
            }
        }
    }

    private static boolean hasAll(ServerPlayer player, CraftingRecipe recipe) {
        java.util.List<ItemStack> copy = new java.util.ArrayList<>();
        for (ItemStack stack : player.getInventory().items) {
            copy.add(stack.copy());
        }
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            int index = -1;
            for (int i = 0; i < copy.size(); i++) {
                if (!copy.get(i).isEmpty() && ingredient.test(copy.get(i))) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return false;
            }
            copy.get(index).shrink(1);
        }
        return true;
    }

    private static void consumeAll(ServerPlayer player, CraftingRecipe recipe) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            for (ItemStack stack : player.getInventory().items) {
                if (!stack.isEmpty() && ingredient.test(stack)) {
                    stack.shrink(1);
                    break;
                }
            }
        }
        player.getInventory().setChanged();
    }
}
