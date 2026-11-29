package io.github.preschoolller.agentjava.frontend.adapter;

import io.github.preschoolller.agentjava.core.records.McpServerView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 设置面板「MCP」页里一条服务器配置的编辑副本。
 *
 * <p>投影 {@link McpServerView} 是只读 record，而面板要就地改字段、保存前还得攒着（取消即丢弃），
 * 所以编辑期用这份可变 draft；保存时 {@link #toView()} 折回投影整表提交。
 *
 * <p>授权类请求头/环境变量读侧本来就不回传（{@code RecordConverter} 按名字剔除），
 * 所以这里拿到的 env/headers 天然是"可见部分"；提交后由 core 按同名条目把密钥补回去，
 * 前端不做合并——它根本看不到那些值。
 *
 * <p>取值域常量与 {@code core.repository.McpServer} 一一对应：投影里没有"有哪些传输方式"这一面，
 * 下拉框只能靠这份字面量。新增传输方式/协议代时两侧要一起改（core 是数据的唯一所有者）。
 */
public final class McpServerDraft {

    public static final String TRANSPORT_STDIO = "stdio";
    public static final String TRANSPORT_HTTP = "http";
    public static final List<String> TRANSPORTS = List.of(TRANSPORT_STDIO, TRANSPORT_HTTP);

    public static final String PROTOCOL_LEGACY = "legacy";
    public static final String PROTOCOL_MODERN = "modern";
    public static final List<String> PROTOCOLS = List.of(PROTOCOL_LEGACY, PROTOCOL_MODERN);

    private String name = "";
    private String transport = TRANSPORT_HTTP;
    private String protocol = PROTOCOL_LEGACY;
    private boolean enabled = true;
    private String command = "";
    private List<String> args = List.of();
    private Map<String, String> env = new LinkedHashMap<>();
    private String url = "";
    private Map<String, String> headers = new LinkedHashMap<>();

    public static McpServerDraft from(McpServerView view) {
        McpServerDraft draft = new McpServerDraft();
        draft.name = view.name() == null ? "" : view.name();
        draft.transport = view.transport() == null ? TRANSPORT_HTTP : view.transport();
        draft.protocol = view.protocol() == null ? PROTOCOL_LEGACY : view.protocol();
        draft.enabled = view.enabled();
        draft.command = view.command() == null ? "" : view.command();
        draft.args = view.args() == null ? List.of() : List.copyOf(view.args());
        draft.env = copyPairs(view.env());
        draft.url = view.url() == null ? "" : view.url();
        draft.headers = copyPairs(view.headers());
        return draft;
    }

    public McpServerView toView() {
        return new McpServerView(name, transport, protocol, enabled, command,
                List.copyOf(args), new LinkedHashMap<>(env), url, new LinkedHashMap<>(headers));
    }

    private static Map<String, String> copyPairs(Map<String, String> pairs) {
        return pairs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(pairs);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name.strip();
    }

    public String getTransport() {
        return transport;
    }

    /** 非法/空值回落到 http（List.of 不接受 null，先判空再 contains） */
    public void setTransport(String transport) {
        this.transport = transport != null && TRANSPORTS.contains(transport) ? transport : TRANSPORT_HTTP;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol != null && PROTOCOLS.contains(protocol) ? protocol : PROTOCOL_LEGACY;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCommand() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command == null ? "" : command.strip();
    }

    public List<String> getArgs() {
        return List.copyOf(args);
    }

    public void setArgs(List<String> args) {
        this.args = args == null ? List.of() : new ArrayList<>(args);
    }

    public Map<String, String> getEnv() {
        return new LinkedHashMap<>(env);
    }

    public void setEnv(Map<String, String> env) {
        this.env = copyPairs(env);
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url == null ? "" : url.strip();
    }

    public Map<String, String> getHeaders() {
        return new LinkedHashMap<>(headers);
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = copyPairs(headers);
    }
}
