package cn.furina.recipetree.client;

import cn.furina.recipetree.RecipeTree;
import net.minecraft.resources.ResourceLocation;

/** Texture locations (PNG files live in common/src/main/resources/assets/recipetree/textures). */
public final class UiTextures {

    public static final ResourceLocation TREE_BUTTON = RecipeTree.id("textures/gui/tree_button.png");
    public static final ResourceLocation TREE_PANEL = RecipeTree.id("textures/gui/tree_panel.png");
    public static final ResourceLocation NODE_FRAME = RecipeTree.id("textures/gui/node_frame.png");
    public static final ResourceLocation ICONS = RecipeTree.id("textures/gui/icons.png");

    private UiTextures() {
    }
}
