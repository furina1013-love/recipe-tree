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

    /**
     * EMI ships its own recipe tree and takes over the recipe screen, so this mod does not
     * register any JEI integration while EMI is present.
     */
    private static boolean emiPresent() {
        try {
            return cn.furina.recipetree.platform.Platform.get().isModLoaded("emi");
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public ResourceLocation getPluginUid() {
        return RecipeTree.id("jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        if (emiPresent()) {
            return;
        }
        IJeiHelpers helpers = registration.getJeiHelpers();
        registration.addRecipeCategories(new TreeRecipeCategory(helpers.getGuiHelper()));
    }

    @Override
    public void registerAdvanced(IAdvancedRegistration registration) {
        if (emiPresent()) {
            return;
        }
        registration.addRecipeButtonFactory(new TreeButtonFactory(registration.getJeiHelpers().getGuiHelper()));
        registration.addRecipeButtonFactory(new TakeButtonFactory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (emiPresent()) {
            return;
        }
        JeiBridge.install(jeiRuntime);
        JeiBridge.get().restoreBookmarks(cn.furina.recipetree.client.TreeClient.get().store().trees);
    }

    @Override
    public void onRuntimeUnavailable() {
        JeiBridge.uninstall();
    }
}
