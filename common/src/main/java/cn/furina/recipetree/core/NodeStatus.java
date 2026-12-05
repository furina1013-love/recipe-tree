package cn.furina.recipetree.core;

/** Visual/planning state of a node. Computed on demand, never persisted. */
public enum NodeStatus {
    /** No recipe chosen yet. */
    UNRESOLVED,
    /** Player already owns enough of the item. */
    AVAILABLE,
    /** Ingredients can be gathered and the recipe can be crafted now. */
    CRAFTABLE,
    /** Needs another machine or missing ingredients. */
    MISSING,
    /** A machine job is queued/running for this node. */
    RUNNING
}
