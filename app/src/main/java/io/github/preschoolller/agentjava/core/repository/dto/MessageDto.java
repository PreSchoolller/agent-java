package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 一条消息的落盘形态（sessions/&lt;会话id&gt; 数组的元素）。
 *
 * <p>role / status / state 都存字符串而不是枚举：JSON 里的取值是前端与历史文件共同的契约
 * （user / ai / tool / context-manager、ok / error / bg-running ...），
 * 转换与未知值兜底放在 {@code DtoMapper} 里，领域模型不感知序列化格式。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record MessageDto(@JsonProperty("role") String role,
                         @JsonProperty("text") String text,
                         @JsonProperty("time") long time,
                         @JsonProperty("name") String toolName,
                         @JsonProperty("args") String toolArgs,
                         @JsonProperty("status") String toolStatus,
                         @JsonProperty("callId") String callId,
                         @JsonProperty("thinking") String thinking,
                         @JsonProperty("message_id") String messageId,
                         @JsonProperty("state") String state) {
}
