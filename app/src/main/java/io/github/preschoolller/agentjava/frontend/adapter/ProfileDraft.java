package io.github.preschoolller.agentjava.frontend.adapter;

import io.github.preschoolller.agentjava.core.records.ModelView;
import io.github.preschoolller.agentjava.core.records.ProfileView;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置面板「模型服务」页里一套配置方案的编辑副本。
 *
 * <p>投影 {@link ProfileView} 是只读 record，而面板要就地改字段、切方案时还得保留未保存的改动，
 * 所以编辑期用这份可变 draft 承载；保存时 {@link #toView(String)} 折回投影整表提交。
 *
 * <p>{@code key} 读侧不回传（{@link ProfileView#key()} 恒为 null），draft 里用空串表示「没碰」，
 * 折回投影时再转回 null——与 {@code RuntimeConfig.applyProfiles} 的「null = 沿用已落库的值」对齐。
 *
 * <p>这里不设默认参数、不做取值域校验：新建方案从已有方案 {@link #copy()}，合法性（名字唯一、
 * 非空方案表）由 core 兜底，重复一遍只会多一套会漂的规则。
 */
public final class ProfileDraft {

    /** API 类型（取值域由 {@code RuntimeConfig.apiTypes()} 给，这里只存值） */
    private String apiType;
    private String backendUrl = "";
    private String key = "";
    private String model = "";
    /** 模型目录（可变列表：面板的条目 UI 直接编辑这个列表里的 draft） */
    private List<ModelDraft> models = new ArrayList<>();
    private double temperature;
    private int maxTokens;
    private String systemPrompt = "";

    public static ProfileDraft from(ProfileView view) {
        ProfileDraft draft = new ProfileDraft();
        draft.apiType = view.apiType();
        draft.backendUrl = view.backendUrl() == null ? "" : view.backendUrl();
        draft.key = view.key() == null ? "" : view.key();
        draft.model = view.model() == null ? "" : view.model();
        draft.models = new ArrayList<>();
        if (view.models() != null) {
            for (ModelView model : view.models()) {
                draft.models.add(ModelDraft.from(model));
            }
        }
        draft.temperature = view.temperature();
        draft.maxTokens = view.maxTokens();
        draft.systemPrompt = view.systemPrompt() == null ? "" : view.systemPrompt();
        return draft;
    }

    /** 深拷贝（新建方案复制当前参数用） */
    public ProfileDraft copy() {
        ProfileDraft copy = new ProfileDraft();
        copy.apiType = apiType;
        copy.backendUrl = backendUrl;
        copy.key = key;
        copy.model = model;
        copy.models = new ArrayList<>();
        for (ModelDraft entry : models) {
            copy.models.add(entry.copy());
        }
        copy.temperature = temperature;
        copy.maxTokens = maxTokens;
        copy.systemPrompt = systemPrompt;
        return copy;
    }

    /** 折回投影：密钥空白转 null（= 不改已落库的值） */
    public ProfileView toView(String name) {
        List<ModelView> modelViews = new ArrayList<>();
        for (ModelDraft entry : models) {
            modelViews.add(entry.toView());
        }
        String submittedKey = key == null || key.isBlank() ? null : key;
        return new ProfileView(name, apiType, backendUrl, submittedKey, model,
                List.copyOf(modelViews), temperature, maxTokens, systemPrompt);
    }

    /** 模型目录里有没有这个名字（默认模型下拉的兜底判据） */
    public boolean containsModel(String modelName) {
        for (ModelDraft entry : models) {
            if (modelName != null && modelName.equals(entry.getName())) {
                return true;
            }
        }
        return false;
    }

    public String getApiType() {
        return apiType;
    }

    public void setApiType(String apiType) {
        this.apiType = apiType;
    }

    public String getBackendUrl() {
        return backendUrl;
    }

    public void setBackendUrl(String backendUrl) {
        this.backendUrl = backendUrl == null ? "" : backendUrl;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key == null ? "" : key;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model == null ? "" : model;
    }

    /** 模型目录的实时列表（面板直接改其中的 draft，不另开副本） */
    public List<ModelDraft> getModels() {
        return models;
    }

    public void setModels(List<ModelDraft> models) {
        this.models = models == null ? new ArrayList<>() : new ArrayList<>(models);
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public void setSystemPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
    }
}
