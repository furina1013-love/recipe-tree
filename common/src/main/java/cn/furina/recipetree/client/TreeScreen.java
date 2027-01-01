package cn.furina.recipetree.client;

import cn.furina.recipetree.core.CraftTree;
import cn.furina.recipetree.core.NodeStatus;
import cn.furina.recipetree.core.TreePlanner;
import cn.furina.recipetree.core.TreeSettings;
import cn.furina.recipetree.core.TreeStore;
import cn.furina.recipetree.core.TreeNode;
import cn.furina.recipetree.craft.CraftExecutor;
import cn.furina.recipetree.craft.MaterialRequester;
import cn.furina.recipetree.jei.JeiBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** NEI-style tree editor: recipes, totals, batch queue and the planning switches. */
public final class TreeScreen extends Screen {

    private static final int TAB_H = 26;
    private static final int TAB_W = 112;
    private static final int BUTTON_W = 50;

    private CraftTree tree;
    private TreeLayout layout;
    private int panX;
    private int panY;
    private int dragStartX;
    private int dragStartY;
    private boolean dragging;
    private boolean showBatch;
    private boolean showQueue;
    /** Search box state: text, focus, hits and which hit we are on. */
    private final StringBuilder searchText = new StringBuilder();
    private boolean searchActive;
    private final java.util.List<TreeNode> searchHits = new java.util.ArrayList<>();
    private int searchIndex;
    private TreeLayout.NodePos hovered;
    /** Status of every node, computed once per frame in render(). */
    private java.util.Map<TreeNode, NodeStatus> statuses = java.util.Collections.emptyMap();
    private int lastMouseX;
    private int lastMouseY;
    private TreeNode pickingNode;
    private final java.util.Set<TreeNode> branch = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    public TreeScreen(@Nullable CraftTree tree) {
        super(Component.translatable("recipetree.screen.title"));
        this.tree = tree;
        if (TreeSelection.tree() != tree) {
            TreeSelection.clear();
        }
        if (tree != null && tree.root != null && TreeSelection.node() == null) {
            TreeSelection.select(tree, tree.root);
        }
        if (tree != null && tree.root != null) {
            // recompute every level from the root amount so the node counts match the totals panel
            TreePlanner.expand(tree.root, TreeClient.context());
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

    private TreeSettings settings() {
        return TreeClient.get().store().settings();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xD0101018);
        drawTabs(graphics);

        int sideWidth = 100;
        int canvasX = 12;
        int canvasY = TAB_H + 16;
        int canvasW = width - 24 - sideWidth;
        int canvasH = height - canvasY - 58;
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH, 0xFF15151C);
        graphics.fill(canvasX, canvasY, canvasX + canvasW, canvasY + 1, 0xFF3C3C4A);
        graphics.fill(canvasX, canvasY + canvasH - 1, canvasX + canvasW, canvasY + canvasH, 0xFF3C3C4A);

        int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
        int originY = canvasY + 10 + panY;

        cn.furina.recipetree.core.TreePlan plan = null;
        if (tree != null && tree.root != null) {
            plan = cn.furina.recipetree.core.TreePlan.of(tree.root, TreeClient.get().probe());
            statuses = TreePlanner.statuses(tree.root, TreeClient.contextWithStorage());
        } else {
            statuses = java.util.Collections.emptyMap();
        }

        if (tree == null || tree.root == null) {
            graphics.drawString(font, Component.translatable("recipetree.screen.empty"),
                    canvasX + 8, canvasY + canvasH / 2, 0xFF999999, false);
        } else {
            hovered = layout.hit(mouseX - originX, mouseY - originY);
            branch.clear();
            if (hovered != null) {
                collectBranch(tree.root, hovered.node, branch);
                collectChildren(hovered.node, branch);
            }
            drawEdges(graphics, originX, originY);
            for (TreeLayout.NodePos pos : layout.nodes) {
                drawNode(graphics, pos, originX, originY, pos == selectedPos(), pos == hovered);
            }
        }

        int sideY = sideTop();
        int sideH = sideHeight();
        if (!showBatch && !showQueue && settings().showProgress) {
            drawProgress(graphics, width - 100, canvasY, 88, 58);
        }
        if (showBatch) {
            drawBatchPanel(graphics, width - 100, sideY, 88, sideH);
        } else if (showQueue) {
            drawQueuePanel(graphics, width - 100, sideY, 88, sideH);
        }
        TreeMaterialsPanel.drawStrip(graphics, font, tree == null ? null : tree.root, plan,
                canvasX, canvasY + canvasH - 40, canvasW, 40, tree == null ? 0xFF4A90D9 : tree.color);

        if (plan != null && !plan.missing.isEmpty()) {
            cn.furina.recipetree.craft.Availability.request(plan.missing.keySet());
        }
        drawTopButtons(graphics, mouseX, mouseY);
        drawSwitches(graphics, mouseX, mouseY);
        drawBottomBar(graphics, mouseX, mouseY);
        drawSearchBox(graphics);

        if (hovered != null && pickingNode == null && hovered.node.target != null) {
            drawNodeInfo(graphics, hovered.node, plan);
            graphics.renderTooltip(font, hovered.node.target.stack(1), mouseX, mouseY);
            String[] hints = {"recipetree.hint.left", "recipetree.hint.shift", "recipetree.hint.ctrl",
                    "recipetree.hint.middle", "recipetree.hint.right", "recipetree.hint.shift_right"};
            int hintY = TAB_H + 22;
            for (String key : hints) {
                graphics.drawString(font, Component.translatable(key), 12, hintY, 0xFFA8A8B8, false);
                hintY += 10;
            }
        }
        if (pickingNode != null) {
            drawPicker(graphics, mouseX, mouseY);
        }
    }

    /** Small readout under the hints: what this node needs and how much of it is already covered. */
    private void drawNodeInfo(GuiGraphics graphics, TreeNode node, cn.furina.recipetree.core.TreePlan plan) {
        if (node == null || node.target == null) {
            return;
        }
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add(node.target.displayName());
        lines.add(Component.translatable("recipetree.info.need", node.target.count).getString());
        int crafts = plan == null ? 0 : plan.crafts.getOrDefault(node, 0);
        int left = plan == null ? 0 : plan.remaining.getOrDefault(node, 0);
        lines.add(Component.translatable("recipetree.info.crafts", crafts, left).getString());
        lines.add(node.hasRecipe()
                ? Component.translatable("recipetree.info.recipe", node.recipe.label).getString()
                : Component.translatable("recipetree.info.none").getString());
        int x = 12;
        int y = TAB_H + 22 + 6 * 10 + 4;
        int w = 0;
        for (String line : lines) {
            w = Math.max(w, font.width(line));
        }
        graphics.fill(x - 3, y - 3, x + w + 3, y + lines.size() * 10 + 1, 0xC0101018);
        int ly = y;
        for (String line : lines) {
            graphics.drawString(font, line, x, ly, 0xFFD0D0E0, false);
            ly += 10;
        }
    }

    /** Pending craft jobs, one row each; clicking a row cancels that job. */
    private static final int SEARCH_W = 138;
    private static final int SEARCH_H = 16;

    private int searchX() {
        return width - SEARCH_W - 8;
    }

    private int searchY() {
        return height - 24;
    }

