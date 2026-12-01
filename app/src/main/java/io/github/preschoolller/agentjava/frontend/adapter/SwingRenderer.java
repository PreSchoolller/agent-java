package io.github.preschoolller.agentjava.frontend.adapter;

import io.github.preschoolller.agentjava.core.enums.ToolState;
import io.github.preschoolller.agentjava.core.events.ConfigChanged;
import io.github.preschoolller.agentjava.core.events.GapDetected;
import io.github.preschoolller.agentjava.core.events.HostRequestClosed;
import io.github.preschoolller.agentjava.core.events.HostRequestOpened;
import io.github.preschoolller.agentjava.core.events.MessageAppended;
import io.github.preschoolller.agentjava.core.events.MessageCompleted;
import io.github.preschoolller.agentjava.core.events.MessageDelta;
import io.github.preschoolller.agentjava.core.events.MessageRemoved;
import io.github.preschoolller.agentjava.core.events.Notice;
import io.github.preschoolller.agentjava.core.events.NoticeLevel;
import io.github.preschoolller.agentjava.core.events.RegenerateRejected;
import io.github.preschoolller.agentjava.core.events.RoundCancelled;
import io.github.preschoolller.agentjava.core.events.RoundFailed;
import io.github.preschoolller.agentjava.core.events.RoundFinished;
import io.github.preschoolller.agentjava.core.events.RoundStarted;
import io.github.preschoolller.agentjava.core.events.SessionCreated;
import io.github.preschoolller.agentjava.core.events.SessionPinned;
import io.github.preschoolller.agentjava.core.events.SessionRemoved;
import io.github.preschoolller.agentjava.core.events.SessionRenamed;
import io.github.preschoolller.agentjava.core.events.StateEvent;
import io.github.preschoolller.agentjava.core.events.ToolArgsDelta;
import io.github.preschoolller.agentjava.core.events.ToolStateChanged;
import io.github.preschoolller.agentjava.core.events.UserMessageConfirmed;
import io.github.preschoolller.agentjava.core.events.UserMessageRejected;
import io.github.preschoolller.agentjava.core.interfaces.AgentApp;
import io.github.preschoolller.agentjava.core.interfaces.EventListener;
import io.github.preschoolller.agentjava.core.interfaces.HostRequests;
import io.github.preschoolller.agentjava.frontend.gui.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 前端渲染器：只消费 {@link AgentApp} 的事件流，只调 {@link AgentApp} 的命令。
 *
 * <p>不认识 core 的任何实现类，也不写会话仓库——需要落库的内容由 core 写完，
 * 再以事件或投影送达。所有 Window 调用统一切 EDT。
 *
 * <p>覆盖：消息上屏与增量、工具卡、审批、生成态、用量、通知、错误、侧栏刷新
 * （会话列表与历史都由 {@code snapshot()/session()} 供数，本类只负责在事件到达时喊刷新）。
 */
public final class SwingRenderer implements EventListener {

    private static final Logger LOG = LoggerFactory.getLogger(SwingRenderer.class);

    private final Window window;
    /** 审批回填用；null = 内核实现尚未就绪，整个前端只读 */
    private final AgentApp app;

    private final Map<String, Window.AiStream> aiStreams = new ConcurrentHashMap<>();
    private final Map<String, Window.ToolCallHandle> toolCards = new ConcurrentHashMap<>();
    /** 会话内 callId → messageId：审批事件只带 callId，得先换回卡片 */
    private final Map<String, String> callIds = new ConcurrentHashMap<>();
    /** 待审批请求 requestId → 卡片键：关闭事件只带 requestId，同样得先换回卡片 */
    private final Map<String, String> approvals = new ConcurrentHashMap<>();

    public SwingRenderer(Window window, AgentApp app) {
        this.window = window;
        this.app = app;
    }

    @Override
    public void onEvent(StateEvent event) {
        try {
            dispatch(event);
        } catch (Throwable throwable) {
            // 渲染问题不能打断事件分发线程：吞掉并提示，后续事件继续
            later(() -> window.showNotice(event.sessionId(), "界面渲染异常：" + throwable));
        }
    }

