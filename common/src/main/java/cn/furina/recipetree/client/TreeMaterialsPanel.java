package cn.furina.recipetree.client;

import cn.furina.recipetree.core.ItemKey;
import cn.furina.recipetree.core.TreePlan;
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
        TreePlan plan = TreePlan.of(root, TreeClient.get().probe());
        Map<String, Integer> totals = plan.total;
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
            int lack = plan.missing.getOrDefault(entry.getKey(), 0);
            int nearby = cn.furina.recipetree.craft.Availability.fresh()
                    ? cn.furina.recipetree.craft.Availability.count(entry.getKey()) : 0;
            if (nearby > 0) {
                lack = Math.max(0, entry.getValue() - nearby);
            }
            graphics.fill(x + 3, line - 1, x + 21, line + 17, color);
            graphics.renderItem(stack, x + 4, line);
            String text = lack > 0 ? entry.getValue() + " (-" + lack + ")" : String.valueOf(entry.getValue());
            int textColor = lack > 0 ? 0xFFFF8080 : 0xFF7FE07F;
            graphics.drawString(font, text, x + width - 6 - font.width(text), line + 10, textColor, true);
            line += 18;
            shown++;
        }
        if (shown == 0) {
            graphics.drawString(font, Component.translatable("recipetree.screen.total.empty"), x + 4, y + 18, 0xFF909090, false);
        }
    }

    /** Total materials as one horizontal strip under the tree. */
    public static void drawStrip(GuiGraphics graphics, Font font, TreeNode root, int x, int y, int width, int height, int color) {
        drawStrip(graphics, font, root, null, x, y, width, height, color);
    }

    /** Strip that reuses the plan the screen already computed for this frame. */
    public static void drawStrip(GuiGraphics graphics, Font font, TreeNode root,
                                 TreePlan known, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + height, 0xE0141820);
        graphics.fill(x, y, x + width, y + 1, 0xFF4A90D9);
        graphics.drawString(font, Component.translatable("recipetree.screen.total"), x + 4, y + 3, 0xFFFFFFFF, false);
        if (root == null) {
            return;
        }
        TreePlan plan = known != null ? known : TreePlan.of(root, TreeClient.get().probe());
        int cx = x + 4;
        int cy = y + 15;
        for (Map.Entry<String, Integer> entry : plan.total.entrySet()) {
            if (cx + 40 > x + width) {
                break;
            }
            ItemStack stack = new ItemKey(entry.getKey(), entry.getValue()).stack(1);
            if (stack.isEmpty()) {
                continue;
            }
            int lack = plan.missing.getOrDefault(entry.getKey(), 0);
            int total = entry.getValue();
            int inv = Math.max(0, total - lack);
            int nearby = cn.furina.recipetree.craft.Availability.fresh()
                    ? cn.furina.recipetree.craft.Availability.count(entry.getKey()) : 0;
            int have = Math.min(total, Math.max(inv, nearby));
            boolean short_ = have < total;
            graphics.fill(cx, cy - 1, cx + 18, cy + 17, short_ ? 0xFFFF8080 : color);
            graphics.renderItem(stack, cx + 1, cy);
            String text = short_ ? have + "/" + total : String.valueOf(total);
            graphics.drawString(font, text, cx + 20, cy + 9, short_ ? 0xFFFF8080 : 0xFF7FE07F, true);
            cx += 20 + font.width(text) + 6;
        }
    }
}
