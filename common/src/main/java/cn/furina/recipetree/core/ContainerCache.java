package cn.furina.recipetree.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers which container an ingredient hands back (bucket -> empty bucket, glass bottle ->
 * glass bottle) so the lookup does not have to be repeated for every recipe and survives a
 * restart. Purely a cache: an entry never overrides what the recipe itself reports.
 */
public final class ContainerCache {

    private static final Map<String, String> MAP = new HashMap<>();

    private ContainerCache() {
    }

    public static void load(Map<String, String> source) {
        MAP.clear();
        if (source != null) {
            MAP.putAll(source);
        }
    }

    public static Map<String, String> snapshot() {
        return new LinkedHashMap<>(MAP);
    }

    public static String get(String itemId) {
        return itemId == null ? null : MAP.get(itemId);
    }

    public static void put(String itemId, String containerId) {
        if (itemId != null && containerId != null && !itemId.isEmpty() && !containerId.isEmpty()) {
            MAP.put(itemId, containerId);
        }
    }

    public static boolean isEmpty() {
        return MAP.isEmpty();
    }
}
