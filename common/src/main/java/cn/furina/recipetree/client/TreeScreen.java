package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.NodeStatus;
import cn.furina.recipetree.core.TreePlanner;
import cn.furina.recipetree.core.TreeStore;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.craft.CraftExecutor;
import cn.furina.recipetree.craft.MaterialRequester;
import cn.furina.recipetree.jei.JeiBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/** NEI-style tree editor. Recipes are picked on JEI's own pages and attached with the tree button. */
public final class TreeScreen extends Screen {

    private static final int TAB_H = 26;
    private static final int TAB_W = 112;

    private final CraftTree tree;
    private TreeLayout layout;
    private int panX;
    private int panY;
    private int dragStartX;
    private int dragStartY;
    private boolean dragging;
    private boolean showMaterials = true;
    private TreeLayout.NodePos hovered;

    public TreeScreen(@Nullable CraftTree tree) {
        super(Component.translatable("recipetree.screen.title"));
        this.tree = tree;
        if (TreeSelection.tree() != tree) {
            TreeSelection.clear();
        }
        if (tree != null && tree.root != null && TreeSelection.node() == null) {
            TreeSelection.select(tree, tree.root);
        }
        rebuild();
    }

    @Nullable
    public static TreeNode selectedNode() {
        return TreeSelection.node();
    }

    @Nullable
    public static CraftTree selectedTree() {
        return TreeSelection.tree();
    }

    public static void clearSelection() {
        TreeSelection.clear();
    }

    private void rebuild() {
        layout = tree == null ? TreeLayout.of(null) : TreeLayout.of(tree.root);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xD0101018);
        drawTabs(graphics);

