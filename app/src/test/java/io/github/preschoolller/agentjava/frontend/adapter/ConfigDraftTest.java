package io.github.preschoolller.agentjava.frontend.adapter;

import io.github.preschoolller.agentjava.core.records.McpServerView;
import io.github.preschoolller.agentjava.core.records.ModelView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置投影 ↔ 编辑 draft 的往返：设置面板把 {@link ProfileView} / {@link McpServerView} 摊成可编辑副本，
 * 保存时再收回去，字段不能丢；密钥类字段按「空白 = 不更改」处理。
 *
 * <p>这条往返是设置面板唯一的"编辑模型"契约，面板本身只负责把控件值搬进 draft。
 */
class ConfigDraftTest {

    @Test
    void profileRoundTripKeepsEveryField() {
        ProfileView view = new ProfileView("主方案", "messages", "http://127.0.0.1:11434/v1",
                "sk-secret", "claude",
                List.of(new ModelView("claude", "200000", "8192", "HIGH", true, true)),
                0.3, 4096, "你是助手");

        ProfileDraft draft = ProfileDraft.from(view);
        ProfileView back = draft.toView("主方案");

        assertEquals("主方案", back.name());
        assertEquals("sk-secret", back.key(), "非空密钥原样提交");
        assertEquals("http://127.0.0.1:11434/v1", back.backendUrl());
        assertEquals("messages", back.apiType());
        assertEquals("claude", back.model());
        assertEquals(0.3, back.temperature(), 0.0001);
        assertEquals(4096, back.maxTokens());
        assertEquals("你是助手", back.systemPrompt());
        assertEquals(1, back.models().size());
        assertEquals("200000", back.models().get(0).ctxWindow());
        assertEquals("HIGH", back.models().get(0).reasoning());
        assertTrue(back.models().get(0).image());
        assertTrue(draft.containsModel("claude"));
        assertTrue(!draft.containsModel("不存在的模型"));
    }

    @Test
    void blankKeyMeansUnchanged() {
        ProfileView view = new ProfileView("方案", "response", "http://x", null,
                "m", List.of(new ModelView("m", "", "", "", true, false)), 0.7, 2048, "");
        // 投影不回传密钥时面板留空，保存不能把它当成「清空」
        assertEquals("", ProfileDraft.from(view).getKey());
        assertNull(ProfileDraft.from(view).toView("方案").key());

        ProfileDraft touched = ProfileDraft.from(view);
        touched.setKey("   ");
        assertNull(touched.toView("方案").key(), "空白 = 不改已落库的值");
        touched.setKey(" sk-new ");
        assertEquals(" sk-new ", touched.toView("方案").key(), "非空原样提交（strip 由落盘侧定）");
    }

    @Test
    void profileCopyIsDeep() {
        ProfileDraft draft = ProfileDraft.from(new ProfileView("A", "response", "http://a", null, "m",
                List.of(new ModelView("m", "", "", "", true, false)), 0.7, 2048, ""));
        ProfileDraft copy = draft.copy();
        copy.setBackendUrl("http://b");
        copy.getModels().get(0).setName("m2");

        assertEquals("http://a", draft.getBackendUrl(), "改副本不动原件");
        assertEquals("m", draft.getModels().get(0).getName(), "模型目录也是深拷贝（新建方案复制参数用）");
    }

    @Test
    void modelCtxWindowOnlyTakesDigits() {
        ModelDraft draft = new ModelDraft("m");
        draft.setCtxWindow(" 128000 ");
        assertEquals("128000", draft.getCtxWindow());
        draft.setCtxWindow("12k"); // 非法值不落，面板据此回滚输入框
        assertEquals("128000", draft.getCtxWindow());
        draft.setCtxWindow("   ");
        assertEquals("", draft.getCtxWindow(), "空白 = 清除");
    }

    @Test
    void mcpRoundTripKeepsEveryField() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("TOKEN", "abc");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer x");
        McpServerView view = new McpServerView("本地", "stdio", "modern", false, "npx",
                List.of("-y", "@modelcontextprotocol/server"), env, "http://127.0.0.1:3000/mcp", headers);

        McpServerView back = McpServerDraft.from(view).toView();

        assertEquals("本地", back.name());
        assertEquals("stdio", back.transport());
        assertEquals("modern", back.protocol());
        assertEquals(false, back.enabled());
        assertEquals("npx", back.command());
        assertEquals(List.of("-y", "@modelcontextprotocol/server"), back.args());
        assertEquals("abc", back.env().get("TOKEN"));
        assertEquals("http://127.0.0.1:3000/mcp", back.url());
        assertEquals("Bearer x", back.headers().get("Authorization"));
    }

    @Test
    void mcpTransportAndProtocolFallBack() {
        McpServerDraft draft = new McpServerDraft();
        assertEquals(McpServerDraft.TRANSPORT_HTTP, draft.getTransport(), "新条目默认 http");
        assertEquals(McpServerDraft.PROTOCOL_LEGACY, draft.getProtocol());

        draft.setTransport("乱写");
        draft.setProtocol(null);
        assertEquals(McpServerDraft.TRANSPORT_HTTP, draft.getTransport(), "非法传输方式回落 http");
        assertEquals(McpServerDraft.PROTOCOL_LEGACY, draft.getProtocol(), "非法协议代回落 legacy");
    }

    @Test
    void findModelScansAllProfiles() {
        ProfileView first = new ProfileView("A", "response", "", null, "x",
                List.of(new ModelView("x", "", "", "", true, false)), 0.7, 2048, "");
        ProfileView second = new ProfileView("B", "messages", "", null, "y",
                List.of(new ModelView("y", "", "8192", "LOW", true, false)), 0.7, 2048, "");
        assertEquals("LOW", ViewAdapter.findModel(List.of(first, second), "y").reasoning());
        assertNull(ViewAdapter.findModel(List.of(first, second), "不存在"));
    }
}
