package io.github.preschoolller.agentjava.core.repository;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;

/**
 * 单个模型的元数据（设置面板"模型目录"维护）。
 * 名字是服务端标识（发给后端的 model 参数）；其余是这份模型的能力档案：
 * 上下文窗口是纯数字 token 数（消费方 Profile.getModelCtxWindow 是 Integer.parseInt 直读，
 * 空=未设置；最大输出 token 数先落盘存档（自由文本，空=未设置），消费方接入再定解析；
 * 图片输入能力同理（当前会话还不发图片）。
 * 默认推理等级接了输出区：选中该模型时思考强度下拉自动带出（空=跟随对话当前选择），
 * 取值是 ReasoningEffortEnum 的枚举名。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelMeta {

    @JsonProperty("name")
    private String name;
    /** 上下文窗口（纯数字 token 数，空=未设置）；非法值不入库见 setCtxWindow */
    @JsonProperty("ctxWindow")
    private String ctxWindow = "";
    /** 最大输出 token 数（自由文本，空=未设置） */
    @JsonProperty("maxOutput")
    private String maxOutput = "";
    /** 默认推理等级：ReasoningEffortEnum 的枚举名，空 = 跟随对话当前选择 */
    @JsonProperty("reasoning")
    private String reasoning = "";
    /** 输入能力：文本（模型至少能收文本，默认有） */
    @JsonProperty("text")
    private boolean text = true;
    /** 输入能力：图片（当前会话还不发图片，先存档） */
    @JsonProperty("image")
    private boolean image = false;

    public ModelMeta() {
    }

    public ModelMeta(String name) {
        this.name = name;
    }

    public ModelMeta copy() {
        ModelMeta copy = new ModelMeta(name);
        copy.ctxWindow = ctxWindow;
        copy.maxOutput = maxOutput;
        copy.reasoning = reasoning;
        copy.text = text;
        copy.image = image;
        return copy;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCtxWindow() {
        return ctxWindow;
    }

    /** 空串/纯数字才是合法上下文窗口值（null/空白=未设置算合法，是清除语义） */
    @JsonIgnore
    public static boolean isValidCtxWindow(String value) {
        return value != null && value.matches("\\d+");
    }

    /**
     * 上下文窗口只接受纯数字 token 数（两侧空白 strip）：消费方 Profile.getModelCtxWindow
     * 是 Integer.parseInt 直读，非法值忽略保持原值（不静默洗掉旧落盘的自由文本，回滚显示由设置面板负责）。
     */
    public void setCtxWindow(String ctxWindow) {
        if (ctxWindow == null || ctxWindow.isBlank()) {
            this.ctxWindow = "";
            return;
        }
        String stripped = ctxWindow.strip();
        if (isValidCtxWindow(stripped)) {
            this.ctxWindow = stripped;
        }
    }

    public String getMaxOutput() {
        return maxOutput;
    }

    public void setMaxOutput(String maxOutput) {
        this.maxOutput = maxOutput;
    }

    public String getReasoning() {
        return reasoning;
    }

    public void setReasoning(String reasoning) {
        this.reasoning = reasoning;
    }

    /** 推理等级是枚举名字符串；非法值回落 ""（跟随对话） */
    public String normalizedReasoning() {
        for (ReasoningEffortEnum effort : ReasoningEffortEnum.values()) {
            if (effort.name().equals(reasoning)) {
                return reasoning;
            }
        }
        return "";
    }

    @JsonIgnore
    public boolean isText() {
        return text;
    }

    public void setText(boolean text) {
        this.text = text;
    }

    @JsonIgnore
    public boolean isImage() {
        return image;
    }

    public void setImage(boolean image) {
        this.image = image;
    }
}
