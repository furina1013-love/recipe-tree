package cn.furina.recipetree.jei;

import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.client.UiTextures;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.platform.Platform;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.network.chat.Component;

/** JEI recipe-page button: attach the shown recipe to the tree (shift = new tree). */
public final class TreeButtonController<T> implements IIconButtonController {

    private final IRecipeLayoutDrawable<T> layout;
    private final IGuiHelper guiHelper;

    public TreeButtonController(IRecipeLayoutDrawable<T> layout, IGuiHelper guiHelper) {
        this.layout = layout;
        this.guiHelper = guiHelper;
    }

    @Override
    public void initState(IButtonState state) {
        state.setIcon(guiHelper.drawableBuilder(UiTextures.ICONS, 0, 0, 16, 16).setTextureSize(48, 16).build());
        state.setVisible(Platform.get().config().showRecipeTreeButton);
        state.setActive(true);
    }

    @Override
    public boolean onPress(IJeiUserInput input) {
        RecipeRef ref = describe();
        if (ref == null) {
            return false;
        }
        TreeClient.get().applyOrCreate(ref, (input.getModifiers() & 0x1) != 0);
        return true;
    }

    @SuppressWarnings("unchecked")
    private RecipeRef describe() {
        IRecipeCategory<T> category = layout.getRecipeCategory();
        return JeiBridge.get().describe((IRecipeCategory<Object>) (IRecipeCategory<?>) category, layout.getRecipe());
    }

    @Override
    public void getTooltips(mezz.jei.api.gui.builder.ITooltipBuilder tooltip) {
        tooltip.add(Component.translatable("recipetree.button.recipe_tree"));
        tooltip.add(Component.translatable("recipetree.button.recipe_tree.hint"));
    }
}
