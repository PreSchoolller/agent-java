package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.core.converter.RecordConverter;
import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.enums.SessionStatus;
import io.github.preschoolller.agentjava.core.interfaces.AppView;
import io.github.preschoolller.agentjava.core.records.MessageView;
import io.github.preschoolller.agentjava.core.records.SessionSummary;
import io.github.preschoolller.agentjava.core.records.SessionView;
import io.github.preschoolller.agentjava.core.records.Snapshot;
import io.github.preschoolller.agentjava.core.records.UsageView;
import io.github.preschoolller.agentjava.core.repository.AppSettings;
import io.github.preschoolller.agentjava.core.repository.Conversation;
import io.github.preschoolller.agentjava.core.repository.ConversationRepository;
import io.github.preschoolller.agentjava.core.repository.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class AppViewImpl implements AppView {

    private final ConversationRepository repo;
    private final EventPublisher eventPublisher;
    private final AgentLoop agentLoop;
    private final AppSettings appSettings;

    public AppViewImpl(ConversationRepository repo, EventPublisher eventPublisher, AgentLoop agentLoop) {
        this.repo = repo;
        this.eventPublisher = eventPublisher;
        this.agentLoop = agentLoop;
        appSettings = AppSettings.get();
    }

    @Override
    public Snapshot snapshot() {
        // 投影与边界 seq 在同一个临界区里读完：返回的 seq 就是这份列表包含到的位置
        return eventPublisher.read(seq -> {
            List<Conversation> conversations = repo.getConversations();
            Map<String, SessionStatus> statusMap = agentLoop.getSessionStatus(conversations);
            return new Snapshot(seq, buildSessions(conversations, statusMap));
        });
    }

    private List<SessionSummary> buildSessions(List<Conversation> conversations,
                                               Map<String, SessionStatus> sessionIdStatusMap) {
        List<SessionSummary> sessionSummaries = new ArrayList<>();
        if (conversations == null) {
            return sessionSummaries;
        }
        for (Conversation conversation : conversations) {
            SessionStatus status = sessionIdStatusMap == null ? SessionStatus.IDLE : sessionIdStatusMap.get(conversation.getId());
            sessionSummaries.add(new SessionSummary(conversation.getId(), conversation.getTitle(),
                    conversation.isPinned(), conversation.getWorkspace(), status, conversation.getUpdatedAt()));
        }
        return sessionSummaries;
    }

    @Override
    public SessionView session(String sessionId) {
        return eventPublisher.read(seq -> {
            Conversation conversation = repo.getConversation(sessionId);
            if (conversation == null) {
                return null;
            }
            conversation.getMessages();   // 触发懒加载，仍在临界区内
            Map<String, SessionStatus> statusMap = agentLoop.getSessionStatus(List.of(conversation));
            return buildSessionView(conversation, statusMap, seq);
        });
    }

    private SessionView buildSessionView(Conversation conversation, Map<String, SessionStatus> sessionIdStatusMap, long seq) {
        SessionStatus status = sessionIdStatusMap == null
                ? SessionStatus.IDLE
                : sessionIdStatusMap.get(conversation.getId());
        status = status == null ? SessionStatus.IDLE : status;
        UsageView usageView = RecordConverter.toUsageView(conversation.getUsage());
        List<MessageView> messageViews = buildMessageViews(conversation.getMessages());
        String id = conversation.getId();
        String title = conversation.getTitle();
        String workspace =  conversation.getWorkspace();
        String modelName = conversation.getModelName();
        String modelProfile  = conversation.getModelProfile();
        // effort/mode 是生效值不是存储值：会话没盖过戳时回落全局默认，保持非空（前端按它渲染选中项）
        ReasoningEffort effort = conversation.getReasoningEffort() == null
                ? RecordConverter.toReasoningEffort(appSettings.getDefaultReasoningEffort())
                : RecordConverter.toReasoningEffort(conversation.getReasoningEffort());
        AgentMode mode = conversation.getAgentMode() == null
                ? RecordConverter.toAgentMode(appSettings.getDefaultAgentMode())
                : RecordConverter.toAgentMode(conversation.getAgentMode());
        return new SessionView(id, title, workspace, status, modelName, modelProfile, effort, mode, usageView, messageViews, seq);
    }

    private List<MessageView> buildMessageViews(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return new ArrayList<>();
        }
        return messages.stream().map(RecordConverter::toMessageView).filter(Objects::nonNull).toList();
    }
}
