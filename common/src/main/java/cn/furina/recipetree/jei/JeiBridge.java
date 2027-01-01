package cn.furina.recipetree.jei;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.IngredientSlot;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.RecipeQuery;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.core.TreeRecipeRef;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.platform.Platform;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeCategoriesLookup;
import mezz.jei.api.recipe.IRecipeLookup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * All JEI calls live here. Only APIs that are identical in JEI 15.x (1.20.1) and 19.x (1.21.1)
 * are used, which is what lets the shared source set compile against both ports.
 */
public final class JeiBridge implements RecipeQuery {

    private static final JeiBridge INSTANCE = new JeiBridge();
    /** Safety cap: some mods register hundreds of variants for one item. */
    private static final int MAX_RECIPES_PER_ITEM = 24;
    private static volatile IJeiRuntime runtime;

    private final Map<String, List<RecipeRef>> recipeCache = new HashMap<>();
    private final Map<String, Resolved> resolvedCache = new HashMap<>();

    private JeiBridge() {
    }

    public static JeiBridge get() {
        return INSTANCE;
    }

    public static void install(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        INSTANCE.recipeCache.clear();
        INSTANCE.resolvedCache.clear();
        TreeRecipeCategory.onRuntime(jeiRuntime);
    }

    public static void uninstall() {
        runtime = null;
        INSTANCE.recipeCache.clear();
        INSTANCE.resolvedCache.clear();
    }

    public static boolean available() {
        return runtime != null;
    }

    @Nullable
    public static IJeiRuntime runtime() {
        return runtime;
    }

    // ------------------------------------------------------------------ recipe query

    @Override
    public List<RecipeRef> recipesFor(String itemId) {
        if (runtime == null || itemId == null) {
            return List.of();
        }
        List<RecipeRef> cached = recipeCache.get(itemId);
        if (cached != null) {
            return cached;
        }
        List<RecipeRef> result = new ArrayList<>();
        ItemStack rep = Platform.get().stack(itemId, 1);
        if (!rep.isEmpty()) {
            IIngredientManager ingredients = runtime.getIngredientManager();
            Optional<ITypedIngredient<ItemStack>> typed = ingredients.createTypedIngredient(VanillaTypes.ITEM_STACK, rep);
            if (typed.isPresent()) {
                IFocusFactory focusFactory = runtime.getJeiHelpers().getFocusFactory();
                IFocus<ItemStack> focus = focusFactory.createFocus(RecipeIngredientRole.OUTPUT, typed.get());
                List<IFocus<?>> focuses = List.of(focus);
                IRecipeManager manager = runtime.getRecipeManager();
                IRecipeCategoriesLookup categories = manager.createRecipeCategoryLookup().limitFocus(focuses);
                categories.get().forEach(category -> {
                    if (result.size() < MAX_RECIPES_PER_ITEM) {
                        collectFromCategory(manager, category, focuses, result);
                    }
                });
            }
        }
        recipeCache.put(itemId, result);
        return result;
    }

    @SuppressWarnings("unchecked")
    private void collectFromCategory(IRecipeManager manager, IRecipeCategory<?> wildcard, List<IFocus<?>> focuses, List<RecipeRef> out) {
        IRecipeCategory<Object> category = (IRecipeCategory<Object>) wildcard;
        RecipeType<Object> type = category.getRecipeType();
        if (Platform.get().config().isRecipeTypeIgnored(type.getUid().toString())) {
            return;
        }
        IRecipeLookup<Object> lookup = manager.createRecipeLookup(type).limitFocus(focuses);
        lookup.get().forEach(recipe -> {
            RecipeRef ref = describe(category, recipe);
            if (ref != null && !Platform.get().config().isRecipeTypeIgnored(ref.typeId)) {
                out.add(ref);
            }
        });
    }

