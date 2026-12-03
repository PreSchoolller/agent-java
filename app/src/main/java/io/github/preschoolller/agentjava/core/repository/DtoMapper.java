package io.github.preschoolller.agentjava.core.repository;

import io.github.preschoolller.agentjava.core.repository.dto.ConversationDto;
import io.github.preschoolller.agentjava.core.repository.dto.McpServerDto;
import io.github.preschoolller.agentjava.core.repository.dto.MessageDto;
import io.github.preschoolller.agentjava.core.repository.dto.ModelMetaDto;
import io.github.preschoolller.agentjava.core.repository.dto.UsageDto;
import io.github.preschoolller.agentjava.spi.enums.AgentMode;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 领域对象 ↔ 落盘 DTO 的互转。
 *
 * <p>放在 core.repository 而不是 dto 包，是因为 Conversation 的 workspace / usage 只对包内开放，
 * 让 DTO 去调会逼着把这两个 setter 提成 public —— 那是为了序列化污染领域 API。
 * DTO 只管形状，转换只在这里，领域类不带任何 Jackson 注解。</p>
 */
final class DtoMapper {

    private DtoMapper() {
    }

    // ------------------------------------------------------------ Conversation

    static ConversationDto toDto(Conversation conversation) {
        Conversation.Usage usage = conversation.getUsage();
        return new ConversationDto(
                conversation.getId(),
                conversation.getTitle(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt(),
                conversation.isPinned(),
                conversation.getWorkspace(),
                conversation.getModelName(),
                conversation.getModelProfile(),
                conversation.getReasoningEffort() == null ? null : conversation.getReasoningEffort().name(),
                conversation.getAgentMode() == null ? null : conversation.getAgentMode().name(),
                usage == null ? null
                        : new UsageDto(usage.inputTokens(), usage.outputTokens(), usage.elapsedSeconds()));
    }

    static Conversation toDomain(ConversationDto dto) {
        Conversation conversation = new Conversation(
                dto.id(), dto.title() == null ? "" : dto.title(), dto.createdAt(), dto.updatedAt());
        conversation.setPinned(dto.pinned());
        if (dto.workspace() != null && !dto.workspace().isBlank()) {
            conversation.setWorkspace(dto.workspace());
        }
        if (dto.model() != null && !dto.model().isBlank()) {
            conversation.setModelOption(dto.modelProfile(), dto.model());
        }
        if (dto.reasoningEffort() != null || dto.agentMode() != null) {
            conversation.setDialogPreferences(
                    enumByName(ReasoningEffortEnum.class, dto.reasoningEffort()),
                    enumByName(AgentMode.class, dto.agentMode()));
        }
        UsageDto usage = dto.usage();
        // 三个值齐才算有量（防半截数据把胶囊显示成 0）
        if (usage != null && usage.input() != null && usage.output() != null && usage.elapsed() != null) {
            conversation.setUsage(new Conversation.Usage(usage.input(), usage.output(), usage.elapsed()));
        }
        return conversation;
    }

    // ----------------------------------------------------------------- Message

    static MessageDto toDto(Message message) {
        return new MessageDto(
                message.role() == null ? null : message.role().getRole(),
                message.text(),
                message.time(),
                message.toolName(),
                message.toolArgs(),
                message.toolStatus() == null ? null : message.toolStatus().getStatus(),
                message.callId(),
                message.thinking(),
                message.messageId(),
                message.state() == null ? null : message.state().getState());
    }

    static Message toDomain(MessageDto dto) {
        return new Message(
                roleOf(dto.role()),
                dto.text(),
                dto.time(),
                dto.toolName(),
                dto.toolArgs(),
                toolStatusOf(dto.toolStatus()),
                dto.callId(),
                dto.thinking(),
                dto.messageId(),
                stateOf(dto.state()));
    }

    // --------------------------------------------------------------- ModelMeta

    static ModelMetaDto toDto(ModelMeta meta) {
        return new ModelMetaDto(meta.getName(), meta.getCtxWindow(), meta.getMaxOutput(),
                meta.getReasoning(), meta.isText(), meta.isImage());
    }

    static ModelMeta toDomain(ModelMetaDto dto) {
        ModelMeta meta = new ModelMeta(dto.name());
        meta.setCtxWindow(dto.ctxWindow());   // 非法值由 setter 拦下（保持原值语义）
        meta.setMaxOutput(dto.maxOutput());
        meta.setReasoning(dto.reasoning());
        meta.setText(dto.text());
        meta.setImage(dto.image());
        return meta;
    }

    // --------------------------------------------------------------- McpServer

    static McpServerDto toDto(McpServer server) {
        return new McpServerDto(server.getName(), server.getTransport(), server.getProtocol(),
                server.isEnabled(), server.getCommand(), server.getArgs(),
                new LinkedHashMap<>(server.getEnv()), server.getUrl(),
                new LinkedHashMap<>(server.getHeaders()));
    }

    static McpServer toDomain(McpServerDto dto) {
        McpServer server = new McpServer();
        server.setName(dto.name());
        server.setTransport(dto.transport());   // 非法值回落 http
        server.setProtocol(dto.protocol());     // 缺键/非法值回落 legacy
        server.setEnabled(dto.enabled());
        server.setCommand(dto.command());
        server.setArgs(dto.args());
        server.setEnv(dto.env());
        server.setUrl(dto.url());
        server.setHeaders(dto.headers());
        return server;
    }

    // -------------------------------------------------------------------- 枚举

    /** 未知/缺失一律回落 null = 未记录，不让一个被删改的枚举值炸掉整份历史。 */
    private static <E extends Enum<E>> E enumByName(Class<E> type, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Message.Role roleOf(String code) {
        if (code == null) {
            return null;
        }
        for (Message.Role role : Message.Role.values()) {
            if (role.getRole().equals(code)) {
                return role;
            }
        }
        return null;
    }

    private static Message.ToolStatus toolStatusOf(String code) {
        if (code == null) {
            return null;
        }
        for (Message.ToolStatus status : Message.ToolStatus.values()) {
            if (status.getStatus().equals(code)) {
                return status;
            }
        }
        return null;
    }

    private static Message.State stateOf(String code) {
        if (code == null) {
            return null;
        }
        for (Message.State state : Message.State.values()) {
            if (state.getState().equals(code)) {
                return state;
            }
        }
        return null;
    }
}