    private void dispatch(StateEvent event) {
        if (event instanceof MessageAppended appended) {
            appended(appended);
        } else if (event instanceof MessageDelta delta) {
            delta(delta);
        } else if (event instanceof MessageCompleted completed) {
            // 句柄的注册发生在 EDT，收尾也必须排进同一队列，否则可能先 remove 后 put
            later(() -> {
                Window.AiStream stream = aiStreams.remove(key(completed.sessionId(), completed.messageId()));
                if (stream != null) {
                    stream.finish();
                }
            });
        } else if (event instanceof ToolStateChanged changed) {
            toolState(changed);
        } else if (event instanceof ToolArgsDelta argsDelta) {
            toolArgs(argsDelta);
        } else if (event instanceof HostRequestOpened opened) {
            approval(opened);
        } else if (event instanceof HostRequestClosed closed) {
            approvalClosed(closed);
        } else if (event instanceof RoundStarted started) {
            later(() -> window.setConversationGenerating(started.sessionId(), true));
        } else if (event instanceof RoundFinished finished) {
            later(() -> {
                // 用量是会话级的：后台会话收轮不得盖掉显示中会话的胶囊（切回会话由投影恢复）
                if (finished.usage() != null
                        && finished.sessionId() != null
                        && finished.sessionId().equals(window.getActiveSessionId())) {
                    window.setUsageInfo(ViewAdapter.usageLabel(finished.usage()));
                }
                if (finished.chainEnded()) {
                    window.setConversationGenerating(finished.sessionId(), false);
                }
            });
        } else if (event instanceof RoundFailed failed) {
            later(() -> {
                window.setConversationGenerating(failed.sessionId(), false);
                window.showNotice(failed.sessionId(), "生成失败：" + failed.reason());
            });
        } else if (event instanceof RoundCancelled cancelled) {
            later(() -> window.setConversationGenerating(cancelled.sessionId(), false));
        } else if (event instanceof UserMessageRejected rejected) {
            // 发送时输入框已清空：把留底的原文放回去，别吞字（见 Window.onUserMessageRejected）
            later(() -> window.onUserMessageRejected(rejected.sessionId(), rejected.reason()));
        } else if (event instanceof UserMessageConfirmed confirmed) {
            later(() -> window.onUserMessageConfirmed(confirmed.sessionId()));
        } else if (event instanceof RegenerateRejected rejected) {
            later(() -> {
                // 本机"重新生成"是先摘卡后发命令：被拒就把卡片按投影捞回来，别留一个空洞
                if (rejected.sessionId() != null && rejected.sessionId().equals(window.getActiveSessionId())) {
                    window.loadSession(rejected.sessionId());
                }
                window.showNotice(rejected.sessionId(),
                        "无法重新生成：" + (rejected.reason() == null ? "核心拒绝" : rejected.reason()));
            });
        } else if (event instanceof MessageRemoved removed) {
            forgetMessage(removed.sessionId(), removed.messageId());
            later(() -> window.removeMessageCard(removed.sessionId(), removed.messageId()));
        } else if (event instanceof Notice notice) {
            later(() -> notice(notice));
        } else if (event instanceof SessionRemoved removed) {
            forgetSession(removed.sessionId()); // 句柄随会话一起回收，别留在 map 里长草
            later(window::refreshSessions);
        } else if (event instanceof SessionCreated || event instanceof SessionRenamed
                || event instanceof SessionPinned) {
            later(window::refreshSessions);
        } else if (event instanceof GapDetected gap) {
            // 缺口 = 一批事件永远拿不到了（埋进回放窗口外）：增量补不回来，按最新投影整体重建。
            // 不重建的话界面会停在半截状态，而且后续增量落在一张与投影不一致的卡上。
            later(() -> {
                window.showNotice(null, "事件流出现缺口（since=" + gap.sinceSeq() + "），已按最新状态重新同步");
                window.resyncFromSnapshot();
            });
        } else if (event instanceof ConfigChanged) {
            // 明确不接：配置面板保存即有回执，不必重拉。
            // 显式列出，让下面那条兜底日志只为“新加事件忘了接”响起
        } else {
            // StateEvent 是 sealed，但 release 17 还没有穷举 switch（21 才有），漏接编译器不报
            LOG.warn("未处理的状态事件：{}", event.getClass().getSimpleName());
        }
    }

    /** 单条消息被删：摘掉它的流句柄/工具卡/审批索引（卡片由 Window 按 messageId 摘） */
    private void forgetMessage(String sessionId, String messageId) {
        String key = key(sessionId, messageId);
        aiStreams.remove(key);
        toolCards.remove(key);
        callIds.values().removeIf(key::equals);
        approvals.values().removeIf(key::equals);
    }

    /** 会话被删：把该会话的流句柄/工具卡/审批索引一并丢掉（键都是 sessionId/messageId 拼的） */
    private void forgetSession(String sessionId) {
        String prefix = sessionId + "/";
        aiStreams.keySet().removeIf(key -> key.startsWith(prefix));
        toolCards.keySet().removeIf(key -> key.startsWith(prefix));
        callIds.keySet().removeIf(key -> key.startsWith(prefix));
        approvals.values().removeIf(key -> key.startsWith(prefix));
    }

    // ---------- 消息 ----------

