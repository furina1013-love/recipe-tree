package cn.furina.recipetree.craft;

import cn.furina.recipetree.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server side crafting without an open crafting menu: a queue of (recipe, crafts) steps the server
 * works through on its own tick, consuming the ingredients straight from the player's inventory and
 * handing over the result plus container remainders.
 *
 * <p>This is the "no crafting table" path. Because the server does the work itself, nothing has to
 * be placed in a grid, no result slot is clicked and the count is exactly one craft per loop
 * iteration. It needs the mod on the server, which is also the only case where it is offered.
 */
public final class ServerCrafter {

    /** Crafts one step may do per server tick before yielding (keeps the tick short). */
    private static final int CRAFTS_PER_TICK = 4;
    private static final int MAX_CRAFTS = 4096;

    private static final class Step {
        final String recipeId;
        int remaining;

        Step(String recipeId, int remaining) {
            this.recipeId = recipeId;
            this.remaining = remaining;
        }
    }

    private static final class Job {
        final Deque<Step> steps = new ArrayDeque<>();
        int made;
        boolean changed;
    }

    private static final Map<UUID, Job> JOBS = new HashMap<>();

    private ServerCrafter() {
    }

    /** Starts the crafting queue for this player (replaces a running one). */
    public static void submit(ServerPlayer player, List<String> recipeIds, List<Integer> times) {
        if (player == null) {
            return;
        }
        cancel(player);
        if (recipeIds == null) {
            return;
        }
        Job job = new Job();
        for (int i = 0; i < recipeIds.size(); i++) {
            String id = recipeIds.get(i);
            int count = times != null && i < times.size() ? times.get(i) : 1;
            if (id == null || id.isEmpty() || count <= 0) {
                continue;
            }
            job.steps.addLast(new Step(id, Math.min(count, MAX_CRAFTS)));
        }
        if (job.steps.isEmpty()) {
            return;
        }
        JOBS.put(player.getUUID(), job);
        cn.furina.recipetree.debug.DebugLog.log("server craft job " + job.steps.size() + " steps");
        Platform.get().sendServerCraftResult(player, 0, false);
    }

    /** Drops the player's job (cancel button, new request). */
    public static void cancel(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Job job = JOBS.remove(player.getUUID());
        if (job != null) {
            cn.furina.recipetree.debug.DebugLog.log("server craft cancelled after " + job.made);
            Platform.get().sendServerCraftResult(player, job.made, true);
        }
    }

    public static boolean busy(ServerPlayer player) {
        return player != null && JOBS.containsKey(player.getUUID());
    }

