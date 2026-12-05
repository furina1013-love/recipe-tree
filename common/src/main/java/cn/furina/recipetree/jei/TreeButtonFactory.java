package cn.furina.recipetree.jei;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;

/** Contributes the recipe-tree button to every JEI recipe page (JEI lays the buttons out). */
public final class TreeButtonFactory implements IRecipeButtonControllerFactory {

    private final IGuiHelper guiHelper;

    public TreeButtonFactory(IGuiHelper guiHelper) {
        this.guiHelper = guiHelper;
    }

    @Override
    public <T> IIconButtonController createButtonController(IRecipeLayoutDrawable<T> recipeLayout) {
        return new TreeButtonController<>(recipeLayout, guiHelper);
    }
}
