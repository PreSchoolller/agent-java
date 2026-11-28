package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.core.converter.RecordConverter;
import io.github.preschoolller.agentjava.core.enums.AgentMode;
import io.github.preschoolller.agentjava.core.enums.ReasoningEffort;
import io.github.preschoolller.agentjava.core.events.ConfigChanged;
import io.github.preschoolller.agentjava.core.events.StateEvent;
import io.github.preschoolller.agentjava.core.interfaces.RuntimeConfig;
import io.github.preschoolller.agentjava.core.records.McpServerView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.core.repository.AppSettings;
import io.github.preschoolller.agentjava.core.repository.ConversationRepository;
import io.github.preschoolller.agentjava.core.repository.Profile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class RuntimeConfigImpl implements RuntimeConfig {

    private static final Logger LOG = LoggerFactory.getLogger(RuntimeConfigImpl.class);

    private final EventPublisher eventPublisher;
    private final AppSettings appSettings;

    public RuntimeConfigImpl(ConversationRepository repo, EventPublisher appEventsImpl) {
        this.eventPublisher = appEventsImpl;
        appSettings = AppSettings.get();
    }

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
            return;
        }
        LinkedHashMap<String, Profile> storage = appSettings.copyProfiles();
        Map<String, Profile> replacement = new LinkedHashMap<>();
        for (ProfileView view : profiles) {
            if (nameIllegal(view.name())) {
                continue;
            }
            replacement.put(view.name(), RecordConverter.toProfile(view, storage.get(view.name())));
        }
        StateEvent published = eventPublisher.publish(seq -> {
            appSettings.applyProfiles(replacement);
            return new ConfigChanged("profiles", null, seq);
        });
        if (published == null) {
            LOG.warn("Filed to publish profile changed event");
        }
    }

    private boolean nameIllegal(String name) {
        if (name == null || name.isBlank()) {
            return true;
        }
        return false;
    }

    @Override
    public String activeProviderName(String apiType) {
        return appSettings.getActiveProviderName(apiType);
    }

    @Override
    public void setActiveProviderName(String apiType, String name) {
        eventPublisher.publish(seq -> {
            appSettings.setActiveProviderName(apiType, name);
            return new ConfigChanged("activeProviderName", null, seq);
        });
    }

    @Override
    public String activeContextHandler() {
        return appSettings.getActiveContextHandler();
    }

    @Override
    public void setActiveContextHandler(String name) {
        eventPublisher.publish(seq -> {
            appSettings.setActiveContextHandler(name);
            return new ConfigChanged("activeContextHandler", null, seq);
        });
    }

    @Override
    public List<String> enabledTools() {
        return List.of();
    }

    @Override
    public void setEnabledTools(List<String> names) {

    }

    @Override
    public List<ReasoningEffort> reasoningEfforts() {
        return List.of();
    }

    @Override
    public List<AgentMode> agentModes() {
        return List.of();
    }

    @Override
    public ReasoningEffort defaultEffort() {
        return null;
    }

    @Override
    public void setDefaultEffort(ReasoningEffort effort) {

    }

    @Override
    public AgentMode defaultMode() {
        return null;
    }

    @Override
    public void setDefaultMode(AgentMode mode) {

    }

    @Override
    public String toolProperty(String toolId, String key) {
        return "";
    }

    @Override
    public void setToolProperty(String toolId, String key, String value) {

    }

    @Override
    public List<McpServerView> mcpServers() {
        return List.of();
    }

    @Override
    public void setMcpServers(List<McpServerView> servers) {

    }

    @Override
    public String pluginInput(String pluginName) {
        return "";
    }

    @Override
    public void setPluginInput(String pluginName, String input) {

    }

    @Override
    public String defaultWorkspace() {
        return "";
    }

    @Override
    public String normalizeWorkspace(String raw) {
        return "";
    }
}
