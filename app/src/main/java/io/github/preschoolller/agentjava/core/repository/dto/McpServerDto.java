package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;
import java.util.Map;

/**
 * MCP 服务器配置条目的落盘形态（settings.properties 里 mcpServers 的数组元素）。
 *
 * <p>键名与顺序刻意与旧实现一致：name / transport / protocol / enabled / command /
 * args / env / url / headers。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"name", "transport", "protocol", "enabled", "command", "args", "env", "url", "headers"})
public record McpServerDto(@JsonProperty("name") String name,
                           @JsonProperty("transport") String transport,
                           @JsonProperty("protocol") String protocol,
                           @JsonProperty("enabled") boolean enabled,
                           @JsonProperty("command") String command,
                           @JsonProperty("args") List<String> args,
                           @JsonProperty("env") Map<String, String> env,
                           @JsonProperty("url") String url,
                           @JsonProperty("headers") Map<String, String> headers) {
}
