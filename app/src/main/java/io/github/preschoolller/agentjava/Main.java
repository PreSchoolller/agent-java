package io.github.preschoolller.agentjava;

import io.github.preschoolller.agentjava.backend.maintenance.ShutDownJob;
import io.github.preschoolller.agentjava.backend.maintenance.WarmUpStuff;
import io.github.preschoolller.agentjava.core.CoreApp;
import io.github.preschoolller.agentjava.frontend.SwingApp;

import java.lang.reflect.InvocationTargetException;

/**
 * 应用入口。前端经 {@link SwingApp} 启动，业务能力全部由 {@code core.interfaces.AgentApp} 提供，
 * 内核实现为 {@link CoreApp}。
 */
public class Main {

    /** 内核实例：Swing 前端与外部会话 API（插件经 WarmUpStuff 转调）共用同一份 */
    private static volatile CoreApp coreApp;

    public static void main(String[] args) {
        CoreApp app = new CoreApp();
        coreApp = app;
        SwingApp.start(app);
        Runtime.getRuntime().addShutdownHook(new Thread(ShutDownJob::clean));
        // 暂定这里执行。
        WarmUpStuff.warmup();
    }

    /**
     * 外部会话定位（dsh-shim 的 create 落点）：按 id 查找或创建，幂等。public 是给插件经
     * WarmUpStuff 的 AgentJavaSessionProvider 回调的。
     */
    public static String apiEnsureSession(String sessionId, String workspace)
            throws InterruptedException, InvocationTargetException {
        return requireCore().ensureSession(requireSessionId(sessionId), workspace);
    }

    /**
     * 外部注入（dsh-shim 的 prompt 落点）：会话不存在时按该 id 新建（workspace 为 null），
     * 再走与界面发送相同的 submit 链路。
     */
    public static String apiInject(String sessionId, String text)
            throws InterruptedException, InvocationTargetException {
        CoreApp app = requireCore();
        String id = requireSessionId(sessionId);
        if (app.ensureSession(id, null) == null) {
            return null;
        }
        app.submit(id, null, text);
        return id;
    }

    private static CoreApp requireCore() {
        CoreApp app = coreApp;
        if (app == null) {
            throw new IllegalStateException("核心尚未初始化");
        }
        return app;
    }

    private static String requireSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("sessionId 不能为空");
        }
        return sessionId;
    }
}
