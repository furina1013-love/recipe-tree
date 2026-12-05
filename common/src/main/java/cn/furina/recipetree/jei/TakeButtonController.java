package cn.furina.recipetree.jei;

import cn.furina.recipetree.client.UiTextures;
import cn.furina.recipetree.core.RecipeRef;
import cn.furina.recipetree.craft.MaterialRequester;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.network.chat.Component;

/** Uses the nearby-container / 精妙操作 extraction path to gather a recipe's ingredients. */
public final class TakeButtonController<T> implements IIconButtonController {

    private final IRecipeLayoutDrawable<T> layout;
    private final IGuiHelper guiHelper;

    public TakeButtonController(IRecipeLayoutDrawable<T> layout, IGuiHelper guiHelper) {
        this.layout = layout;
        this.guiHelper = guiHelper;
    }

    @Override
    public void initState(IButtonState state) {
        state.setIcon(guiHelper.drawableBuilder(UiTextures.ICONS, 16, 0, 16, 16).setTextureSize(48, 16).build());
        state.setVisible(cn.furina.recipetree.platform.Platform.get().hasServerChannel()
                || cn.furina.recipetree.compat.SophisticatedItemActionsCompat.loaded());
        state.setActive(true);
    }

    @Override
    public boolean onPress(IJeiUserInput input) {
        RecipeRef ref = describe();
        if (ref != null) {
            MaterialRequester.requestFor(ref);
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private RecipeRef describe() {
        IRecipeCategory<T> category = layout.getRecipeCategory();
        return JeiBridge.get().describe((IRecipeCategory<Object>) (IRecipeCategory<?>) category, layout.getRecipe());
    }

    @Override
    public void getTooltips(mezz.jei.api.gui.builder.ITooltipBuilder tooltip) {
        tooltip.add(Component.translatable("recipetree.button.take"));
    }
}
