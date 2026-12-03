package io.github.preschoolller.agentjava.core.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.preschoolller.agentjava.backend.maintenance.ShutDownJob;
import io.github.preschoolller.agentjava.core.repository.dto.ConversationDto;
import io.github.preschoolller.agentjava.core.repository.dto.HistoryDto;
import io.github.preschoolller.agentjava.core.repository.dto.MessageDto;
import io.github.preschoolller.agentjava.spi.common.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

public class ConversationRepository implements Closeable {

    /**
     * 历史文件格式版本：v1 = {"version":1,"conversations":[...]}。以后加字段先升它再改 load
     */
    private static final int HISTORY_VERSION = 1;
    private static final long SAVE_DELAY = 500;
    private static final Logger LOG = LoggerFactory.getLogger(ConversationRepository.class);

    private final Path file;
    // 单会话文件目录（文件名即会话 id）
    private final Path sessionsDir;
    private final List<Conversation> conversations = new ArrayList<>();
    private final Timer timer;
    private final Object ioLock = new Object();

    private final Set<String> pendingToBeSaved;
    private volatile boolean metaDirty;

    public ConversationRepository() {
        this(Constants.APP_USER_DIR.resolve("history.json"));
    }

    public ConversationRepository(Path file) {
        this.file = file;
        this.sessionsDir = file.getParent().toAbsolutePath().resolve("sessions");
        pendingToBeSaved = new HashSet<>();
        load();
        timer = new Timer(true);
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                try {
                    flush();
                } catch (Throwable t) {
                    LOG.error("conversation repository timer ran into a throwable: ", t);
                }
            }
        }, SAVE_DELAY, SAVE_DELAY);
        ShutDownJob.addShutDownHook(this::close);
    }

    public synchronized List<Conversation> getConversations() {
        return List.copyOf(conversations);
    }

    /**
     * 同 newConversation(workspace)，用默认工作区
     */
    public synchronized Conversation newConversation() {
        return newConversation(null);
    }

    /**
     * 新建一段对话；
     * workspace 为会话绑定的工作区目录（规范化绝对路径），null = 默认工作区
     */
    public synchronized Conversation newConversation(String workspace) {
        Conversation created = Conversation.create();
        created.setWorkspace(workspace);
        conversations.add(0, created);
        return created;
    }

    /**
     * 按 id 查找会话；不存在就用该 id 新建（外部注入用：外部会话 id 必须稳定映射到同一会话，
     * 如 dsh-shim 的 "bili-whale"）。
     */
    public synchronized Conversation getOrCreate(String id, String workspace) {
        Conversation existing = findById(id);
        if (existing != null) {
            return existing;
        }
        Conversation created = new Conversation(id, "", System.currentTimeMillis(), System.currentTimeMillis());
        created.setWorkspace(workspace);
        conversations.add(0, created);
        return created;
    }

    public synchronized void rename(String id, String title) {
        Conversation conversation = findById(id);
        if (conversation == null || title.isBlank()) {
            return;
        }
        conversation.setTitle(title.strip());
        markMetaDirty();
    }

    /**
     * 置顶/取消置顶（侧栏排序时置顶优先），变更落盘并通知
     */
    public synchronized void setPinned(String id, boolean pinned) {
        Conversation conversation = findById(id);
        if (conversation == null || conversation.isPinned() == pinned) {
            return;
        }
        conversation.setPinned(pinned);
        markMetaDirty();
    }

    public synchronized void setUsage(String id, Conversation.Usage usage) {
        Conversation conversation = findById(id);
        if (conversation == null || Objects.equals(conversation.getUsage(), usage)) {
            return;
        }
        conversation.setUsage(usage);
        markMetaDirty();
    }

    public synchronized void remove(String id) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return;
        }
        conversations.remove(conversation);
        requestSave(conversation);
    }

    /**
     * 向指定会话追加一条消息，会话同时挪到"最近使用"首位
     */
    public synchronized Message appendMessage(String id, Message.Role role, String text) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在: " + id);
        }
        Message message = conversation.addMessage(role, text);
        conversations.remove(conversation);
        conversations.add(0, conversation);
        requestSave(conversation);
        return message;
    }

    /**
     * 追加上下文压缩水位线标记
     * 落盘走 requestSave 与消息同机制（后台会话的标记也落自己的库），
     * 不挪"最近使用"位、fireChanged 对显示中的会话是无操作（onStoreChanged 只在
     * 活动会话变化时重建瀑布流），所以标记不会出卡——它本来就不渲染。
     * 返回标记消息记录；会话不存在返回 null。
     */
    public synchronized Message appendContextMarker(String id) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message message = conversation.addContextMarker();
        requestSave(conversation);
        return message;
    }

    /**
     * 从指定会话的一条 AI 回复处分叉出新会话并设为当前：分叉点之前（含这条回复）的消息
     * 原样复制进新会话，从该对话状态继续，原会话不动
     */
    public synchronized Conversation fork(String id, String targetId) {
        Conversation source = findById(id);
        if (source == null) {
            return null;
        }
        List<Message> messages = source.getMessages();
        int cut = -1;
        for (int i = 0; i < messages.size(); i++) {
            if (Objects.equals(messages.get(i).messageId(), targetId)) {
                if (!Message.Role.ROLE_AI.equals(messages.get(i).role())) {
                    return null;
                }
                cut = i;
                break;
            }
        }
        if (cut < 0) {
            return null;
        }
        Conversation forked = Conversation.fork(messages.subList(0, cut + 1), source.getTitle(),
                source.getWorkspace());
        conversations.add(0, forked);
        requestSave(forked);
        return forked;
    }

    /**
     * 删除指定会话的最后一条消息（重新生成时由后端先删旧回答），返回被删消息；没有则返回 null
     */
    public synchronized Message removeLastAiMessage(String id) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message removed = conversation.removeLast();
        if (removed != null) {
            requestSave(conversation);
        }
        return removed;
    }

    /**
     * 流式输出结束的落库：正文与独立思考一起写回，返回替换后的新记录
     */
    public synchronized Message updateMessageContent(String id, String target, String text, String thinking, boolean streamDone) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message updated = conversation.updateMessageContent(target, text, thinking, streamDone);
        if (updated != null) {
            requestSave(conversation);
        }
        return updated;
    }

    /**
     * 追加一条工具调用消息（"运行中"占位，agent 循环每次调工具时先调这个），返回消息记录
     */
    public synchronized Message appendToolCall(String id, String toolName, String argsSummary, String callId) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在: " + id);
        }
        Message message = conversation.addToolCall(toolName, argsSummary, callId);
        conversations.remove(conversation);
        conversations.add(0, conversation);
        requestSave(conversation);
        return message;
    }

    /**
     * 工具执行完成后的落库：回填结果并写终态，返回替换后的新记录
     */
    public synchronized Message completeToolCall(String id, String target, String result, boolean success, String arguments) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message updated = conversation.updateToolResult(target, result, success, arguments, true);
        if (updated != null) {
            requestSave(conversation);
        }
        return updated;
    }

    /**
     * 后台任务完成的落库（agent 循环 markDone 回调）：按 callId 找到"后台运行中"的工具消息，
     * 追加输出并翻"后台完成"终态；返回替换后的新记录，会话不存在/没找到返回 null
     */
    public synchronized Message completeBackGroundTask(String id, String callId, String output) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message updated = conversation.updateBackGroundResult(callId, output);
        if (updated != null) {
            requestSave(conversation);
        }
        return updated;
    }

    /**
     * 后台任务被手动终止的落库（BackGroundTaskControl.kill 实现方回调）：按 callId 找到
     * "后台运行中"的工具消息翻 bg-killed 终态；返回替换后的新记录，会话不存在/没找到返回 null。
     * 输出不在这里带：markDone（EOF 后的完整缓冲）随后经 completeBackGroundTask 的
     * bg-killed 分支补进结果区并触发注入/续轮
     */
    public synchronized Message terminateBackGroundTask(String id, String callId) {
        Conversation conversation = findById(id);
        if (conversation == null) {
            return null;
        }
        Message updated = conversation.updateBackGroundKilled(callId);
        if (updated != null) {
            requestSave(conversation);
        }
        return updated;
    }

    /**
     * 按会话 id 取会话（后台任务终止等按 id 定向的场景用，Main 不持有 Conversation 对象）；不存在返回 null
     */
    public synchronized Conversation getConversation(String id) {
        return id == null ? null : findById(id);
    }

    private synchronized Conversation findById(String id) {
        if (id == null) {
            return null;
        }
        for (Conversation conversation : conversations) {
            if (conversation.getId().equals(id)) {
                return conversation;
            }
        }
        return null;
    }

    /**
     * 仅保存元数据，会话由钩子保存
     */
    private void save() {
        List<Conversation> snapShot;
        synchronized (this) {
            if (!metaDirty) {
                return;
            }
            snapShot = List.copyOf(conversations);
            metaDirty = false;
        }
        List<ConversationDto> toBeSaved = new ArrayList<>();
        for (Conversation conversation : snapShot) {
            if (conversation.isKnownEmpty()) {
                deleteSessionFile(conversation.getId());
                continue;
            }
            toBeSaved.add(DtoMapper.toDto(conversation));
        }
        HistoryDto root = new HistoryDto(HISTORY_VERSION, toBeSaved);
        try {
            // 临时文件写完再原子改名：写一半崩溃时旧文件完好无损
            Path tempPath = file.resolveSibling("temp-" + file.getFileName());
            Files.createDirectories(file.getParent());
            Files.writeString(tempPath, JsonKit.toPrettyJsonString(root));
            Files.move(tempPath, file, ATOMIC_MOVE);
        } catch (IOException e) {
            synchronized (this) {
                metaDirty = true;
            }
            LOG.error("failed to save meta file: ", e);
        }
    }

    private synchronized void markMetaDirty() {
        metaDirty = true;
    }

    private synchronized void requestSave(Conversation changed) {
        if (changed == null) {
            return;
        }
        touch(changed);
        metaDirty = true;
        pendingToBeSaved.add(changed.getId());
    }

    private void touch(Conversation changed) {
        changed.setUpdatedAt(System.currentTimeMillis());
    }

    void requestFlush() {
        flush();
    }

    private void flush() {
        synchronized (ioLock) {
            save();
            Map<String, List<Message>> snapShot = new HashMap<>();
            List<String> deleteIds = new ArrayList<>();
            synchronized (this) {
                for (String changedId : pendingToBeSaved) {
                    Conversation changed = findById(changedId);
                    if (changed == null || !changed.isLoaded() || changed.isKnownEmpty()) {
                        deleteIds.add(changedId);
                        continue;
                    }
                    snapShot.put(changed.getId(), changed.getMessages());
                }
                pendingToBeSaved.clear();
            }
            for (Map.Entry<String, List<Message>> changedEntry : snapShot.entrySet()) {
                String id = changedEntry.getKey();
                List<MessageDto> messages = new ArrayList<>(changedEntry.getValue().size());
                for (Message message : changedEntry.getValue()) {
                    messages.add(DtoMapper.toDto(message));
                }
                syncSession(JsonKit.toPrettyJsonString(messages), id);
            }
            for (String id : deleteIds) {
                deleteSessionFile(id);
            }
        }
    }

    private void syncSession(String messages, String conversationId) {
        // 同步保存单个会话到 sessions/<会话id>，同样走临时文件 + 原子改名
        try {
            Path tempPath = sessionsDir.resolve("temp-" + conversationId);
            Path realPath = sessionsDir.resolve(conversationId);
            Files.createDirectories(sessionsDir);
            Files.writeString(tempPath, messages);
            Files.move(tempPath, realPath, ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.error("failed to save session file: {}", conversationId, e);
        }
    }

    private void deleteSessionFile(String id) {
        try {
            Files.deleteIfExists(sessionsDir.resolve(id));
        } catch (IOException e) {
            LOG.error("failed to delete session file: {}", id, e);
        }
    }

    private synchronized void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            HistoryDto root = JsonKit.parse(Files.readString(file), new TypeReference<HistoryDto>() {});
            // 版本闸门：比当前版本还新的文件说明是更新版应用写的，拿旧结构硬解只会丢字段
            if (root.version() > HISTORY_VERSION) {
                LOG.error("history file version {} is newer than supported {}, refuse to load: {}",
                        root.version(), HISTORY_VERSION, file);
                return;
            }
            List<ConversationDto> items = root.conversations();
            if (items == null) {
                return;
            }
            for (ConversationDto dto : items) {
                // 按需加载：启动只读元数据，消息挂回读钩子，首次触达该会话消息时才读单会话文件。
                // 消息只认单会话文件（文件名=会话 id）——旧格式内嵌消息不迁移，读到坏文件按无消息处理
                Conversation conversation = DtoMapper.toDomain(dto);
                String id = conversation.getId();
                conversation.attachLoader(() -> readSessionMessages(id));
                conversations.add(conversation);
            }
        } catch (Exception e) {
            // 预期 load 任何异常直接停止 app：带着半个索引继续跑，后续落盘会用空索引覆盖用户历史
            LOG.error("failed to load conversations from {}: ", file, e);
            System.err.println("对话历史加载失败，应用退出。文件: " + file
                    + "。若文件已损坏，备份后删除该文件再启动。");
            Runtime.getRuntime().exit(-1);
        }
    }

    /**
     * 读单个会话文件并转成消息列表；文件缺失或损坏按无消息处理（只在该会话消息首次被触达时调用一次）
     */
    private synchronized List<Message> readSessionMessages(String id) {
        List<Message> messages = new ArrayList<>();
        Path sessionFile = sessionsDir.resolve(id);
        if (!Files.exists(sessionFile)) {
            return messages; // 从没说过话的会话没有单文件，不是错误
        }
        try {
            List<MessageDto> raw = JsonKit.parse(Files.readString(sessionFile), new TypeReference<List<MessageDto>>() {});
            for (MessageDto dto : raw) {
                Message item = DtoMapper.toDomain(dto);
                // 崩溃恢复（P0-5）：running 只该存在于活着的进程内存里，读盘遇到就是上次崩了/被杀的
                // 残留，翻成 interrupted（前端显示"已中断"灰态）；其空结果回传时本就被
                // buildRoleMessages 的空文本跳过，不会发给后端。
                // bg-running 同理：后台进程已随 ShutDownJob 的退出清理被杀，回不到"后台完成"了
                Message.ToolStatus status = item.toolStatus();
                if (Message.ToolStatus.RUNNING.equals(status) || Message.ToolStatus.STATUS_BG_RUNNING.equals(status)) {
                    status = Message.ToolStatus.INTERRUPTED;
                }
                item = item.withStatus(item.toolName() == null ? null : status);
                if (item.messageId() == null) {
                    item = item.withMessageId(UUID.randomUUID().toString());
                }
                if (item.state() == null) {
                    item = item.withState(Message.State.DONE);
                } else if (item.state() == Message.State.PENDING) {
                    item = item.withState(Message.State.FAILED);
                }
                messages.add(item);
            }
        } catch (IOException | RuntimeException exception) {
            LOG.error("failed to load messages, fall back to empty message: {}", id, exception);
            return new ArrayList<>(); // 半截文件：已解析出来的也不要用，展示空会话比展示半截历史好
        }
        return messages;
    }

    @Override
    public void close() {
        timer.cancel();
        flush();
    }
}
