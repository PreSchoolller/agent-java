package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.backend.provider.ProviderFactory;
import io.github.preschoolller.agentjava.core.converter.RecordConverter;
import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.events.ConfigChanged;
import io.github.preschoolller.agentjava.core.events.StateEvent;
import io.github.preschoolller.agentjava.core.interfaces.RuntimeConfig;
import io.github.preschoolller.agentjava.core.records.McpServerView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.core.repository.AppSettings;
import io.github.preschoolller.agentjava.core.repository.McpServer;
import io.github.preschoolller.agentjava.core.repository.Profile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 运行时配置实现：数据落在 {@link AppSettings}（settings.properties），写命令一律
 * 「提交即生效」——改配置与发 {@link ConfigChanged} 在同一个发布单元里，随后落盘并通知
 * 既有监听者（如 McpManager 的名单重载）。
 *
 * <p>只做投影与校验，不做业务兜底：provider / 上下文处理器的名字是否有效由后端解析时回落，
 * 非法提交（空方案表、重名、名空白）整次拒绝，不静默洗配置。
 */
public class RuntimeConfigImpl implements RuntimeConfig {

    private static final Logger LOG = LoggerFactory.getLogger(RuntimeConfigImpl.class);

    /** 输入区思考强度下拉的取值域：ON/OFF 是兼容用的历史别名（老配置里可能出现），不单独出现在下拉里 */
    private static final List<ReasoningEffort> EFFORTS = List.of(
            ReasoningEffort.NO, ReasoningEffort.LOW, ReasoningEffort.MEDIUM,
            ReasoningEffort.HIGH, ReasoningEffort.ULTRA);

    private final EventPublisher eventPublisher;
    private final AppSettings appSettings;

    public RuntimeConfigImpl(EventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
        appSettings = AppSettings.get();
    }

    // —— 方案 ——

    @Override
    public List<ProfileView> profiles() {
        LinkedHashMap<String, Profile> profiles = appSettings.copyProfiles();
        return profiles.entrySet().stream()
                .map(entry -> RecordConverter.toProfileView(entry.getKey(), entry.getValue()))
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<String> apiTypes() {
        return Profile.API_TYPES;
    }

    @Override
    public void applyProfiles(List<ProfileView> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            LOG.warn("applyProfiles rejected: at least one profile is required");
            return;
        }
        LinkedHashMap<String, Profile> storage = appSettings.copyProfiles();
        Map<String, Profile> replacement = new LinkedHashMap<>();
        for (ProfileView view : profiles) {
            if (view == null || view.name() == null || view.name().isBlank()) {
                LOG.warn("applyProfiles rejected: null view or blank profile name");
                return;
            }
            if (replacement.containsKey(view.name())) {
                LOG.warn("applyProfiles rejected: duplicated profile name '{}'", view.name());
                return;
            }
            replacement.put(view.name(), RecordConverter.toProfile(view, storage.get(view.name())));
        }
        // AppSettings.applyProfiles 内部就 save + fireChanged，这里不再重复落盘（避免 MCP 名单重载两遍）
        publishConfig("profiles", () -> appSettings.applyProfiles(replacement), false);
    }

    // —— 全局单选 ——

    @Override
    public String activeProviderName(String apiType) {
        return appSettings.getActiveProviderName(apiType);
    }

    @Override
    public void setActiveProviderName(String apiType, String name) {
        if (apiType == null || !Profile.API_TYPES.contains(apiType)) {
            LOG.warn("setActiveProviderName rejected: unknown api type '{}'", apiType);
            return;
        }
        publishConfig("activeProviderName", () -> appSettings.setActiveProviderName(apiType, name));
        // 提交即生效：作废 active 缓存，下一次请求按落盘名单重新解析
        ProviderFactory.invalidateActiveProvider();
    }

    @Override
    public String activeContextHandler() {
        return appSettings.getActiveContextHandler();
    }

    @Override
    public void setActiveContextHandler(String name) {
        publishConfig("activeContextHandler", () -> appSettings.setActiveContextHandler(name));
    }

    // —— 工具与枚举取值域 ——

    /** null = 从未配置（全部启用）；空列表 = 显式全不启用 */
    @Override
    public List<String> enabledTools() {
        return appSettings.getEnabledTools();
    }

