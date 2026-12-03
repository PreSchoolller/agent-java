package io.github.preschoolller.agentjava.core.repository.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 模型目录条目的落盘形态（settings.properties 里 modelsMeta 的数组元素）。
 *
 * <p>键名与顺序刻意与旧实现一致，改这里等于改用户设置文件的格式。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"name", "ctxWindow", "maxOutput", "reasoning", "text", "image"})
public record ModelMetaDto(@JsonProperty("name") String name,
                           @JsonProperty("ctxWindow") String ctxWindow,
                           @JsonProperty("maxOutput") String maxOutput,
                           @JsonProperty("reasoning") String reasoning,
                           @JsonProperty("text") boolean text,
                           @JsonProperty("image") boolean image) {

    /** 缺键时的默认值与领域模型的字段初值保持一致（text=true / image=false / 其余空串）。 */
    public static ModelMetaDto defaults(String name) {
        return new ModelMetaDto(name, "", "", "", true, false);
    }
}
