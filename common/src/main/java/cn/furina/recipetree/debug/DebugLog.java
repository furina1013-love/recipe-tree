package cn.furina.recipetree.debug;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;

/** Test mode: append one line per interesting event to config/recipetree/debug.log. */
public final class DebugLog {

    private static Path file;
    private static boolean enabled;

    private DebugLog() {
    }

    public static void setup(Path configDir, boolean on) {
        enabled = on;
        file = configDir.resolve("recipetree").resolve("debug.log");
        if (enabled) {
            log("--- session start ---");
        }
    }

    /** Switches logging on or off without losing the file path (config reload). */
    public static void setEnabled(boolean on) {
        boolean was = enabled;
        enabled = on && file != null;
        if (enabled && !was) {
            log("--- session start ---");
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void log(String message) {
        if (!enabled || file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, LocalTime.now() + " " + message + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }
}
