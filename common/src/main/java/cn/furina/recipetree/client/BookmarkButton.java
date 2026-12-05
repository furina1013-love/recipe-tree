package cn.furina.recipetree.client;

import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The recipe-tree entry point drawn next to JEI's bookmark area on every JEI screen. */
public final class BookmarkButton {

    public static final int SIZE = 18;

    private BookmarkButton() {
    }

    public static int x() {
        return 4;
    }

    public static int y(Screen screen) {
        return screen.height - 44;
    }

    public static boolean healthy() {
        return Platform.Holder.ready() && Platform.get().config().showBookmarkButton
                && Minecraft.getInstance().player != null;
    }

    /** JEI's own recipe screen already has our buttons; skip the overlay there. */
    private static boolean skipScreen(Screen screen) {
        return screen.getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui");
    }

    public static boolean isOver(Screen screen, double mouseX, double mouseY) {
        int x = x();
        int y = y(screen);
        return mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE;
    }

    public static void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        if (!healthy() || skipScreen(screen)) {
            return;
        }
        int x = x();
        int y = y(screen);
        boolean hover = isOver(screen, mouseX, mouseY);
        graphics.fill(x, y, x + SIZE, y + SIZE, hover ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(x, y, x + SIZE, y + 1, 0xFF4A90D9);
        graphics.fill(x, y + SIZE - 1, x + SIZE, y + SIZE, 0xFF4A90D9);
        graphics.blit(UiTextures.TREE_BUTTON, x + 1, y + 1, 0, 0, 16, 16, 16, 16);
        if (hover) {
            graphics.renderTooltip(Minecraft.getInstance().font,
                    Component.translatable("recipetree.button.bookmark"), mouseX, mouseY);
        }
    }

    public static boolean click(Screen screen, double mouseX, double mouseY) {
        if (!healthy() || skipScreen(screen) || !isOver(screen, mouseX, mouseY)) {
            return false;
        }
        TreeClient.get().requestOpenActive();
        return true;
    }
}
