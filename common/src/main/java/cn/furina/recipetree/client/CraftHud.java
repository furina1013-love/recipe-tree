package cn.furina.recipetree.client;

import cn.furina.recipetree.craft.CraftExecutor;
import cn.furina.recipetree.craft.ServerCraftStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Compact progress readout in the top right while crafting runs. */
public final class CraftHud {

    private static final int WIDTH = 108;

    private CraftHud() {
    }

    public static void render(GuiGraphics graphics, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        // after the job finished the panel only stays in the tree screen, not over the game
        boolean server = CraftExecutor.serverMode() && !ServerCraftStatus.finished();
        int pending = CraftExecutor.pendingCount();
        if (!server && pending == 0 && CraftExecutor.currentItem() == null) {
            return;
        }
        Font font = minecraft.font;
        String[] lines = server
                ? new String[]{
                    Component.translatable("recipetree.progress.server").getString(),
                    Component.translatable("recipetree.progress.server_made", ServerCraftStatus.made()).getString(),
                    Component.translatable(ServerCraftStatus.finished()
                            ? "recipetree.progress.server_done" : "recipetree.progress.server_running").getString()}
                : new String[]{
                    Component.translatable("recipetree.progress.title").getString(),
                    Component.translatable("recipetree.progress.pending", pending).getString(),
                    Component.translatable("recipetree.progress.done", CraftExecutor.completedCount()).getString()};

        int x = screenWidth - WIDTH - 6;
        int y = 6;
        int height = 8 + lines.length * 10;
        graphics.fill(x, y, x + WIDTH, y + height, 0xC0101018);
        graphics.fill(x + WIDTH - 1, y, x + WIDTH, y + height, server ? 0xFF80E0FF : 0xFF7FE07F);
        int line = y + 4;
        for (String text : lines) {
            graphics.drawString(font, text, x + 4, line, 0xFFFFFFFF, false);
            line += 10;
        }
    }
}
