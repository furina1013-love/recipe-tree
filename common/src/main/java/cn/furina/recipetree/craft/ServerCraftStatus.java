package cn.furina.recipetree.craft;

/** What the server reported back about the last server-craft request. */
public final class ServerCraftStatus {

    private static int made;
    private static int requested;
    private static boolean finished;

    private ServerCraftStatus() {
    }

    public static void sent(int steps) {
        requested = steps;
        made = 0;
        finished = false;
    }

    public static void accept(int crafted, boolean done) {
        made = crafted;
        finished = done;
    }

    public static int made() {
        return made;
    }

    public static int requested() {
        return requested;
    }

    public static boolean finished() {
        return finished;
    }

    public static void reset() {
        made = 0;
        requested = 0;
        finished = false;
    }
}
