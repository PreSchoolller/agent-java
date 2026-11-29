package io.github.preschoolller.agentjava.frontend.adapter;

import io.github.preschoolller.agentjava.core.records.ModelView;

/**
 * 设置面板「模型服务」页里单条模型的编辑副本。
 *
 * <p>投影 {@link ModelView} 是只读 record，而面板要就地改字段（名字失焦提交、参数区勾选即时生效），
 * 所以编辑期用这份可变 draft 承载；保存时 {@link #toView()} 折回投影。
 *
 * <p>上下文窗口保留"只收纯数字"的编辑规则：非法值不写进 draft，面板据此把输入框回滚成旧值
 * （{@code setCtxWindow} 后紧跟一次 getText）。其余字段不做校验——合法性由 core 落盘时兜底，
 * 在这里重复一遍只会出现两套规则。
 */
public final class ModelDraft {

    private String name;
    private String ctxWindow = "";
    private String maxOutput = "";
    /** 默认推理等级：ReasoningEffortEnum 的枚举名，空 = 跟随对话当前选择 */
    private String reasoning = "";
    private boolean text = true;
    private boolean image = false;

    public ModelDraft(String name) {
        this.name = name;
    }

    public static ModelDraft from(ModelView view) {
        ModelDraft draft = new ModelDraft(view.name());
        draft.ctxWindow = view.ctxWindow() == null ? "" : view.ctxWindow();
        draft.maxOutput = view.maxOutput() == null ? "" : view.maxOutput();
        draft.reasoning = view.reasoning() == null ? "" : view.reasoning();
        draft.text = view.text();
        draft.image = view.image();
        return draft;
    }

    public ModelView toView() {
        return new ModelView(name, ctxWindow, maxOutput, reasoning, text, image);
    }

    public ModelDraft copy() {
        ModelDraft copy = new ModelDraft(name);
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

    /** 空/纯数字才落值，非法输入保持原值（面板随后 getText 回滚显示） */
    public void setCtxWindow(String ctxWindow) {
        if (ctxWindow == null || ctxWindow.isBlank()) {
            this.ctxWindow = "";
            return;
        }
        String stripped = ctxWindow.strip();
        if (stripped.matches("\\d+")) {
            this.ctxWindow = stripped;
        }
    }

    public String getMaxOutput() {
        return maxOutput;
    }

    public void setMaxOutput(String maxOutput) {
        this.maxOutput = maxOutput == null ? "" : maxOutput.strip();
    }

    public String getReasoning() {
        return reasoning;
    }

    public void setReasoning(String reasoning) {
        this.reasoning = reasoning == null ? "" : reasoning;
    }

    public boolean isText() {
        return text;
    }

    public void setText(boolean text) {
        this.text = text;
    }

    public boolean isImage() {
        return image;
    }

    public void setImage(boolean image) {
        this.image = image;
    }
}
