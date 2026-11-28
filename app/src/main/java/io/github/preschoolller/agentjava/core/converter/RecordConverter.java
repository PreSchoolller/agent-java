package io.github.preschoolller.agentjava.core.converter;

import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.MessageState;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.enums.Role;
import io.github.preschoolller.agentjava.core.enums.ToolState;
import io.github.preschoolller.agentjava.core.records.MessageView;
import io.github.preschoolller.agentjava.core.records.ModelView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.core.records.ToolView;
import io.github.preschoolller.agentjava.core.records.UsageView;
import io.github.preschoolller.agentjava.core.repository.Conversation;
import io.github.preschoolller.agentjava.core.repository.Message;
import io.github.preschoolller.agentjava.core.repository.ModelMeta;
import io.github.preschoolller.agentjava.core.repository.Profile;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;

import java.util.List;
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
        profile.setModelMetas(view.models().stream().map(RecordConverter::toModelMeta).filter(Objects::nonNull).toList());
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
}
