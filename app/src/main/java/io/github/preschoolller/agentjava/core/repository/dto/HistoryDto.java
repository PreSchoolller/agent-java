package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * history.json 的根结构：{"version":1,"conversations":[...]}。
 *
 * <p>version 存在的唯一目的是给字段迁移留入口：读到比当前更高的版本说明是更新版应用写的，
 * 直接拒绝加载而不是拿旧结构硬解。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record HistoryDto(@JsonProperty("version") int version,
                         @JsonProperty("conversations") List<ConversationDto> conversations) {
}
