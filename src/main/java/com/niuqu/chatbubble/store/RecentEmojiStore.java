package com.niuqu.chatbubble.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Recently used Fluent emoji / kaomoji, persisted at config/e33chat/recent-emojis.json. */
public final class RecentEmojiStore {
    public static final int MAX_EMOJI = 18;   // two rows at the normal 9-column emoji grid
    public static final int MAX_KAOMOJI = 10; // five rows at the normal 2-column kaomoji grid

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getGameDir()
        .resolve("config/e33chat/recent-emojis.json");
    private static final List<String> EMOJI = new ArrayList<>();
    private static final List<String> KAOMOJI = new ArrayList<>();
    private static boolean loaded;

    private RecentEmojiStore() {}

    public static List<String> emoji() {
        ensureLoaded();
        return List.copyOf(EMOJI);
    }

    public static List<String> kaomoji() {
        ensureLoaded();
        return List.copyOf(KAOMOJI);
    }

    public static void recordEmoji(String value) {
        ensureLoaded();
        record(EMOJI, value, MAX_EMOJI);
    }

    public static void recordKaomoji(String value) {
        ensureLoaded();
        record(KAOMOJI, value, MAX_KAOMOJI);
    }

    private static void record(List<String> list, String value, int max) {
        if (value == null || value.isEmpty()) return;
        list.remove(value);
        list.add(0, value);
        while (list.size() > max) list.remove(list.size() - 1);
        save();
    }

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.isRegularFile(FILE)) return;
            Data data = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), Data.class);
            if (data == null) return;
            addAll(EMOJI, data.emoji, MAX_EMOJI);
            addAll(KAOMOJI, data.kaomoji, MAX_KAOMOJI);
        } catch (Exception ignored) {
        }
    }

    private static void addAll(List<String> target, List<String> source, int max) {
        if (source == null) return;
        for (String value : source) {
            if (value == null || value.isEmpty() || target.contains(value)) continue;
            target.add(value);
            if (target.size() >= max) break;
        }
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Data data = new Data();
            data.emoji = new ArrayList<>(EMOJI);
            data.kaomoji = new ArrayList<>(KAOMOJI);
            Files.writeString(FILE, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static final class Data {
        List<String> emoji = new ArrayList<>();
        List<String> kaomoji = new ArrayList<>();
    }
}
