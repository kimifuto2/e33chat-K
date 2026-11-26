package com.niuqu.chatbubble.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.niuqu.chatbubble.store.ChatMessageStore.ChatMessage;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 客户端「常显」消息：全局最多 3 条，跨会话共享，落盘到 config/e33chat/pinned-messages.json。
 *
 * <p>存的是消息快照（会话 / 发送者 / 正文 / 时间 / 内容 hash），而不是全量列表下标：
 * 列表会随历史合并、裁剪、重载变化，下标不是稳定身份。同一会话中再次点「常显」会取消；
 * 满 3 条时替换最早的一条。</p>
 */
public final class PinnedMessageStore {
    public static final int MAX = 3;
    public static final String PUBLIC_CONVERSATION = "public";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Pinned> PINS = new ArrayList<>();
    private static boolean loaded;

    private PinnedMessageStore() {}

    /** 一条常显消息的服务端无关快照。 */
    public record Pinned(String conversation, String sender, String body, long time, String hash) {
        public String identity() {
            return conversation + '\u0001' + time + '\u0001' + (hash == null ? "" : hash)
                + '\u0001' + (sender == null ? "" : sender) + '\u0001' + (body == null ? "" : body);
        }
    }

    public static synchronized List<Pinned> all() {
        ensureLoaded();
        return List.copyOf(PINS);
    }

    public static synchronized List<Pinned> forConversation(String conversation) {
        ensureLoaded();
        String key = conversation(conversation);
        List<Pinned> out = new ArrayList<>();
        for (Pinned p : PINS) {
            if (key.equals(p.conversation())) out.add(p);
        }
        return out;
    }

    public static synchronized boolean hasFor(String conversation) {
        return !forConversation(conversation).isEmpty();
    }

    public static synchronized boolean isPinned(ChatMessage msg, String conversation) {
        if (msg == null) return false;
        ensureLoaded();
        String id = fromMessage(msg, conversation).identity();
        for (Pinned p : PINS) {
            if (p.identity().equals(id)) return true;
        }
        return false;
    }

    /** 切换常显；返回切换后是否处于常显状态。满 3 条时移除最早一条。 */
    public static synchronized boolean toggle(ChatMessage msg, String conversation) {
        if (msg == null) return false;
        ensureLoaded();
        Pinned target = fromMessage(msg, conversation);
        for (int i = 0; i < PINS.size(); i++) {
            if (PINS.get(i).identity().equals(target.identity())) {
                PINS.remove(i);
                save();
                return false;
            }
        }
        while (PINS.size() >= MAX) PINS.remove(0);
        PINS.add(target);
        save();
        return true;
    }

    public static synchronized boolean remove(Pinned pin) {
        ensureLoaded();
        if (pin == null) return false;
        boolean removed = PINS.removeIf(p -> p.identity().equals(pin.identity()));
        if (removed) save();
        return removed;
    }

    public static synchronized void clear() {
        ensureLoaded();
        if (PINS.isEmpty()) return;
        PINS.clear();
        save();
    }

    /** 传入当前私聊/群聊的 whisperPartner；null/空 = 公屏。 */
    public static String conversation(String whisperPartner) {
        return whisperPartner == null || whisperPartner.isBlank() ? PUBLIC_CONVERSATION : whisperPartner;
    }

    private static Pinned fromMessage(ChatMessage msg, String conversation) {
        String sender = msg.rawPlayerName();
        if (sender == null || sender.isBlank()) sender = msg.senderName() != null ? msg.senderName().getString() : "";
        String body = ChatMessageStore.singleLine(msg.content() != null ? msg.content().getString() : "");
        if (body.length() > 3000) body = body.substring(0, 3000);
        return new Pinned(conversation(conversation), sender == null ? "" : sender, body, msg.time(), msg.messageHash());
    }

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path path = path();
        if (!Files.isRegularFile(path)) return;
        try {
            Data data = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Data.class);
            if (data == null || data.entries == null) return;
            for (Entry e : data.entries) {
                if (e == null || e.body == null) continue;
                PINS.add(new Pinned(e.conversation == null ? PUBLIC_CONVERSATION : e.conversation,
                    e.sender == null ? "" : e.sender, e.body, e.time, e.hash));
                if (PINS.size() >= MAX) break;
            }
        } catch (IOException | RuntimeException ignored) {
            // 损坏/旧文件 → 空列表；下次常显会覆盖保存。
        }
    }

    private static void save() {
        Path path = path();
        try {
            Files.createDirectories(path.getParent());
            Data data = new Data();
            data.entries = new ArrayList<>();
            for (Pinned p : PINS) {
                Entry e = new Entry();
                e.conversation = p.conversation();
                e.sender = p.sender();
                e.body = p.body();
                e.time = p.time();
                e.hash = p.hash();
                data.entries.add(e);
            }
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // 落盘失败不影响当前会话；下次切换会再尝试。
        }
    }

    private static Path path() {
        return FabricLoader.getInstance().getGameDir()
            .resolve("config").resolve("e33chat").resolve("pinned-messages.json");
    }

    private static final class Data {
        List<Entry> entries = new ArrayList<>();
    }

    private static final class Entry {
        String conversation;
        String sender;
        String body;
        long time;
        String hash;
    }
}