    private void drawSearchBox(GuiGraphics graphics) {
        int x = searchX();
        int y = searchY();
        graphics.fill(x, y, x + SEARCH_W, y + SEARCH_H, searchActive ? 0xFF2A3348 : 0xFF1C2130);
        graphics.fill(x, y, x + SEARCH_W, y + 1, searchActive ? 0xFF00E5FF : 0xFF3A3A4A);
        boolean empty = searchText.length() == 0;
        String text = empty ? Component.translatable("recipetree.search.hint").getString() : searchText.toString();
        int textW = SEARCH_W - 12;
        String shown = trim(text, textW);
        graphics.drawString(font, shown, x + 4, y + 4, empty ? 0xFF808080 : 0xFFFFFFFF, false);
        if (searchActive && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cw = font.width(shown);
            graphics.fill(x + 5 + cw, y + 3, x + 6 + cw, y + 13, 0xFFFFFFFF);
        }
        if (!searchHits.isEmpty()) {
            String count = (searchIndex + 1) + "/" + searchHits.size();
            graphics.drawString(font, count, x + SEARCH_W - font.width(count) - 4, y + 4, 0xFF00E5FF, false);
        }
    }

    /** Recomputes the hit list after the search text changed. */
    private void updateSearch() {
        searchHits.clear();
        searchIndex = 0;
        String query = searchText.toString().trim().toLowerCase(java.util.Locale.ROOT);
        if (query.isEmpty() || tree == null || tree.root == null) {
            return;
        }
        collectMatches(tree.root, query, new java.util.HashSet<>());
        if (!searchHits.isEmpty()) {
            focusHit(0);
        }
    }

    private void collectMatches(TreeNode node, String query, java.util.Set<TreeNode> seen) {
        if (node == null || !seen.add(node)) {
            return;
        }
        if (node.target != null) {
            String name = node.target.displayName().toLowerCase(java.util.Locale.ROOT);
            if (name.contains(query) || node.target.id.toLowerCase(java.util.Locale.ROOT).contains(query)) {
                searchHits.add(node);
            }
        }
        for (TreeNode child : node.children) {
            collectMatches(child, query, seen);
        }
    }

    /** Selects a hit and pans the canvas so it is centred. */
    private void focusHit(int index) {
        if (searchHits.isEmpty()) {
            return;
        }
        searchIndex = ((index % searchHits.size()) + searchHits.size()) % searchHits.size();
        TreeNode node = searchHits.get(searchIndex);
        TreeSelection.select(tree, node);
        int canvasH = height - (TAB_H + 16) - 58;
        for (TreeLayout.NodePos pos : layout.nodes) {
            if (pos.node == node) {
                panX = layout.width / 2 - pos.x - TreeLayout.NODE / 2;
                panY = canvasH / 2 - pos.y - TreeLayout.NODE / 2 - 10;
                break;
            }
        }
    }

    private static final int BATCH_TOTALS_H = 60;

