package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.jei.JeiBridge;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/**
 * Recipes-tree entry next to JEI's bookmark area: one button to open the editor plus one icon per
 * saved tree, so the trees stay reachable from every JEI-enabled container screen.
 */
public final class BookmarkButton {

    public static final int SIZE = 18;
    private static final int STRIP_GAP = 20;

    private BookmarkButton() {
    }

    public static int x() {
        return 4;
    }

    public static int y(Screen screen) {
        return screen.height - 44;
    }

    public static boolean healthy() {
        return Platform.Holder.ready()
                && Platform.get().config().showBookmarkButton
                && Minecraft.getInstance().player != null
                && JeiBridge.available();
    }

    /** Only container screens have JEI overlays; also skip JEI's own recipe screen (it has buttons). */
    public static boolean supported(Screen screen) {
        return screen instanceof AbstractContainerScreen<?>
                && !screen.getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui");
    }

    public static boolean isOver(Screen screen, double mouseX, double mouseY) {
        int x = x();
        int y = y(screen);
        return mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE;
    }

    public static void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        if (!healthy() || !supported(screen)) {
            return;
        }
        drawButton(graphics, screen, mouseX, mouseY);
        drawTreeStrip(graphics, screen, mouseX, mouseY);
    }

    private static void drawButton(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        int x = x();
        int y = y(screen);
        boolean hover = isOver(screen, mouseX, mouseY);
        graphics.fill(x, y, x + SIZE, y + SIZE, hover ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(x, y, x + SIZE, y + 1, 0xFF4A90D9);
        graphics.blit(UiTextures.TREE_BUTTON, x + 1, y + 1, 0, 0, 16, 16, 16, 16);
        if (hover) {
            graphics.renderTooltip(Minecraft.getInstance().font,
                    Component.translatable("recipetree.button.bookmark"), mouseX, mouseY);
        }
    }

    private static void drawTreeStrip(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        var trees = TreeClient.get().store().trees;
        int x = x();
        int baseY = y(screen);
        int shown = 0;
        for (int i = trees.size() - 1; i >= 0 && shown < 8; i--, shown++) {
            CraftTree tree = trees.get(i);
            int iconY = baseY - STRIP_GAP * (shown + 1);
            boolean hover = mouseX >= x && mouseX < x + SIZE && mouseY >= iconY && mouseY < iconY + SIZE;
            graphics.fill(x, iconY, x + SIZE, iconY + SIZE, hover ? 0xFF3B4A66 : 0xFF1C2130);
            graphics.fill(x, iconY, x + SIZE, iconY + 1, tree.color);
            graphics.fill(x, iconY + SIZE - 1, x + SIZE, iconY + SIZE, tree.color);
            if (tree.root != null && tree.root.target != null) {
                graphics.renderItem(tree.root.target.stack(1), x + 1, iconY + 1);
            }
            if (hover) {
                graphics.renderTooltip(Minecraft.getInstance().font, Component.literal(tree.title()), mouseX, mouseY);
            }
        }
    }

    public static boolean click(Screen screen, double mouseX, double mouseY) {
        if (!healthy() || !supported(screen)) {
            return false;
        }
        if (isOver(screen, mouseX, mouseY)) {
            if (Screen.hasShiftDown()) {
                TreeClient.get().takeTree(TreeClient.get().activeTree());
            } else if (Screen.hasControlDown()) {
                TreeClient.get().craftTree(TreeClient.get().activeTree());
            } else {
                TreeClient.get().requestOpenActive();
            }
            return true;
        }
        var trees = TreeClient.get().store().trees;
        int x = x();
        int baseY = y(screen);
        int shown = 0;
        for (int i = trees.size() - 1; i >= 0 && shown < 8; i--, shown++) {
            int iconY = baseY - STRIP_GAP * (shown + 1);
            if (mouseX >= x && mouseX < x + SIZE && mouseY >= iconY && mouseY < iconY + SIZE) {
                CraftTree tree = trees.get(i);
                TreeClient.get().store().setActive(tree.id);
                if (Screen.hasShiftDown()) {
                    TreeClient.get().takeTree(tree);
                } else if (Screen.hasControlDown()) {
                    TreeClient.get().craftTree(tree);
                } else {
                    TreeClient.get().requestOpenActive();
                }
                return true;
            }
        }
        return false;
    }
}
