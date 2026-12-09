package cn.furina.recipetree.craft;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-reported counts of items that exist in nearby storage (chests, backpacks, storage
 * controllers...). Used to tell "you are missing it" apart from "it is in the chest, pulling it".
 */
public final class Availability {

    private static final Map<String, Integer> COUNTS = new ConcurrentHashMap<>();
    private static long lastRequest;
    private static long lastReply;

    private Availability() {
    }

    public static void request(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastRequest < 2000) {
            return;
        }
        lastRequest = now;
        cn.furina.recipetree.platform.Platform.get().requestAvailability(new java.util.HashSet<>(ids));
    }

    public static void accept(Map<String, Integer> counts) {
        COUNTS.clear();
        if (counts != null) {
            COUNTS.putAll(counts);
        }
        lastReply = System.currentTimeMillis();
    }

    public static int count(String itemId) {
        return itemId == null ? 0 : COUNTS.getOrDefault(itemId, 0);
    }

    /** True when the last server answer is recent enough to trust. */
    public static boolean fresh() {
        return System.currentTimeMillis() - lastReply < 5000;
    }

    public static void clear() {
        COUNTS.clear();
        lastReply = 0;
        lastRequest = 0;
    }
}