    /** Total materials of every ticked tree, so the player can see whether the batch can run. */
    private void drawBatchTotals(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + 1, 0xFF3C3C4A);
        graphics.drawString(font, Component.translatable("recipetree.screen.batch.total"), x + 4, y + 3, 0xFFFFFFFF, false);
        java.util.Map<String, Integer> total = new java.util.LinkedHashMap<>();
        java.util.Map<String, Integer> missing = new java.util.LinkedHashMap<>();
        TreeStore store = TreeClient.get().store();
        for (CraftTree candidate : store.trees) {
            if (!TreeClient.get().batchSelected(candidate.id) || candidate.root == null || candidate.root.target == null) {
                continue;
            }
            cn.furina.recipetree.core.TreePlan plan =
                    cn.furina.recipetree.core.TreePlan.of(candidate.root, TreeClient.get().probe());
            plan.total.forEach((id, count) -> total.merge(id, count, Integer::sum));
            plan.missing.forEach((id, count) -> missing.merge(id, count, Integer::sum));
        }
        int cx = x + 3;
        int cy = y + 15;
        int shown = 0;
        for (java.util.Map.Entry<String, Integer> entry : total.entrySet()) {
            if (cy + 16 > y + h || shown >= 12) {
                break;
            }
            ItemStack stack = cn.furina.recipetree.platform.Platform.get().stack(entry.getKey(), 1);
            if (stack.isEmpty()) {
                continue;
            }
            int lack = missing.getOrDefault(entry.getKey(), 0);
            graphics.renderItem(stack, cx, cy);
            String text = String.valueOf(entry.getValue());
            graphics.drawString(font, text, cx + 18, cy + 4, lack > 0 ? 0xFFFF8080 : 0xFF7FE07F, true);
            cy += 16;
            shown++;
        }
        if (shown == 0) {
            graphics.drawString(font, Component.translatable("recipetree.screen.batch.empty"), x + 4, y + 18, 0xFF909090, false);
        }
    }

    private void drawQueuePanel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xE0141820);
        graphics.fill(x, y, x + w, y + 1, 0xFF80E0FF);
        graphics.drawString(font, Component.translatable("recipetree.screen.queue"), x + 4, y + 4, 0xFFFFFFFF, false);
        java.util.List<CraftExecutor.Job> jobs = CraftExecutor.snapshot();
        int line = y + 16;
        int index = 0;
        for (CraftExecutor.Job job : jobs) {
            if (line + 18 > y + h - 16) {
                break;
            }
            boolean running = index == 0 && CraftExecutor.currentItem() != null;
            graphics.fill(x + 2, line, x + w - 2, line + 17, running ? 0xFF2A3A50 : 0xFF1A2030);
            ItemStack stack = cn.furina.recipetree.platform.Platform.get().stack(job.itemId(), 1);
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, x + 3, line);
            }
            String amount = "x" + job.count();
            graphics.drawString(font, amount, x + w - 6 - font.width(amount), line + 5, 0xFFB0D0FF, false);
            line += 18;
            index++;
        }
        if (jobs.isEmpty()) {
            graphics.drawString(font, Component.translatable("recipetree.progress.idle"), x + 4, y + 18, 0xFF909090, false);
        }
        graphics.drawString(font, Component.translatable("recipetree.screen.queue.hint"), x + 4, y + h - 12, 0xFF808080, false);
    }

    private void drawBatchPanel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xE0141820);
        graphics.fill(x, y, x + w, y + 1, 0xFFFFC107);
        graphics.drawString(font, Component.translatable("recipetree.screen.batch"), x + 4, y + 4, 0xFFFFFFFF, false);
        var store = TreeClient.get().store();
        int line = y + 16;
        int listBottom = y + h - 52 - BATCH_TOTALS_H;
        for (CraftTree candidate : store.trees) {
            if (line + 20 > listBottom) {
                break;
            }
            boolean selected = TreeClient.get().batchSelected(candidate.id);
            graphics.fill(x + 3, line + 2, x + 11, line + 10, selected ? 0xFF7FE07F : 0xFF404048);
            graphics.fill(x + 13, line, x + 31, line + 18, candidate.color);
            if (candidate.root != null && candidate.root.target != null) {
                graphics.renderItem(candidate.root.target.stack(1), x + 14, line + 1);
            }
            String amount = "x" + store.buildCount(candidate.id);
            graphics.drawString(font, amount, x + w - 28 - font.width(amount), line + 5, 0xFFFFFFFF, false);
            graphics.drawString(font, "-", x + w - 26, line + 4, 0xFFAAAAAA, false);
            graphics.drawString(font, "+", x + w - 10, line + 4, 0xFFAAAAAA, false);
            line += 20;
        }
        if (store.trees.isEmpty()) {
            graphics.drawString(font, Component.translatable("recipetree.screen.batch.empty"), x + 4, y + 18, 0xFF909090, false);
        }
        drawBatchTotals(graphics, x, y + h - 52 - BATCH_TOTALS_H, w, BATCH_TOTALS_H);
        int allY = y + h - 34;
        graphics.fill(x + 2, allY, x + w / 2 - 1, allY + 13, 0xFF2A2A3A);
        graphics.drawString(font, Component.translatable("recipetree.screen.batch.all"), x + 4, allY + 3, 0xFFFFFFFF, false);
        graphics.fill(x + w / 2 + 1, allY, x + w - 2, allY + 13, 0x553A1A1A);
        graphics.drawString(font, Component.translatable("recipetree.screen.batch.cancel"), x + w / 2 + 4, allY + 3, 0xFFFF9090, false);
        int startY = y + h - 18;
        graphics.fill(x + 2, startY, x + w - 2, startY + 14, 0xFF2F5FA8);
        graphics.drawString(font, Component.translatable("recipetree.screen.batch.start"), x + 4, startY + 3, 0xFFFFFFFF, false);
    }

    private void drawSwitches(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = height - 46;
        drawSwitch(graphics, 12, y, "recipetree.switch.auto", settings().autoAddSingleRecipe, mouseX, mouseY);
        drawSwitch(graphics, 120, y, "recipetree.switch.match", settings().matchEquivalentIngredients, mouseX, mouseY);
        drawSwitch(graphics, 228, y, "recipetree.switch.ignore", settings().ignoreAutoAdaptedRecipes, mouseX, mouseY);
    }

    private void drawSwitch(GuiGraphics graphics, int x, int y, String key, boolean on, int mouseX, int mouseY) {
        Component label = Component.translatable(key).append(": ")
                .append(Component.translatable(on ? "recipetree.switch.on" : "recipetree.switch.off"));
        boolean hover = mouseX >= x && mouseX < x + 100 && mouseY >= y - 2 && mouseY < y + 11;
        int color = on ? 0xFF7FE07F : 0xFF808080;
        graphics.drawString(font, label, x, y, hover ? 0xFFFFFFFF : color, false);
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

    /** Top of the right column; the progress panel only takes space when it is visible. */
    private int sideTop() {
        int canvasY = TAB_H + 16;
        return showBatch || showQueue || !settings().showProgress ? canvasY : canvasY + 60;
    }

    private int sideHeight() {
        int canvasY = TAB_H + 16;
        int canvasH = height - canvasY - 58;
        return showBatch || showQueue || !settings().showProgress ? canvasH : canvasH - 60;
    }

    private static final int TOP_BTN = 16;

    /** Two small AE2-style buttons: toggle the progress panel, cancel the queue. */
    private void drawTopButtons(GuiGraphics graphics, int mouseX, int mouseY) {
        int bx = width - 12 - TOP_BTN * 2 - 4;
        int by = 6;
        int sx = bx - TOP_BTN - 4;
        int qx = sx - TOP_BTN - 4;
        int ux = qx - TOP_BTN - 4;
        boolean hoverQueue = mouseX >= ux && mouseX < ux + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN;
        graphics.fill(ux, by, ux + TOP_BTN, by + TOP_BTN, hoverQueue ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(ux, by, ux + TOP_BTN, by + 1, showQueue ? 0xFF80E0FF : 0xFF3A3A4A);
        graphics.drawString(font, "Q", ux + 6, by + 4, 0xFFFFFFFF, false);
        boolean hoverPause = mouseX >= qx && mouseX < qx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN;
        boolean paused = CraftExecutor.paused();
        graphics.fill(qx, by, qx + TOP_BTN, by + TOP_BTN, hoverPause ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(qx, by, qx + TOP_BTN, by + 1, paused ? 0xFFFFE080 : 0xFF3A3A4A);
        graphics.drawString(font, paused ? ">" : "II", qx + 5, by + 4, 0xFFFFFFFF, false);
        boolean hoverServer = mouseX >= sx && mouseX < sx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN;
        graphics.fill(sx, by, sx + TOP_BTN, by + TOP_BTN, hoverServer ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(sx, by, sx + TOP_BTN, by + 1, 0xFF80E0FF);
        graphics.drawString(font, "S", sx + 6, by + 4, 0xFFFFFFFF, false);
        boolean hoverProgress = mouseX >= bx && mouseX < bx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN;
        graphics.fill(bx, by, bx + TOP_BTN, by + TOP_BTN, hoverProgress ? 0xFF3B4A66 : 0xFF1C2130);
        graphics.fill(bx, by, bx + TOP_BTN, by + 1, settings().showProgress ? 0xFF7FE07F : 0xFF3A3A4A);
        graphics.drawString(font, "P", bx + 6, by + 4, 0xFFFFFFFF, false);

        int cx = bx + TOP_BTN + 4;
        boolean hoverCancel = mouseX >= cx && mouseX < cx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN;
        boolean busy = CraftExecutor.pendingCount() > 0;
        graphics.fill(cx, by, cx + TOP_BTN, by + TOP_BTN, hoverCancel ? 0xFF663030 : 0xFF1C2130);
        graphics.fill(cx, by, cx + TOP_BTN, by + 1, busy ? 0xFFFF8080 : 0xFF3A3A4A);
        graphics.drawString(font, "X", cx + 6, by + 4, busy ? 0xFFFFB0B0 : 0xFF808080, false);
        if (hoverQueue) {
            graphics.renderTooltip(font, Component.translatable("recipetree.tip.queue"), ux, by + TOP_BTN + 4);
        } else if (hoverPause) {
            graphics.renderTooltip(font, Component.translatable(paused ? "recipetree.tip.resume" : "recipetree.tip.pause"), qx, by + TOP_BTN + 4);
        } else if (hoverServer) {
            graphics.renderTooltip(font, Component.translatable("recipetree.tip.server"), sx, by + TOP_BTN + 4);
        } else if (hoverProgress) {
            graphics.renderTooltip(font, Component.translatable("recipetree.tip.progress"), bx, by + TOP_BTN + 4);
        } else if (hoverCancel) {
            graphics.renderTooltip(font, Component.translatable("recipetree.tip.cancel"), cx, by + TOP_BTN + 4);
        }
    }

    /** Hands the whole plan to the server, which crafts it without opening a menu. */
    private void serverCraft() {
        if (tree == null || tree.root == null) {
            return;
        }
        if (!cn.furina.recipetree.platform.Platform.get().hasServerChannel()) {
            TreeClient.feedback("recipetree.msg.no_server");
            return;
        }
        int steps = TreeClient.get().craftOnServer(java.util.List.of(tree));
        TreeClient.feedback(steps > 0 ? "recipetree.msg.server_sent" : "recipetree.msg.nothing", steps);
    }

    private boolean clickTopButtons(double mouseX, double mouseY) {
        int bx = width - 12 - TOP_BTN * 2 - 4;
        int by = 6;
        int sx = bx - TOP_BTN - 4;
        int qx = sx - TOP_BTN - 4;
        int ux = qx - TOP_BTN - 4;
        if (mouseX >= ux && mouseX < ux + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN) {
            showQueue = !showQueue;
            if (showQueue) {
                showBatch = false;
            }
            return true;
        }
        if (mouseX >= qx && mouseX < qx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN) {
            CraftExecutor.setPaused(!CraftExecutor.paused());
            return true;
        }
        if (mouseX >= sx && mouseX < sx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN) {
            serverCraft();
            return true;
        }
        if (mouseX >= bx && mouseX < bx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN) {
            settings().showProgress = !settings().showProgress;
            TreeClient.get().save();
            return true;
        }
        int cx = bx + TOP_BTN + 4;
        if (mouseX >= cx && mouseX < cx + TOP_BTN && mouseY >= by && mouseY < by + TOP_BTN) {
            CraftExecutor.clearQueue();
            TreeClient.feedback("recipetree.msg.cancelled");
            return true;
        }
        return false;
    }

    /** Progress readout: what runs now, how many are left, how many are done. */
    private void drawProgress(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, 0xE0141820);
        graphics.fill(x, y, x + w, y + 1, 0xFF7FE07F);
        graphics.drawString(font, Component.translatable("recipetree.progress.title"), x + 4, y + 4, 0xFFFFFFFF, false);
        if (CraftExecutor.serverMode()) {
            int made = cn.furina.recipetree.craft.ServerCraftStatus.made();
            boolean done = cn.furina.recipetree.craft.ServerCraftStatus.finished();
            int line0 = y + 16;
            graphics.drawString(font, Component.translatable("recipetree.progress.server").getString(),
                    x + 4, line0, 0xFF80E0FF, false);
            line0 += 11;
            graphics.drawString(font, Component.translatable("recipetree.progress.server_made", made).getString(),
                    x + 4, line0, 0xFFB0FFB0, false);
            line0 += 11;
            graphics.drawString(font,
                    Component.translatable(done ? "recipetree.progress.server_done" : "recipetree.progress.server_running").getString(),
                    x + 4, line0, done ? 0xFF7FE07F : 0xFFFFE080, false);
            return;
        }
        String current = CraftExecutor.currentItem();
        String running = current == null
                ? Component.translatable("recipetree.progress.idle").getString()
                : new cn.furina.recipetree.core.ItemKey(current, 1).displayName();
        int line = y + 16;
        graphics.drawString(font, Component.translatable("recipetree.progress.running", trim(running, 52)).getString(),
                x + 4, line, 0xFFB0FFB0, false);
        line += 11;
        graphics.drawString(font, Component.translatable("recipetree.progress.pending", CraftExecutor.pendingCount()).getString(),
                x + 4, line, 0xFFB0D0FF, false);
        if (!CraftExecutor.manualItems().isEmpty()) {
            line += 11;
            graphics.drawString(font,
                    Component.translatable("recipetree.progress.manual", CraftExecutor.manualItems().size()).getString(),
                    x + 4, line, 0xFFFFB060, false);
        }
        line += 11;
        graphics.drawString(font, Component.translatable("recipetree.progress.done", CraftExecutor.completedCount()).getString(),
                x + 4, line, 0xFFFFE080, false);
        line += 11;
        if (CraftExecutor.deferredCount() > 0) {
            graphics.drawString(font, Component.translatable("recipetree.progress.deferred", CraftExecutor.deferredCount()).getString(),
                    x + 4, line, 0xFFFF9090, false);
        }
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
            graphics.fill(Math.min(x1, x2), y1, Math.max(x1, x2) + 1, y1 + 1, 0xFF5A5A6A);
            graphics.fill(x2, y1, x2 + 1, y2, 0xFF5A5A6A);
        }
    }

    /** True when {@code node} is on the path root -> target (ancestors included). */
    private boolean collectBranch(TreeNode node, TreeNode target, java.util.Set<TreeNode> out) {
        if (node == null) {
            return false;
        }
        if (node == target) {
            out.add(node);
            return true;
        }
        for (TreeNode child : node.children) {
            if (collectBranch(child, target, out)) {
                out.add(node);
                return true;
            }
        }
        return false;
    }

    private void collectChildren(TreeNode node, java.util.Set<TreeNode> out) {
        if (node == null) {
            return;
        }
        for (TreeNode child : node.children) {
            if (out.add(child)) {
                collectChildren(child, out);
            }
        }
    }

    private void drawNode(GuiGraphics graphics, TreeLayout.NodePos pos, int originX, int originY, boolean selected, boolean hover) {
        int x = originX + pos.x;
        int y = originY + pos.y;
        int frame = statusColor(pos.node);
        if (!searchHits.isEmpty() && searchHits.contains(pos.node)) {
            graphics.fill(x - 3, y - 3, x + TreeLayout.NODE + 3, y + TreeLayout.NODE + 3, 0xFF00E5FF);
        }
        if (!selected && branch.contains(pos.node)) {
            graphics.fill(x - 2, y - 2, x + TreeLayout.NODE + 2, y + TreeLayout.NODE + 2, 0xFFF0C040);
        }
        graphics.fill(x - 1, y - 1, x + TreeLayout.NODE + 1, y + TreeLayout.NODE + 1, selected ? 0xFFFFFFFF : frame);
        graphics.fill(x, y, x + TreeLayout.NODE, y + TreeLayout.NODE, 0xFF20202A);
        if (pos.node.target != null) {
            graphics.renderItem(pos.node.target.stack(1), x + 2, y + 2);
            drawCount(graphics, pos.node.target.count, x, y);
        }
        if (pos.node.acceptable != null && pos.node.acceptable.size() > 1) {
            graphics.fill(x + 12, y, x + 20, y + 8, 0xC0000000);
            graphics.drawString(font, "+", x + 13, y + 1, 0xFF7FE07F, false);
        }
        if (hover) {
            graphics.fill(x, y + TreeLayout.NODE, x + TreeLayout.NODE, y + TreeLayout.NODE + 1, 0xFFFFFFFF);
            drawNodeActions(graphics, pos.node, x, y);
        }
    }

    private void drawNodeActions(GuiGraphics graphics, TreeNode node, int x, int y) {
        int by = y + TreeLayout.NODE + 1;
        graphics.fill(x, by, x + 16, by + 9, 0xFF2A3348);
        graphics.drawString(font, Component.translatable("recipetree.node.take"), x + 1, by, 0xFFB0D0FF, false);
        graphics.fill(x + 18, by, x + 34, by + 9, 0xFF2A3348);
        graphics.drawString(font, Component.translatable("recipetree.node.craft"), x + 19, by, 0xFFB0FFB0, false);
        graphics.fill(x + 36, by, x + 52, by + 9, 0xFF2A3348);
        graphics.drawString(font, Component.translatable("recipetree.node.fill"), x + 37, by, 0xFF80E0FF, false);
        if (node.acceptable != null && node.acceptable.size() > 1) {
            graphics.fill(x + 54, by, x + 70, by + 9, 0xFF2A3348);
            graphics.drawString(font, Component.translatable("recipetree.node.swap"), x + 55, by, 0xFFFFE080, false);
        }
    }

    private boolean tryNodeActions(TreeLayout.NodePos pos, double mouseX, double mouseY) {
        int canvasX = 12;
        int canvasY = TAB_H + 16;
        int canvasW = width - 24 - 100;
        int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
        int originY = canvasY + 10 + panY;
        int x = originX + pos.x;
        int by = originY + pos.y + TreeLayout.NODE + 1;
        if (mouseY < by || mouseY >= by + 9) {
            return false;
        }
        if (mouseX >= x && mouseX < x + 16) {
            MaterialRequester.requestFor(pos.node);
            TreeClient.feedback("recipetree.msg.take", displayOf(pos.node));
            return true;
        }
        if (mouseX >= x + 18 && mouseX < x + 34) {
            int serverSteps = TreeClient.get().craftNodeOnServer(pos.node, 0);
            if (serverSteps > 0) {
                TreeClient.feedback("recipetree.msg.server_sent", serverSteps);
                return true;
            }
            MaterialRequester.requestFor(pos.node);
            CraftExecutor.enqueue(pos.node);
            TreeClient.feedback("recipetree.msg.queued", displayOf(pos.node));
            return true;
        }
        if (mouseX >= x + 36 && mouseX < x + 52) {
            fillOnce(pos.node);
            return true;
        }
        if (pos.node.acceptable != null && pos.node.acceptable.size() > 1 && mouseX >= x + 54 && mouseX < x + 70) {
            pickingNode = pos.node;
            return true;
        }
        return false;
    }

    /** Queues exactly one craft of this node and returns to the game, like a single recipe-book fill. */
    private void fillOnce(TreeNode node) {
        if (node == null || node.target == null || node.recipe == null) {
            TreeClient.feedback("recipetree.msg.nothing");
            return;
        }
        if (cn.furina.recipetree.platform.Platform.get().hasServerChannel()) {
            int serverSteps = TreeClient.get().craftNodeOnServer(node, 1);
            if (serverSteps > 0) {
                TreeClient.feedback("recipetree.msg.server_sent", serverSteps);
                onClose();
                return;
            }
        }
        if (!cn.furina.recipetree.jei.JeiBridge.get().hasTransfer(node.recipe)) {
            TreeClient.feedback("recipetree.msg.no_transfer", displayOf(node));
            return;
        }
        MaterialRequester.requestFor(node.recipe);
        CraftExecutor.enqueue(node.target.id, Math.max(1, node.recipe.outputCount), node.recipe, node.targets());
        TreeClient.feedback("recipetree.msg.fill_once", displayOf(node));
        onClose();
    }

    private void drawCount(GuiGraphics graphics, int count, int x, int y) {
        if (count <= 1) {
            return;
        }
        String text = String.valueOf(count);
        int w = font.width(text);
        int tx = x + TreeLayout.NODE + 1;
        int ty = y + TreeLayout.NODE - 8;
        graphics.fill(tx - 1, ty - 1, tx + w + 1, ty + 9, 0xB0000000);
        graphics.drawString(font, text, tx, ty, 0xFFFFFFFF, false);
    }

    private int statusColor(TreeNode node) {
        NodeStatus status = statuses.get(node);
        if (status == null) {
            status = TreePlanner.statusOf(node, TreeClient.context());
        }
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
        x += BUTTON_W + 4;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.batch"), mouseX, mouseY);
        x += BUTTON_W + 4;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.craft"), mouseX, mouseY);
        x += BUTTON_W + 4;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.stop"), mouseX, mouseY);
        x += BUTTON_W + 4;
        drawBarButton(graphics, x, y, Component.translatable("recipetree.screen.close"), mouseX, mouseY);
        TreeNode current = TreeSelection.node();
        if (current != null && current.target != null) {
            graphics.drawString(font, Component.translatable("recipetree.screen.selected",
                    current.target.displayName()), 12, height - 36, 0xFFB0B0B0, false);
        }
    }

    private void drawBarButton(GuiGraphics graphics, int x, int y, Component label, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + BUTTON_W && mouseY >= y && mouseY < y + 16;
        graphics.fill(x, y, x + BUTTON_W, y + 16, hover ? 0xFF3A3A4A : 0xFF282833);
        graphics.drawString(font, label, x + 4, y + 4, 0xFFFFFFFF, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pickingNode != null) {
            return pickerClick(mouseX, mouseY);
        }
        if (button == 0 && clickTopButtons(mouseX, mouseY)) {
            return true;
        }
        if (button == 0 && mouseX >= searchX() && mouseX < searchX() + SEARCH_W
                && mouseY >= searchY() && mouseY < searchY() + SEARCH_H) {
            searchActive = true;
            return true;
        }
        if (searchActive) {
            searchActive = false;
        }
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

        int sideWidth = 100;
        int canvasX = 12;
        int canvasY = TAB_H + 16;
        int canvasW = width - 24 - sideWidth;
        int canvasH = height - canvasY - 58;
        if (mouseX >= canvasX && mouseX < canvasX + canvasW && mouseY >= canvasY && mouseY < canvasY + canvasH && tree != null) {
            int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
            int originY = canvasY + 10 + panY;
            TreeLayout.NodePos pos = layout.hit((int) mouseX - originX, (int) mouseY - originY);
            if (pos != null) {
                if (button == 0 && tryNodeActions(pos, mouseX, mouseY)) {
                    return true;
                }
                if (button == 1 && Screen.hasShiftDown()) {
                    clearRecipe(pos.node);
                    return true;
                }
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

        int switchY = height - 46;
        if (mouseY >= switchY - 2 && mouseY < switchY + 11) {
            TreeSettings settings = settings();
            if (mouseX >= 12 && mouseX < 112) {
                settings.autoAddSingleRecipe = !settings.autoAddSingleRecipe;
                TreeClient.get().save();
                return true;
            }
            if (mouseX >= 120 && mouseX < 220) {
                settings.matchEquivalentIngredients = !settings.matchEquivalentIngredients;
                TreeClient.get().save();
                return true;
            }
            if (mouseX >= 228 && mouseX < 328) {
                settings.ignoreAutoAdaptedRecipes = !settings.ignoreAutoAdaptedRecipes;
                TreeClient.get().save();
                return true;
            }
        }

        int y = height - 24;
        if (mouseY >= y && mouseY < y + 16) {
            if (mouseX >= 12 && mouseX < 12 + BUTTON_W) {
                if (tree != null && tree.root != null) {
                    TreePlanner.expand(tree.root, TreeClient.context());
                    rebuild();
                    TreeClient.get().save();
                }
                return true;
            }
            if (mouseX >= 66 && mouseX < 66 + BUTTON_W) {
                showBatch = !showBatch;
                if (showBatch) {
                    showQueue = false;
                }
                return true;
            }
            if (mouseX >= 120 && mouseX < 120 + BUTTON_W) {
                craftCurrentTree();
                return true;
            }
            if (mouseX >= 174 && mouseX < 174 + BUTTON_W) {
                CraftExecutor.clearQueue();
                TreeClient.feedback("recipetree.msg.cancelled");
                return true;
            }
            if (mouseX >= 228 && mouseX < 228 + BUTTON_W) {
                onClose();
                return true;
            }
        }

        int sideY = sideTop();
        int sideH = sideHeight();
        if (showQueue && mouseX >= width - 100 && mouseX < width - 12 && mouseY >= sideY && mouseY < sideY + sideH) {
            int line = sideY + 16;
            int count = CraftExecutor.snapshot().size();
            for (int i = 0; i < count; i++) {
                if (line + 18 > sideY + sideH - 16) {
                    break;
                }
                if (mouseY >= line && mouseY < line + 18) {
                    CraftExecutor.removeJob(i);
                    return true;
                }
                line += 18;
            }
            return true;
        }
        if (showBatch && mouseX >= width - 100 && mouseX < width - 12 && mouseY >= sideY && mouseY < sideY + sideH) {
            int px = width - 100;
            int line = sideY + 16;
            for (CraftTree candidate : store.trees) {
                if (line + 20 > sideY + sideH - 52 - BATCH_TOTALS_H) {
                    break;
                }
                if (mouseY >= line && mouseY < line + 20) {
                    if (mouseX >= px + 58 && mouseX < px + 70) {
                        changeBatchAmount(candidate, -1);
                    } else if (mouseX >= px + 74) {
                        changeBatchAmount(candidate, 1);
                    } else {
                        TreeClient.get().toggleBatch(candidate.id);
                    }
                    return true;
                }
                line += 20;
            }
            int allY = sideY + sideH - 34;
            if (mouseY >= allY && mouseY < allY + 13) {
                if (mouseX < px + 44) {
                    TreeClient.get().toggleAllBatch();
                } else {
                    CraftExecutor.clearQueue();
                    TreeClient.feedback("recipetree.msg.cancelled");
                }
                return true;
            }
            int startY = sideY + sideH - 18;
            if (mouseY >= startY && mouseY < startY + 14) {
                startBatch();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Inventory plus what the server last reported in nearby containers / ME storage. */
    private static int haveOf(String itemId) {
        int own = TreeClient.get().probe().count(itemId);
        int nearby = cn.furina.recipetree.craft.Availability.fresh()
                ? cn.furina.recipetree.craft.Availability.count(itemId) : 0;
        return Math.max(own, nearby);
    }

    /** Reduces the root amount when the produced items would not fit in the inventory. */
    private void fitInventory(TreeNode root) {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null || root == null || root.target == null) {
            return;
        }
        int free = 0;
        for (net.minecraft.world.item.ItemStack stack : player.getInventory().items) {
            if (stack.isEmpty()) {
                free += 64;
            } else if (stack.getCount() < stack.getMaxStackSize()) {
                free += stack.getMaxStackSize() - stack.getCount();
            }
        }
        if (free <= 0) {
            return;
        }
        cn.furina.recipetree.core.TreePlan plan =
                cn.furina.recipetree.core.TreePlan.of(root, TreeClient.get().probe());
        int produced = 0;
        for (TreeNode node : plan.order) {
            int crafts = plan.crafts.getOrDefault(node, 0);
            if (crafts > 0 && node.recipe != null) {
                produced += crafts * Math.max(1, node.recipe.outputCount);
            }
        }
        if (produced <= free) {
            return;
        }
        int scaled = Math.max(1, (int) Math.floor(root.target.count * (double) free / produced));
        if (scaled < root.target.count) {
            root.target.count = scaled;
            TreeClient.feedback("recipetree.msg.fitted", scaled);
        }
    }

    private static String missingText(java.util.Map<String, Integer> items) {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (java.util.Map.Entry<String, Integer> entry : items.entrySet()) {
            if (shown++ > 0) {
                sb.append("、");
            }
            sb.append(new cn.furina.recipetree.core.ItemKey(entry.getKey(), 1).displayName())
                    .append("×").append(entry.getValue());
            if (shown >= 4) {
                sb.append("…");
                break;
            }
        }
        return sb.toString();
    }

    private static String displayOf(TreeNode node) {
        return node.target == null ? "?" : node.target.displayName();
    }

    private boolean overPlus(TreeLayout.NodePos pos) {
        int canvasX = 12;
        int canvasY = TAB_H + 16;
        int sideWidth = 100;
        int canvasW = width - 24 - sideWidth;
        int originX = canvasX + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
        int originY = canvasY + 10 + panY;
        int px = originX + pos.x;
        int py = originY + pos.y;
        return lastMouseX >= px + 12 && lastMouseX < px + 20 && lastMouseY >= py && lastMouseY < py + 8;
    }

    private static final int PICK_COLS = 7;

    private void drawPicker(GuiGraphics graphics, int mouseX, int mouseY) {
        if (pickingNode == null || pickingNode.acceptable == null || pickingNode.acceptable.isEmpty()) {
            return;
        }
        graphics.fill(0, 0, width, height, 0x88000000);
        java.util.List<String> ids = pickingNode.acceptable;
        int rows = (ids.size() + PICK_COLS - 1) / PICK_COLS;
        int w = PICK_COLS * 20 + 8;
        int h = rows * 20 + 24;
        int x = width / 2 - w / 2;
        int y = height / 2 - h / 2;
        graphics.fill(x, y, x + w, y + h, 0xF0101018);
        graphics.fill(x, y, x + w, y + 1, 0xFF4A90D9);
        graphics.drawString(font, Component.translatable("recipetree.picker.title"), x + 4, y + 4, 0xFFFFFFFF, false);
        for (int i = 0; i < ids.size(); i++) {
            int cx = x + 4 + (i % PICK_COLS) * 20;
            int cy = y + 16 + (i / PICK_COLS) * 20;
            String id = ids.get(i);
            var stack = new cn.furina.recipetree.core.ItemKey(id, 1).stack(1);
            boolean selected = pickingNode.target != null && id.equals(pickingNode.target.id);
            boolean hover = mouseX >= cx && mouseX < cx + 18 && mouseY >= cy && mouseY < cy + 18;
            graphics.fill(cx, cy, cx + 18, cy + 18, selected ? 0xFF7FE07F : (hover ? 0xFF3B4A66 : 0xFF202634));
            if (!stack.isEmpty()) {
                graphics.renderItem(stack, cx + 1, cy + 1);
            }
        }
        int cy = y + h - 12;
        graphics.drawString(font, Component.translatable("recipetree.picker.hint"), x + 4, cy, 0xFF909090, false);
    }

    private boolean pickerClick(double mouseX, double mouseY) {
        if (pickingNode == null || pickingNode.acceptable == null || pickingNode.acceptable.isEmpty()) {
            return false;
        }
        java.util.List<String> ids = pickingNode.acceptable;
        int rows = (ids.size() + PICK_COLS - 1) / PICK_COLS;
        int w = PICK_COLS * 20 + 8;
        int h = rows * 20 + 24;
        int x = width / 2 - w / 2;
        int y = height / 2 - h / 2;
        if (mouseX < x || mouseX >= x + w || mouseY < y || mouseY >= y + h) {
            pickingNode = null;
            return true;
        }
        for (int i = 0; i < ids.size(); i++) {
            int cx = x + 4 + (i % PICK_COLS) * 20;
            int cy = y + 16 + (i / PICK_COLS) * 20;
            if (mouseX >= cx && mouseX < cx + 18 && mouseY >= cy && mouseY < cy + 18) {
                applyPicked(pickingNode, ids.get(i));
                pickingNode = null;
                return true;
            }
        }
        return true;
    }

    /** Remembers "for this parent, slot N uses this item" so the choice survives new trees. */
    private void recordChoice(TreeNode node, String itemId) {
        if (tree == null || tree.root == null || node == null) {
            return;
        }
        TreeNode parent = findParent(tree.root, node);
        if (parent == null || parent.recipe == null || parent.target == null) {
            return;
        }
        for (int i = 0; i < parent.recipe.inputs.size(); i++) {
            var slot = parent.recipe.inputs.get(i);
            for (var option : slot.options) {
                if (itemId.equals(option.id)) {
                    TreeClient.get().store().setIngredientChoice(parent.target.id, i, itemId);
                    TreeClient.get().save();
                    return;
                }
            }
        }
    }

    private TreeNode findParent(TreeNode from, TreeNode target) {
        if (from == null) {
            return null;
        }
        for (TreeNode child : from.children) {
            if (child == target) {
                return from;
            }
            TreeNode deeper = findParent(child, target);
            if (deeper != null) {
                return deeper;
            }
        }
        return null;
    }

    private void applyPicked(TreeNode node, String id) {
        recordChoice(node, id);
        node.recipeCleared = false;
        if (node.target != null) {
            TreeClient.get().store().unblockRecipe(node.target.id);
        }
        node.target = new cn.furina.recipetree.core.ItemKey(id, Math.max(1, node.target.count));
        node.recipe = null;
        node.children.clear();
        TreePlanner.resolveSingle(node, TreeClient.context());
        TreePlanner.expand(node, TreeClient.context());
        rebuild();
        TreeClient.get().save();
        TreeClient.feedback("recipetree.msg.switched", node.target.displayName());
    }

    /** Drops the recipe of a node so the tree stops asking for its ingredients. */
    private void clearRecipe(TreeNode node) {
        if (node == null || !node.hasRecipe()) {
            return;
        }
        node.recipe = null;
        node.children.clear();
        node.expanded = false;
        node.recipeCleared = true;
        if (node.target != null) {
            TreeClient.get().store().setDefaultRecipe(node.target.id, null);
            TreeClient.get().store().blockRecipe(node.target.id);
        }
        TreePlanner.expand(tree.root, TreeClient.context());
        rebuild();
        TreeClient.get().save();
        TreeClient.feedback("recipetree.msg.recipe_cleared", displayOf(node));
    }

    private void onNodeClick(TreeLayout.NodePos pos, int button) {
        TreeSelection.select(tree, pos.node);
        if (button == 0 && pos.node.acceptable != null && pos.node.acceptable.size() > 1 && overPlus(pos)) {
            pickingNode = pos.node;
            return;
        }
        if (button == 2) {
            int serverSteps = TreeClient.get().craftNodeOnServer(pos.node, 0);
            if (serverSteps > 0) {
                TreeClient.feedback("recipetree.msg.server_sent", serverSteps);
                return;
            }
            CraftExecutor.enqueue(pos.node);
            showBatch = true;
            return;
        }
        if (button == 1) {
            TreeClient.get().pushUndo();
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
            TreeClient.feedback("recipetree.msg.take", displayOf(pos.node));
            return;
        }
        if (button == 0 && Screen.hasControlDown()) {
            int serverSteps = TreeClient.get().craftNodeOnServer(pos.node, 0);
            if (serverSteps > 0) {
                TreeClient.feedback("recipetree.msg.server_sent", serverSteps);
                return;
            }
            MaterialRequester.requestFor(pos.node);
            CraftExecutor.enqueue(pos.node);
            TreeClient.feedback("recipetree.msg.queued", displayOf(pos.node));
            return;
        }
        if (pos.node.target != null) {
            TreeClient.get().markReturnToTree();
            JeiBridge.get().showRecipesFor(pos.node.target.id);
        }
    }

    /** Queues only the tree that is currently open (the batch panel handles several trees). */
    private void craftCurrentTree() {
        if (tree == null || tree.root == null || tree.root.target == null) {
            TreeClient.feedback("recipetree.msg.nothing");
            onClose();
            return;
        }
        if (cn.furina.recipetree.platform.Platform.get().hasServerChannel()) {
            int serverSteps = TreeClient.get().craftOnServer(java.util.List.of(tree));
            if (serverSteps > 0) {
                TreeClient.feedback("recipetree.msg.server_sent", serverSteps);
                onClose();
                return;
            }
        }
        int before = CraftExecutor.pendingCount();
        if (TreeClient.get().probe().hasAny(tree.root.targets(), tree.root.target.count)) {
            TreeClient.feedback("recipetree.msg.already_have", tree.root.target.displayName());
        }
        fitInventory(tree.root);
        TreePlanner.expand(tree.root, TreeClient.context());
        java.util.Map<String, Integer> needed = new java.util.LinkedHashMap<>();
        queueMissing(tree.root, new java.util.HashSet<>(), needed);
        java.util.Map<String, Integer> missing = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<String, Integer> entry : needed.entrySet()) {
            int lack = entry.getValue() - haveOf(entry.getKey());
            if (lack > 0) {
                missing.put(entry.getKey(), lack);
            }
        }
        if (!missing.isEmpty()) {
            missing.forEach((id, count) -> MaterialRequester.request(id, count));
            TreeClient.get().scheduleMissingCheck(missing);
        }
        cn.furina.recipetree.core.TreePlan plan =
                cn.furina.recipetree.core.TreePlan.of(tree.root, TreeClient.get().probe());
        plan.dump(tree.title());
        if (!plan.blockers.isEmpty()) {
            TreeClient.feedback("recipetree.msg.machine_needed", plan.blockers.size());
        }
        TreeClient.get().save();
        TreeClient.feedback(CraftExecutor.pendingCount() > before ? "recipetree.msg.queued_tree" : "recipetree.msg.nothing",
                tree.title());
        onClose();
    }

    /** Batch amount change shared by the buttons and the wheel. */
    private void changeBatchAmount(CraftTree candidate, int delta) {
        TreeStore store = TreeClient.get().store();
        int next = Math.max(1, Math.min(9999, store.buildCount(candidate.id) + delta));
        store.setBuildCount(candidate.id, next);
        if (candidate.root != null && candidate.root.target != null) {
            candidate.root.target.count = next;
            TreePlanner.expand(candidate.root, TreeClient.context());
        }
        if (tree != null && tree.id.equals(candidate.id)) {
            rebuild();
        }
        TreeClient.get().save();
    }

    private void startBatch() {
        TreeStore store = TreeClient.get().store();
        cn.furina.recipetree.debug.DebugLog.log("startBatch trees=" + store.trees.size());
        if (cn.furina.recipetree.platform.Platform.get().hasServerChannel()) {
            java.util.List<CraftTree> picked = new java.util.ArrayList<>();
            for (CraftTree candidate : store.trees) {
                if (!TreeClient.get().batchSelected(candidate.id) || candidate.root == null
                        || candidate.root.target == null) {
                    continue;
                }
                candidate.root.target.count = store.buildCount(candidate.id);
                picked.add(candidate);
            }
            int serverSteps = TreeClient.get().craftOnServer(picked);
            if (serverSteps > 0) {
                TreeClient.get().save();
                TreeClient.feedback("recipetree.msg.started", picked.size());
                TreeClient.get().consumeReturnToTree();
                onClose();
                return;
            }
        }
        int selected = 0;
        java.util.Map<String, Integer> needed = new java.util.LinkedHashMap<>();
        for (CraftTree candidate : store.trees) {
            if (!TreeClient.get().batchSelected(candidate.id) || candidate.root == null || candidate.root.target == null) {
                continue;
            }
            selected++;
            candidate.root.target.count = store.buildCount(candidate.id);
            TreePlanner.expand(candidate.root, TreeClient.context());
            queueMissing(candidate.root, new java.util.HashSet<>(), needed);
        }
        // one aggregated extraction request per item, instead of one per tree/node
        java.util.Map<String, Integer> missingItems = new java.util.LinkedHashMap<>();
        int stillMissing = 0;
        for (java.util.Map.Entry<String, Integer> entry : needed.entrySet()) {
            int missing = entry.getValue() - haveOf(entry.getKey());
            if (missing > 0) {
                missingItems.put(entry.getKey(), missing);
                stillMissing++;
            }
        }
        if (!missingItems.isEmpty()) {
            missingItems.forEach((id, count) -> cn.furina.recipetree.craft.MaterialRequester.request(id, count));
            TreeClient.get().scheduleMissingCheck(missingItems);
        }
        if (stillMissing > 0) {
            TreeClient.feedback("recipetree.msg.needed", stillMissing);
        }
        TreeClient.get().save();
        TreeClient.feedback("recipetree.msg.started", selected);
        TreeClient.get().consumeReturnToTree();
        onClose();
    }

    /** Builds the leftover-aware plan and queues every craft in dependency order. */
    private void queueMissing(TreeNode root, java.util.Set<TreeNode> unused, java.util.Map<String, Integer> needed) {
        if (root == null || root.target == null) {
            return;
        }
        cn.furina.recipetree.core.TreePlan plan = cn.furina.recipetree.core.TreePlan.of(root, TreeClient.get().probe());
        for (java.util.Map.Entry<String, Integer> entry : plan.total.entrySet()) {
            needed.merge(entry.getKey(), entry.getValue(), Integer::sum);
        }
        for (TreeNode node : plan.order) {
            int crafts = plan.crafts.getOrDefault(node, 0);
            if (crafts <= 0 || node.reusable || node.recipe == null) {
                continue;
            }
            if (!cn.furina.recipetree.jei.JeiBridge.get().hasTransfer(node.recipe)) {
                continue;
            }
            int output = Math.max(1, node.recipe.outputCount);
            CraftExecutor.enqueue(node.target.id, crafts * output, node.recipe, node.targets());
        }
    }

    /**
     * Batch panel: wheel = +-1, Shift = +-16, Ctrl = x2 / div2.
     *
     * <p>1.20.1 calls {@code mouseScrolled(x, y, delta)} while 1.21 calls
     * {@code mouseScrolled(x, y, scrollX, scrollY)}, so both are declared without
     * {@code @Override}: whichever matches the running version is the real override and the
     * other one is simply never called.
     */
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return scrollBatch(mouseX, mouseY, delta);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return scrollBatch(mouseX, mouseY, scrollY != 0 ? scrollY : scrollX);
    }

    /** Wheel over a node changes how many of it the tree should make. */
    private boolean adjustHoveredAmount(double mouseX, double mouseY, double delta) {
        if (tree == null || tree.root == null) {
            return false;
        }
        int canvasY = TAB_H + 16;
        int canvasW = width - 24 - 100;
        int originX = 12 + canvasW / 2 - Math.max(layout.width, 1) / 2 + panX;
        int originY = canvasY + 10 + panY;
        TreeLayout.NodePos pos = layout.hit((int) mouseX - originX, (int) mouseY - originY);
        if (pos == null || pos.node.target == null) {
            return false;
        }
        if (pos.node != tree.root) {
            // child amounts are derived from the parent on every expand, so only the root keeps
            return false;
        }
        int step = Screen.hasShiftDown() ? 16 : 1;
        int next = Math.max(1, Math.min(9999, pos.node.target.count + (delta > 0 ? step : -step)));
        pos.node.target.count = next;
        if (pos.node == tree.root) {
            TreeClient.get().store().setBuildCount(tree.id, next);
        }
        TreePlanner.expand(tree.root, TreeClient.context());
        rebuild();
        TreeClient.get().save();
        TreeClient.feedback("recipetree.msg.amount", pos.node.target.displayName(), next);
        return true;
    }

    private boolean scrollBatch(double mouseX, double mouseY, double delta) {
        if (delta == 0) {
            return false;
        }
        if (!showBatch || mouseX < width - 100 || mouseX >= width - 12) {
            return adjustHoveredAmount(mouseX, mouseY, delta);
        }
        int canvasY = TAB_H + 16;
        int canvasH = height - canvasY - 58;
        int line = canvasY + 16;
        for (CraftTree candidate : TreeClient.get().store().trees) {
            if (line + 20 > canvasY + canvasH - 52) {
                break;
            }
            if (mouseY >= line && mouseY < line + 20) {
                int current = TreeClient.get().store().buildCount(candidate.id);
                int next;
                if (Screen.hasControlDown()) {
                    next = delta > 0 ? current * 2 : Math.max(1, current / 2);
                } else if (Screen.hasShiftDown()) {
                    next = current + (delta > 0 ? 16 : -16);
                } else {
                    next = current + (delta > 0 ? 1 : -1);
                }
                int clamped = Math.max(1, Math.min(9999, next));
                TreeClient.get().store().setBuildCount(candidate.id, clamped);
                if (candidate.root != null && candidate.root.target != null) {
                    candidate.root.target.count = clamped;
                    TreePlanner.expand(candidate.root, TreeClient.context());
                }
                if (tree != null && tree.id.equals(candidate.id)) {
                    rebuild();
                }
                TreeClient.get().save();
                return true;
            }
            line += 20;
        }
        return false;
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
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchActive && codePoint >= 32) {
            searchText.append(codePoint);
            updateSearch();
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchActive && (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE)) {
            searchActive = false;
            return true;
        }
        if (searchActive && (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)) {
            focusHit(searchIndex + 1);
            return true;
        }
        if (searchActive && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
            if (searchText.length() > 0) {
                searchText.deleteCharAt(searchText.length() - 1);
                updateSearch();
            }
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_Z && Screen.hasControlDown()) {
            if (TreeClient.get().undo()) {
                tree = TreeClient.get().activeTree();
                rebuild();
                TreeClient.feedback("recipetree.msg.undone");
            } else {
                TreeClient.feedback("recipetree.msg.no_undo");
            }
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_Y && Screen.hasControlDown()) {
            if (TreeClient.get().redo()) {
                tree = TreeClient.get().activeTree();
                rebuild();
                TreeClient.feedback("recipetree.msg.redone");
            } else {
                TreeClient.feedback("recipetree.msg.no_redo");
            }
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_A && Screen.hasControlDown()) {
            TreeClient.get().requestAe2(tree);
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_E && Screen.hasControlDown()) {
            if (tree == null || TreeClient.get().exportTree(tree) == null) {
                TreeClient.feedback("recipetree.msg.nothing");
            } else {
                TreeClient.feedback("recipetree.msg.exported", tree.title());
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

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
