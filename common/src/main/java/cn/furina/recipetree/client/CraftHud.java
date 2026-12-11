package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.TreePlan;
import cn.furina.recipetree.craft.CraftExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;

/**
 * Always-on HUD: the tree that is being crafted right now, with its total materials listed
 * directly below. Press K (see the loader tick) to open the full editor.
 */
public final class CraftHud {

    private static final int WIDTH = 136;
    private static final int MAX_JOBS = 4;
    private static final int MAX_MATERIALS = 8;

    private CraftHud() {
    }

    public static void render(GuiGraphics graphics, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        List<CraftExecutor.Job> jobs = CraftExecutor.snapshot();
        CraftTree tree = TreeClient.get().activeTree();
        if (jobs.isEmpty() && tree == null) {
            return;
        }
        Font font = minecraft.font;
        int x = 6;
        int y = 6;
        int rows = Math.min(jobs.size(), MAX_JOBS);
        Map<String, Integer> totals = tree == null || tree.root == null
                ? Map.of()
                : TreePlan.of(tree.root, TreeClient.get().probe()).total;
        int materialRows = Math.min(totals.size(), MAX_MATERIALS);
        int height = 14 + rows * 18 + 10 + 10 + materialRows * 16 + 12;

        graphics.fill(x, y, x + WIDTH, y + height, 0xC0101018);
        graphics.fill(x, y, x + WIDTH, y + 1, jobs.isEmpty() ? 0xFF4A90D9 : 0xFF7FE07F);

        String header = jobs.isEmpty()
                ? Component.translatable("recipetree.hud.idle").getString()
                : Component.translatable("recipetree.hud.running", jobs.size()).getString();
        graphics.drawString(font, header, x + 4, y + 4, 0xFFFFFFFF, false);

        int line = y + 15;
        for (int i = 0; i < rows; i++) {
            CraftExecutor.Job job = jobs.get(i);
            ItemStack stack = new ItemKey(job.itemId(), 1).stack(1);
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, x + 4, line);
            }
            graphics.drawString(font, stack.isEmpty() ? job.itemId() : stack.getHoverName().getString(),
                    x + 24, line + 4, i == 0 ? 0xFFB0FFB0 : 0xFFA0A0B0, false);
            String amount = "x" + job.count();
            graphics.drawString(font, amount, x + WIDTH - 4 - font.width(amount), line + 4, 0xFFFFFFFF, false);
            line += 18;
        }

        line += 6;
        graphics.drawString(font, Component.translatable("recipetree.hud.materials"), x + 4, line, 0xFFF0C040, false);
        line += 11;
        int shown = 0;
        for (Map.Entry<String, Integer> entry : totals.entrySet()) {
            if (shown >= materialRows) {
                break;
            }
            ItemStack stack = new ItemKey(entry.getKey(), entry.getValue()).stack(1);
            if (stack.isEmpty()) {
                continue;
            }
            graphics.renderItem(stack, x + 4, line);
            int owned = TreeClient.get().probe().count(entry.getKey());
            String text = String.valueOf(entry.getValue());
            int color = owned >= entry.getValue() ? 0xFF7FE07F : 0xFFFF8080;
            graphics.drawString(font, text, x + WIDTH - 4 - font.width(text), line + 4, color, false);
            line += 16;
            shown++;
        }
        if (shown == 0) {
            graphics.drawString(font, Component.translatable("recipetree.hud.none"), x + 4, line, 0xFF909090, false);
            line += 12;
        }
        graphics.drawString(font, Component.translatable("recipetree.hud.hint"), x + 4, line + 2, 0xFF808090, false);
    }
}
