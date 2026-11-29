package com.niuqu.chatbubble.paper;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 群聊注册表（服务端权威）：**所有群消息都走服务端中继**，与 Fabric 端
 * {@code com.niuqu.chatbubble.server.GroupRegistry} 行为逐条对齐。
 *
 * <p>职责：
 * <ul>
 *   <li>保存「群 = id + 名字 + 成员表（按入群顺序、带名字，离线成员也能显示昵称）+ 创建者」；</li>
 *   <li>校验每个 C2S 操作：**邀请/踢人/转让/解散只有群主能做**，
 *       改名所有成员可做；**群主不可被踢、不能普通退出**；任何异常只记日志、绝不抛到网络层；</li>
 *   <li>变更以 {@code group_sync} 广播给全体**在线**成员；消息以 {@code group_message_relay}
 *       转发给全体在线成员（**含发送者**，客户端按 msgHash 去重）；</li>
 *   <li>玩家登录时把他的全部群逐个补发（客户端不需要自己持久化成员表）。</li>
 * </ul>
 *
 * <p><b>状态落盘</b>：与 Fabric 端同一个文件 —— <b>{@code <主世界目录>/serverconfig/e33chat-groups.json}</b>
 * （Bukkit：{@code Bukkit.getWorlds().get(0).getWorldFolder()} 下 {@code serverconfig/}），
 * JSON 结构与字段名逐条复刻 Fabric 的 Gson 输出，两边的文件可以互读（细节见 {@link GroupStore}）。
 * 插件 {@code onEnable} 时加载（文件不存在 = 空），**每次群状态变更后立刻保存**，
 * {@code onDisable} 再保存一次；写盘走「临时文件 → 原子替换」，失败只记日志、绝不影响游戏。
 *
 * <p>持久化是**可关的**：{@link #init(Plugin, java.nio.file.Path)} 传 {@code null} 就退化成纯内存态
 * （世界目录还没就绪 / 单元测试），行为与 3.1.0 之前一致。
 *
 * <p><b>进群邀请是 pending 语义</b>（与 Fabric 第 4 轮一致）：建群/加人**不直接把人拉进群**，
 * 只把被邀请者记进 {@code pendingInvites} 并给他发 {@code group_invite_event}(kind=INVITE)；
 * 对方回 {@code group_invite_respond} 且 accept=true 才真正进群。pending **也落盘**
 * （文件里的 {@code pendingInvites} 字段含每个目标的 {@code expiresAt}，Fabric 不认识但会忽略），
 * 因此服务端重启后未过期邀请会被保留，被邀请者一上线就会**重新收到那条邀请**；已过期的邀请
 * 在加载/补发时清理。被邀请者离线时仍然直接忽略（不排离线队列，
 * 与 Fabric 同一条 MVP 取舍 —— 只有「已经发出去过」的邀请才会被补发）。
 */
final class GroupRegistry {

    private GroupRegistry() {
    }

    /** 群人数上限（含 pending），与 Fabric {@code GroupRegistry.MAX_MEMBERS} 同值。 */
    static final int MAX_MEMBERS = GroupWire.MAX_LIST;
    static final int MAX_GROUPS = 4096;
    static final int MAX_GROUPS_PER_PLAYER = 20;
    static final long CREATE_COOLDOWN_MS = 10_000L;
    static final long OWNER_INACTIVE_MS = 60L * 24 * 60 * 60 * 1000;
    /** 在线群主心跳落盘间隔（异常崩溃时最多丢约 5 分钟的活跃时间）。 */
    private static final long OWNER_HEARTBEAT_SAVE_MS = 5L * 60 * 1000;
    static final long PENDING_INVITE_TTL_MS = 10L * 60 * 1000;

    /** 群事件 kind —— 与 Fabric {@code GroupEventPayload} 的常量逐字一致。 */
    static final String KIND_INVITED = "INVITED";
    static final String KIND_KICKED = "KICKED";
    static final String KIND_LEFT = "LEFT";
    static final String KIND_DISBANDED = "DISBANDED";
    static final String KIND_RENAMED = "RENAMED";
    static final String KIND_INVITE_DENIED = "INVITE_DENIED";

    /** 进群邀请事件的 kind —— 与 Fabric {@code GroupInviteEventPayload} 一致。 */
    static final String INVITE_INVITE = "INVITE";
    static final String INVITE_ACCEPTED = "ACCEPTED";
    static final String INVITE_DECLINED = "DECLINED";

    /** 一个群：id、名字（空串 = 未命名）、成员（UUID → 名字，LinkedHashMap 保序）、创建者。 */
    static final class Group {
        private final UUID id;
        private String name;
        private final LinkedHashMap<UUID, String> members = new LinkedHashMap<>();
        private UUID creator;
        private long createdAt;
        private long ownerLastSeen;

        Group(UUID id, String name, UUID creator) {
            this(id, name, creator, System.currentTimeMillis(), System.currentTimeMillis());
        }

        Group(UUID id, String name, UUID creator, long createdAt, long ownerLastSeen) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.creator = creator;
            this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
            this.ownerLastSeen = ownerLastSeen > 0 ? ownerLastSeen : this.createdAt;
        }

        UUID id() {
            return id;
        }

        String name() {
            return name;
        }

        UUID creator() {
            return creator;
        }

        long createdAt() {
            return createdAt;
        }

        long ownerLastSeen() {
            return ownerLastSeen;
        }

        boolean hasMember(UUID uuid) {
            return uuid != null && members.containsKey(uuid);
        }

        Collection<UUID> memberIds() {
            return new LinkedHashSet<>(members.keySet());
        }

        int size() {
            return members.size();
        }

        List<GroupOutbound.Member> memberList() {
            List<GroupOutbound.Member> out = new ArrayList<>(members.size());
            for (Map.Entry<UUID, String> e : members.entrySet()) {
                out.add(new GroupOutbound.Member(e.getKey(), e.getValue()));
            }
            return out;
        }

        /**
         * 只给 {@link GroupStore} 反序列化用：把成员直接塞进表里（绕过在线校验）。
         * 正常入群走 {@link #respondInvite} 的 pending 校验，不要从业务代码调它。
         */
        void putMember(UUID uuid, String name) {
            if (uuid == null) {
                return;
            }
            members.put(uuid, name == null ? "" : name);
        }

        @Override
        public String toString() {
            return "Group{id=" + id + ", name='" + name + "', members=" + members.size()
                + ", creator=" + creator + "}";
        }
    }

    private static final Map<UUID, Group> groups = new LinkedHashMap<>();
    /** groupId → 还没回应的被邀请者（落盘在文件的 pendingInvites 字段里，见类注释）。 */
    private static final Map<UUID, LinkedHashSet<UUID>> pendingInvites = new LinkedHashMap<>();
    private static final Map<UUID, Map<UUID, Long>> pendingInviteAt = new LinkedHashMap<>();
    private static final Map<UUID, Long> createCooldown = new LinkedHashMap<>();
    private static long lastOwnerHeartbeatMs;
    private static boolean persistenceReadOnly;
    private static boolean creationDisabled;

    /** 由 {@link E33ChatPaperPlugin#onEnable()} 注入；卸载时置回 null。 */
    private static Plugin plugin;

    /** 落盘层；{@code null} = 持久化不可用（世界目录未就绪 / 调用方显式传 null），纯内存运行。 */
    private static GroupStore store;

    /**
     * 注入插件实例与落盘文件，并**立刻从磁盘加载**（文件不存在 = 空）。
     *
     * @param owner     插件实例（拿 Server / Logger）
     * @param storeFile 落盘文件（通常是 {@code <主世界>/serverconfig/e33chat-groups.json}）；
     *                  传 {@code null} 表示本次运行不落盘（纯内存态）
     */
    static synchronized void init(Plugin owner, Path storeFile) {
        plugin = owner;
        groups.clear();
        pendingInvites.clear();
        pendingInviteAt.clear();
        createCooldown.clear();
        lastOwnerHeartbeatMs = 0L;
        persistenceReadOnly = false;
        creationDisabled = false;
        store = storeFile == null ? null : new GroupStore(storeFile);
        if (store == null) {
            log("store disabled (in-memory only)");
            return;
        }
        load();
    }

    /** 本插件实例（{@link PlayerActionRelay} 也用它拿 Server/Logger）—— 卸载后为 null。 */
    static Plugin plugin() {
        return plugin;
    }

    /** 当前落盘文件；未启用持久化时为 {@code null}。 */
    static synchronized Path storeFile() {
        return store == null ? null : store.file();
    }

    /**
     * 插件卸载/服务器停止：**先保存一次**，再清空内存态（下一次加载按文件重新读）。
     *
     * <p>与 {@link #reset()} 的区别：这个会写盘，那个不会。
     */
    static synchronized void shutdown() {
        save("disable");
        groups.clear();
        pendingInvites.clear();
        pendingInviteAt.clear();
        createCooldown.clear();
        persistenceReadOnly = false;
        creationDisabled = false;
        plugin = null;
        store = null;
    }

    /** 只清内存态、不写盘（单元测试/异常兜底用）。 */
    static synchronized void reset() {
        groups.clear();
        pendingInvites.clear();
        plugin = null;
        store = null;
    }

    private static void log(String msg) {
        Plugin p = plugin;
        if (p != null) {
            p.getLogger().info("[e33chat] srv | group | " + msg);
        }
    }

    // ================================================================ 持久化

    /** {@link #init} 之后调用一次：把磁盘上的群与 pending 邀请读进内存（坏文件只丢自己）。 */
    private static void load() {
        GroupStore s = store;
        if (s == null || persistenceReadOnly) {
            return;
        }
        try {
            GroupStore.Snapshot snapshot = s.read();
            long now = System.currentTimeMillis();
            for (Group g : snapshot.groups) {
                if (g.creator() == null || !g.hasMember(g.creator())) {
                    log("warn | invalid creator not in members | id=" + g.id() + " | creator=" + g.creator());
                    // 权限上仍按无群主处理；只读保护保证原始 creator 不会被后续保存抹掉。
                    g.creator = null;
                    snapshot.damaged = true;
                }
                groups.put(g.id(), g);
            }
            if (snapshot.damaged) {
                persistenceReadOnly = true;
                log("read-only | group file contains damaged records | file=" + s.file());
            }
            creationDisabled = snapshot.overLimit || groups.size() > MAX_GROUPS;
            if (creationDisabled) {
                log("warn | group count over limit | groups=" + groups.size());
            }
            // pending 只保留「群还在、且未过期」的条目；旧格式（只有 UUID）在这里补一次 TTL 并迁移。
            boolean pendingMigrated = false;
            boolean pendingExpired = false;
            for (Map.Entry<UUID, LinkedHashSet<UUID>> entry : snapshot.pending.entrySet()) {
                if (!groups.containsKey(entry.getKey()) || entry.getValue().isEmpty()) {
                    continue;
                }
                Map<UUID, Long> storedExpiry = snapshot.pendingExpiry.get(entry.getKey());
                LinkedHashSet<UUID> valid = new LinkedHashSet<>();
                Map<UUID, Long> expiry = new LinkedHashMap<>();
                for (UUID target : entry.getValue()) {
                    Long exp = storedExpiry == null ? null : storedExpiry.get(target);
                    if (exp == null || exp <= 0L) {
                        exp = now + PENDING_INVITE_TTL_MS;
                        pendingMigrated = true;
                    }
                    if (exp <= now) {
                        pendingExpired = true;
                        continue;
                    }
                    valid.add(target);
                    expiry.put(target, exp);
                }
                if (!valid.isEmpty()) {
                    pendingInvites.put(entry.getKey(), valid);
                    pendingInviteAt.put(entry.getKey(), expiry);
                }
            }
            if (!persistenceReadOnly && (snapshot.migrated || pendingMigrated || pendingExpired)) {
                save(pendingExpired ? "invite_cleanup" : "migration");
            }
            if (snapshot.groups.isEmpty() && groups.isEmpty()) {
                log("store ready (no file yet) | pending=" + pendingCount() + " | file=" + s.file());
            } else {
                log("store loaded | groups=" + groups.size() + " | pending=" + pendingCount()
                    + " | file=" + s.file());
            }
        } catch (Throwable t) {
            // 坏文件/无读权限：标记只读，禁止任何保存覆盖原文件（含 onDisable）。
            persistenceReadOnly = true;
            log("store load failed | read-only | file=" + s.file() + " | "
                + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    /**
     * 把当前群状态与 pending 邀请写回磁盘（**每次群状态变更后调用**）。
     *
     * <p>所有异常都在这里收口：写盘失败只记日志，内存态照旧可用（与 Fabric 的
     * {@code saveToDisk} 同一条口径）。调用方必须已经持有 {@code GroupRegistry} 的对象锁
     * —— 所有公开操作都是 {@code synchronized} 方法，所以直接调即可。
     */
    private static boolean save(String reason) {
        GroupStore s = store;
        if (s == null) {
            return true;
        }
        if (persistenceReadOnly) {
            return false;
        }
        try {
            int bytes = s.write(groups.values(), pendingInvites, pendingInviteAt);
            log("store saved | via=" + reason + " | groups=" + groups.size()
                + " | pending=" + pendingCount() + " | bytes=" + bytes + " | file=" + s.file());
            return true;
        } catch (Throwable t) {
            log("store save failed; entering read-only | via=" + reason + " | file=" + s.file() + " | "
                + t.getClass().getSimpleName() + ": " + t.getMessage());
            persistenceReadOnly = true;
            return false;
        }
    }

    /** 配置了文件但已只读时，拒绝所有持久化变更；store=null 的纯内存模式仍可用。 */
    private static boolean rejectIfReadOnly(Player actor) {
        if (!persistenceReadOnly) return false;
        log("operation denied | group store is read-only | actor=" + name(actor));
        if (actor != null) {
            actor.sendMessage("Group data is read-only because the save file needs repair.");
        }
        return true;
    }

    /** 清理过期的建群冷却项，避免长期运行时 Map 持续累积。 */
    private static void pruneCreateCooldown(long now) {
        createCooldown.entrySet().removeIf(e -> now - e.getValue() >= CREATE_COOLDOWN_MS);
    }

    private static LinkedHashSet<UUID> snapshotPending(UUID groupId) {
        LinkedHashSet<UUID> current = pendingInvites.get(groupId);
        return current == null ? null : new LinkedHashSet<>(current);
    }

    private static Map<UUID, Long> snapshotInviteExpiry(UUID groupId) {
        Map<UUID, Long> current = pendingInviteAt.get(groupId);
        return current == null ? null : new LinkedHashMap<>(current);
    }

    private static void restorePending(UUID groupId, LinkedHashSet<UUID> pending, Map<UUID, Long> expiry) {
        if (pending == null) pendingInvites.remove(groupId); else pendingInvites.put(groupId, pending);
        if (expiry == null) pendingInviteAt.remove(groupId); else pendingInviteAt.put(groupId, expiry);
    }

    // ================================================================ 查询

    static synchronized Group byId(String groupId) {
        UUID id = GroupWire.parseUuid(groupId);
        return id == null ? null : groups.get(id);
    }

    /** 某个玩家所属的全部群（按创建顺序）。 */
    static synchronized List<Group> groupsOf(UUID player) {
        List<Group> out = new ArrayList<>();
        if (player == null) {
            return out;
        }
        for (Group g : groups.values()) {
            if (g.hasMember(player)) {
                out.add(g);
            }
        }
        return out;
    }

    static synchronized int groupCount() {
        return groups.size();
    }

    /** 全部群（按创建顺序）的只读快照 —— 供诊断/离线校验使用，别拿它改状态。 */
    static synchronized List<Group> allGroups() {
        return new ArrayList<>(groups.values());
    }

    static synchronized int pendingCount() {
        int n = 0;
        for (LinkedHashSet<UUID> set : pendingInvites.values()) {
            n += set.size();
        }
        return n;
    }

    // ================================================================ 发送工具

    /** 单播一条插件消息；玩家刚断线/通道未注册只告警，不影响其他人。 */
    private static void send(Player player, String channel, byte[] payload) {
        if (player == null || payload == null) {
            return;
        }
        Plugin p = plugin;
        if (p == null) {
            return;
        }
        try {
            player.sendPluginMessage(p, channel, payload);
        } catch (Throwable t) {
            log("send failed | channel=" + channel + " | player=" + name(player) + " | " + t);
        }
    }

    private static void sendSync(Player player, Group g) {
        if (player == null || g == null) {
            return;
        }
        send(player, E33Channels.GROUP_SYNC, GroupOutbound.sync(
            g.id().toString(),
            g.name() == null ? "" : g.name(),
            g.creator() == null ? "" : g.creator().toString(),
            g.memberList()));
    }

    private static void sendEvent(Player player, Group g, String kind, String text) {
        if (player == null || g == null) {
            return;
        }
        send(player, E33Channels.GROUP_EVENT, GroupOutbound.event(
            g.id().toString(), kind, text == null ? "" : text));
    }

    private static void sendInviteEvent(Player player, Group g, String kind,
                                       String inviterName, String actorName) {
        if (player == null || g == null) {
            return;
        }
        send(player, E33Channels.GROUP_INVITE_EVENT, GroupOutbound.inviteEvent(
            g.id().toString(),
            g.name() == null ? "" : g.name(),
            inviterName == null ? "" : inviterName,
            kind == null ? "" : kind,
            actorName == null ? "" : actorName));
    }

    /**
     * 把一批玩家登记成「待回应的被邀请者」并逐个发邀请。
     *
     * <p>规则（与 Fabric {@code deliverInvites} 逐条一致）：跳过 null / 邀请者自己 / 已是成员 /
     * 已在 pending 里的人；**离线玩家直接忽略**（不进 pending、不排队）；人数上限按
     * 「成员 + pending」一起算。
     *
     * @return 真正发出邀请的玩家 UUID
     */
    private static List<UUID> deliverInvites(Group g, Player inviter, Collection<UUID> targets) {
        List<UUID> sent = new ArrayList<>();
        if (g == null || targets == null) {
            return sent;
        }
        LinkedHashSet<UUID> pending = pendingInvites.computeIfAbsent(g.id(), k -> new LinkedHashSet<>());
        Map<UUID, Long> expiry = pendingInviteAt.computeIfAbsent(g.id(), k -> new LinkedHashMap<>());
        long now = System.currentTimeMillis();
        for (UUID old : new ArrayList<>(pending)) {
            Long exp = expiry.get(old);
            if (exp != null && now > exp) {
                pending.remove(old);
                expiry.remove(old);
            }
        }
        UUID inviterId = inviter == null ? null : inviter.getUniqueId();
        String inviterName = inviter == null ? "" : inviter.getName();
        for (UUID uuid : targets) {
            if (uuid == null || uuid.equals(inviterId)) {
                continue;
            }
            if (g.hasMember(uuid)) {
                continue;
            }
            if (pending.contains(uuid)) {
                continue;
            }
            if (g.size() + pending.size() >= MAX_MEMBERS) {
                break;
            }
            Player target = online(uuid);
            if (target == null) {
                log("invite skipped (offline) | group=" + g.id() + " | target=" + uuid);
                continue;
            }
            pending.add(uuid);
            expiry.put(uuid, now + PENDING_INVITE_TTL_MS);
            sent.add(uuid);
        }
        log("invites dispatched | group=" + g.id() + " | inviter=" + inviterName
            + " | sent=" + sent.size() + " | pending=" + pending.size());
        return sent;
    }

    /** 持久化成功后，才给目标发送邀请事件；此时 pending 已经落盘。 */
    private static void notifyPreparedInvites(Group g, Player inviter, Collection<UUID> targets) {
        if (g == null || targets == null) return;
        String inviterName = inviter == null ? "" : inviter.getName();
        for (UUID uuid : targets) {
            Player target = online(uuid);
            if (target != null) {
                sendInviteEvent(target, g, INVITE_INVITE, inviterName, target.getName());
            }
        }
        log("invites notified | group=" + g.id() + " | count=" + targets.size());
    }

    /** 把群快照广播给全体**在线**成员。 */
    private static void broadcastSync(Group g) {
        if (g == null) {
            return;
        }
        int n = 0;
        for (UUID uuid : g.memberIds()) {
            Player p = online(uuid);
            if (p != null) {
                sendSync(p, g);
                n++;
            }
        }
        log("broadcast sync | " + g + " | online=" + n);
    }

    // ================================================================ 操作

    /**
     * 建群：发起者自动进群并成为创建者；其余勾选的人**不再直接进群**，一律走 pending 邀请。
     * 群创建后立刻只含创建者，被邀请者接受后才陆续进来（与 Fabric 同）。
     */
    static synchronized void create(Player creator, GroupInbound.Create payload) {
        if (creator == null || payload == null) {
            return;
        }
        if (rejectIfReadOnly(creator)) return;
        if (groups.size() < MAX_GROUPS) creationDisabled = false;
        if (creationDisabled || groups.size() >= MAX_GROUPS) {
            creator.sendMessage("Server group limit reached.");
            return;
        }
        int owned = 0;
        for (Group existing : groups.values()) {
            if (creator.getUniqueId().equals(existing.creator())) owned++;
        }
        if (owned >= MAX_GROUPS_PER_PLAYER) {
            creator.sendMessage("You have reached your group limit.");
            return;
        }
        long now = System.currentTimeMillis();
        pruneCreateCooldown(now);
        Long last = createCooldown.get(creator.getUniqueId());
        if (last != null && now - last < CREATE_COOLDOWN_MS) {
            creator.sendMessage("Please wait before creating another group.");
            return;
        }
        UUID id = UUID.randomUUID();
        String name = GroupWire.clamp(payload.name(), GroupWire.MAX_NAME).trim();
        Group g = new Group(id, name, creator.getUniqueId(), now, now);
        createCooldown.put(creator.getUniqueId(), now);
        g.members.put(creator.getUniqueId(), creator.getName());
        groups.put(id, g);
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        List<UUID> sent = deliverInvites(g, creator, payload.members());
        // 群与 pending 邀请必须一次写盘；失败则整个建群回滚，避免出现“群已落盘但没同步”的半成功。
        if (!save("create")) {
            groups.remove(id);
            createCooldown.remove(creator.getUniqueId());
            restorePending(g.id(), savedPending, savedExpiry);
            creator.sendMessage("Group data could not be saved; creation aborted.");
            return;
        }
        log("create | creator=" + creator.getName() + " | " + g);
        log("create | invites prepared=" + sent.size() + " | " + g);
        notifyPreparedInvites(g, creator, sent);
        broadcastSync(g);
    }

    static synchronized void rename(Player actor, GroupInbound.Rename payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("rename ignored | unknown group");
            return;
        }
        if (actor == null || !g.hasMember(actor.getUniqueId())) {
            log("rename denied | not a member | actor=" + name(actor));
            return;
        }
        String oldName = g.name();
        g.name = GroupWire.clamp(payload.name(), GroupWire.MAX_NAME).trim();
        if (!save("rename")) {
            g.name = oldName;
            if (actor != null) actor.sendMessage("Group data could not be saved; rename aborted.");
            return;
        }
        log("rename | actor=" + name(actor) + " | " + g);
        broadcastSync(g);
        for (UUID uuid : g.memberIds()) {
            Player p = online(uuid);
            if (p != null) {
                sendEvent(p, g, KIND_RENAMED, g.name());
            }
        }
    }

    /**
     * 邀请玩家进群：**只有创建者能邀请**，普通成员无邀请权。
     *
     * <p>不直接把人并进成员表 —— 只登记 pending 并发 {@code group_invite_event}(kind=INVITE)，
     * 等对方点「接受」才真正进群。权限不符时回一条 {@code group_event}(kind=INVITE_DENIED)
     * 给操作者，群与其状态都不动。
     */
    static synchronized void invite(Player actor, GroupInbound.Invite payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("invite ignored | unknown group");
            return;
        }
        if (actor == null || !g.hasMember(actor.getUniqueId())) {
            log("invite denied | not a member | actor=" + name(actor));
            return;
        }
        if (g.creator() == null || !g.creator().equals(actor.getUniqueId())) {
            log("invite denied | actor is not creator | actor=" + name(actor) + " | " + g);
            sendEvent(actor, g, KIND_INVITE_DENIED, g.name());
            return;
        }
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        List<UUID> sent = deliverInvites(g, actor, payload.members());
        if (sent.isEmpty()) {
            log("invite no-op | actor=" + name(actor) + " | " + g);
        } else if (!save("invite")) {
            restorePending(g.id(), savedPending, savedExpiry);
            if (actor != null) actor.sendMessage("Group data could not be saved; invite state was not committed.");
        } else {
            notifyPreparedInvites(g, actor, sent);
        }
    }

    /**
     * 被邀请者回应邀请：{@code accept=true} 才真正进群。
     *
     * <p>校验链（任一不满足都只记日志、不改任何状态）：群存在 → 我**不是**成员（幂等，
     * 已进群就当重复包丢弃）→ 我确实在 pendingInvites 里。因此客户端伪造 accept
     * 也进不来别人的群。
     */
    static synchronized void respondInvite(Player player, GroupInbound.InviteRespond payload) {
        if (player == null || payload == null) {
            return;
        }
        if (rejectIfReadOnly(player)) return;
        Group g = byId(payload.groupId());
        if (g == null) {
            log("invite_respond ignored | unknown group | group=" + payload.groupId());
            return;
        }
        UUID me = player.getUniqueId();
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        LinkedHashSet<UUID> pending = pendingInvites.get(g.id());
        Map<UUID, Long> expiry = pendingInviteAt.get(g.id());
        if (expiry != null && expiry.containsKey(me)
            && System.currentTimeMillis() > expiry.get(me)) {
            if (pending != null) pending.remove(me);
            expiry.remove(me);
            if (!save("invite_cleanup")) {
                restorePending(g.id(), savedPending, savedExpiry);
                player.sendMessage("Group data could not be saved; invite cleanup was not committed.");
            }
            return;
        }
        if (g.hasMember(me)) {
            if (pending != null && pending.remove(me)) {
                if (expiry != null) expiry.remove(me);
                if (!save("invite_cleanup")) {
                    restorePending(g.id(), savedPending, savedExpiry);
                }
            }
            log("invite_respond ignored | already member | player=" + name(player) + " | " + g.id());
            return;
        }
        if (pending == null || !pending.remove(me)) {
            log("invite_respond ignored | not invited | player=" + name(player)
                + " | group=" + g.id() + " | accept=" + payload.accept());
            return;
        }
        if (expiry != null) expiry.remove(me);
        String inviterName = nameOf(g.creator(), "");
        Player creator = g.creator() == null ? null : online(g.creator());

        if (!payload.accept()) {
            log("invite declined | player=" + name(player) + " | group=" + g.id()
                + " | pending=" + pending.size());
            if (!save("invite_decline")) {
                restorePending(g.id(), savedPending, savedExpiry);
                player.sendMessage("Group data could not be saved; invite response was not committed.");
                return;
            }
            if (creator != null) {
                sendInviteEvent(creator, g, INVITE_DECLINED, inviterName, player.getName());
            }
            return;
        }

        if (g.size() >= MAX_MEMBERS) {
            log("invite accept ignored | group full | player=" + name(player) + " | " + g);
            if (!save("invite_full")) {
                restorePending(g.id(), savedPending, savedExpiry);
                player.sendMessage("Group data could not be saved; invite state was not committed.");
            }
            return;
        }
        g.members.put(me, player.getName());
        if (!save("invite_accept")) {
            g.members.remove(me);
            restorePending(g.id(), savedPending, savedExpiry);
            player.sendMessage("Group data could not be saved; invite was not accepted.");
            return;
        }
        log("invite accepted | player=" + name(player) + " | " + g);
        broadcastSync(g);
        // 给加入者自己一条「你已被加入群聊 xxx」（复用既有 KIND_INVITED 路径）
        sendEvent(player, g, KIND_INVITED, g.name());
        if (creator != null) {
            sendInviteEvent(creator, g, INVITE_ACCEPTED, inviterName, player.getName());
        }
    }

    static synchronized void kick(Player actor, GroupInbound.Kick payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("kick ignored | unknown group");
            return;
        }
        if (actor == null || g.creator() == null || !g.creator().equals(actor.getUniqueId())) {
            log("kick denied | actor is not creator | actor=" + name(actor));
            return;
        }
        UUID target = payload.target();
        if (target == null || !g.hasMember(target)) {
            log("kick no-op | target not in group");
            return;
        }
        if (target.equals(g.creator())) {
            // 创建者不可被踢（否则群会失去归属）；想让他走只能他自己退出或解散
            log("kick denied | target is creator | " + g);
            return;
        }
        String targetName = g.members.get(target);
        g.members.remove(target);
        boolean empty = g.members.isEmpty();
        LinkedHashSet<UUID> savedPending = empty ? pendingInvites.get(g.id()) : null;
        Map<UUID, Long> savedExpiry = empty ? pendingInviteAt.get(g.id()) : null;
        if (empty) {
            groups.remove(g.id());
            pendingInvites.remove(g.id());
            pendingInviteAt.remove(g.id());
        }
        if (!save(empty ? "kick_empty" : "kick")) {
            g.members.put(target, targetName);
            if (empty) groups.put(g.id(), g);
            if (savedPending != null) pendingInvites.put(g.id(), savedPending);
            if (savedExpiry != null) pendingInviteAt.put(g.id(), savedExpiry);
            actor.sendMessage("Group data could not be saved; kick aborted.");
            return;
        }
        log("kick | actor=" + name(actor) + " | target=" + target + " | " + g);
        Player kicked = online(target);
        if (kicked != null) {
            sendEvent(kicked, g, KIND_KICKED, g.name());
        }
        if (empty) {
            log("kick -> group empty, removed | " + g.id());
            return;
        }
        broadcastSync(g);
    }

    static synchronized void leave(Player actor, GroupInbound.Leave payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null || actor == null) {
            return;
        }
        if (!g.hasMember(actor.getUniqueId())) {
            return;
        }
        if (g.creator() != null && g.creator().equals(actor.getUniqueId())) {
            actor.sendMessage("Transfer ownership or disband the group before leaving.");
            log("leave denied | owner must transfer or disband | actor=" + name(actor) + " | " + g);
            return;
        }
        String memberName = g.members.get(actor.getUniqueId());
        g.members.remove(actor.getUniqueId());
        boolean empty = g.members.isEmpty();
        LinkedHashSet<UUID> savedPending = empty ? pendingInvites.get(g.id()) : null;
        Map<UUID, Long> savedExpiry = empty ? pendingInviteAt.get(g.id()) : null;
        if (empty) {
            groups.remove(g.id());
            pendingInvites.remove(g.id());
            pendingInviteAt.remove(g.id());
        }
        if (!save(empty ? "leave_empty" : "leave")) {
            g.members.put(actor.getUniqueId(), memberName);
            if (empty) groups.put(g.id(), g);
            if (savedPending != null) pendingInvites.put(g.id(), savedPending);
            if (savedExpiry != null) pendingInviteAt.put(g.id(), savedExpiry);
            actor.sendMessage("Group data could not be saved; leave aborted.");
            return;
        }
        log("leave | actor=" + name(actor) + " | " + g);
        sendEvent(actor, g, KIND_LEFT, g.name());
        if (empty) {
            log("leave -> group empty, removed | " + g.id());
            return;
        }
        broadcastSync(g);
    }

    static synchronized void disband(Player actor, GroupInbound.Disband payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("disband ignored | unknown group");
            return;
        }
        if (actor == null || !g.hasMember(actor.getUniqueId())) {
            log("disband denied | not a member | actor=" + name(actor));
            return;
        }
        // creator 缺失/非法时同样拒绝，不能把普通成员当成群主。
        if (g.creator() == null || !g.creator().equals(actor.getUniqueId())) {
            log("disband denied | actor is not creator | actor=" + name(actor) + " | " + g);
            return;
        }
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        groups.remove(g.id());
        pendingInvites.remove(g.id());
        pendingInviteAt.remove(g.id());
        if (!save("disband")) {
            groups.put(g.id(), g);
            restorePending(g.id(), savedPending, savedExpiry);
            actor.sendMessage("Group data could not be saved; disband aborted.");
            return;
        }
        log("disband | actor=" + name(actor) + " | " + g);
        for (UUID uuid : g.memberIds()) {
            Player p = online(uuid);
            if (p != null) {
                sendEvent(p, g, KIND_DISBANDED, g.name());
            }
        }
    }

    static synchronized void transfer(Player actor, GroupInbound.Transfer payload) {
        if (rejectIfReadOnly(actor)) return;
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null || actor == null) return;
        if (g.creator() == null || !g.creator().equals(actor.getUniqueId())) {
            actor.sendMessage("Transfer failed: only the owner can transfer ownership.");
            return;
        }
        UUID target = payload.target();
        if (target == null || target.equals(g.creator()) || !g.hasMember(target)) {
            actor.sendMessage("Transfer failed: target must be a current member.");
            return;
        }
        UUID oldCreator = g.creator();
        long oldOwnerSeen = g.ownerLastSeen();
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        g.creator = target;
        g.ownerLastSeen = System.currentTimeMillis();
        pendingInvites.remove(g.id());
        pendingInviteAt.remove(g.id());
        if (!save("transfer")) {
            g.creator = oldCreator;
            g.ownerLastSeen = oldOwnerSeen;
            restorePending(g.id(), savedPending, savedExpiry);
            actor.sendMessage("Group data could not be saved; transfer aborted.");
            return;
        }
        log("transfer | actor=" + name(actor) + " | target=" + target + " | " + g);
        broadcastSync(g);
    }

    static synchronized void markLogin(Player player) {
        if (player == null) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Group g : groups.values()) {
            if (player.getUniqueId().equals(g.creator()) && g.ownerLastSeen < now) {
                g.ownerLastSeen = now;
                changed = true;
            }
        }
        if (changed) save("login");
    }

    static synchronized int cleanupInactive(long now) {
        if (persistenceReadOnly) {
            log("warn | skip automatic cleanup, group store is read-only");
            return 0;
        }
        List<Group> removed = new ArrayList<>();
        boolean ownerSeenChanged = false;
        for (Group g : new ArrayList<>(groups.values())) {
            if (g.creator() == null) { log("warn | skip cleanup invalid creator | " + g.id()); continue; }
            Player online = online(g.creator());
            if (online != null) {
                if (g.ownerLastSeen < now) {
                    g.ownerLastSeen = now;
                    ownerSeenChanged = true;
                }
                continue;
            }
            if (g.ownerLastSeen > 0 && g.ownerLastSeen <= now
                && now - g.ownerLastSeen > OWNER_INACTIVE_MS) removed.add(g);
        }
        Map<UUID, LinkedHashSet<UUID>> savedPending = new LinkedHashMap<>();
        Map<UUID, Map<UUID, Long>> savedExpiry = new LinkedHashMap<>();
        for (Group g : removed) {
            savedPending.put(g.id(), snapshotPending(g.id()));
            savedExpiry.put(g.id(), snapshotInviteExpiry(g.id()));
            groups.remove(g.id());
            pendingInvites.remove(g.id());
            pendingInviteAt.remove(g.id());
        }
        if (!removed.isEmpty() && !save("cleanup")) {
            for (Group g : removed) {
                groups.put(g.id(), g);
                restorePending(g.id(), savedPending.get(g.id()), savedExpiry.get(g.id()));
            }
            log("cleanup aborted | group store save failed");
            return 0;
        }
        for (Group g : removed) {
            for (UUID uuid : g.memberIds()) {
                Player p = online(uuid);
                if (p != null) sendEvent(p, g, KIND_DISBANDED, g.name());
            }
            log("cleanup | disband inactive group | " + g);
        }
        if (removed.isEmpty() && ownerSeenChanged
            && now - lastOwnerHeartbeatMs >= OWNER_HEARTBEAT_SAVE_MS) {
            if (save("owner_heartbeat")) lastOwnerHeartbeatMs = now;
        }
        return removed.size();
    }

    static synchronized boolean adminDelete(String groupId) {
        Group g = byId(groupId);
        if (g == null || persistenceReadOnly) return false;
        LinkedHashSet<UUID> savedPending = snapshotPending(g.id());
        Map<UUID, Long> savedExpiry = snapshotInviteExpiry(g.id());
        boolean oldCreationDisabled = creationDisabled;
        groups.remove(g.id());
        pendingInvites.remove(g.id());
        pendingInviteAt.remove(g.id());
        if (groups.size() < MAX_GROUPS) creationDisabled = false;
        if (!save("admin_delete")) {
            groups.put(g.id(), g);
            restorePending(g.id(), savedPending, savedExpiry);
            creationDisabled = oldCreationDisabled;
            return false;
        }
        for (UUID uuid : g.memberIds()) {
            Player p = online(uuid);
            if (p != null) sendEvent(p, g, KIND_DISBANDED, g.name());
        }
        log("admin delete | " + g);
        return true;
    }

    /** 转发一条群消息给全体在线成员（**含发送者**）。 */
    static synchronized void relayMessage(Player sender, GroupInbound.Message payload) {
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("message ignored | unknown group | group="
                + (payload == null ? "null" : payload.groupId()));
            return;
        }
        if (sender == null || !g.hasMember(sender.getUniqueId())) {
            log("message denied | not a member | sender=" + name(sender) + " | " + g);
            return;
        }
        String content = GroupWire.clamp(payload.content(), GroupWire.MAX_CONTENT);
        if (content.isBlank()) {
            return;
        }
        // 客户端可能送明文（旧/别家实现）：不是十进制串就自己哈希，保证两端算法一致
        String msgHash = GroupWire.normalizeHash(payload.msgHash(), content);
        byte[] relay = GroupOutbound.messageRelay(g.id().toString(), sender.getUniqueId(),
            sender.getName(), content, msgHash);
        int n = 0;
        for (UUID uuid : g.memberIds()) {
            Player p = online(uuid);
            if (p == null) {
                continue;
            }
            send(p, E33Channels.GROUP_MESSAGE_RELAY, relay);
            n++;
        }
        log("message | from=" + sender.getName() + " | " + g
            + " | recipients=" + n + " | hash=" + msgHash
            + " | preview=" + McCodec.preview(content));
    }

    /** P3：把图片消息转发给群内**其他**在线成员。 */
    static synchronized void relayImage(Plugin plugin, Player sender,
                                        ImageMessageWire.Inbound payload, byte[] relay, String hash) {
        Group g = byId(payload == null ? null : payload.groupId());
        if (g == null) {
            log("image ignored | unknown group | group=" + (payload == null ? "null" : payload.groupId()));
            return;
        }
        if (sender == null || !g.hasMember(sender.getUniqueId())) {
            log("image denied | not a member | sender=" + name(sender) + " | " + g);
            return;
        }
        int n = 0;
        for (UUID uuid : g.memberIds()) {
            if (sender.getUniqueId().equals(uuid)) continue;
            Player p = online(uuid);
            if (p == null) continue;
            send(p, E33Channels.IMAGE_MESSAGE_RELAY, relay);
            n++;
        }
        log("image | from=" + sender.getName() + " | " + g + " | recipients=" + n
            + " | hash=" + hash + " | preview=" + McCodec.preview(payload.content()));
    }

    /** 登录补发：把该玩家所属的全部群逐个同步下去（客户端因此不需要本地保存成员表）。 */
    static synchronized void syncAllTo(Player player) {
        if (player == null) {
            return;
        }
        List<Group> mine = groupsOf(player.getUniqueId());
        for (Group g : mine) {
            sendSync(player, g);
        }
        log("join sync | player=" + player.getName() + " | groups=" + mine.size()
            + " | totalGroups=" + groups.size());
        replayPendingInvites(player);
    }

    /**
     * 补发**还没回应**的进群邀请 —— 这是 pending 落盘之后才有意义的步骤。
     *
     * <p>场景：A 邀请 B，B 还没点「接受」，服务器重启了。重启后 B 上线，
     * 客户端本来收不到任何东西（邀请按钮早没了），现在这里按磁盘上的 pendingInvites
     * 给他重发一条 {@code group_invite_event}(kind=INVITE)，按钮就回来了。
     *
     * <p>顺带清理失效条目：群已经不存在、或他其实已经是成员（比如两边都接受了）→ 从 pending
     * 里删掉，并落盘。**不改变「离线邀请被忽略」的原有语义**：pending 里只会出现
     * 「邀请时在线、已经收到过邀请」的人。
     */
    private static void replayPendingInvites(Player player) {
        if (player == null || pendingInvites.isEmpty()) {
            return;
        }
        UUID me = player.getUniqueId();
        int replayed = 0;
        boolean cleaned = false;
        List<Group> replayGroups = new ArrayList<>();
        long now = System.currentTimeMillis();
        Map<UUID, LinkedHashSet<UUID>> savedPending = new LinkedHashMap<>();
        for (Map.Entry<UUID, LinkedHashSet<UUID>> entry : pendingInvites.entrySet()) {
            savedPending.put(entry.getKey(), new LinkedHashSet<>(entry.getValue()));
        }
        Map<UUID, Map<UUID, Long>> savedExpiry = new LinkedHashMap<>();
        for (Map.Entry<UUID, Map<UUID, Long>> entry : pendingInviteAt.entrySet()) {
            savedExpiry.put(entry.getKey(), new LinkedHashMap<>(entry.getValue()));
        }
        for (Map.Entry<UUID, LinkedHashSet<UUID>> entry : pendingInvites.entrySet()) {
            if (!entry.getValue().contains(me)) {
                continue;
            }
            Map<UUID, Long> expiry = pendingInviteAt.get(entry.getKey());
            Long expiresAt = expiry == null ? null : expiry.get(me);
            if (expiresAt == null || expiresAt <= now) {
                entry.getValue().remove(me);
                if (expiry != null) expiry.remove(me);
                cleaned = true;
                continue;
            }
            Group g = groups.get(entry.getKey());
            if (g == null || g.hasMember(me)) {
                entry.getValue().remove(me);
                if (expiry != null) expiry.remove(me);
                cleaned = true;
                continue;
            }
            replayGroups.add(g);
        }
        if (cleaned) {
            if (!save("join_cleanup")) {
                pendingInvites.clear();
                pendingInvites.putAll(savedPending);
                pendingInviteAt.clear();
                pendingInviteAt.putAll(savedExpiry);
                player.sendMessage("Group data could not be saved; pending invite cleanup was not committed.");
                return;
            }
        }
        // 清理结果已落盘（或无清理）后才发送回放邀请，避免只读状态下发出无法接受的按钮。
        for (Group g : replayGroups) {
            sendInviteEvent(player, g, INVITE_INVITE,
                nameOf(g.creator(), g.creator() == null ? "" : g.members.get(g.creator())),
                player.getName());
            replayed++;
        }
        if (replayed > 0) {
            log("invite replayed | player=" + player.getName() + " | invites=" + replayed);
        }
    }

    // ================================================================ 工具

    private static Player online(UUID uuid) {
        Plugin p = plugin;
        if (p == null || uuid == null) {
            return null;
        }
        try {
            return p.getServer().getPlayer(uuid);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 玩家名字：在线用当前名字，离线沿用成员表里最后已知的名字。 */
    private static String nameOf(UUID uuid, String fallback) {
        Player p = online(uuid);
        if (p != null) {
            return p.getName();
        }
        String f = fallback == null ? "" : fallback.trim();
        return f.isEmpty() ? "?" : f;
    }

    private static String name(Player p) {
        return p == null ? "?" : p.getName();
    }
}
