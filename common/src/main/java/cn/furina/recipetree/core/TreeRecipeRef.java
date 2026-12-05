package cn.furina.recipetree.core;

/** A JEI "recipe" that stands for a whole tree, so trees can live in the bookmark overlay. */
public final class TreeRecipeRef {

    public final String treeId;

    public TreeRecipeRef(String treeId) {
        this.treeId = treeId;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof TreeRecipeRef other && other.treeId.equals(treeId);
    }

    @Override
    public int hashCode() {
        return treeId.hashCode();
    }
}