    @Override
    public void setEnabledTools(List<String> names) {
        publishConfig("enabledTools", () -> appSettings.setEnabledTools(names));
    }

    @Override
    public List<ReasoningEffort> reasoningEfforts() {
        return EFFORTS;
    }

    @Override
    public List<AgentMode> agentModes() {
        return List.of(AgentMode.values());
    }

    @Override
    public ReasoningEffort defaultEffort() {
        return RecordConverter.toReasoningEffort(appSettings.getDefaultReasoningEffort());
    }

    @Override
    public void setDefaultEffort(ReasoningEffort effort) {
        publishConfig("defaultEffort", () -> appSettings.setDefaultReasoningEffort(RecordConverter.toRepoReasoningEffort(effort)));
    }

    @Override
    public AgentMode defaultMode() {
        return RecordConverter.toAgentMode(appSettings.getDefaultAgentMode());
    }

    @Override
    public void setDefaultMode(AgentMode mode) {
        publishConfig("defaultMode", () -> appSettings.setDefaultAgentMode(RecordConverter.toRepoAgentMode(mode)));
    }

    @Override
    public String toolProperty(String toolId, String key) {
        return appSettings.getToolProperty(toolId, key);
    }

    @Override
    public void setToolProperty(String toolId, String key, String value) {
        publishConfig("toolProperty", () -> appSettings.setToolProperty(toolId, key, value));
    }

    // —— MCP ——

    @Override
    public List<McpServerView> mcpServers() {
        return appSettings.getMcpServers().stream()
                .map(RecordConverter::toMcpServerView)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public void setMcpServers(List<McpServerView> servers) {
        List<McpServerView> submitted = servers == null ? List.of() : servers;
        Set<String> names = new HashSet<>();
        for (McpServerView view : submitted) {
            if (view == null || view.name() == null || view.name().isBlank()) {
                LOG.warn("setMcpServers rejected: null entry or blank server name");
                return;
            }
            if (!names.add(view.name().strip())) {
                LOG.warn("setMcpServers rejected: duplicated server name '{}'", view.name());
                return;
            }
        }
        // 同名条目取旧值：授权类请求头/环境变量读侧被剔除，保存时要补回
        Map<String, McpServer> stored = new HashMap<>();
        for (McpServer server : appSettings.getMcpServers()) {
            stored.put(server.getName(), server);
        }
        List<McpServer> replacement = new ArrayList<>();
        for (McpServerView view : submitted) {
            replacement.add(RecordConverter.toMcpServer(view, stored.get(view.name().strip())));
        }
        publishConfig("mcpServers", () -> appSettings.setMcpServers(replacement));
    }

    // —— 插件 ——

    @Override
    public String pluginInput(String pluginName) {
        return appSettings.getPersistentPluginInput(pluginName);
    }

    @Override
    public void setPluginInput(String pluginName, String input) {
        if (pluginName == null || pluginName.isBlank()) {
            LOG.warn("setPluginInput rejected: blank plugin name");
            return;
        }
        // null 进不了 Properties：清除语义 = 存空串，解释权在插件侧
        publishConfig("pluginInput",
                () -> appSettings.setPersistentPluginInput(pluginName, input == null ? "" : input));
    }

    // —— 工作区 ——

    @Override
    public String defaultWorkspace() {
        return AppSettings.defaultWorkspace().toString();
    }

    @Override
    public String normalizeWorkspace(String raw) {
        return AppSettings.normalizeWorkspace(raw);
    }

    // —— 提交即生效的公共路径 ——

    private void publishConfig(String key, Runnable mutation) {
        publishConfig(key, mutation, true);
    }

    /**
     * 改配置与发 ConfigChanged 在同一个发布单元里（读投影的人要么看到改动前的状态和价值，
     * 要么看到改动后的），落盘与通知监听者跟在发布之后。
     *
     * @param persist false = 变更本身已经落盘并通知过（如 applyProfiles），别重复触发监听
     */
    private void publishConfig(String key, Runnable mutation, boolean persist) {
        StateEvent published = eventPublisher.publish(seq -> {
            mutation.run();
            return new ConfigChanged(key, null, seq);
        });
        if (published == null) {
            LOG.warn("failed to publish config change '{}'", key);
            return;
        }
        if (persist) {
            appSettings.save();
            appSettings.fireChanged();
        }
    }
}
