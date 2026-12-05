package cn.furina.recipetree.client;

import cn.furina.recipetree.core.TreeNode;

import java.util.ArrayList;
import java.util.List;

/** Lays a tree out top-down, centring every parent above its children (NEI-like). */
public final class TreeLayout {

    public static final int NODE = 20;
    public static final int GAP_X = 8;
    public static final int GAP_Y = 26;

    public static final class NodePos {
        public final TreeNode node;
        public final NodePos parent;
        public int x;
        public int y;

        NodePos(TreeNode node, NodePos parent) {
            this.node = node;
            this.parent = parent;
        }
    }

    public final List<NodePos> nodes = new ArrayList<>();
    public int width;
    public int height;
    private int cursor;

    private TreeLayout() {
    }

    public static TreeLayout of(TreeNode root) {
        TreeLayout layout = new TreeLayout();
        if (root == null) {
            return layout;
        }
        layout.place(root, null, 0);
        layout.height = depthOf(root) * (NODE + GAP_Y) + NODE;
        return layout;
    }

    private NodePos place(TreeNode node, NodePos parent, int depth) {
        NodePos pos = new NodePos(node, parent);
        pos.y = depth * (NODE + GAP_Y);
        nodes.add(pos);
        if (node.children.isEmpty()) {
            pos.x = cursor;
            cursor += NODE + GAP_X;
            width = cursor - GAP_X;
            return pos;
        }
        int firstX = -1;
        int lastX = -1;
        for (TreeNode child : node.children) {
            NodePos childPos = place(child, pos, depth + 1);
            if (firstX < 0) {
                firstX = childPos.x;
            }
            lastX = childPos.x;
        }
        pos.x = (firstX + lastX) / 2;
        return pos;
    }

    private static int depthOf(TreeNode node) {
        int depth = 0;
        for (TreeNode child : node.children) {
            depth = Math.max(depth, 1 + depthOf(child));
        }
        return depth;
    }

    public NodePos hit(int localX, int localY) {
        for (NodePos pos : nodes) {
            if (localX >= pos.x && localX < pos.x + NODE && localY >= pos.y && localY < pos.y + NODE) {
                return pos;
            }
        }
        return null;
    }
}