    private void appended(MessageAppended appended) {
        String sessionId = appended.sessionId();
        Message message = ViewAdapter.message(appended.message());
        if (message == null) {
            return;
        }
        String cardKey = key(sessionId, message.messageId());
        if (message.isToolCall()) {
            later(() -> {
                if (toolCards.containsKey(cardKey)) {
                    return; // 重复的 MessageAppended：句柄与卡片都已就位（Window 侧还会按 id 复用卡片）
                }
                Window.ToolCallHandle handle = window.openToolCard(sessionId, message);
                toolCards.put(cardKey, handle);
                if (message.callId() != null) {
                    callIds.put(key(sessionId, message.callId()), message.messageId());
                }
            });
        } else if (Message.ROLE_USER.equals(message.role())) {
            later(() -> window.showUserMessage(sessionId, message)); // Window 内按 messageId 幂等
        } else {
            later(() -> {
                if (aiStreams.containsKey(cardKey)) {
                    return; // 同上：流还在跑，别用新句柄盖掉它攒下的正文
                }
                aiStreams.put(cardKey, window.openAiCard(sessionId, message));
            });
        }
    }

    private void delta(MessageDelta delta) {
        boolean hasText = delta.textDelta() != null && !delta.textDelta().isEmpty();
        boolean hasThinking = delta.thinkingDelta() != null && !delta.thinkingDelta().isEmpty();
        if (!hasText && !hasThinking) {
            return;
        }
        // 句柄在 EDT 上注册：读取也进同一队列，保证 Appended 先于 Delta 生效
        later(() -> {
            Window.AiStream stream = aiStreams.get(key(delta.sessionId(), delta.messageId()));
            if (stream == null) {
                return;
            }
            if (hasThinking) {
                stream.appendThinking(delta.thinkingDelta());
            }
            if (hasText) {
                stream.appendChunk(delta.textDelta());
            }
        });
    }

    // ---------- 工具 ----------

    private void toolState(ToolStateChanged changed) {
        if (changed.state() == ToolState.BG_RUNNING) {
            return; // 提交后台时建的卡已经是这个态
        }
        boolean success = changed.state() == ToolState.OK || changed.state() == ToolState.BG_DONE;
        String result = changed.resultText() == null ? "" : changed.resultText();
        later(() -> {
            Window.ToolCallHandle handle = toolCards.get(key(changed.sessionId(), changed.messageId()));
            if (handle == null) {
                return;
            }
            if (changed.state() == ToolState.RUNNING) {
                handle.markExecuting();
            } else {
                // 终态以事件里的完整参数为准：增量丢过（缺口/重连）也不会留下半截参数
                handle.finish(result, success, changed.argsSummary());
            }
        });
    }

    /** 参数增量：卡片句柄内部有 120ms 合并，这里只负责换到对应卡片 */
    private void toolArgs(ToolArgsDelta delta) {
        later(() -> {
            Window.ToolCallHandle handle = toolCards.get(key(delta.sessionId(), delta.messageId()));
            if (handle != null) {
                handle.appendArgs(delta.delta());
            }
        });
    }

    private void approval(HostRequestOpened opened) {
        if (app == null) {
            return;
        }
        HostRequests.Request request = opened.request();
        later(() -> {
            String messageId = callIds.get(key(opened.sessionId(), request.callId()));
            Window.ToolCallHandle handle = messageId == null ? null
                    : toolCards.get(key(opened.sessionId(), messageId));
            if (handle == null) {
                // 找不到卡片（会话已切走/卡还没建）：当成拒绝，别让 core 挂到超时
                app.answer(request.requestId(), new HostRequests.Reject("no card"));
                return;
            }
            approvals.put(request.requestId(), key(opened.sessionId(), messageId));
            CompletableFuture<Boolean> decision = new CompletableFuture<>();
            decision.whenComplete((approved, error) -> app.answer(request.requestId(),
                    approved != null && approved ? new HostRequests.Approve()
                            : new HostRequests.Reject(error == null ? "user" : "cancelled")));
            handle.requestApproval(decision);
        });
    }

    /** 审批关闭（超时/取消/已答复）：把卡片上的待确认态收掉，别让"允许/拒绝"留在那儿没人响应 */
    private void approvalClosed(HostRequestClosed closed) {
        String cardKey = approvals.remove(closed.requestId());
        if (cardKey == null) {
            return; // 没挂过卡：打开时就已按拒绝处理
        }
        later(() -> {
            Window.ToolCallHandle handle = toolCards.get(cardKey);
            if (handle != null) {
                handle.closeApproval();
            }
        });
    }

    // ---------- 通知 ----------

    private void notice(Notice notice) {
        // 核心的错误通知有的已自带 "Error: " 前缀（AgentLoop 的两条流式错误），别再叠一层
        String text = notice.text() == null ? "" : notice.text();
        if (notice.level() == NoticeLevel.ERROR && !text.regionMatches(true, 0, "Error", 0, 5)) {
            text = "Error: " + text;
        }
        window.showNotice(notice.sessionId(), text);
    }

    // ---------- 线程 ----------

    private static void later(Runnable action) {
        SwingUtilities.invokeLater(action);
    }

    private static String key(String sessionId, String messageId) {
        return sessionId + "/" + messageId;
    }
}