    @Nullable
    public RecipeRef describe(IRecipeCategory<Object> category, Object recipe) {
        if (runtime == null) {
            return null;
        }
        IRecipeManager manager = runtime.getRecipeManager();
        IFocusGroup empty = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        IRecipeLayoutDrawable<Object> layout = manager.createRecipeLayoutDrawable(category, recipe, empty).orElse(null);
        if (layout == null) {
            return null;
        }
        IRecipeSlotsView slots = layout.getRecipeSlotsView();
        ItemStack output = firstStack(slots.getSlotViews(RecipeIngredientRole.OUTPUT));
        if (output.isEmpty()) {
            return null;
        }
        RecipeRef ref = new RecipeRef();
        ref.typeId = category.getRecipeType().getUid().toString();
        // only crafting-table-like categories can be filled through the JEI transfer handler;
        // smelting / smithing / machine recipes need the player to use the block
        ref.requiresMachine = !ref.typeId.contains("crafting");
        ResourceLocation name = category.getRegistryName(recipe);
        ref.recipeId = name == null ? "" : name.toString();
        ref.label = category.getTitle().getString();
        ref.outputId = Platform.get().itemId(output.getItem());
        ref.outputCount = output.getCount();
        for (IRecipeSlotView slot : slots.getSlotViews(RecipeIngredientRole.INPUT)) {
            IngredientSlot ingredient = new IngredientSlot();
            int count = 1;
            boolean reusable = false;
            for (ItemStack stack : slot.getItemStacks().toList()) {
                if (stack.isEmpty()) {
                    continue;
                }
                count = Math.max(count, stack.getCount());
                reusable |= Platform.get().hasCraftingRemainder(stack);
                if (ingredient.containerId == null) {
                    String optionId = Platform.get().itemId(stack.getItem());
                    String cached = cn.furina.recipetree.core.ContainerCache.get(optionId);
                    if (cached != null) {
                        ingredient.containerId = cached;
                    } else {
                        String remainder = Platform.get().craftingRemainderId(stack);
                        if (remainder != null) {
                            ingredient.containerId = remainder;
                            cn.furina.recipetree.core.ContainerCache.put(optionId, remainder);
                        }
                    }
                }
                ingredient.options.add(new ItemKey(Platform.get().itemId(stack.getItem()), 1));
            }
            if (ingredient.options.isEmpty()) {
                continue;
            }
            ingredient.count = count;
            ingredient.reusable = reusable;
            ref.inputs.add(ingredient);
        }
        if (ref.inputs.isEmpty()) {
            return null;
        }
        return ref;
    }

