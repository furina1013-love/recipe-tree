package cn.furina.recipetree.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads/writes the whole tree store as plain JSON. */
public final class TreeJson {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int FORMAT = 1;

    private TreeJson() {
    }

    public static void save(Path file, TreeStore store) {
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Payload payload = new Payload();
            payload.format = FORMAT;
            payload.store = store;
            Files.writeString(file, GSON.toJson(payload), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    /** Serialises any store object (used by the undo stack). */
    public static String toJson(Object value) {
        try {
            return GSON.toJson(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static <T> T fromJson(String json, Class<T> type) {
        try {
            return GSON.fromJson(json, type);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static TreeStore load(Path file) {
        if (!Files.isRegularFile(file)) {
            return new TreeStore();
        }
        try {
            Payload payload = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Payload.class);
            if (payload == null || payload.store == null) {
                return new TreeStore();
            }
            if (payload.store.trees == null) {
                payload.store.trees = new java.util.ArrayList<>();
            }
            if (payload.store.catalysts == null) {
                payload.store.catalysts = new java.util.HashSet<>();
            }
            if (payload.store.noRecipe == null) {
                payload.store.noRecipe = new java.util.HashSet<>();
            }
            if (payload.store.yields == null) {
                payload.store.yields = new java.util.HashMap<>();
            }
            return payload.store;
        } catch (IOException | JsonSyntaxException e) {
            return new TreeStore();
        }
    }

    private static final class Payload {
        int format;
        TreeStore store;
    }
}
