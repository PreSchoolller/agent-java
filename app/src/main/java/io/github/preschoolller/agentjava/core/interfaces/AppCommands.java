package io.github.preschoolller.agentjava.core.interfaces;

import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;

public interface AppCommands {
    // 会话
    CreateSessionResult createSession(String workspace); // 只新建；workspace 为 null = 默认工作区

    String ensureSession(String sessionId, String workspace);

    boolean renameSession(String sessionId, String title);

    boolean pinSession(String sessionId, boolean pinned);

    boolean deleteSession(String sessionId);

    String forkSession(String sessionId, String fromMessageId);

    // 对话，全部异步、立即返回
    void submit(String sessionId, String clientMsgId, String text);

    void regenerate(String sessionId, String fromMessageId);

    void cancel(String sessionId);

    // 会话级配置
    boolean setModel(String sessionId, String profileName, String modelName);

    boolean setReasoningEffort(String sessionId, ReasoningEffort effort);   // null = 回落全局默认

    boolean setAgentMode(String sessionId, AgentMode mode);                 // null = 同上

    record CreateSessionResult(String sessionId) {
    }
}