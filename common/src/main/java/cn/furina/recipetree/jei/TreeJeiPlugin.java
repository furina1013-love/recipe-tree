package cn.furina.recipetree.jei;

import cn.furina.recipetree.RecipeTree;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.helpers.IJeiHelpers;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public final class TreeJeiPlugin implements IModPlugin {

    @Override
    public ResourceLocation getPluginUid() {
        return RecipeTree.id("jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IJeiHelpers helpers = registration.getJeiHelpers();
        registration.addRecipeCategories(new TreeRecipeCategory(helpers.getGuiHelper()));
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        registration.addRecipeButtonFactory(new TreeButtonFactory(registration.getJeiHelpers().getGuiHelper()));
        registration.addRecipeButtonFactory(new TakeButtonFactory(registration.getJeiHelpers().getGuiHelper()));
        registration.addRecipeButtonFactory(new ConfirmButtonFactory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        JeiBridge.install(jeiRuntime);
        JeiBridge.get().restoreBookmarks(cn.furina.recipetree.client.TreeClient.get().store().trees);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiBridge.uninstall();
    }
}
