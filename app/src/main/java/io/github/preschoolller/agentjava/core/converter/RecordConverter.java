package io.github.preschoolller.agentjava.core.converter;

import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.MessageState;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.enums.Role;
import io.github.preschoolller.agentjava.core.enums.ToolState;
import io.github.preschoolller.agentjava.core.records.McpServerView;
import io.github.preschoolller.agentjava.core.records.MessageView;
import io.github.preschoolller.agentjava.core.records.ModelView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.core.records.ToolView;
import io.github.preschoolller.agentjava.core.records.UsageView;
import io.github.preschoolller.agentjava.core.repository.Conversation;
import io.github.preschoolller.agentjava.core.repository.McpServer;
import io.github.preschoolller.agentjava.core.repository.Message;
import io.github.preschoolller.agentjava.core.repository.ModelMeta;
import io.github.preschoolller.agentjava.core.repository.Profile;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class RecordConverter {

    public static MessageView toMessageView(Message message) {
        if (message == null) {
            return null;
        }
        if (message.isContextMarker()) {
            return null;
        }
        String messageId = message.messageId();
        String clientMsgId = null;
        Role role = toRole(message.role());
        String text = message.text();
        String thinking = message.thinking();
        long time = message.time();
        MessageState state = MessageState.CONFIRMED;
        ToolView tool = message.isToolCall() ? toToolView(message) : null;
        return new MessageView(messageId, clientMsgId, role, text, thinking, time, state, tool);
    }

    private static ToolView toToolView(Message message) {
        if (message == null) {
            return null;
        }
        String callId = message.callId();
        String name = message.toolName();
        String argsSummary = message.toolArgs();
        ToolState state = toToolState(message.toolStatus());
        boolean truncated = false;
        return new ToolView(callId, name, argsSummary, state, truncated);
    }

    public static Role toRole(Message.Role role) {
        if (role == null) {
            return null;
        }
        Role result = null;
        switch (role) {
            case ROLE_USER -> result = Role.USER;
            case ROLE_AI -> result = Role.ASSISTANT;
            case ROLE_TOOL -> result = Role.TOOL_RESULT;
        }
        return result;
    }


    public static ToolState toToolState(Message.ToolStatus toolStatus) {
        if (toolStatus == null) {
            return null;
        }
        ToolState result = null;
        switch (toolStatus) {
            case OK ->  result = ToolState.OK;
            case ERROR ->   result = ToolState.ERROR;
            case RUNNING ->   result = ToolState.RUNNING;
            case INTERRUPTED ->    result = ToolState.INTERRUPTED;
            case STATUS_BG_DONE -> result = ToolState.BG_DONE;
            case STATUS_BG_KILLED ->  result = ToolState.BG_KILLED;
            case STATUS_BG_RUNNING ->   result = ToolState.BG_RUNNING;
        }
        return result;
    }

    public static UsageView toUsageView(Conversation.Usage usage) {
        long inputTokens = usage == null ? 0 : usage.inputTokens();
        long outputTokens = usage == null ? 0 : usage.outputTokens();
        double elapsedSeconds = usage == null ? 0 : usage.elapsedSeconds();
        return new UsageView(inputTokens, outputTokens, elapsedSeconds);
    }

    public static ReasoningEffort toReasoningEffort(ReasoningEffortEnum reasoningEffort) {
        if (reasoningEffort == null) {
            return null;
        }
        ReasoningEffort result = null;
        switch (reasoningEffort) {
            case NO -> result = ReasoningEffort.NO;
            case ON -> result = ReasoningEffort.ON;
            case LOW -> result = ReasoningEffort.LOW;
            case OFF -> result = ReasoningEffort.OFF;
            case HIGH -> result = ReasoningEffort.HIGH;
            case ULTRA -> result = ReasoningEffort.ULTRA;
            case MEDIUM -> result = ReasoningEffort.MEDIUM;
        }
        return result;
    }

    public static AgentMode toAgentMode(io.github.preschoolller.agentjava.spi.enums.AgentMode agentMode) {
        if (agentMode == null) {
            return null;
        }
        AgentMode result = null;
        switch (agentMode) {
            case CHAT -> result = AgentMode.CHAT;
            case EDIT -> result = AgentMode.EDIT;
            case PLAN -> result = AgentMode.PLAN;
            case FULL_ACCESS -> result = AgentMode.FULL_ACCESS;
        }
        return result;
    }

    public static ReasoningEffortEnum toRepoReasoningEffort(ReasoningEffort effort) {
        if (effort == null) {
            return null;
        }
        ReasoningEffortEnum result = null;
        switch (effort) {
            case NO -> result = ReasoningEffortEnum.NO;
            case ON -> result = ReasoningEffortEnum.ON;
            case OFF -> result = ReasoningEffortEnum.OFF;
            case LOW -> result = ReasoningEffortEnum.LOW;
            case HIGH -> result = ReasoningEffortEnum.HIGH;
            case ULTRA -> result = ReasoningEffortEnum.ULTRA;
            case MEDIUM -> result = ReasoningEffortEnum.MEDIUM;
        }
        return result;
    }

    public static io.github.preschoolller.agentjava.spi.enums.AgentMode toRepoAgentMode(AgentMode mode) {
        if (mode == null) {
            return null;
        }
        io.github.preschoolller.agentjava.spi.enums.AgentMode result = null;
        switch (mode) {
            case FULL_ACCESS -> result = io.github.preschoolller.agentjava.spi.enums.AgentMode.FULL_ACCESS;
            case PLAN -> result = io.github.preschoolller.agentjava.spi.enums.AgentMode.PLAN;
            case EDIT -> result = io.github.preschoolller.agentjava.spi.enums.AgentMode.EDIT;
            case CHAT -> result = io.github.preschoolller.agentjava.spi.enums.AgentMode.CHAT;
        }
        return result;
    }

    public static ProfileView toProfileView(String profileName, Profile profile) {
        if (profile == null) {
            return null;
        }
        String name = profileName;
        String apiType = profile.getApiType();
        String backendUrl = profile.getBackendUrl();
        String key = null;
        String model = profile.getModel();
        List<ModelView> models = profile.getModelMetas().stream().map(RecordConverter::toModelView).filter(Objects::nonNull).toList();
        double temperature = profile.getTemperature();
        int maxTokens = profile.getMaxTokens();
        String systemPrompt = profile.getSystemPrompt();
        return new ProfileView(name, apiType, backendUrl, key, model, models, temperature, maxTokens, systemPrompt);
    }

    public static ModelView toModelView(ModelMeta modelMeta) {
        if (modelMeta == null) {
            return null;
        }
        String name = modelMeta.getName();
        String ctxWindow = modelMeta.getCtxWindow();
        String maxOutput = modelMeta.getMaxOutput();
        String reasoning = modelMeta.getReasoning();
        boolean text = modelMeta.isText();
        boolean image = modelMeta.isImage();
        return new ModelView(name, ctxWindow, maxOutput, reasoning, text, image);
    }

    public static Profile toProfile(ProfileView view, Profile oldMayNull) {
        if (view == null) {
            return null;
        }
        Optional<Profile> option = Optional.ofNullable(oldMayNull);
        Profile profile = new Profile();
        profile.setApiType(Profile.API_TYPES.contains(view.apiType()) ? view.apiType() : option.map(Profile::getApiType).orElse(Profile.API_RESPONSE));
        profile.setBackendUrl(view.backendUrl());
        profile.setKey(view.key() != null ? view.key() : option.map(Profile::getKey).orElse(null));
        profile.setModel(view.model());
        profile.setModelMetas(view.models() == null ? List.of()
                : view.models().stream().map(RecordConverter::toModelMeta).filter(Objects::nonNull).toList());
        profile.setTemperature(view.temperature());
        profile.setMaxTokens(view.maxTokens());
        profile.setSystemPrompt(view.systemPrompt());
        return profile;
    }

    public static ModelMeta toModelMeta(ModelView view) {
        if (view == null) {
            return null;
        }
        ModelMeta modelMeta = new ModelMeta();
        modelMeta.setName(view.name());
        modelMeta.setCtxWindow(view.ctxWindow());
        modelMeta.setMaxOutput(view.maxOutput());
        modelMeta.setReasoning(view.reasoning());
        modelMeta.setText(view.text());
        modelMeta.setImage(view.image());
        return modelMeta;
    }

    // ---------- MCP 服务器：投影 ↔ 配置条目 ----------

    /**
     * 配置条目 → 投影。{@code headers} / {@code env} 里承载授权的键按 {@link #isSensitiveKey} 判据剔除
     * （读侧不回传密钥，与 {@link ProfileView#key()} 同一约定）。
     */
    public static McpServerView toMcpServerView(McpServer server) {
        if (server == null) {
            return null;
        }
        return new McpServerView(server.getName(), server.getTransport(), server.getProtocol(),
                server.isEnabled(), server.getCommand(), server.getArgs(),
                withoutSensitive(server.getEnv()), server.getUrl(), withoutSensitive(server.getHeaders()));
    }

    /**
     * 投影 → 配置条目。{@code oldMayNull} 是同名的已落库条目：授权键读侧缺失，保存时必须用旧值补回
     * （投影里传 null 的 map 整体保留旧值；传了 map 时，其中空白值也按「不更改」处理）。
     */
    public static McpServer toMcpServer(McpServerView view, McpServer oldMayNull) {
        if (view == null) {
            return null;
        }
        McpServer server = new McpServer();
        server.setName(view.name());
        server.setTransport(view.transport());
        server.setProtocol(view.protocol());
        server.setEnabled(view.enabled());
        server.setCommand(view.command());
        server.setArgs(view.args());
        server.setUrl(view.url());
        server.setEnv(mergeSensitive(oldMayNull == null ? null : oldMayNull.getEnv(), view.env()));
        server.setHeaders(mergeSensitive(oldMayNull == null ? null : oldMayNull.getHeaders(), view.headers()));
        return server;
    }

    /**
     * 承载授权的键判据：名字里带这些词的都当密钥，读侧不回传。
     * 故意按「名字」而不是按具体服务：不同 MCP 服务的鉴权头五花八门，漏一个就等于把密钥吐给前端。
     */
    public static boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.contains("authorization")
                || normalized.contains("token")
                || normalized.contains("api-key")
                || normalized.contains("apikey")
                || normalized.contains("api_key")
                || normalized.contains("secret")
                || normalized.contains("password")
                || normalized.contains("credential")
                || normalized.contains("cookie");
    }

    private static Map<String, String> withoutSensitive(Map<String, String> values) {
        Map<String, String> visible = new LinkedHashMap<>();
        if (values == null) {
            return visible;
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (!isSensitiveKey(entry.getKey())) {
                visible.put(entry.getKey(), entry.getValue());
            }
        }
        return visible;
    }

    /** 合并规则：submitted 为 null = 整份保留旧值；否则以提交的键值为主，授权键缺失/空白时回落旧值 */
    private static Map<String, String> mergeSensitive(Map<String, String> old, Map<String, String> submitted) {
        if (submitted == null) {
            return old == null ? new LinkedHashMap<>() : old;
        }
        Map<String, String> merged = new LinkedHashMap<>();
        if (old != null) {
            for (Map.Entry<String, String> entry : old.entrySet()) {
                String key = entry.getKey();
                if (isSensitiveKey(key) && !submitted.containsKey(key)) {
                    merged.put(key, entry.getValue()); // 读侧被剔除的授权值：原样留着
                }
            }
        }
        for (Map.Entry<String, String> entry : submitted.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || key.isBlank()) {
                continue;
            }
            boolean keepOld = value == null || value.isBlank();
            if (keepOld && isSensitiveKey(key) && old != null && old.containsKey(key)) {
                merged.put(key, old.get(key)); // 空白 = 不更改已落库的密钥
                continue;
            }
            if (value != null) {
                merged.put(key, value);
            }
        }
        return merged;
    }
}
