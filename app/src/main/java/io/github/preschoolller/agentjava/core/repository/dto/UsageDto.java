package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 一轮流式回复的用量（落盘形态）。
 *
 * <p>用包装类型而不是 primitive：三个值必须同时存在才算有效用量，
 * 半截数据（旧文件/手工编辑缺键）在 {@code DtoMapper} 里被整体丢弃。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsageDto(@JsonProperty("input") Long input,
                       @JsonProperty("output") Long output,
                       @JsonProperty("elapsed") Double elapsed) {
}