    private static ItemStack firstStack(List<IRecipeSlotView> slots) {
        for (IRecipeSlotView slot : slots) {
            Optional<ItemStack> stack = slot.getDisplayedItemStack();
            if (stack.isPresent() && !stack.get().isEmpty()) {
                return stack.get();
            }
            for (ItemStack candidate : slot.getItemStacks().toList()) {
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ resolving

    public static final class Resolved {
        public final IRecipeCategory<Object> category;
        public final Object recipe;
        public final IRecipeLayoutDrawable<Object> layout;

        Resolved(IRecipeCategory<Object> category, Object recipe, IRecipeLayoutDrawable<Object> layout) {
            this.category = category;
            this.recipe = recipe;
            this.layout = layout;
        }
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public Resolved resolve(RecipeRef ref) {
        if (runtime == null || ref == null || ref.typeId == null || ref.typeId.isEmpty()) {
            return null;
        }
        String key = ref.typeId + "|" + ref.recipeId;
        Resolved cached = resolvedCache.get(key);
        if (cached != null) {
            return cached;
        }
        IRecipeManager manager = runtime.getRecipeManager();
        ResourceLocation typeId = Platform.get().parseId(ref.typeId);
        if (typeId == null) {
            return null;
        }
        Optional<RecipeType<?>> typeOptional = manager.getRecipeType(typeId);
        if (typeOptional.isEmpty()) {
            return null;
        }
        IRecipeCategory<?> wildcard = manager.getRecipeCategory(typeOptional.get());
        if (wildcard == null) {
            return null;
        }
        IRecipeCategory<Object> category = (IRecipeCategory<Object>) wildcard;
        if (ref.recipeId == null || ref.recipeId.isEmpty()) {
            return null;
        }
        ResourceLocation wanted = Platform.get().parseId(ref.recipeId);
        Object[] found = new Object[1];
        manager.createRecipeLookup(category.getRecipeType()).includeHidden().get().forEach(recipe -> {
            if (found[0] != null) {
                return;
            }
            ResourceLocation name = category.getRegistryName(recipe);
            if (name != null && name.equals(wanted)) {
                found[0] = recipe;
            }
        });
        if (found[0] == null) {
            return null;
        }
        IFocusGroup empty = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        IRecipeLayoutDrawable<Object> layout = manager.createRecipeLayoutDrawable(category, found[0], empty).orElse(null);
        if (layout == null) {
            return null;
        }
        Resolved resolved = new Resolved(category, found[0], layout);
        resolvedCache.put(key, resolved);
        return resolved;
    }

    // ------------------------------------------------------------------ transfer

    public boolean transfer(RecipeRef ref, AbstractContainerMenu menu, boolean doTransfer) {
        Resolved resolved = resolve(ref);
        if (resolved == null || runtime == null || Minecraft.getInstance().player == null) {
            return false;
        }
        IRecipeTransferManager transferManager = runtime.getRecipeTransferManager();
        Optional<IRecipeTransferHandler<AbstractContainerMenu, Object>> handler =
                transferManager.getRecipeTransferHandler(menu, resolved.category);
        if (handler.isEmpty()) {
            return false;
        }
        // maxItems = false: JEI must place exactly one recipe set.
        // With true it loops removeOneSetOfItemsFromInventory and fills the grid with as
        // many sets as the inventory allows; the packet then shifts out every result at once.
        IRecipeTransferError error = handler.get().transferRecipe(
                menu, resolved.recipe, resolved.layout.getRecipeSlotsView(),
                Minecraft.getInstance().player, false, doTransfer);
        return error == null;
    }

    public boolean hasTransfer(RecipeRef ref) {
        if (runtime == null || Minecraft.getInstance().player == null) {
            return false;
        }
        Resolved resolved = resolve(ref);
        if (resolved == null) {
            return false;
        }
        AbstractContainerMenu menu = Minecraft.getInstance().player.containerMenu;
        return runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, resolved.category).isPresent();
    }

    // ------------------------------------------------------------------ UI helpers

    public void showRecipesFor(String itemId) {
        if (runtime == null) {
            return;
        }
        ItemStack rep = Platform.get().stack(itemId, 1);
        if (rep.isEmpty()) {
            return;
        }
        Optional<ITypedIngredient<ItemStack>> typed = runtime.getIngredientManager().createTypedIngredient(VanillaTypes.ITEM_STACK, rep);
        typed.ifPresent(stack -> {
            IFocusFactory factory = runtime.getJeiHelpers().getFocusFactory();
            runtime.getRecipesGui().show(List.of(factory.createFocus(RecipeIngredientRole.OUTPUT, stack)));
        });
    }

    public void showRecipe(RecipeRef ref) {
        if (runtime == null) {
            return;
        }
        Resolved resolved = resolve(ref);
        if (resolved != null) {
            runtime.getRecipesGui().showRecipes(resolved.category, List.of(resolved.recipe), List.of());
        }
    }

    /** Registers a tree as a JEI recipe and puts it in the bookmark list. */
    public void bookmark(CraftTree tree) {
        if (runtime == null || tree == null) {
            return;
        }
        TreeRecipeRef ref = new TreeRecipeRef(tree.id);
        if (runtime.getBookmarkManager().contains(TreeRecipeCategory.TYPE, ref)) {
            return;
        }
        runtime.getRecipeManager().addRecipes(TreeRecipeCategory.TYPE, List.of(ref));
        runtime.getBookmarkManager().add(TreeRecipeCategory.TYPE, ref);
    }

    /** Re-registers stored trees after a JEI runtime (re)load. */
    public void restoreBookmarks(java.util.Collection<CraftTree> trees) {
        if (runtime == null || trees == null) {
            return;
        }
        for (CraftTree tree : trees) {
            bookmark(tree);
        }
    }

    public void unbookmark(CraftTree tree) {
        if (runtime == null || tree == null) {
            return;
        }
        runtime.getBookmarkManager().remove(TreeRecipeCategory.TYPE, new TreeRecipeRef(tree.id));
    }

    public void addTreeRecipes(List<CraftTree> trees) {
        if (runtime == null) {
            return;
        }
        List<TreeRecipeRef> refs = new ArrayList<>();
        for (CraftTree tree : trees) {
            refs.add(new TreeRecipeRef(tree.id));
        }
        if (!refs.isEmpty()) {
            runtime.getRecipeManager().addRecipes(TreeRecipeCategory.TYPE, refs);
        }
    }

    @Nullable
    public static TreeNode findNode(CraftTree tree, String treeId) {
        return tree == null ? null : tree.root;
    }
}