        int canvasX = 12;
        int canvasY = TAB_H + 14;
        int canvasW = width - 24 - (showMaterials ? 100 : 0);
        int canvasH = height - canvasY - 30;
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH, 0xFF15151C);
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + 1, 0xFF3C3C4A);
        graphics.fill(canvasX, canvasY + canvasH - 1, canvasX + canvasW, canvasY + canvasH, 0xFF3C3C4A);

        int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
        int originY = canvasY + 10 + panY;

        if (tree == null || tree.root == null) {
            graphics.drawString(font, Component.translatable("recipetree.screen.empty"),
                    canvasX + 8, canvasY + canvasH / 2, 0xFF999999, false);
        } else {
            hovered = layout.hit(mouseX - originX, mouseY - originY);
            drawEdges(graphics, originX, originY);
            for (TreeLayout.NodePos pos : layout.nodes) {
                drawNode(graphics, pos, originX, originY, pos == selectedPos(), pos == hovered);
            }
            drawSelectedRecipe(graphics, canvasX, canvasY, canvasW, canvasH);
        }

        if (showMaterials) {
            TreeMaterialsPanel.draw(graphics, font, tree == null ? null : tree.root,
                    width - 100, canvasY, 88, canvasH);
        }
        drawBottomBar(graphics, mouseX, mouseY);

        if (hovered != null && hovered.node.target != null) {
            graphics.renderTooltip(font, hovered.node.target.stack(1), mouseX, mouseY);
        }
    }

    /** Small preview of the recipe attached to the selected node, straight from JEI. */
    private void drawSelectedRecipe(GuiGraphics graphics, int canvasX, int canvasY, int canvasW, int canvasH) {
        TreeNode current = TreeSelection.node();
        if (current == null || !current.hasRecipe() || !JeiBridge.available()) {
            return;
        }
        JeiBridge.Resolved resolved = JeiBridge.get().resolve(current.recipe);
        if (resolved == null) {
            return;
        }
        int w = Math.min(Math.max(120, 24 + resolved.layout.getRecipeSlotsView().getSlotViews().size() * 18), 200);
        int x = canvasX + canvasW - w - 6;
        int y = canvasY + canvasH - 68;
        graphics.fill(x, y, x + w, y + 62, 0xE0181820);
        graphics.fill(x, y, x + w, y + 1, 0xFF4A90D9);
        resolved.layout.setPosition(x + 4, y + 4);
        resolved.layout.drawRecipe(graphics, x + 4, y + 4);
    }

    @Nullable
    private TreeLayout.NodePos selectedPos() {
        for (TreeLayout.NodePos pos : layout.nodes) {
            if (pos.node == TreeSelection.node()) {
                return pos;
            }
        }
        return null;
    }

    private void drawTabs(GuiGraphics graphics) {
        TreeStore store = TreeClient.get().store();
        int x = 8;
        for (CraftTree candidate : store.trees) {
            boolean active = tree != null && candidate.id.equals(tree.id);
            graphics.fill(x, 6, x + TAB_W, 6 + TAB_H, active ? 0xFF25324A : 0xFF1C2130);
            graphics.fill(x, 6, x + TAB_W, 7, candidate.color);
            graphics.fill(x, 6 + TAB_H - 1, x + TAB_W, 6 + TAB_H, active ? candidate.color : 0xFF3A3A4A);
            if (candidate.root != null && candidate.root.target != null) {
                graphics.renderItem(candidate.root.target.stack(1), x + 4, 11);
            }
            graphics.drawString(font, trim(candidate.title(), TAB_W - 34), x + 24, 15, 0xFFFFFFFF, false);
            graphics.drawString(font, "x", x + TAB_W - 10, 15, 0xFFFF8080, false);
            x += TAB_W + 4;
        }
    }

    private void drawEdges(GuiGraphics graphics, int originX, int originY) {
        for (TreeLayout.NodePos pos : layout.nodes) {
            TreeLayout.NodePos parent = pos.parent;
            if (parent == null) {
                continue;
            }
            int x1 = originX + parent.x + TreeLayout.NODE / 2;
            int y1 = originY + parent.y + TreeLayout.NODE;
            int x2 = originX + pos.x + TreeLayout.NODE / 2;
            int y2 = originY + pos.y;
            int midY = (y1 + y2) / 2;
            graphics.fill(Math.min(x1, x2), y1, Math.max(x1, x2) + 1, y1 + 1, 0xFF5A5A6A);
            graphics.fill(x2, y1, x2 + 1, midY, 0xFF5A5A6A);
            graphics.fill(x2, midY, x2 + 1, y2, 0xFF5A5A6A);
        }
    }

    private void drawNode(GuiGraphics graphics, TreeLayout.NodePos pos, int originX, int originY, boolean selected, boolean hover) {
        int x = originX + pos.x;
        int y = originY + pos.y;
        int frame = statusColor(pos.node);
        graphics.fill(x - 1, y - 1, x + TreeLayout.NODE + 1, y + TreeLayout.NODE + 1, selected ? 0xFFFFFFFF : frame);
        graphics.fill(x, y, x + TreeLayout.NODE, y + TreeLayout.NODE, 0xFF20202A);
        if (pos.node.target != null) {
            graphics.renderItem(pos.node.target.stack(1), x + 2, y + 2);
            drawCount(graphics, pos.node.target.count, x, y);
        }
        if (!pos.node.hasRecipe() && !pos.node.reusable) {
            graphics.fill(x + 13, y + 11, x + 19, y + 17, 0xC0000000);
            graphics.drawString(font, "?", x + 14, y + 11, 0xFFFFCC44, false);
        }
        if (hover) {
            graphics.fill(x, y + TreeLayout.NODE, x + TreeLayout.NODE, y + TreeLayout.NODE + 1, 0xFFFFFFFF);
        }
    }

    /** Amount badge in the bottom-right corner of a node, like an item stack count. */
    private void drawCount(GuiGraphics graphics, int count, int x, int y) {
        if (count <= 1) {
            return;
        }
        String text = String.valueOf(count);
        int w = font.width(text);
        int tx = x + TreeLayout.NODE - w;
        int ty = y + TreeLayout.NODE - 9;
        graphics.fill(tx - 1, ty - 1, tx + w, ty + 8, 0x90000000);
        graphics.drawString(font, text, tx, ty, 0xFFFFFFFF, true);
    }

    private int statusColor(TreeNode node) {
        NodeStatus status = TreePlanner.statusOf(node, TreeClient.context());
        return switch (status) {
            case AVAILABLE -> 0xFF4CAF50;
            case CRAFTABLE -> 0xFFFFC107;
            case RUNNING -> 0xFF2196F3;
            case MISSING -> 0xFFE53935;
            case UNRESOLVED -> 0xFF6E6E7A;
        };
    }

    private void drawBottomBar(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = height - 24;
        int x = 12;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.expand"), mouseX, mouseY);
        x += 62;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.bookmark"), mouseX, mouseY);
        x += 62;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.materials"), mouseX, mouseY);
        x += 62;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.close"), mouseX, mouseY);
        TreeNode current = TreeSelection.node();
        if (current != null && current.target != null) {
            graphics.drawString(font, Component.translatable("recipetree.screen.selected",
                    current.target.displayName()), 12, height - 36, 0xFFB0B0B0, false);
        }
    }

    private void drawBarButton(GuiGraphics graphics, int x, int y, Component label, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + 56 && mouseY >= y && mouseY < y + 16;
        graphics.fill(x, y, x + 56, y + 16, hover ? 0xFF3A3A4A : 0xFF282833);
        graphics.drawString(font, label, x + 4, y + 4, 0xFFFFFFFF, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        TreeStore store = TreeClient.get().store();
        CraftTree clickedTab = null;
        boolean closeTab = false;
        int tabX = 8;
        for (CraftTree candidate : store.trees) {
            if (mouseX >= tabX && mouseX < tabX + TAB_W && mouseY >= 6 && mouseY < 6 + TAB_H) {
                clickedTab = candidate;
                closeTab = mouseX >= tabX + TAB_W - 12;
                break;
            }
            tabX += TAB_W + 4;
        }
        if (clickedTab != null) {
            if (closeTab) {
                store.remove(clickedTab.id);
                JeiBridge.get().unbookmark(clickedTab);
                if (TreeSelection.tree() == clickedTab) {
                    TreeSelection.clear();
                }
                TreeClient.get().save();
                Minecraft.getInstance().setScreen(new TreeScreen(store.active()));
            } else {
                store.setActive(clickedTab.id);
                Minecraft.getInstance().setScreen(new TreeScreen(clickedTab));
            }
            return true;
        }

        int canvasX = 12;
        int canvasY = TAB_H + 14;
        int canvasW = width - 24 - (showMaterials ? 100 : 0);
        int canvasH = height - canvasY - 30;
        if (mouseX >= canvasX && mouseX < canvasX + canvasW && mouseY >= canvasY && mouseY < canvasY + canvasH && tree != null) {
            int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
            int originY = canvasY + 10 + panY;
            TreeLayout.NodePos pos = layout.hit((int) mouseX - originX, (int) mouseY - originY);
            if (pos != null) {
                onNodeClick(pos, button);
                return true;
            }
            if (button == 0) {
                dragging = true;
                dragStartX = (int) mouseX - panX;
                dragStartY = (int) mouseY - panY;
            }
            return true;
        }

        int y = height - 24;
        if (mouseX >= 12 && mouseX < 68 && mouseY >= y && mouseY < y + 16) {
            if (tree != null && tree.root != null) {
                TreePlanner.expand(tree.root, TreeClient.context());
                rebuild();
                TreeClient.get().save();
            }
            return true;
        }
        if (mouseX >= 74 && mouseX < 130 && mouseY >= y && mouseY < y + 16) {
            if (tree != null) {
                JeiBridge.get().bookmark(tree);
            }
            return true;
        }
        if (mouseX >= 136 && mouseX < 192 && mouseY >= y && mouseY < y + 16) {
            showMaterials = !showMaterials;
            return true;
        }
        if (mouseX >= 198 && mouseX < 254 && mouseY >= y && mouseY < y + 16) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void onNodeClick(TreeLayout.NodePos pos, int button) {
        TreeSelection.select(tree, pos.node);
        if (button == 1) {
            if (Screen.hasShiftDown() && pos.parent != null) {
                pos.parent.node.children.remove(pos.node);
            } else {
                pos.node.expanded = !pos.node.expanded;
                if (!pos.node.expanded) {
                    pos.node.children.clear();
                } else {
                    TreePlanner.expand(pos.node, TreeClient.context());
                }
            }
            rebuild();
            TreeClient.get().save();
            return;
        }
        if (button == 0 && Screen.hasShiftDown()) {
            MaterialRequester.requestFor(pos.node);
            return;
        }
        if (button == 0 && Screen.hasControlDown()) {
            MaterialRequester.requestFor(pos.node);
            CraftExecutor.enqueue(pos.node);
            return;
        }
        if (pos.node.target != null && !pos.node.hasRecipe()) {
            TreeClient.get().markReturnToTree();
            JeiBridge.get().showRecipesFor(pos.node.target.id);
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            panX = (int) mouseX - dragStartX;
            panY = (int) mouseY - dragStartY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        TreeClient.get().save();
        super.onClose();
    }

    private static String trim(String text, int maxWidth) {
        var font = Minecraft.getInstance().font;
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty() && font.width(cut + "..") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "..";
    }
}
