package cn.furina.recipetree.jei;

import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.client.UiTextures;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.platform.Platform;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.network.chat.Component;

/** The button shown on a JEI recipe page: click = attach this recipe, shift-click = new tree. */
public final class TreeButtonController<T> implements IIconButtonController {

    private final IRecipeLayoutDrawable<T> layout;
    private final IGuiHelper guiHelper;

    public TreeButtonController(IRecipeLayoutDrawable<T> layout, IGuiHelper guiHelper) {
        this.layout = layout;
        this.guiHelper = guiHelper;
    }

    @Override
    public void initState(IButtonState state) {
        state.setIcon(guiHelper.createDrawable(UiTextures.TREE_BUTTON, 0, 0, 16, 16));
        state.setVisible(Platform.get().config().showRecipeTreeButton);
        state.setActive(true);
    }

    @Override
    public boolean onPress(IJeiUserInput input) {
        IRecipeCategory<T> category = layout.getRecipeCategory();
        RecipeRef ref = describe(category);
        if (ref == null) {
            return false;
        }
        boolean shift = (input.getModifiers() & 0x1) != 0;
        ItemKey target = new ItemKey(ref.outputId, Math.max(1, ref.outputCount));
        if (shift || TreeClient.get().activeTree() == null) {
            TreeClient.get().createTree(target, ref);
        } else {
            TreeClient.get().applyRecipeToCurrent(ref);
        }
        TreeClient.get().requestOpenActive();
        return true;
    }

    @SuppressWarnings("unchecked")
    private RecipeRef describe(IRecipeCategory<T> category) {
        return JeiBridge.get().describe((IRecipeCategory<Object>) (IRecipeCategory<?>) category, layout.getRecipe());
    }

    @Override
    public void getTooltips(mezz.jei.api.gui.builder.ITooltipBuilder tooltip) {
        tooltip.add(Component.translatable("recipetree.button.recipe_tree"));
        tooltip.add(Component.translatable("recipetree.button.recipe_tree.hint"));
    }
}
