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

/** "确定 / Confirm": applies the shown recipe and closes JEI back to the tree editor. */
public final class ConfirmButtonController<T> implements IIconButtonController {

    private final IRecipeLayoutDrawable<T> layout;
    private final IGuiHelper guiHelper;

    public ConfirmButtonController(IRecipeLayoutDrawable<T> layout, IGuiHelper guiHelper) {
        this.layout = layout;
        this.guiHelper = guiHelper;
    }

    @Override
    public void initState(IButtonState state) {
        state.setIcon(guiHelper.drawableBuilder(UiTextures.ICONS, 32, 0, 16, 16).setTextureSize(48, 16).build());
        state.setVisible(Platform.get().config().showRecipeTreeButton && TreeClient.get().activeTree() != null);
        state.setActive(true);
    }

    @Override
    public boolean onPress(IJeiUserInput input) {
        RecipeRef ref = describe();
        if (ref == null) {
            return false;
        }
        TreeClient.get().applyOrCreate(ref, false);
        TreeClient.get().markReturnToTree();
        TreeClient.get().requestOpenActive();
        return true;
    }

    @SuppressWarnings("unchecked")
    private RecipeRef describe() {
        IRecipeCategory<T> category = layout.getRecipeCategory();
        return JeiBridge.get().describe((IRecipeCategory<Object>) (IRecipeCategory<?>) category, layout.getRecipe());
    }

    @Override
    public void getTooltips(mezz.jei.api.gui.builder.ITooltipBuilder tooltip) {
        tooltip.add(Component.translatable("recipetree.button.confirm"));
    }
}
