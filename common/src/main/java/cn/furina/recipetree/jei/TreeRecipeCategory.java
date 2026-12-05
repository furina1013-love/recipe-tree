package cn.furina.recipetree.jei;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.client.UiTextures;
import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.TreeRecipeRef;
import cn.furina.recipetree.core.TreeNode;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * A JEI category that displays one whole tree. Registering it makes trees appear in the
 * bookmark overlay (right next to JEI's own bookmarks) and gives them a proper page.
 */
public final class TreeRecipeCategory implements IRecipeCategory<TreeRecipeRef> {

    public static final RecipeType<TreeRecipeRef> TYPE =
            new RecipeType<>(RecipeTree.id("tree"), TreeRecipeRef.class);

    private static IJeiRuntime runtime;
    private static IDrawable icon;

    private final IDrawable background;

    public TreeRecipeCategory(IGuiHelper guiHelper) {
        this.background = guiHelper.createBlankDrawable(160, 96);
        if (icon == null) {
            icon = guiHelper.drawableBuilder(UiTextures.ICONS, 0, 0, 16, 16).setTextureSize(48, 16).build();
        }
    }

    public static void onRuntime(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public RecipeType<TreeRecipeRef> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("recipetree.category.tree");
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, TreeRecipeRef recipe, IFocusGroup focuses) {
        CraftTree tree = TreeClient.get().store().find(recipe.treeId);
        if (tree == null || tree.root == null || tree.root.target == null) {
            return;
        }
        net.minecraft.world.item.ItemStack stack = tree.root.target.stack();
        if (stack.isEmpty()) {
            return;
        }
        builder.addOutputSlot(71, 4).addItemStack(stack);
    }

    @Override
    public void draw(TreeRecipeRef recipe, IRecipeSlotsView slotsView, GuiGraphics graphics, double mouseX, double mouseY) {
        CraftTree tree = TreeClient.get().store().find(recipe.treeId);
        if (tree == null || tree.root == null) {
            return;
        }
        TreeNode root = tree.root;
        int y = 30;
        int x = 8;
        for (TreeNode child : root.children) {
            if (child.target != null) {
                graphics.renderItem(child.target.stack(1), x, y);
            }
            x += 20;
            if (x > 150) {
                x = 8;
                y += 20;
            }
        }
        graphics.drawString(net.minecraft.client.Minecraft.getInstance().font,
                Component.literal(tree.name), 4, 82, 0xFFFFFF, false);
    }
}
