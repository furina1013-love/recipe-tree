package cn.furina.recipetree.jei;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;

/** Adds the "confirm and return to the tree" button to every JEI recipe page. */
public final class ConfirmButtonFactory implements IRecipeButtonControllerFactory {

    private final IGuiHelper guiHelper;

    public ConfirmButtonFactory(IGuiHelper guiHelper) {
        this.guiHelper = guiHelper;
    }

    @Override
    public <T> IIconButtonController createButtonController(IRecipeLayoutDrawable<T> recipeLayout) {
        return new ConfirmButtonController<>(recipeLayout, guiHelper);
    }
}
