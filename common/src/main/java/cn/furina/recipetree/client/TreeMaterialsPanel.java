package cn.furina.recipetree.client;

import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.TreePlanner;
import cn.furina.recipetree.core.TreeNode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** Right-hand "total materials" list: everything the whole tree still needs. */
public final class TreeMaterialsPanel {

    private TreeMaterialsPanel() {
    }

    public static void draw(GuiGraphics graphics, Font font, TreeNode root, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, 0xE0141820);
        graphics.fill(x, y, x + width, y + 1, 0xFF4A90D9);
        graphics.drawString(font, Component.translatable("recipetree.screen.total"), x + 4, y + 4, 0xFFFFFFFF, false);

        if (root == null) {
            return;
        }
        Map<String, Integer> totals = TreePlanner.totalMaterials(root);
        int line = y + 16;
        int shown = 0;
        for (Map.Entry<String, Integer> entry : totals.entrySet()) {
            if (line + 18 > y + height - 2) {
                break;
            }
            ItemStack stack = new ItemKey(entry.getKey(), entry.getValue()).stack(1);
            if (stack.isEmpty()) {
                continue;
            }
            int owned = TreeClient.get().probe().count(entry.getKey());
            graphics.fill(x + 3, line - 1, x + 21, line + 17, color);
            graphics.renderItem(stack, x + 4, line);
            String text = String.valueOf(entry.getValue());
            int textColor = owned >= entry.getValue() ? 0xFF7FE07F : 0xFFFF8080;
            graphics.drawString(font, text, x + width - 6 - font.width(text), line + 10, textColor, true);
            line += 18;
            shown++;
        }
        if (shown == 0) {
            graphics.drawString(font, Component.translatable("recipetree.screen.total.empty"), x + 4, y + 18, 0xFF909090, false);
        }
    }
}
