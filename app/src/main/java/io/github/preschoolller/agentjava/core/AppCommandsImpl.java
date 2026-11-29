package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.core.converter.RecordConverter;
import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.enums.SessionStatus;
import io.github.preschoolller.agentjava.core.events.ConfigChanged;
import io.github.preschoolller.agentjava.core.events.SessionCreated;
import io.github.preschoolller.agentjava.core.events.SessionPinned;
import io.github.preschoolller.agentjava.core.events.SessionRemoved;
import io.github.preschoolller.agentjava.core.events.SessionRenamed;
import io.github.preschoolller.agentjava.core.events.StateEvent;
import io.github.preschoolller.agentjava.core.events.UserMessageRejected;
import io.github.preschoolller.agentjava.core.interfaces.AppCommands;
import io.github.preschoolller.agentjava.core.records.SessionSummary;
import io.github.preschoolller.agentjava.core.repository.AppSettings;
import io.github.preschoolller.agentjava.core.repository.Conversation;
import io.github.preschoolller.agentjava.core.repository.ConversationRepository;
import io.github.preschoolller.agentjava.core.repository.Profile;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class AppCommandsImpl implements AppCommands {

    private static final Logger LOG = LoggerFactory.getLogger(AppCommandsImpl.class);
    private static final Pattern EXTERNAL_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    private final ConversationRepository repo;
    private final EventPublisher eventPublisher;
    private final AgentLoop agentLoop;
    private final AppSettings settings;

    AppCommandsImpl(ConversationRepository conversationRepository, EventPublisher eventPublisher, AgentLoop agentLoop) {
        this.repo = conversationRepository;
        this.eventPublisher = eventPublisher;
        this.agentLoop = agentLoop;
        settings = AppSettings.get();
    }

    @Override
    public CreateSessionResult createSession(String workspace) {
        if (workspace != null) {
            workspace = checkNonNull(workspace);
            if (workspace == null) return null;
        }
        String finalWorkspace = workspace;
        StateEvent published = eventPublisher.publish(seq -> {
            Conversation conversation = repo.newConversation(finalWorkspace);
            SessionSummary sessionSummary = new SessionSummary(conversation.getId(), conversation.getTitle(),
                    conversation.isPinned(), conversation.getWorkspace(), SessionStatus.IDLE, conversation.getUpdatedAt());
            return new SessionCreated(conversation.getId(), sessionSummary, seq);
        });
        if (published == null) {
            LOG.warn("Could not create session with id {}", finalWorkspace);
            return null;
        }
        return new CreateSessionResult(published.sessionId());
    }

    private String checkNonNull(String workspace) {
        Path path;
        try {
            path = Path.of(workspace).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            LOG.warn("The workspace '{}' is not a valid path: {}", workspace, e.getMessage());
            return null;
        }
        if (!Files.isDirectory(path)) {
            LOG.warn("The workspace '{}' is not a directory or do not exist.", workspace);
            return null;
        }
        return path.toString();
    }

    @Override
    public String ensureSession(String sessionId, String workspace) {
        // 外部 id 直接用作 sessions/ 下的文件名：限制字符集，避免非法路径/目录穿越
        if (sessionId == null || !EXTERNAL_ID.matcher(sessionId).matches()) {
            throw new IllegalArgumentException(
                    "sessionId 只能由字母、数字、下划线、连字符组成（1-128 位）：" + sessionId);
        }
        Conversation oldCon = repo.getConversation(sessionId);
        if (oldCon != null) {
            return oldCon.getId();
        }
        if (workspace != null) {
            workspace = checkNonNull(workspace);
            if (workspace == null) return null;
        }
        String finalWorkspace = workspace;
        StateEvent published = eventPublisher.publish(seq -> {
            Conversation newCon = repo.getOrCreate(sessionId, finalWorkspace);
            SessionSummary sessionSummary = new SessionSummary(newCon.getId(), newCon.getTitle(),
                    newCon.isPinned(), newCon.getWorkspace(), SessionStatus.IDLE, newCon.getUpdatedAt());
            return new SessionCreated(newCon.getId(), sessionSummary, seq);
        });
        if (published == null) {
            LOG.warn("Could not create session with id {}", finalWorkspace);
            return null;
        }
        return sessionId;
    }

    @Override
    public boolean renameSession(String sessionId, String title) {
        if (title == null || title.isBlank()) {
            LOG.warn("The title for session '{}' is blank!", sessionId);
            return false;
        }
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            repo.rename(sessionId, title);   // 改字段 + 落盘（setTitle 只改内存）
            return new SessionRenamed(sessionId, conversation.getTitle(), seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish rename session event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }

    @Override
    public boolean pinSession(String sessionId, boolean pinned) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            repo.setPinned(sessionId, pinned);   // 改字段 + 落盘（setPinned 只改内存）
            return new SessionPinned(sessionId, pinned, seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish pin session event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }

    @Override
    public boolean deleteSession(String sessionId) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        Map<String, SessionStatus> sessionStatus = agentLoop.getSessionStatus(List.of(conversation));
        if (sessionStatus != null && SessionStatus.RUNNING.equals(sessionStatus.get(sessionId))) {
            LOG.warn("The session '{}' is still running!", sessionId);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            repo.remove(sessionId);
            return new SessionRemoved(sessionId, seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish remove session event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }

    @Override
    public String forkSession(String sessionId, String fromMessageId) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return null;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            Conversation forked = repo.fork(sessionId, fromMessageId);
            if (forked == null) {
                return null;   // 分叉点不存在/不是 AI 消息：不产生事件
            }
            SessionSummary sessionSummary = new SessionSummary(forked.getId(), forked.getTitle(),
                    forked.isPinned(), forked.getWorkspace(), SessionStatus.IDLE, forked.getUpdatedAt());
            return new SessionCreated(forked.getId(), sessionSummary, seq);
        });
        if (published == null) {
            LOG.warn("Failed to fork session '{}' from message '{}'", sessionId, fromMessageId);
            return null;
        }
        return published.sessionId();
    }

    @Override
    public void submit(String sessionId, String text) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            StateEvent published = eventPublisher.publish(seq -> new UserMessageRejected(sessionId, "session not found", seq));
            if (published == null) {
                LOG.warn("Failed to publish reject session event, session id '{}'!", sessionId);
            }
            return;
        }
        agentLoop.submit(conversation, text);
    }

    @Override
    public void regenerate(String sessionId, String fromMessageId) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return;
        }
        agentLoop.regenerate(conversation, fromMessageId);
    }

    @Override
    public void cancel(String sessionId) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return;
        }
        // 只设置状态，事件由 agentloop 发送
        agentLoop.cancel(sessionId);
    }

    @Override
    public boolean setModel(String sessionId, String profileName, String modelName) {
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        if (!modelExist(profileName, modelName)) {
            LOG.warn("The model '{}' from profile '{}' does not exist!", modelName, profileName);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            conversation.setModelOption(profileName, modelName);
            return new ConfigChanged("model", sessionId, seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish config changed event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }

    private boolean modelExist(String profileName, String modelName) {
        if (profileName == null || profileName.isBlank() || modelName == null ||  modelName.isBlank()) {
            return false;
        }
        Profile profile = settings.getProfile(profileName);
        if (profile == null) {
            return false;
        }
        return profile.getModels().stream().anyMatch(modelName::equals);
    }

    @Override
    public boolean setReasoningEffort(String sessionId, ReasoningEffort effort) {
        ReasoningEffortEnum effortEnum = effort == null
                ? settings.getDefaultReasoningEffort() :
                RecordConverter.toRepoReasoningEffort(effort);
        if (effortEnum == null && effort != null) {
            LOG.warn("The reasoning effort '{}' does not exist!", effort);
            return false;
        }
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            conversation.setDialogPreferences(effortEnum, conversation.getAgentMode());
            return new ConfigChanged("reasoning effort", sessionId, seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish config changed event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }

    @Override
    public boolean setAgentMode(String sessionId, AgentMode mode) {
        io.github.preschoolller.agentjava.spi.enums.AgentMode agentMode = mode == null
                ? settings.getDefaultAgentMode()
                : RecordConverter.toRepoAgentMode(mode);
        if (agentMode == null) {
            LOG.warn("The agent mode '{}' does not exist!", agentMode);
            return false;
        }
        Conversation conversation = repo.getConversation(sessionId);
        if (conversation == null) {
            LOG.warn("The session '{}' does not exist!", sessionId);
            return false;
        }
        StateEvent published = eventPublisher.publish(seq -> {
            conversation.setDialogPreferences(conversation.getReasoningEffort(), agentMode);
            return new ConfigChanged("agent mode", sessionId, seq);
        });
        if (published == null) {
            LOG.warn("Failed to publish config changed event, session id '{}'!", sessionId);
            return false;
        }
        return true;
    }
}
