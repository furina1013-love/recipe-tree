package cn.furina.recipetree;

import net.minecraft.resources.ResourceLocation;

/** Constants and small helpers shared by both loader ports. */
public final class RecipeTree {

    public static final String MODID = "recipetree";
    public static final String NAME = "Recipe Tree";

    private RecipeTree() {
    }

    /** {@code recipetree:path}. Uses tryParse because 1.21 removed the public constructor. */
    public static ResourceLocation id(String path) {
        ResourceLocation location = ResourceLocation.tryParse(MODID + ":" + path);
        if (location == null) {
            throw new IllegalArgumentException("Bad recipe tree id: " + path);
        }
        return location;
    }

    public static ResourceLocation parse(String value) {
        return ResourceLocation.tryParse(value);
    }
}
