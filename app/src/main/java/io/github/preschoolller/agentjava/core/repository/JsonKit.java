package io.github.preschoolller.agentjava.core.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectWriter;
import io.github.preschoolller.agentjava.spi.common.Constants;

/**
 * JSON 门面：只做「字符串 ↔ 对象」，不承载任何落盘结构。
 * 落盘形状在 {@code core.repository.dto} 里用注解声明，转换在 {@link DtoMapper} 里。
 */
public final class JsonKit {

    /** 缩进输出的 writer 只建一次：每次落盘都 new 一个等于把 writer 缓存全丢掉。 */
    private static final ObjectWriter PRETTY_WRITER =
            Constants.getObjectMapper().writerWithDefaultPrettyPrinter();

    private JsonKit() {
    }

    public static <R> R parse(String jsonStr, Class<R> rclass) {
        try {
            return Constants.getObjectMapper().readValue(jsonStr, rclass);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    public static <R> R parse(String jsonStr, TypeReference<R> typeRef) {
        try {
            return Constants.getObjectMapper().readValue(jsonStr, typeRef);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    public static String toJsonString(Object obj) {
        try {
            return Constants.getObjectMapper().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    /** 落后盘文件用（人可读）；settings.properties 里的值仍走紧凑格式。 */
    public static String toPrettyJsonString(Object obj) {
        try {
            return PRETTY_WRITER.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }
}