    /** Called once per server tick. */
    public static void tick(MinecraftServer server) {
        if (server == null || JOBS.isEmpty()) {
            return;
        }
        for (UUID id : new ArrayList<>(JOBS.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            Job job = JOBS.get(id);
            if (player == null || job == null) {
                JOBS.remove(id);
                continue;
            }
            run(player, job);
            if (job.steps.isEmpty()) {
                JOBS.remove(id);
                Platform.get().sendServerCraftResult(player, job.made, true);
            } else if (job.changed) {
                job.changed = false;
                Platform.get().sendServerCraftResult(player, job.made, false);
            }
        }
    }

    private static void run(ServerPlayer player, Job job) {
        int budget = CRAFTS_PER_TICK;
        while (budget > 0 && !job.steps.isEmpty()) {
            Step step = job.steps.peekFirst();
            CraftingRecipe recipe = recipe(player, step.recipeId);
            if (recipe == null) {
                // not a crafting recipe (machine / unknown): skip it, keep the rest
                job.steps.pollFirst();
                cn.furina.recipetree.debug.DebugLog.log("server craft: not a crafting recipe " + step.recipeId);
                continue;
            }
            while (budget > 0 && step.remaining > 0) {
                if (!craftOnce(player, recipe)) {
                    break;
                }
                step.remaining--;
                job.made++;
                budget--;
                job.changed = true;
            }
            if (step.remaining <= 0) {
                job.steps.pollFirst();
                continue;
            }
            // the step needs more ingredients: pull them from storage / network, then retry
            if (fetch(player, recipe)) {
                continue;
            }
            job.steps.pollFirst();
            job.changed = true;
            player.displayClientMessage(Component.translatable("recipetree.msg.server_missing"), false);
            cn.furina.recipetree.debug.DebugLog.log("server craft step failed " + step.recipeId);
        }
    }

    private static CraftingRecipe recipe(ServerPlayer player, String recipeId) {
        ResourceLocation id = ResourceLocation.tryParse(recipeId == null ? "" : recipeId);
        if (id == null) {
            return null;
        }
        Object raw = player.level().getRecipeManager().byKey(id).orElse(null);
        Object value = raw;
        if (raw != null && !(raw instanceof Recipe<?>)) {
            try {
                value = raw.getClass().getMethod("value").invoke(raw);
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }
        return value instanceof CraftingRecipe crafting ? crafting : null;
    }

    /** One craft: consume the ingredients and hand over the result. Never eats anything on failure. */
    private static boolean craftOnce(ServerPlayer player, CraftingRecipe recipe) {
        ItemStack result = recipe.getResultItem(player.level().registryAccess()).copy();
        if (result.isEmpty()) {
            return false;
        }
        List<ItemStack> work = inventoryCopy(player);
        if (!consumeSimulated(work, recipe)) {
            return false;
        }
        applyConsumed(player, work);
        give(player, result);
        giveRemainders(player, recipe);
        player.getInventory().setChanged();
        return true;
    }

    private static boolean canCraft(ServerPlayer player, CraftingRecipe recipe) {
        if (recipe.getResultItem(player.level().registryAccess()).isEmpty()) {
            return false;
        }
        return consumeSimulated(inventoryCopy(player), recipe);
    }

    private static List<ItemStack> inventoryCopy(ServerPlayer player) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack stack : player.getInventory().items) {
            copy.add(stack.copy());
        }
        return copy;
    }

    /** Takes one item per ingredient from the copies; false when something is not there. */
    private static boolean consumeSimulated(List<ItemStack> work, CraftingRecipe recipe) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            boolean found = false;
            for (ItemStack stack : work) {
                if (!stack.isEmpty() && ingredient.test(stack)) {
                    stack.shrink(1);
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /** Applies the take of the simulation to the real inventory. */
    private static void applyConsumed(ServerPlayer player, List<ItemStack> work) {
        for (int i = 0; i < work.size() && i < player.getInventory().items.size(); i++) {
            ItemStack real = player.getInventory().items.get(i);
            int take = real.getCount() - work.get(i).getCount();
            if (take > 0) {
                real.shrink(take);
            }
        }
    }

    /** Empty buckets / bottles / catalysts the recipe hands back. */
    private static void giveRemainders(ServerPlayer player, CraftingRecipe recipe) {
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            ItemStack sample = ingredient.getItems().length > 0 ? ingredient.getItems()[0] : ItemStack.EMPTY;
            if (sample.isEmpty()) {
                continue;
            }
            String id = Platform.get().craftingRemainderId(sample);
            if (id == null || id.isEmpty()) {
                continue;
            }
            ItemStack remainder = Platform.get().stack(id, 1);
            if (!remainder.isEmpty()) {
                give(player, remainder);
            }
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            ItemStack left = Platform.get().stash(player, stack);
            if (!left.isEmpty()) {
                player.drop(left, false);
            }
        }
    }

    /** Pulls exactly the missing ingredients out of nearby storage; true when a retry can work. */
    private static boolean fetch(ServerPlayer player, CraftingRecipe recipe) {
        if (canCraft(player, recipe)) {
            return true;
        }
        List<ItemStack> work = inventoryCopy(player);
        Map<String, Integer> missing = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            boolean found = false;
            for (ItemStack stack : work) {
                if (!stack.isEmpty() && ingredient.test(stack)) {
                    stack.shrink(1);
                    found = true;
                    break;
                }
            }
            if (found) {
                continue;
            }
            ItemStack sample = ingredient.getItems().length > 0 ? ingredient.getItems()[0] : ItemStack.EMPTY;
            if (sample.isEmpty()) {
                continue;
            }
            String key = BuiltInRegistries.ITEM.getKey(sample.getItem()).toString();
            missing.merge(key, 1, Integer::sum);
        }
        if (missing.isEmpty()) {
            return false;
        }
        Platform.get().serverTake(player, missing);
        return canCraft(player, recipe);
    }
}
