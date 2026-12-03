package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 会话元数据条目（history.json 的 conversations 元素）。
 *
 * <p>消息正文不在这里：每个会话的消息单独落在 sessions/&lt;会话id&gt;，
 * 启动只读这份索引，首次触达某会话时才读它的消息文件。</p>
 *
 * <p>null 字段不写键 —— 等价于旧实现里"有值才 put"的条件分支。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConversationDto(@JsonProperty("id") String id,
                              @JsonProperty("title") String title,
                              @JsonProperty("createdAt") long createdAt,
                              @JsonProperty("updatedAt") long updatedAt,
                              @JsonProperty("pinned") boolean pinned,
                              /** 缺键 = 默认工作区（没绑过工作区） */
                              @JsonProperty("workspace") String workspace,
                              /** 缺键 = 没记录（没发过消息），随会话落盘 */
                              @JsonProperty("model") String model,
                              @JsonProperty("modelProfile") String modelProfile,
                              /** 存枚举名，读回来做宽容解析（未知名当未记录） */
                              @JsonProperty("reasoningEffort") String reasoningEffort,
                              @JsonProperty("agentMode") String agentMode,
                              @JsonProperty("usage") UsageDto usage) {
}
