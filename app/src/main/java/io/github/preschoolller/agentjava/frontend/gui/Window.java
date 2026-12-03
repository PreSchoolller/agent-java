package io.github.preschoolller.agentjava.frontend.gui;

import io.github.preschoolller.agentjava.core.enums.SessionStatus;
import io.github.preschoolller.agentjava.core.interfaces.AgentApp;
import io.github.preschoolller.agentjava.core.records.MessageView;
import io.github.preschoolller.agentjava.core.records.ModelView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.core.records.SessionSummary;
import io.github.preschoolller.agentjava.core.records.SessionView;
import io.github.preschoolller.agentjava.core.records.Snapshot;
import io.github.preschoolller.agentjava.core.records.UsageView;
import io.github.preschoolller.agentjava.frontend.adapter.Message;
import io.github.preschoolller.agentjava.frontend.adapter.ViewAdapter;
import io.github.preschoolller.agentjava.frontend.prefs.AppPreferences;
import io.github.preschoolller.agentjava.frontend.prefs.AppSettingsPreferences;
import io.github.preschoolller.agentjava.spi.enums.AgentMode;
import io.github.preschoolller.agentjava.spi.enums.ReasoningEffortEnum;

import javax.swing.BorderFactory;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JScrollBar;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.text.BadLocationException;
import javax.swing.text.StyledDocument;
import javax.swing.text.View;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.AWTEvent;
import java.awt.AWTException;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.HeadlessException;
import java.awt.IllegalComponentStateException;
import java.awt.Insets;
import java.awt.MouseInfo;
import java.awt.PointerInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.LayoutManager2;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Agent 应用主窗口。布局：
 * 左侧 Sidebar（可折叠的历史会话面板，左上角汉堡按钮折叠/展开，底部设置入口）；
 * 右侧主区：中部瀑布流（每张白色圆角卡片是一条消息，可滚动）、
 * 输入框（圆角输入区，回车发送，Shift+回车换行）、底部居中的实时数据小胶囊。
 * 层次感靠浅灰主区/侧栏 + 白色卡片体现。
 *
 * 后端接入方式：业务状态一律走 {@code core.interfaces.AgentApp}。
 * 出站：onInputSubmitted / onRegenerate / onStopRequested 与侧栏回调发出命令；
 * 入站：showSession 灌投影、showUserMessage / openAiCard / openToolCard 建卡并返回流式句柄，
 * 由渲染器把 StateEvent 翻译成这些调用。窗口自己不写仓库，只保留"当前显示哪个会话"与 UI 偏好。
 * AI 回复按 Markdown 渲染；底部胶囊分立两枚：setRealtimeInfo 刷状态、setUsageInfo 刷用量。
 */
public class Window extends JFrame implements Sidebar.Sessions {

    /** 瀑布流区域和输入框距离主区左右边缘的留白 */
    private static final int SIDE_MARGIN = 140;
    /** 卡片高度下限，避免一两句话的消息显得太扁 */
    private static final int CARD_MIN_HEIGHT_AI = 96;
    private static final int CARD_MIN_HEIGHT_USER = 84;
    /** 卡片内角色行、时间行、间距和内边距合计占掉的高度，用于由文本高度推算卡片高度 */
    private static final int CARD_FRAME_HEIGHT_AI = 72;
    private static final int CARD_FRAME_HEIGHT_USER = 52;
    /** 独立思考区与正文的间距（fillCard 的 aiBody 包装层同款，卡片高度计算要一致） */
    private static final int THINK_GAP = 6;
    /** 用户气泡宽度范围：在面板宽度的 2/3 以内，最窄 320、最宽 560 */
    private static final int USER_CARD_MIN_WIDTH = 320;
    private static final int USER_CARD_MAX_WIDTH = 560;
    /** 卡片左右内边距加描边，用于把瀑布流宽度换算成文本区宽度 */
    private static final int CARD_SIDE_INSETS = 34;
    /** 工具调用卡的头部高度（角色标+工具名+参数+状态一行）与结果区高度帽（超出内部滚动） */
    private static final int TOOL_HEADER_HEIGHT = 26;
    /** 展开态结果区高度帽：320 太矮，长输出/输出快照得频繁滚动看着累；加高到 ~2 倍卡片内可视，
     *  超出仍内部滚动兜底 */
    private static final int TOOL_RESULT_CAP = 520;
    /** 展开态参数区（"参数"小标题 + 全文文本）：标题行高与文本高度帽（超出内部滚动），
     *  无参数不挂。帽与收到 fitCardHeight 的展开公式同一常量，测量/显示一致 */
    private static final int ARGS_CAPTION_HEIGHT = 16;
    private static final int ARGS_TEXT_CAP = 160;
    /** 展开态结果区下方的复制行（复制参数/复制结果）高度 */
    private static final int TOOL_COPY_ROW_HEIGHT = 28;
    /** 用户消息长内容折叠帽：超过则收成内部滚动预览，尾行出"展开全文/收起" */
    private static final int USER_TEXT_CAP = 240;
    /** bg 回显卡片结果区折叠预览帽："展开全部"后才是 TOOL_RESULT_CAP 的完整滚动区 */
    private static final int BG_RESULT_PREVIEW_CAP = 200;
    /** 结果文本区的显示字号（Monospaced，与折叠/展开高度测量共用） */
    private static final int TOOL_RESULT_FONT_SIZE = 12;
    /** 折叠工具卡的整卡高度：一行头部 + 上下内衬（不挂时间行） */
    private static final int TOOL_COLLAPSED_HEIGHT = 48;
    /** 展开工具卡的框架高度（内衬 + 时间行 + 内容竖缝），比 AI 卡的 72 小——没有角色标签行 */
    private static final int TOOL_FRAME_EXPANDED = 62;
    /** 输入框高度自适应（计划外）：随内容先把增高，到上限后变内部滚动。min 即原固定高 48；
     *  max 按微软雅黑 16 行高 ~25px 约容九行。上限常量也是 Shot 的断言期望值，两处同步改 */
    private static final int INPUT_MIN_HEIGHT = 48;
    private static final int INPUT_MAX_HEIGHT = 240;
    /** 输入框左右内衬（border 14+10）：折行宽度换算用 */
    private static final int INPUT_SIDE_INSETS = 24;
    /** 自适应高度的墨迹余量：emoji 等回退字体墨迹超出行框底（= 行内渲染的 TEXT_ROW_INK_SLACK 同源问题） */
    private static final int INPUT_INK_SLACK = 4;
    /** 模型下拉宽度自适应（用户报"模型名+方案名太长，模型栏看不全"）：按最宽条目量，夹在下限/上限之间。
     *  上限之外装不下的名字靠悬停提示看全名。宽度只在重建/窗口缩放时重算，不跟着选中项跳（避免整排控件抖） */
    private static final int MODEL_COMBO_MIN_WIDTH = 150;
    private static final int MODEL_COMBO_MAX_WIDTH = 320;
    /** 模型下拉除文字外的宽度：箭头按钮 20 + 值区内衬/边框余量 */
    private static final int MODEL_COMBO_CHROME = 46;
    /** 输入行右侧固定占位：思考强度 90 + 发送/停止 144（都按两枚按钮算，生成态切换不跳宽）+ FlowLayout 间距 18 */
    private static final int MODEL_COMBO_ROW_RESERVED = 90 + 144 + 18;
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    /** 内核接口；null = 实现尚未就绪。前端只通过它读写业务状态 */
    private AgentApp app;
    /** 宿主界面偏好（主题/字号/窗口位置/日志）；与业务状态无关，不进 AgentApp */
    private final AppPreferences prefs;
    /** 当前显示在瀑布流里的会话 id（由前端持有，仅用于"我正在看哪个"） */
    private String activeId;
    /** 侧栏数据：来自 AgentApp.snapshot()，由事件驱动刷新 */
    private List<SessionSummary> sessionSummaries = List.of();

    /** 主区。以下组件都由 buildUi 创建，换主题时 Window 原地重建（retheme），所以不是 final */
    private JPanel innerPanel;

    /** 瀑布流容器：纵向排列多张消息卡片 */
    private JPanel waterfallPanel;
    private JScrollPane waterfallScroll;
    /** 瀑布流为空时的占位提示，加入第一张卡片后隐藏 */
    private JLabel emptyHint;

    /** 圆角输入区 */
    private Ui.RoundPanel inputBox;
    private JTextPane inputTextArea;
    /** 输入区的滚动容器（高度自适应 refitInputHeight；到上限后由内部滚动接管） */
    private JScrollPane inputScroll;
    private JButton sendButton;
    private JButton stopButton;
    /** 输入区右下角：本次对话的模型与思考强度（对话级选择，选项来自所有配置方案的模型目录） */
    private JComboBox<Object> modelCombo;
    private JComboBox<String> effortCombo;
    /** 输入区左下角：权限模式（计划=只读规划 / 编辑=允许改文件 / 完全访问=不受限 / 纯聊天=不挂工具），后端执行循环消费 */
    private JComboBox<String> modeCombo;
    /** 思考强度下拉的选项顺序，与"关闭/低/中/高/超高"标签一一对应 */
    private static final ReasoningEffortEnum[] EFFORT_OPTIONS = {
            ReasoningEffortEnum.NO, ReasoningEffortEnum.LOW, ReasoningEffortEnum.MEDIUM,
            ReasoningEffortEnum.HIGH, ReasoningEffortEnum.ULTRA,
    };
    /** 权限模式下拉的选项顺序，与"计划模式/编辑模式/完全访问/纯聊天"标签一一对应 */
    private static final AgentMode[] MODE_OPTIONS = {
            AgentMode.PLAN, AgentMode.EDIT, AgentMode.FULL_ACCESS, AgentMode.CHAT,
    };

    /** 底部两枚分立胶囊：状态（就绪/生成中…，跟生成态刷新走）与用量（tokens/耗时，只被
     *  setUsageInfo 覆盖——生成结束刷回"就绪"时上一轮的用量数据保留） */
    private Ui.RoundPanel statusPill;
    private JLabel statusLabel;
    private Ui.RoundPanel usagePill;
    private JLabel usageLabel;

    /** 已渲染的消息卡片，瀑布流宽度变化时需要按折行结果重算高度 */
    private final List<MessageCard> messageCards = new ArrayList<>();
    /** 瀑布流里已占用的行数（GridBagLayout 的 gridy 游标） */
    private int waterfallRowCount;

    /** 左侧会话栏和主区之间的可拖拽分栏 */
    private JSplitPane splitPane;

    private Sidebar sidebar;
    private Sidebar.Callbacks sidebarCallbacks;
    /** 当前显示在瀑布流里的会话 id，与 activeId 同步 */
    private String displayedConvId;
    /** 切换会话后等卡片高度测量完毕，滚到最底部（聊天应用的惯例：打开即最新消息） */
    private boolean pendingScrollToBottom;
    /** 生成中保存了设置：换主题/字号的重建挂起，显示中的会话空闲时补做（rebind 之后的重建对流式引用是安全的） */
    private boolean pendingRebuild;
    /** 恢复下拉选项期间抑制"用户改动 → 写回 core"，避免把投影值原样打回去 */
    private boolean restoringOptions;
    /** 托盘图标（系统支持即常驻注册，关闭行为实时读界面偏好）；null=未注册 */
    private TrayIcon trayIcon;
    private BiConsumer<String, String> inputHandler;
    private Runnable stopHandler;
    private Consumer<String> regenerateHandler;
    /** 各会话的生成态：并行 agent 循环下每个会话独立一把锁，输入区/停止按钮永远跟随当前显示的会话 */
    private final Set<String> generatingConversations = new HashSet<>();
    /** 还在进行中的流式句柄（未 finish 的 AiStream/ToolCallHandle）：会话切走卡片被丢弃，切回时按消息同一性重绑 */
    private final List<LiveStream> liveStreams = new ArrayList<>();
    /** 展开结果区的工具卡（P1-4 折叠）：按 callId 记（无 callId 的旧消息退化为时间戳键），
     *  内存态不落盘——重启后回到默认折叠 */
    private final Set<String> expandedToolCalls = new HashSet<>();
    /** 展开全部的后台回显结果（超长默认收成预览，见 BG_RESULT_PREVIEW_CAP）：按 toolKey 记，内存态 */
    private final Set<String> expandedBgResults = new HashSet<>();
    /** 展开全文的用户消息（长内容折叠，主流聊天做法）：按消息同一性记，内存态不落盘 */
    private final Set<Message> expandedUserTexts = new HashSet<>();
    /** 各会话的输入框草稿：切会话保留各自的未发送文本，也防 A 会话的草稿误发进 B。
     *  输入区 DocumentListener 实时写、showSession 按会话取；内存态不落盘 */
    private final Map<String, String> draftsByConversation = new HashMap<>();
    /** 空白页（草稿）的目标工作区：null=默认；只在 activeId==null 时有意义。
     *  "新建对话"只换这块前端状态，不调 core——第一次真正提交时才建会话 */
    private String draftWorkspace;
    /** 已发出、尚未被 core 确认的提交：会话 id → 原文。core 可能回 UserMessageRejected
     *  （会话忙/会话没了），那时输入框已经清空，得靠这份把用户打的字放回去 */
    private final Map<String, String> pendingSubmit = new HashMap<>();
    /** 会话内搜索（Ctrl+F）：搜索条 + 消息级匹配。匹配按卡片下标记，定位滚到卡片
     *  （骨架占位就有 bounds，滚动顺带触发窗口化重物化）+ 描边闪烁 */
    private JPanel searchBar;
    private JTextField searchField;
    private JLabel searchCountLabel;
    private List<Integer> searchMatches = new ArrayList<>();
    private int searchCursor = -1;
    private MessageCard flashedCard;
    private Timer searchFlashTimer;

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Window.class);

    /** AI 回复的流式句柄：addAiMessage 返回。所有方法须在 EDT 上调用。 */
    public interface AiStream {
        /** 追加一段增量文本；内部按 ~120ms 节流重渲染，无需自己攒批 */
        void appendChunk(String delta);

        /** 追加一段思考增量：进卡片上与正文独立的思考区（同一张卡片，独立组件独立字段），
         *  有增量直接追加即可；与正文各攒各的缓冲，先后到达互不干扰，正文里不用再拼思考标签 */
        void appendThinking(String delta);

        /** 显式宣告思考结束：思考区收起成"已思考 N 秒"。不调也行——第一段正文增量到达时自动收起 */
        void finishThinking();

        /** 整体替换当前内容并立即渲染（流式中途修正用；一次性后端直接 addAiMessage(全文) 即可） */
        void setText(String value);

        /** 结束流式：渲染剩余内容，最终正文与独立思考分别写回会话仓库 */
        void finish();
    }

    /**
     * 进行中的流式句柄共有能力（并行生成，P0-4 之后）：目标会话切走时卡片随瀑布流丢弃重建，
     * 切回时按消息同一性找到新卡片重新挂上（rebind），攒在句柄里的增量一次性补画。
     * finish 时从 liveStreams 摘除。
     */
    private interface LiveStream {
        String conversationId();

        Message message();

        void rebind(MessageCard card);
    }

    /**
     * 一张消息卡片。message 持仓库消息的同一性引用（流式落库会替换成新记录，finish 时同步），
     * 分叉按它定位。卡片骨架（圆角底）常驻瀑布流，内容组件（正文/尾行/悬停菜单）只有卡片位于
     * 视口附近才物化（P2-2 窗口化）；AI 卡片的 markdown 面板恒非空，承载解析与测量数据；
     * 工具调用卡（role=tool）的 markdown 为 null，内容按工具卡建。
     */
    private static final class MessageCard {
        final JPanel card;
        final boolean user;
        final boolean tool;
        final MarkdownPane markdown;
        /** AI 卡的独立思考区（正文上方独立组件，解析测量数据常驻）；用户/工具卡为 null */
        ThinkingPane thinking;
        Message message;
        /** 物化后才存在的组件；drainCard 时置 null */
        JComponent content;
        /** 工具卡头部的参数摘要标签（参数流式上屏时原地改文本）；drainCard 时置 null */
        JLabel toolArgsLabel;
        /**
         * 工具审批（P0-4 权限确认卡）：挂卡片而不是挂按钮——卡片滚出视口会被 drain、换回视口
         * 会重建，按钮随时是新的，等待放行的后端线程只认这个 future。未决（!isDone()）画
         * "待确认 + 允许/拒绝"，已决回到常规运行中态。drainCard 不清它，重建头部要据它画按钮。
         */
        CompletableFuture<Boolean> approval;
        JButton regenerate;
        JButton menu;
        boolean materialized;
        /** 工具是否已进入执行阶段（Main 在 FunctionToolCallDone 时标记）：参数拼接/审批等待
         *  期不挂终止/查看输出按钮——那时候进程还不存在，挂了也是摆设还闪来闪去 */
        boolean executing;
        /** 后台任务的瞬时输出快照（"查看输出"按钮写入）：仅存内存、随终态回填或卡片重建丢弃，
         *  不落盘——快照是"此刻读一眼"的数据，进历史只会越攒越多 */
        String peekResult;

        MessageCard(JPanel card, boolean user, boolean tool, Message message, MarkdownPane markdown) {
            this.card = card;
            this.user = user;
            this.tool = tool;
            this.message = message;
            this.markdown = markdown;
        }
    }

    /**
     * 卡片布局：NORTH 角色行（可选）/ CENTER 内容 / SOUTH 尾行，外加一个不占排版空间的右上角"…"浮层。
     * 三段的排布规则照搬 BorderLayout（南段钉底、中段撑满余量）。不直接用 BorderLayout 叠加浮层，
     * 是因为它的约束不是占掉已有区域（无约束 add 顶掉 CENTER）就是抛异常，浮层只能自己管。
     */
    private static final class OverlayCardLayout implements LayoutManager2 {
        private Component north;
        private Component center;
        private Component south;
        private Component overlay;

        @Override
        public void addLayoutComponent(String name, Component comp) {
            switch (name == null ? "" : name) {
                case BorderLayout.NORTH -> north = comp;
                case BorderLayout.CENTER -> center = comp;
                case BorderLayout.SOUTH -> south = comp;
                case "overlay" -> overlay = comp;
                default -> throw new IllegalArgumentException("未知约束: " + name);
            }
        }

        @Override
        public void addLayoutComponent(Component comp, Object constraints) {
            addLayoutComponent((String) constraints, comp);
        }

        @Override
        public void removeLayoutComponent(Component comp) {
            if (comp == north) {
                north = null;
            } else if (comp == center) {
                center = null;
            } else if (comp == south) {
                south = null;
            } else if (comp == overlay) {
                overlay = null;
            }
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            Insets insets = parent.getInsets();
            int width = 0;
            int height = 0;
            for (Component c : new Component[]{north, center, south}) {
                if (c == null || !c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                width = Math.max(width, d.width);
                height += d.height;
            }
            return new Dimension(width + insets.left + insets.right, height + insets.top + insets.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets insets = parent.getInsets();
            int width = parent.getWidth() - insets.left - insets.right;
            int northHeight = sizedHeight(north);
            int southHeight = sizedHeight(south);
            if (north != null && north.isVisible()) {
                north.setBounds(insets.left, insets.top, width, northHeight);
            }
            if (south != null && south.isVisible()) {
                south.setBounds(insets.left, parent.getHeight() - insets.bottom - southHeight, width, southHeight);
            }
            if (center != null && center.isVisible()) {
                int top = insets.top + northHeight;
                int height = Math.max(0, parent.getHeight() - insets.bottom - southHeight - top);
                center.setBounds(insets.left, top, width, height);
            }
            if (overlay != null && overlay.isVisible()) {
                Dimension size = overlay.getPreferredSize();
                overlay.setBounds(parent.getWidth() - size.width - 8, 5, size.width, size.height);
            }
        }

        private int sizedHeight(Component component) {
            return component == null || !component.isVisible() ? 0 : component.getPreferredSize().height;
        }

        @Override
        public Dimension maximumLayoutSize(Container target) {
            return new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE);
        }

        @Override
        public float getLayoutAlignmentX(Container target) {
            return 0.5f;
        }

        @Override
        public float getLayoutAlignmentY(Container target) {
            return 0.5f;
        }

        @Override
        public void invalidateLayout(Container target) {
        }
    }

    public Window(String title) throws HeadlessException {
        this(title, null, new AppSettingsPreferences());
    }

    public Window(String title, AgentApp app) throws HeadlessException {
        this(title, app, new AppSettingsPreferences());
    }

    public Window(String title, AgentApp app, AppPreferences prefs) throws HeadlessException {
        super(title);
        this.app = app;
        this.prefs = prefs;
        this.boundsSaveTimer = new Timer(1000, e -> prefs.save());
        boundsSaveTimer.setRepeats(false);
        // 应用图标：与托盘同一份程序化绘制，多尺寸让系统挑最合适的缩放
        setIconImages(java.util.List.of(Ui.createAppIcon(16), Ui.createAppIcon(32), Ui.createAppIcon(48)));

        // 先把保存的主题应用到 Ui 镜像再构建；首次构建与换主题重建走同一条 buildUi 路
        Ui.applyTheme(prefs.resolvedUiTheme());
        sidebarCallbacks = new Sidebar.Callbacks() {
            @Override
            public void onToggleCollapse() {
                boolean expanded = !sidebar.isExpanded();
                sidebar.setExpanded(expanded);
                splitPane.setDividerLocation(expanded ? Sidebar.EXPANDED_WIDTH : Sidebar.COLLAPSED_WIDTH);
                getContentPane().revalidate();
            }

            @Override
            public void onNewConversation() {
                if (app == null) {
                    showNotice(null, "核心未就绪，无法新建对话。");
                    return;
                }
                String chosen = askWorkspaceDialog();
                if (chosen == null) {
                    return; // 取消：什么都不发生
                }
                startDraft(chosen);
            }

            @Override
            public void onNewConversationInWorkspace(String workspace) {
                startDraft(workspace); // 组头加号：null=默认工作区组，直接进入该组工作区的空白页
            }

            @Override
            public void onSelectConversation(String conversationId) {
                loadSession(conversationId);
            }

            @Override
            public void onOpenSettings() {
                openSettings();
            }
        };
        buildUi();
        if (app != null) {
            reloadSessions();
        }
        if (activeId == null && !sessionSummaries.isEmpty()) {
            activeId = sessionSummaries.get(0).id(); // 启动落到最近一段（空白页只在没有会话时出现）
        }
        showActiveSession();
        initCloseBehavior();
        applyPersistedBounds();
        initStopShortcut();
        initSearchShortcut();
    }

    /**
     * 进入一段"空白新对话"：顶部按钮（先弹工作区选择）与侧栏组头加号（带组工作区直达）共用这一条收口。
     *
     * <p>纯前端状态——会话只在第一次真提交时由 {@link #submitInput} 建，这里不调 core；
     * 否则点一次加号就多一条空会话（旧实现正是这么堆出来的）。默认工作区不落到会话上
     * （默认位置以后可换，没绑过的会话跟着走）。
     *
     * <p>已经站在这块空白页上（同一工作区）就什么都不做：不切视图、不清输入框。
     */
    private void startDraft(String workspace) {
        if (app == null) {
            showNotice(null, "核心未就绪，无法新建对话。");
            return;
        }
        boolean isDefault = workspace == null || workspace.isBlank()
                || workspace.equals(app.defaultWorkspace());
        String target = isDefault ? null : workspace;
        boolean alreadyDraft = activeId == null;
        if (alreadyDraft && java.util.Objects.equals(target, draftWorkspace)) {
            inputTextArea.requestFocusInWindow();
            return;
        }
        activeId = null;
        displayedConvId = null;
        draftWorkspace = target;
        if (!alreadyDraft) {
            // 从真会话切到空白页：这一页是新的，清掉输入框（按会话存的草稿仍挂在原会话上）。
            // 草稿换工作区则保留已打的字——还是同一段没发出的对话，只是目标目录变了
            inputTextArea.setText("");
        }
        showEmptySession();
        if (sidebar != null) {
            sidebar.refresh(); // 清掉上一条会话的高亮
        }
        inputTextArea.requestFocusInWindow();
    }

    /**
     * 新建对话时选工作区（计划外）：路径框（可手输）+「浏览…」弹系统原生"选择文件夹"对话框
     * （资源管理器风格）。AWT FileDialog 选不了目录（JDK-6927978 至今未实现，探针实测输入
     * 路径回车只会钻进目录），Windows 上 shell 出去用 PowerShell + .NET FolderBrowserDialog
     * （pwsh 7 是现代 IFileDialog，老 powershell 5.1 是旧树形，都没有就手输路径）。
     * 输入的目录不存在时问一下是否现场创建。返回规范化的绝对路径（含默认路径），null = 取消。
     * 模态弹窗，须在 EDT 上调用。
     */
    private String askWorkspaceDialog() {
        String[] result = {null};
        String defaultPath = app.defaultWorkspace();

        JLabel messageLabel = new JLabel("新建对话的工作区——工具的相对路径以此为基准");
        messageLabel.setFont(new Font("微软雅黑", Font.PLAIN, 13));
        messageLabel.setForeground(Ui.TEXT);
        JLabel hint = new JLabel(" ");
        hint.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        hint.setForeground(Ui.DANGER);

        JTextField pathField = new JTextField(defaultPath);
        Ui.styleInput(pathField);
        pathField.setPreferredSize(new Dimension(360, 30));

        JButton browseButton = Ui.button("浏览…");
        browseButton.setPreferredSize(new Dimension(72, 30));
        browseButton.setToolTipText("打开资源管理器选择目录");

        JButton okButton = Ui.primaryButton("开始对话");
        JButton cancelButton = Ui.button("取消");
        okButton.setPreferredSize(new Dimension(88, 28));
        cancelButton.setPreferredSize(new Dimension(70, 28));

        JDialog dialog = new JDialog(this, "选择工作区", Dialog.ModalityType.APPLICATION_MODAL);
        Runnable confirm = () -> {
            String normalized = app.normalizeWorkspace(pathField.getText());
            if (normalized == null) {
                hint.setText("请输入有效的目录路径");
                return;
            }
            java.nio.file.Path dir = java.nio.file.Path.of(normalized);
            if (java.nio.file.Files.exists(dir) && !java.nio.file.Files.isDirectory(dir)) {
                hint.setText("该路径已存在，且不是目录");
                return;
            }
            if (!java.nio.file.Files.exists(dir)) {
                boolean created = Ui.confirmDialog(this, "新建工作区",
                        "目录不存在：\n" + normalized + "\n现在创建吗？", "创建", false);
                if (!created) {
                    return; // 留在工作区弹窗里，可以改路径重来
                }
                try {
                    java.nio.file.Files.createDirectories(dir);
                } catch (java.io.IOException e) {
                    hint.setText("创建失败: " + e.getMessage());
                    return;
                }
            }
            result[0] = normalized;
            dialog.dispose();
        };
        okButton.addActionListener(e -> confirm.run());
        cancelButton.addActionListener(e -> dialog.dispose());
        pathField.addActionListener(e -> confirm.run()); // 路径框里回车=确定（promptDialog 同款）
        browseButton.addActionListener(e -> {
            // 起点用路径框当前值（手输了半个路径也能接着选），没填有效的就用默认
            String current = app.normalizeWorkspace(pathField.getText());
            final String initial = current == null ? defaultPath : current;
            browseButton.setEnabled(false);
            hint.setText("正在打开资源管理器…");
            CompletableFuture.runAsync(() -> {
                String picked;
                try {
                    picked = browseDirectoryInExplorer(initial);
                } catch (IllegalStateException noShell) {
                    SwingUtilities.invokeLater(() -> {
                        browseButton.setEnabled(true);
                        hint.setText(noShell.getMessage());
                    });
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    browseButton.setEnabled(true);
                    if (picked != null) {
                        String normalized = app.normalizeWorkspace(picked);
                        pathField.setText(normalized != null ? normalized : picked);
                        hint.setText(" ");
                    } else {
                        hint.setText(" "); // 用户在资源管理器里点了取消，回到弹窗
                    }
                });
            });
        });

        JPanel pathRow = new JPanel(new BorderLayout(8, 0));
        pathRow.setOpaque(false);
        pathRow.add(pathField, BorderLayout.CENTER);
        pathRow.add(browseButton, BorderLayout.EAST);
        JPanel fields = new JPanel(new BorderLayout(0, 6));
        fields.setOpaque(false);
        fields.add(messageLabel, BorderLayout.NORTH);
        fields.add(pathRow, BorderLayout.CENTER);
        fields.add(hint, BorderLayout.SOUTH);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(okButton);
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(Ui.BG);
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));
        content.add(fields, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(okButton);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(460, dialog.getPreferredSize().height));
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        return result[0];
    }

    /**
     * 弹系统"选择文件夹"对话框，阻塞到用户关闭（必须在后台线程调用，结果经 invokeLater 回 EDT）。
     * pwsh 优先（7 的 .NET 是 Explorer 风格现代对话框），老 powershell 兜底（5.1 是旧树形）。
     * 返回所选目录路径，用户取消返回 null；两个 shell 都没有时抛 IllegalStateException。
     * 已知边界：弹窗不是主窗的模态附属（没有 owner），极端时序下可能被主窗挡住，任务栏可切回。
     */
    private static String browseDirectoryInExplorer(String initial) {
        // PowerShell 单引号串里撇号要翻倍转义（Windows 路径里撇号合法）
        String script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; "
                + "Add-Type -AssemblyName System.Windows.Forms; "
                + "$d = New-Object System.Windows.Forms.FolderBrowserDialog; "
                + "$d.Description = '选择工作区目录'; "
                + "$d.ShowNewFolderButton = $true; "
                + "$d.SelectedPath = '" + initial.replace("'", "''") + "'; "
                + "if ($d.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK) { Write-Output $d.SelectedPath }";
        for (String shell : List.of("pwsh", "powershell")) {
            try {
                Process process = new ProcessBuilder(shell, "-STA", "-NoProfile", "-NonInteractive",
                        "-WindowStyle", "Hidden", "-Command", script).start();
                String out;
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(process.getInputStream(),
                                java.nio.charset.StandardCharsets.UTF_8))) {
                    out = reader.readLine(); // 对话框关闭前一直阻塞（这正是它要在后台线程跑的原因）
                }
                process.waitFor();
                return out == null || out.isBlank() ? null : out.strip();
            } catch (java.io.IOException shellMissing) {
                // 本机没有这个 shell，换下一个
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        throw new IllegalStateException("系统没有可用的 PowerShell，请直接输入路径");
    }

    /** Esc 停止生成（P2 候补）：窗口级绑定，生成中（停止键可见）才触发；会话内搜索框自己
     *  消费 Esc 关搜索条，不受影响 */
    private void initStopShortcut() {
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "stopGeneration");
        getRootPane().getActionMap().put("stopGeneration", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (stopButton.isVisible()) {
                    stopButton.doClick();
                }
            }
        });
    }

    /** Ctrl+F 会话内搜索：窗口级绑定，开搜索条并聚焦 */
    private void initSearchShortcut() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control F"), "openSearch");
        getRootPane().getActionMap().put("openSearch", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                openSearch();
            }
        });
    }

    /** 尺寸/位置/分隔条防抖落盘（1 秒无变更才写）：拖动/缩放期间只记内存，停手后落盘 */
    private final Timer boundsSaveTimer;

    /** 应用持久化的窗口尺寸/位置与侧栏分隔条：位置不在屏内（拔了显示器等）回落居中 */
    private void applyPersistedBounds() {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.max(720, Math.min(prefs.windowWidth(), screen.width));
        int height = Math.max(480, Math.min(prefs.windowHeight(), screen.height));
        setSize(width, height);
        if (prefs.windowX() >= 0 && prefs.windowY() >= 0
                && screen.contains(prefs.windowX() + width / 2, prefs.windowY() + height / 2)) {
            setLocation(prefs.windowX(), prefs.windowY());
        } else {
            setLocation(screen.x + (screen.width - width) / 2, screen.y + (screen.height - height) / 2);
        }
        if (prefs.sidebarDivider() >= 0) {
            splitPane.setDividerLocation(prefs.sidebarDivider());
        }
        // 尺寸/位置/分隔条变更记内存 + 防抖落盘；最大化期间不记，还原后仍是用户习惯的窗口大小
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                rememberBounds();
            }

            @Override
            public void componentMoved(ComponentEvent e) {
                rememberBounds();
            }
        });
    }

    private void rememberBounds() {
        if ((getExtendedState() & JFrame.MAXIMIZED_BOTH) != 0) {
            return;
        }
        prefs.setWindowWidth(getWidth());
        prefs.setWindowHeight(getHeight());
        prefs.setWindowX(getX());
        prefs.setWindowY(getY());
        boundsSaveTimer.start();
    }

    /**
     * 关闭行为（P2-3）：不用 EXIT_ON_CLOSE——会话与设置都是即改即存，点关闭要么直接退出、
     * 要么（勾了"关闭时最小化到托盘"且系统支持）隐藏窗口挂托盘，生成中的回复在后台继续。
     */
    private void initCloseBehavior() {
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (prefs.minimizeToTray() && trayIcon != null) {
                    setVisible(false);
                } else {
                    exitApp();
                }
            }
        });
        setMinimizeToTray(prefs.minimizeToTray());
    }

    private void exitApp() {
        dispose();
        System.exit(0);
    }

    /** 注册托盘图标（系统支持即注册，常驻；"关闭=隐藏还是退出"由 windowClosing 实时读设置决定） */
    public void setMinimizeToTray(boolean value) {
        boolean supported = !GraphicsEnvironment.isHeadless() && SystemTray.isSupported();
        if (supported && trayIcon == null) {
            TrayIcon icon = createTrayIcon();
            try {
                SystemTray.getSystemTray().add(icon);
                trayIcon = icon;
            } catch (AWTException e) {
                System.err.println("注册托盘图标失败: " + e.getMessage());
            }
        } else if ((!supported) && trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
    }

    /** 托盘图标：主题色圆角 + "A"，左键/双击恢复主窗口，右键弹跟随主题的 Swing 菜单。
     * 不用 AWT PopupMenu：原生菜单在部分环境中文渲染成方块，且无法跟随应用主题。 */
    private TrayIcon createTrayIcon() {
        BufferedImage image = Ui.createAppIcon(16); // 与窗口图标同一份绘制
        JPopupMenu popup = new JPopupMenu();
        popup.setLightWeightPopupEnabled(false); // 托盘区在其他窗口之上，必须用重量级弹层
        JMenuItem showItem = Ui.menuItem("显示主窗口");
        showItem.addActionListener(e -> {
            popup.setVisible(false);
            showFromTray();
        });
        JMenuItem exitItem = Ui.menuItem("退出");
        exitItem.addActionListener(e -> exitApp());
        popup.add(showItem);
        popup.add(exitItem);
        // 鼠标离开弹层自动收起（原生托盘菜单的体感）。进出子组件（菜单项）也会触发父容器的
        // exited（踩坑 #16 同源），不能直接藏——按指针屏幕坐标判断真离开了才收
        popup.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                PointerInfo info = MouseInfo.getPointerInfo();
                if (info == null) {
                    popup.setVisible(false);
                    return;
                }
                Point loc = popup.getLocationOnScreen();
                if (!new Rectangle(loc, popup.getSize()).contains(info.getLocation())) {
                    popup.setVisible(false);
                }
            }
        });
        // 弹层用 setVisible(true) 显示、没有所属窗口，Swing 不会在点击别处时替我们收起——
        // 全局 AWT 监听兜底：任何按下发生在弹层外（托盘图标除外，它由 maybeShow 负责开关）就收起
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (!(event instanceof MouseEvent me) || me.getID() != MouseEvent.MOUSE_PRESSED
                    || !popup.isVisible()) {
                return;
            }
            if (me.getSource() instanceof TrayIcon) {
                return;
            }
            Point loc = popup.getLocationOnScreen();
            if (!new Rectangle(loc, popup.getSize()).contains(me.getLocationOnScreen())) {
                popup.setVisible(false);
            }
        }, AWTEvent.MOUSE_EVENT_MASK);

        TrayIcon icon = new TrayIcon(image, "Agent");
        icon.setImageAutoSize(true);
        icon.addActionListener(e -> showFromTray()); // Windows 下双击托盘图标
        MouseAdapter popupShower = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShow(e);
            }

            private void maybeShow(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    return;
                }
                if (popup.isVisible()) {
                    popup.setVisible(false); // 右键再按一次 = 关闭
                } else {
                    popup.setLocation(e.getX(), e.getY()); // TrayIcon 的鼠标事件坐标就是屏幕坐标
                    popup.setVisible(true);
                }
            }
        };
        icon.addMouseListener(popupShower);
        return icon;
    }

    private void showFromTray() {
        setVisible(true);
        setExtendedState(NORMAL);
        toFront();
    }

    /** 托盘气泡系统通知（审核提醒用）：托盘未注册（系统不支持/未启动到这一步）时静默跳过 */
    public void showTrayNotification(String title, String text) {
        if (trayIcon == null) {
            return;
        }
        trayIcon.displayMessage(title, text, TrayIcon.MessageType.INFO);
    }

    /** 按当前主题构建全部界面组件；组件构造期捕获颜色，换主题必须整体重建（见 retheme） */
    private void buildUi() {
        initInputArea();
        initMainArea();
        initRealtimePill();
        initSidebar();

        setLayout(new BorderLayout());
        getContentPane().setBackground(Ui.BG);
        splitPane = Ui.flatSplitPane(sidebar, innerPanel);
        listenSidebarDragging();
        add(splitPane, BorderLayout.CENTER);
    }

    /** 应用设置里的主题并原地重建界面（设置保存后调用）。显示中的会话生成中先挂起，空闲时补做 */
    public void retheme() {
        Ui.applyTheme(prefs.resolvedUiTheme());
        if (isGenerating(displayedConvId)) {
            pendingRebuild = true;
            return;
        }
        rebuildUi();
    }

    /** 原地重建整个界面换装；只保留侧栏展开状态和分隔条位置，后端回调注册在 Window 上不受影响 */
    private void rebuildUi() {
        boolean expanded = sidebar == null || sidebar.isExpanded();
        int divider = splitPane == null ? Sidebar.EXPANDED_WIDTH : splitPane.getDividerLocation();
        // 空白页（草稿）没有会话可查：输入框里的字和三个下拉的选择只活在控件上，
        // 重建前先取下来、建完原样放回——否则保存设置回来，刚打的一段话连同选项一起没了
        boolean draftPage = activeId == null;
        String draftText = draftPage && inputTextArea != null ? inputTextArea.getText() : null;
        Object draftModel = draftPage && modelCombo != null ? modelCombo.getSelectedItem() : null;
        int draftEffort = draftPage && effortCombo != null ? effortCombo.getSelectedIndex() : -1;
        int draftMode = draftPage && modeCombo != null ? modeCombo.getSelectedIndex() : -1;
        if (sidebar != null) {
            sidebar.detach();
        }
        messageCards.clear();
        getContentPane().removeAll();
        buildUi();
        showActiveSession();
        if (draftPage) {
            restoreDraftComposition(draftText, draftModel, draftEffort, draftMode);
        }
        if (expanded) {
            splitPane.setDividerLocation(Math.max(divider, Sidebar.EXPANDED_WIDTH));
        } else {
            sidebar.setExpanded(false);
            splitPane.setDividerLocation(Sidebar.COLLAPSED_WIDTH);
        }
        getContentPane().revalidate();
        getContentPane().repaint();
    }

    /**
     * 空白页重建后放回输入区状态（文字 + 模型/思考强度/权限模式）。三项选择在空白页没有会话可落，
     * 只活在控件上。顺序有讲究：模型先回（它的监听器会按模型默认推理等级带一次强度），强度再回覆盖。
     * 空白页 activeId 为 null，下拉监听器回写会话的分支自然不触发。
     */
    private void restoreDraftComposition(String text, Object model, int effortIndex, int modeIndex) {
        if (text != null && !text.isEmpty()) {
            inputTextArea.setText(text);
            inputTextArea.setCaretPosition(text.length());
        }
        if (model != null) {
            for (int i = 0; i < modelCombo.getItemCount(); i++) {
                if (model.equals(modelCombo.getItemAt(i))) {
                    modelCombo.setSelectedItem(modelCombo.getItemAt(i));
                    break;
                }
            }
        }
        if (effortIndex >= 0 && effortIndex < EFFORT_OPTIONS.length) {
            effortCombo.setSelectedIndex(effortIndex);
        }
        if (modeIndex >= 0 && modeIndex < MODE_OPTIONS.length) {
            modeCombo.setSelectedIndex(modeIndex);
        }
    }

    /** 当前显示会话的 id；无会话时 null */
    public String getActiveSessionId() {
        return activeId;
    }

    /** 内核接口；null = 尚未就绪。设置面板与渲染器从窗口取同一个实例 */
    AgentApp app() {
        return app;
    }

    /** 宿主界面偏好，设置面板共用同一份 */
    AppPreferences preferences() {
        return prefs;
    }

    public Sidebar getSidebar() {
        return sidebar;
    }

    public JSplitPane getSplitPane() {
        return splitPane;
    }

    /** 瀑布流容器（回归工具 Shot 断言卡片数/物化窗口用） */
    public JPanel getWaterfallPanel() {
        return waterfallPanel;
    }

    /**
     * 渲染一条**已落库**的用户消息：只建卡，不写仓库（core 已经写了）。
     * 后台会话不出卡，切回该会话时按落库内容重建。须在 EDT 上调用。
     */
    public void showUserMessage(String conversationId, Message message) {
        if (!conversationId.equals(displayedConvId)) {
            return;
        }
        if (cardFor(message.messageId()) != null) {
            return; // 重复的 MessageAppended：这张卡已经在瀑布流里了
        }
        insertMessageCard(message);
        updateMaterialization();
        scrollToBottom();
    }

    /**
     * 往指定会话追加 AI 输出卡片（并行生成时目标会话可能不在前台）：
     * 非显示中的会话只建句柄不出卡，切回该会话时经 rebind 一次性补画。须在 EDT 上调用。
     */
    public AiStream addAiMessage(String conversationId, String text) {
        return openAiCard(conversationId,
                new Message(Message.ROLE_AI, text, System.currentTimeMillis()));
    }

    /** 渲染一条 AI 消息：只建卡与流句柄，不写仓库。须在 EDT 上调用。 */
    public AiStream openAiCard(String conversationId, Message message) {
        MessageCard existing = cardFor(message.messageId());
        if (existing != null) {
            // 投影先建过这张卡（重复的 MessageAppended / 切回正在生成的会话）：复用，别建第二张；
            // 仍然给一个流句柄，后续增量才有地方落
            AiStreamImpl reused = new AiStreamImpl(conversationId, message, existing);
            liveStreams.add(reused);
            return reused;
        }
        MessageCard card = conversationId.equals(displayedConvId) ? insertMessageCard(message) : null;
        if (card != null) {
            updateMaterialization(); // 流式卡片是最后一张，窗口化时保证它已物化
            scrollToBottom();
        }
        AiStreamImpl stream = new AiStreamImpl(conversationId, message, card);
        liveStreams.add(stream);
        return stream;
    }

    /**
     * agent 工具调用的展示句柄：addToolCall 返回。所有方法须在 EDT 上调用。
     */
    public interface ToolCallHandle {
        /** 参数增量上屏：只更新卡片显示（内部 120ms 节流），不落库；终态参数以 finish 为准 */
        void appendArgs(String delta);

        /** 回填执行结果并结束：卡片翻转到完成/失败态，结果落库 */
        void finish(String result, boolean success, String arguments);

        /**
         * 工具执行前需要用户放行（P0-4 权限确认卡）：卡片头部翻到"待确认"态，
         * 出"允许/拒绝"两按钮；点击把 true/false 写进 decision。卡片只负责这个 future 的写入，
         * 批了要不要执行、怎么执行由等待方（后端线程）决定，卡片不关心。
         * 待确认只是显示态：不落库（崩了重启按"运行中"残留看，同 P0-5 的边界）。
         * 句柄已 finish（停止/异常清理）时直接判拒绝，绝不让调用线程挂在永没人点的卡上。
         * 须在 EDT 上调用。
         */
        void requestApproval(CompletableFuture<Boolean> decision);

        /**
         * 审批关闭（超时/取消/已答复）：清掉卡片上的待确认态并重画，别让"允许/拒绝"留在那儿。
         * 只收显示——decision 的结果由等待方决定，卡片不改写。须在 EDT 上调用。
         */
        void closeApproval();

        /**
         * 工具进入执行阶段（Main 在 FunctionToolCallDone 时标记）：参数拼接/审批等待期
         * 卡片不挂终止/查看输出按钮（进程还不存在），放行/免审批后执行期才挂。须在 EDT 上调用。
         */
        void markExecuting();

        String getMessageId();
    }

    /** 指定会话的版本（并行生成时目标会话可能不在前台）：非显示中的会话只建句柄，卡片等切回时重绑上屏 */
    public ToolCallHandle addToolCall(String conversationId, String toolName, String argsSummary, String callId) {
        return openToolCard(conversationId, new Message(Message.ROLE_TOOL, "",
                System.currentTimeMillis(), toolName, argsSummary, "running", callId));
    }

    /** 渲染一条工具消息：只建卡与句柄，不写仓库。须在 EDT 上调用。 */
    public ToolCallHandle openToolCard(String conversationId, Message message) {
        MessageCard card = cardFor(message.messageId());
        if (card == null) {
            card = conversationId.equals(displayedConvId) ? insertMessageCard(message) : null;
            if (card != null) {
                updateMaterialization(); // 新卡片在末尾，窗口化时补物化
                scrollToBottom();
            }
        }
        ToolCallImpl handle = new ToolCallImpl(conversationId, message, card);
        liveStreams.add(handle);
        return handle;
    }

    /**
     * 工具卡的展示终态：与后端协议文案一致（后台提交成功/失败、前台被终止），
     * 只影响徽标，不参与任何落库判定。
     */
    private static String toolStatus(String toolName, String arguments, String result, boolean success) {
        if (!success) {
            return "error";
        }
        if ("bash".equals(toolName)) {
            if (result.startsWith("background task submitted successfully")
                    && arguments != null && arguments.replace(" ", "").contains("\"background\":true")) {
                return Message.STATUS_BG_RUNNING;
            }
            if (result.startsWith("background task submitted failed")) {
                return "error";
            }
        }
        if (result.contains("(已手动终止)")) {
            return Message.STATUS_BG_KILLED;
        }
        return "ok";
    }

    /** 工具调用卡的渲染与刷新：参数增量只显示不写盘（120ms 节流，与 AiStream 同款）；finish 拼出终态记录刷卡片 */
    private final class ToolCallImpl implements ToolCallHandle, LiveStream {
        private final String conversationId;
        private final Message message;
        /** 可能为 null（目标会话不在前台）：切回会话时经 rebind 挂上新卡片 */
        private MessageCard card;
        /** 已到达的参数增量：只攒在内存，卡片滚出视口后重新物化时也从这里画 */
        private final StringBuilder args = new StringBuilder();
        private final Timer argsTimer = new Timer(120, e -> flushArgs());
        private boolean finished;
        /** 已进入执行阶段（markExecuting 标记）：控制按钮的显示依据，rebind 时跟到新卡片 */
        private volatile boolean executing;
        /** 待确认的审批 future：卡片不在前台时先挂在句柄上，rebind 时挪到卡片 */
        private CompletableFuture<Boolean> pendingApproval;

        /** 有没有还没决出的审批（侧栏"待确认"标注的判断依据） */
        boolean hasPendingApproval() {
            return pendingApproval != null && !pendingApproval.isDone();
        }

        private ToolCallImpl(String conversationId, Message message, MessageCard card) {
            this.conversationId = conversationId;
            this.message = message;
            this.card = card;
            argsTimer.setRepeats(false);
        }

        @Override
        public String conversationId() {
            return conversationId;
        }

        @Override
        public Message message() {
            return message;
        }

        @Override
        public void rebind(MessageCard newCard) {
            this.card = newCard;
            if (pendingApproval != null && !finished) {
                newCard.approval = pendingApproval; // 审批没决完就切走了：待确认态跟到新卡片上
            }
            newCard.executing = executing; // 执行态跟到新卡片：控制按钮的显示依据
            flushArgs(); // 把切走期间攒的参数一次性画上
        }

        @Override
        public void appendArgs(String delta) {
            if (finished || delta == null || delta.isEmpty()) {
                return;
            }
            args.append(delta);
            if (!argsTimer.isRunning()) {
                argsTimer.start(); // EDT 上的 Swing Timer，到期统一刷一次头部
            }
        }

        /** 把攒下的参数刷到卡片头部；不动卡片高度（头部单行，摘要长度只影响标签宽度） */
        private void flushArgs() {
            if (finished || args.length() == 0 || card == null) {
                return;
            }
            // 同步卡面消息：卡片此刻没物化也没关系，fillCard 重建头部时读的就是这份
            Message m = card.message;
            card.message = m.withArgs(args.toString());
            if (!conversationId.equals(displayedConvId) || !card.materialized || card.toolArgsLabel == null) {
                return;
            }
            card.toolArgsLabel.setText(toolArgsSummary(args.toString()));
            card.card.revalidate();
            card.card.repaint();
        }

        @Override
        public void finish(String result, boolean success, String arguments) {
            LOG.debug("tool call card finish");
            if (finished) {
                return;
            }
            finished = true;
            argsTimer.stop();
            liveStreams.remove(this);
            refreshSidebarBadges(); // 兜底：审批未来得及决出就被清理时熄灭"待确认"
            String finalArgs = (arguments == null || arguments.isEmpty()) ? args.toString() : arguments;
            String finalResult = result == null ? "" : result;
            String status = toolStatus(message.toolName(), finalArgs, finalResult, success);
            Message updated = new Message(message.role(), finalResult, message.time(), message.toolName(),
                    finalArgs, status, message.callId(), message.thinking(), message.messageId());
            if (updated == null) {
                return;
            }
            if (card == null) {
                return; // 会话一直在后台：没有卡片可刷，仓库记录即终态，切回时按落库内容画
            }
            card.message = updated;
            if (conversationId.equals(displayedConvId) && messageCards.contains(card)) {
                rebuildCard(card);
            }
        }

        @Override
        public void markExecuting() {
            if (executing) {
                return;
            }
            executing = true;
            if (card != null) {
                card.executing = true;
            }
            // 头部还是参数流式/免审批创建时的旧样子：重建一次把终止/查看输出按钮挂出来
            if (card != null && conversationId.equals(displayedConvId)
                    && messageCards.contains(card) && card.materialized) {
                rebuildCard(card);
            }
        }

        @Override
        public String getMessageId() {
            return message.messageId();
        }

        @Override
        public void requestApproval(CompletableFuture<Boolean> decision) {
            if (finished) {
                // 卡片已终结（停止/异常清理抢在前面）：不会再有人点按钮，直接判否，别挂住等待方
                decision.complete(false);
                return;
            }
            pendingApproval = decision;
            if (card != null) {
                card.approval = decision;
            }
            try {
                refreshSidebarBadges(); // 侧栏亮"待确认"标注
                // 审核提醒（计划外）：按设置里的三通道各自动作。参数此刻已全部到位（审批在
                // FunctionToolCallDone 之后才进来），摘要直接取参数流。
                ApprovalNotifier.announce(Window.this, message.toolName(), toolArgsSummary(args.toString()));
                if (card != null && conversationId.equals(displayedConvId)) {
                    updateMaterialization(); // 待确认卡一般是最后一张，窗口化下保证它已物化
                    if (card.materialized) {
                        rebuildCard(card); // 头部要换"待确认"+两按钮，结构变了走重擦重建
                    }
                }
            } catch (RuntimeException e) {
                // 提醒/重绘失败绝不能让审批流挂掉：EDT 异常经 invokeAndWait 会被包成
                // InvocationTargetException，requestToolApproval 只能误判成拒绝——"自动拒绝"事故。
                // 决策 future 已挂好，这里吞掉显示层的失败，按钮没画出来也不影响等待与点击。
                LOG.error("审批提醒/重绘失败（不影响审批）: {}", e.getMessage());
            }
        }

        @Override
        public void closeApproval() {
            pendingApproval = null;
            if (card != null) {
                card.approval = null;
            }
            refreshSidebarBadges(); // "待确认"标注熄灭
            if (card != null && conversationId.equals(displayedConvId)
                    && messageCards.contains(card) && card.materialized) {
                rebuildCard(card); // 头部从"待确认"回到运行/终态
            }
        }
    }

    /**
     * 只画不落库的通知卡：内容由 core 决定，UI 不写仓库。
     * conversationId 为 null 时画到当前显示的会话上。
     */
    public void showNotice(String conversationId, String text) {
        if (conversationId != null && !conversationId.equals(displayedConvId)) {
            return;
        }
        Message message = new Message(Message.ROLE_AI, text, System.currentTimeMillis());
        insertMessageCard(message);
        updateMaterialization();
        scrollToBottom();
    }

    /**
     * 后台任务控制接口（B 阶段，后端实现）：终止运行中的后台任务、获取当前输出快照。
     * 实现须线程安全（按钮在后台线程上调用）；kill 可能阻塞（等进程死透），绝不能碰 EDT。
     * 契约：kill 返回 true = 已终止，实现方随后经 EDT 调 onBackGroundTaskKilled 翻卡即可；
     * 输出回填、模型通知与续轮不在这里——markDone（EOF 后的完整缓冲）随后经
     * onBackGroundTaskDone 的 bg-killed 分支统一收尾。false = 未终止，卡片维持"后台运行中"。
     * output 应快速返回（读内存缓冲），null/空 = 暂无可读输出（"查看输出"按钮用）。
     */
    public interface BackGroundTaskControl {
        boolean kill(String conversationId, String callId);

        String output(String conversationId, String callId);
    }

    private BackGroundTaskControl backGroundTaskControl;

    /** 注册后台任务控制实现（B 阶段后端接入点）；null 或未注册 = 未实现，卡片不挂按钮 */
    public void setBackGroundTaskControl(BackGroundTaskControl control) {
        this.backGroundTaskControl = control;
    }

    /** 设置输入框回车提交后的回调：输入会先自动加为用户卡片并清空输入框，然后 (会话, 文本) 交给回调 */
    public void onInputSubmitted(BiConsumer<String, String> handler) {
        this.inputHandler = handler;
    }

    /** 设置点击"停止"按钮后的回调（setGenerating(true) 时输入区右侧会出现停止按钮） */
    public void onStopRequested(Runnable handler) {
        this.stopHandler = handler;
    }

    /**
     * 设置"重新生成"回调：点击最后一张 AI 卡片上的"重新生成"按钮后触发（EDT 上执行）。
     * 触发时旧回复已从界面移除，core 应先删掉旧回答，
     * 再重新请求并照常走 addAiMessage / 流式句柄展示新回复。
     */
    public void onRegenerate(Consumer<String> handler) {
        this.regenerateHandler = handler;
    }

    /**
     * 标记某个会话的生成态（并行 agent 循环，每个会话独立）：发送/停止按钮、输入框置灰、
     * 重新生成显隐永远跟随当前显示的会话，切换会话时由 refreshGeneratingUi 重新刷。
     */
    public void setConversationGenerating(String conversationId, boolean value) {
        if (value) {
            generatingConversations.add(conversationId);
        } else {
            generatingConversations.remove(conversationId);
        }
        if (conversationId.equals(displayedConvId)) {
            refreshGeneratingUi();
        }
        refreshSidebarBadges(); // 侧栏"生成中"标注跟随
        if (!value && pendingRebuild && !isGenerating(displayedConvId)) {
            // 显示中的会话空闲了：补做生成期间挂起的换装重建（rebind 保证其余会话的流式引用安全）
            pendingRebuild = false;
            rebuildUi();
        }
    }

    /** 兼容入口：作用于当前显示的会话（Shot 回归工具用；主流程走 setConversationGenerating） */
    public void setGenerating(boolean value) {
        setConversationGenerating(displayedConvId, value);
    }

    private boolean isGenerating(String conversationId) {
        return generatingConversations.contains(conversationId);
    }

    /** 按当前显示会话的生成态刷新输入区：发送/停止互切、输入框与下拉置灰、胶囊文案、重新生成显隐 */
    private void refreshGeneratingUi() {
        boolean value = isGenerating(displayedConvId);
        inputTextArea.setEnabled(!value);
        modeCombo.setEnabled(!value);
        modelCombo.setEnabled(!value);
        effortCombo.setEnabled(!value);
        sendButton.setVisible(!value);
        stopButton.setVisible(value);
        inputBox.revalidate();
        inputBox.repaint();
        setRealtimeInfo(value ? "生成中…" : "就绪");
        refreshRegenerateButtons(); // 生成中隐藏"重新生成"，避免叠着两次请求
    }

    /** 更新底部状态胶囊的文本（就绪/生成中…/正在等待工具收尾…）。用量数据走 setUsageInfo，
     *  两枚胶囊各写各的：生成态刷新不会再冲掉用量 */
    public void setRealtimeInfo(String text) {
        statusLabel.setText(text);
    }

    /** 更新底部用量胶囊（tokens 输入/输出 · 耗时）：一旦有过数据就常驻显示，切生成态/回到
     *  就绪都不清空，直到下一轮用量覆盖。空文本忽略（没有"没有数据"的中间态可画）。
     *  数据源是 core 投影里的 UsageView：Main 每轮写入会话并在这里同步显示，切会话走 restoreUsagePill */
    public void setUsageInfo(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        usageLabel.setText(text);
        usagePill.setVisible(true);
    }

    /** 切会话时用量胶囊跟回该会话的投影；没跑过轮的会话胶囊藏起不占位 */
    private void restoreUsagePill(UsageView usage) {
        if (usage == null) {
            usageLabel.setText("");
            usagePill.setVisible(false);
        } else {
            setUsageInfo(ViewAdapter.usageLabel(usage));
        }
    }

    /**
     * 用 core 的会话投影重建瀑布流（切换会话、命令回执后调用），窗口标题带上会话名。
     * 只读投影：不写仓库、不碰本地持久化。
     */
    public void showSession(SessionView session) {
        if (session == null) {
            showEmptySession();
            return;
        }
        activeId = session.id();
        displayedConvId = session.id();
        // 生成态对齐投影：会话可能在别处已经开跑（插件注入、或事件缺口吞掉了 RoundStarted），
        // 只信本机集合会把输入区错当空闲。RUNNING 是链级状态（持锁即 RUNNING，收尾前才释放），
        // 所以“IDLE 就清”也是安全的：链尾的 RoundFinished 一定排在这次读投影之前。
        // 审批徽标投影里没有这个维度，仍由 liveStreams 定。
        if (SessionStatus.RUNNING == session.status()) {
            generatingConversations.add(session.id());
        } else {
            generatingConversations.remove(session.id());
        }
        messageCards.clear();
        waterfallPanel.removeAll();
        waterfallRowCount = 0;
        // 草稿按会话取回：上次没发完的文本还在（setText 会触发 DocumentListener 写回同值，无碍）
        inputTextArea.setText(draftsByConversation.getOrDefault(session.id(), ""));
        restoringOptions = true;
        try {
            restoreConversationModel(session); // 模型下拉跟回该会话的选择
            restoreConversationOptions(session); // 思考强度/权限模式跟回该会话的选择
        } finally {
            restoringOptions = false;
        }
        if (session.messages().isEmpty()) {
            updateEmptyHint(session.workspace());
            GridBagConstraints gbc = rowConstraints(false);
            gbc.fill = GridBagConstraints.NONE;
            gbc.anchor = GridBagConstraints.CENTER;
            gbc.insets = new Insets(12, 0, 12, 0);
            waterfallPanel.add(emptyHint, gbc);
            waterfallRowCount++;
            emptyHint.setVisible(true);
            pendingScrollToBottom = false;
        } else {
            emptyHint.setVisible(false);
            pendingScrollToBottom = true;
        }
        for (MessageView view : session.messages()) {
            insertMessageCard(ViewAdapter.message(view));
        }
        rebindLiveStreams(session.id()); // 切回还在生成的会话：把进行中的句柄挂回新卡片（要在物化前，待确认态才画得出来）
        restoreUsagePill(session.usage());
        updateMaterialization(); // 长会话只物化视口附近；短会话在这里全量补齐
        setTitle("Agent - " + displayTitle(session.title()));
        waterfallPanel.revalidate();
        waterfallPanel.repaint();
        refreshGeneratingUi(); // 输入区状态跟随目标会话：切到生成中的会话要置灰并出停止按钮
        inputTextArea.requestFocusInWindow();
    }

    /**
     * 空态提示：空白页（草稿）与空会话共用这一行。工作区不是默认值时标出目录名——
     * 草稿的工作区从选择到首次提交之间没有别的可见处（侧栏分组要等会话建出来才有）。
     */
    private void updateEmptyHint(String workspace) {
        if (workspace == null || workspace.isBlank()) {
            emptyHint.setText("在下方输入，或从左侧选一段历史对话");
            emptyHint.setToolTipText(null);
            return;
        }
        String name;
        try {
            java.nio.file.Path fileName = java.nio.file.Path.of(workspace).getFileName();
            name = fileName == null ? workspace : fileName.toString();
        } catch (RuntimeException malformed) {
            name = workspace; // 历史文件里手工改坏的路径：原样显示，不因提示行炸掉整页
        }
        emptyHint.setText("在下方输入开始对话 · 工作区：" + name);
        emptyHint.setToolTipText(workspace);
    }

    /** 无会话（内核未就绪或仓库为空）：清空消息区并给提示 */
    public void showEmptySession() {
        activeId = null;
        displayedConvId = null;
        updateEmptyHint(draftWorkspace);
        messageCards.clear();
        waterfallPanel.removeAll();
        waterfallRowCount = 0;
        GridBagConstraints gbc = rowConstraints(false);
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(12, 0, 12, 0);
        waterfallPanel.add(emptyHint, gbc);
        waterfallRowCount++;
        emptyHint.setVisible(true);
        pendingScrollToBottom = false;
        setTitle("Agent");
        waterfallPanel.revalidate();
        waterfallPanel.repaint();
        refreshGeneratingUi();
    }

    /** 切到指定会话：拉投影、重建瀑布流，并同步侧栏高亮 */
    public void loadSession(String sessionId) {
        if (sessionId == null) {
            showEmptySession();
            if (sidebar != null) {
                sidebar.refresh();
            }
            return;
        }
        activeId = sessionId;
        draftWorkspace = null; // 打开真会话即离开草稿态
        SessionView view = app == null ? null : app.session(sessionId);
        if (view == null) {
            showEmptySession();
        } else {
            showSession(view);
        }
        if (sidebar != null) {
            sidebar.refresh();
        }
    }

    /** 重拉会话列表（命令回执或事件到达后调用） */
    public void reloadSessions() {
        Snapshot snapshot = app == null ? null : app.snapshot();
        sessionSummaries = snapshot == null ? List.of() : snapshot.sessions();
        if (sidebar != null) {
            sidebar.refresh();
        }
    }

    /** 列表或当前会话被外部改动：刷新侧栏；当前会话已不存在时落到第一个 */
    public void refreshSessions() {
        reloadSessions();
        if (activeId == null) {
            // 空白页（草稿/一个会话都没有）：别的会话增删改不该把这块页顶掉
            return;
        }
        boolean gone = sessionSummaries.stream().noneMatch(summary -> summary.id().equals(activeId));
        if (gone) {
            String next = sessionSummaries.isEmpty() ? null : sessionSummaries.get(0).id();
            loadSession(next);
        }
    }

    /**
     * 事件流缺口后的重同步：丢掉的增量补不回来，只能按当前投影整体重建。
     * 侧栏重拉快照，主区重载当前会话（{@code showSession} 重建卡片，{@code rebindLiveStreams}
     * 把还在跑的流重新挂上）；空白页（草稿）不跳转——那里没有要对齐的状态。
     */
    public void resyncFromSnapshot() {
        reloadSessions();
        if (activeId == null) {
            return;
        }
        boolean alive = sessionSummaries.stream().anyMatch(summary -> summary.id().equals(activeId));
        loadSession(alive ? activeId : (sessionSummaries.isEmpty() ? null : sessionSummaries.get(0).id()));
    }

    /** 按当前 activeId 显示；null = 空白页（草稿或没有会话），保持空白即可 */
    private void showActiveSession() {
        if (app == null || activeId == null) {
            showEmptySession();
            return;
        }
        loadSession(activeId);
    }

    // ---------- Sidebar.Sessions：只暴露投影与命令 ----------

    @Override
    public List<SessionSummary> sessions() {
        // 实时拉投影：外部（测试/插件）新建或改名后，侧栏下一次刷新就能看到
        Snapshot snapshot = app == null ? null : app.snapshot();
        sessionSummaries = snapshot == null ? List.of() : snapshot.sessions();
        return sessionSummaries;
    }

    @Override
    public String activeId() {
        return activeId;
    }

    @Override
    public List<MessageView> messages(String sessionId) {
        SessionView view = app == null ? null : app.session(sessionId);
        return view == null ? List.of() : view.messages();
    }

    @Override
    public void pin(String sessionId, boolean pinned) {
        if (app != null) {
            app.pinSession(sessionId, pinned);
        }
    }

    @Override
    public void rename(String sessionId, String title) {
        if (app != null) {
            app.renameSession(sessionId, title);
        }
    }

    @Override
    public void delete(String sessionId) {
        if (app == null) {
            return;
        }
        if (isGenerating(sessionId)) {
            // core 也拒删运行中的会话；在这里先拦一道，省得点了没反应
            Ui.messageDialog(this, "删除", "这段会话还在生成，先停止再删除。");
            return;
        }
        if (!app.deleteSession(sessionId)) {
            Ui.messageDialog(this, "删除", "删除失败：会话可能已经不存在。");
        }
        refreshSessions();
    }

    /**
     * core 删掉了一条消息（MessageRemoved：重新生成删旧回答、插件改写历史）：按 id 摘卡。
     * 界面可能已经乐观移除过（本机的"重新生成"先摘再发命令），找不到就是无操作。
     */
    public void removeMessageCard(String sessionId, String messageId) {
        if (sessionId == null || messageId == null || !sessionId.equals(displayedConvId)) {
            return;
        }
        for (int i = 0; i < messageCards.size(); i++) {
            MessageCard card = messageCards.get(i);
            if (messageId.equals(card.message.messageId())) {
                messageCards.remove(i);
                waterfallPanel.remove(card.card);
                waterfallRowCount = Math.max(0, waterfallRowCount - 1);
                refreshRegenerateButtons();
                updateMaterialization();
                waterfallPanel.revalidate();
                waterfallPanel.repaint();
                return;
            }
        }
    }

    /** 会话级偏好恢复：思考强度/权限模式下拉跟回该会话的选择；投影没值就保持当前选中不动 */
    private void restoreConversationOptions(SessionView session) {
        ReasoningEffortEnum effort = ViewAdapter.spiEffort(session.effort());
        if (effort != null) {
            for (int i = 0; i < EFFORT_OPTIONS.length; i++) {
                if (EFFORT_OPTIONS[i] == effort) {
                    effortCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
        AgentMode mode = ViewAdapter.spiMode(session.mode());
        if (mode != null) {
            for (int i = 0; i < MODE_OPTIONS.length; i++) {
                if (MODE_OPTIONS[i] == mode) {
                    modeCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    /** 模型下拉恢复：记录的（方案，模型）还在下拉里就选中它；没记录或已失效保持当前选中不动 */
    private void restoreConversationModel(SessionView session) {
        if (session.modelName() == null) {
            return;
        }
        for (int i = 0; i < modelCombo.getItemCount(); i++) {
            if (!(modelCombo.getItemAt(i) instanceof ModelOption option)
                    || !option.modelName().equals(session.modelName())
                    || !option.profileName().equals(session.modelProfile())) {
                continue;
            }
            if (!option.equals(modelCombo.getSelectedItem())) {
                modelCombo.setSelectedItem(option);
            }
            return;
        }
    }

    /** 把进行中的流式句柄重新挂到重建后的卡片上（按消息同一性匹配）；只处理当前会话的 */
    private void rebindLiveStreams(String conversationId) {
        for (LiveStream stream : liveStreams) {
            if (!stream.conversationId().equals(conversationId)) {
                continue;
            }
            for (MessageCard card : messageCards) {
                // 只能比 messageId：卡片是按投影重建的，每次都是新实例，引用相等永远不成立
                if (sameMessage(card.message, stream.message())) {
                    stream.rebind(card);
                    break;
                }
            }
        }
    }

    /** “同一条消息”判据：句柄与卡片各自持有不同的 record 实例，唯一稳定的是 messageId */
    private static boolean sameMessage(Message a, Message b) {
        return a != null && b != null && a.messageId() != null && a.messageId().equals(b.messageId());
    }

    /**
     * 按 messageId 找已上屏的卡片：重复的 {@code MessageAppended}（投影先到、事件后到）会在这里命中，
     * 建卡入口据此复用而不是再插一张。只在 EDT 上调用。
     */
    private MessageCard cardFor(String messageId) {
        if (messageId == null) {
            return null;
        }
        for (MessageCard card : messageCards) {
            if (card.message != null && messageId.equals(card.message.messageId())) {
                return card;
            }
        }
        return null;
    }

    /** 把一条消息的卡片骨架插到瀑布流末尾：用户卡片定宽靠右、AI 卡片通栏，返回卡片记录。
     * 内容组件不在这里建（窗口化），由 updateMaterialization 决定哪些卡片 fillCard */
    private MessageCard insertMessageCard(Message message) {
        boolean user = Message.ROLE_USER.equals(message.role());
        boolean tool = message.isToolCall();
        MarkdownPane markdown = null;
        ThinkingPane thinking = null;
        if (!user && !tool) {
            markdown = new MarkdownPane(prefs.contentFontSize());
            markdown.setContent(message.text()); // 只解析+测量，行组件等物化时才建
            thinking = new ThinkingPane(prefs.contentFontSize());
            thinking.setContent(message.thinking()); // 独立思考独立字段；旧格式思考还嵌在正文里，这里为空
        }

        Ui.RoundPanel card = Ui.card(user ? Ui.USER_CARD_BG : Ui.CARD_BG);
        card.setLayout(new OverlayCardLayout());
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 16));
        // 先按下限高度占位，等测量出文本实际高度后再修正；宽度交给 GridBag 的 fill/anchor 控制
        card.setPreferredSize(new Dimension(0, CARD_MIN_HEIGHT_AI));

        waterfallPanel.add(card, rowConstraints(user));
        waterfallRowCount++;
        MessageCard messageCard = new MessageCard(card, user, tool, message, markdown);
        messageCard.thinking = thinking;
        if (markdown != null) {
            // 思考块折叠切换（P1-7）后高度变了：重测所在卡片；独立思考区增量/开合同样走这条
            Runnable refit = () -> {
                int index = messageCards.indexOf(messageCard);
                if (index >= 0) {
                    fitCardHeight(index);
                }
            };
            markdown.setOnHeightChange(refit);
            thinking.setOnHeightChange(refit);
        }
        attachHoverMenu(messageCard);
        messageCards.add(messageCard);
        emptyHint.setVisible(false);

        fitCardHeight(messageCards.size() - 1);
        waterfallPanel.revalidate();
        return messageCard;
    }

    /** 把卡片内容（角色行/正文/尾行/悬停菜单）建出来；只有视口附近的卡片才物化（P2-2 窗口化） */
    private void fillCard(MessageCard messageCard) {
        if (messageCard.materialized) {
            return;
        }
        messageCard.materialized = true;
        JPanel card = messageCard.card;
        Message message = messageCard.message;
        boolean user = messageCard.user;
        boolean tool = messageCard.tool;

        JComponent content;
        if (tool) {
            content = buildToolContent(messageCard);
        } else if (user) {
            JTextPane textPane = Ui.displayTextPane();
            textPane.setFont(new Font("微软雅黑", Font.PLAIN, prefs.contentFontSize()));
            // 没设过前景色的文本组件默认黑字，深色主题下必须显式给（见踩坑 #19）
            textPane.setForeground(Ui.TEXT);
            textPane.setText(message.text());
            // 长内容折叠（主流做法）：超帽收成内部滚动预览，尾行出"展开全文/收起"；
            // 帽与 fitCardHeight 用户分支同一常量，显示与测量一致
            int panelWidth = waterfallPanel.getWidth();
            int userWidth = Math.max(USER_CARD_MIN_WIDTH, Math.min(USER_CARD_MAX_WIDTH,
                    (panelWidth > 0 ? panelWidth : 600) * 2 / 3));
            int textWidth = userWidth - CARD_SIDE_INSETS;
            if (measureTextHeight(message.text(), prefs.contentFontSize(), textWidth)
                    > USER_TEXT_CAP && !expandedUserTexts.contains(message)) {
                JScrollPane scroll = new JScrollPane(textPane,
                        JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                        JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
                scroll.setBorder(BorderFactory.createEmptyBorder());
                scroll.setOpaque(false);
                scroll.getViewport().setOpaque(false);
                scroll.setViewportBorder(BorderFactory.createEmptyBorder());
                scroll.getVerticalScrollBar().setUnitIncrement(16);
                Ui.styleScrollPane(scroll);
                scroll.setPreferredSize(new Dimension(0, USER_TEXT_CAP));
                content = scroll;
            } else {
                content = textPane;
            }
        } else {
            messageCard.markdown.materialize();
            messageCard.thinking.materialize();
            // 正文上方挂独立思考区：同一张卡片、独立组件；没思考内容时它自己不显示也不占高
            JPanel aiBody = new JPanel(new BorderLayout(0, THINK_GAP));
            aiBody.setOpaque(false);
            aiBody.add(messageCard.thinking, BorderLayout.NORTH);
            aiBody.add(messageCard.markdown, BorderLayout.CENTER);
            content = aiBody;
        }
        messageCard.content = content;

        if (!user && !tool) {
            JLabel roleLabel = new JLabel("AI");
            roleLabel.setFont(new Font("微软雅黑", Font.BOLD, 13));
            roleLabel.setForeground(Ui.ACCENT);
            roleLabel.setHorizontalAlignment(SwingConstants.LEFT);
            card.add(roleLabel, BorderLayout.NORTH);
        }

        JPanel timeRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        timeRow.setOpaque(false);
        // 折叠的工具卡不挂时间行：整个卡片就是一行头部（时间展开后可见）
        boolean toolCollapsed = tool && !expandedToolCalls.contains(toolKey(message));
        if (!toolCollapsed) {
            JLabel timeLabel = new JLabel(TIME_FORMAT.format(Instant.ofEpochMilli(message.time())));
            timeLabel.setFont(new Font("微软雅黑", Font.PLAIN, 12));
            timeLabel.setForeground(Ui.TEXT_SECONDARY);
            timeRow.add(timeLabel);
        }
        if (user) {
            // 用户消息"展开全文/收起"（长内容折叠，短消息不挂）+ 复制（计划外）：拷用户原文
            JButton expandText = createExpandTextButton(messageCard);
            if (expandText != null) {
                timeRow.add(expandText);
            }
            timeRow.add(createCopyButton(() -> message.text() == null ? "" : message.text()));
        } else if (!tool) {
            MarkdownPane pane = messageCard.markdown;
            timeRow.add(createCopyButton(pane::getText));
            messageCard.regenerate = createRegenerateButton();
            timeRow.add(messageCard.regenerate);
        }
        card.add(content, BorderLayout.CENTER);
        if (!toolCollapsed) {
            card.add(timeRow, BorderLayout.SOUTH);
        }
        if (!user && !tool) {
            // 分叉挂在 AI 回复上（对齐 Codex/ZCode：以某次对话状态为锚点继续），用户卡片不挂菜单
            JButton menuButton = createMenuButton();
            // 浮层用 BorderLayout 不认识的约束名：布局器不会给它分配区域（无约束的 add 会被当成
            // CENTER 顶掉真正的内容组件），位置完全由 OverlayCardLayout.layoutContainer 负责
            card.add(menuButton, "overlay");
            // z-order 0 才是顶层：add 追加到末尾反而是最底层，按钮与内容重叠区的点击会被
            // 透明的内容组件截走（可见但点不到，见踩坑 #21）
            card.setComponentZOrder(menuButton, 0);
            messageCard.menu = menuButton;
            menuButton.addActionListener(e -> showForkMenu(menuButton, messageCard));
        }
        card.doLayout(); // 浮层坐标在布局器里，先摆好再画
        refreshRegenerateButtons();
    }

    /** 头部一行放不下完整参数：折行压扁、超长截断，只当摘要看 */
    private static String toolArgsSummary(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String flat = raw.replace("\n", " ");
        return flat.length() > 80 ? flat.substring(0, 80) + "…" : flat;
    }

    /** 工具调用卡内容：一行头部（折叠箭头 + "工具"角色标 + 工具名 + 参数摘要 + 状态徽标），默认收成
     *  一行（P1-4）；点头部展开结果区，展开态挂参数全文区（超长封顶滚动），结果文本下挂
     *  "复制参数/复制结果"。待确认态的"允许/拒绝"按钮挂在头部，折叠不影响审批 */
    private JComponent buildToolContent(MessageCard messageCard) {
        Message message = messageCard.message;
        boolean expanded = expandedToolCalls.contains(toolKey(message));
        // 头部三段式：WEST 箭头+角色标+工具名 / CENTER 参数摘要 / EAST 状态徽标+审批按钮。
        // BorderLayout 的 EAST/WEST 按各自首选宽定位、
        // 永不裁剪，被盖住也是后 add 的 EAST 盖在上面（z-order 顶）——按钮永远完整可见可点，
        // 空间不足先让位的是中间的参数摘要（CENTER 区域宽度= 卡宽-两端首选宽）。
        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftGroup.setOpaque(false);
        // 折叠箭头自绘（Ui.Chevron）：▸▶ 在微软雅黑里缺字形渲染成方框（踩坑 #5，字符探针实测）
        Ui.Chevron chevron = new Ui.Chevron(expanded);
        chevron.setForeground(Ui.TEXT_SECONDARY);
        leftGroup.add(chevron);
        JLabel roleLabel = new JLabel("工具");
        roleLabel.setFont(new Font("微软雅黑", Font.BOLD, 13));
        roleLabel.setForeground(Ui.ACCENT);
        leftGroup.add(roleLabel);
        JLabel nameLabel = new JLabel(message.toolName());
        nameLabel.setFont(new Font("Monospaced", Font.BOLD, 13));
        nameLabel.setForeground(Ui.TEXT);
        leftGroup.add(nameLabel);
        // 参数标签恒建（哪怕此刻还没有参数）：参数流式到达时原地改文本，不用重建头部。
        // 在 CENTER 里被裁剪也别截花：左对齐让可见部分始终从参数开头读起
        JLabel argsLabel = new JLabel(toolArgsSummary(message.toolArgs()));
        argsLabel.setFont(new Font("Monospaced", Font.PLAIN, 12));
        argsLabel.setForeground(Ui.TEXT_SECONDARY);
        argsLabel.setHorizontalAlignment(SwingConstants.LEFT);
        messageCard.toolArgsLabel = argsLabel;
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        header.setName("tool-header"); // Shot 回归定位（点头部折叠/展开）
        header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        header.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (!expandedToolCalls.remove(toolKey(message))) {
                    expandedToolCalls.add(toolKey(message));
                }
                rebuildCard(messageCard);
            }
        });
        header.add(leftGroup, BorderLayout.WEST);
        header.add(argsLabel, BorderLayout.CENTER);
        boolean running = "running".equals(message.toolStatus());
        boolean error = "error".equals(message.toolStatus());
        boolean interrupted = "interrupted".equals(message.toolStatus()); // 崩溃残留（P0-5），灰态
        boolean bgRunning = Message.STATUS_BG_RUNNING.equals(message.toolStatus());
        boolean bgDone = Message.STATUS_BG_DONE.equals(message.toolStatus());
        boolean bgKilled = Message.STATUS_BG_KILLED.equals(message.toolStatus());
        // 待确认（P0-4 权限确认卡）：卡片手里攥着一个还没被点的审批 future。
        // 徽标沿用三态色位，警示色比"失败"收敛；旁边挂"允许/拒绝"两按钮
        boolean pending = running && messageCard.approval != null && !messageCard.approval.isDone();
        JLabel statusLabel = new JLabel(pending ? "待确认" : running ? "运行中…" : error ? "失败"
                : interrupted ? "已中断" : bgRunning ? "后台运行中…" : bgKilled ? "已终止"
                : bgDone ? "后台完成" : "完成");
        statusLabel.setFont(new Font("微软雅黑", Font.PLAIN, 11));
        statusLabel.setForeground(pending ? Ui.WARNING : running ? Ui.ACCENT : bgRunning ? Ui.WARNING
                : error ? Ui.DANGER : Ui.TEXT_SECONDARY);
        // EAST 段最后 add：极窄两端重叠时按钮画在上层、命中测试也归它，保证可点
        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightGroup.setOpaque(false);
        rightGroup.add(statusLabel);
        if (pending) {
            rightGroup.add(createApprovalButton(messageCard, "允许", true));
            rightGroup.add(createApprovalButton(messageCard, "拒绝", false));
        } else if ((bgRunning || (running && messageCard.executing)) && backGroundTaskControl != null) {
            // 后台任务控制（B 阶段）：读一眼当前输出 / 手动终止。前台"运行中"卡要等进入
            // 执行期（executing）才挂——参数拼接期进程还不存在，审批等待期是"允许/拒绝"。
            // 动作在后台线程走 BackGroundTaskControl，终止后的编排按任务类型分流（Main）
            rightGroup.add(createBgControlButton(messageCard, "查看输出", true));
            rightGroup.add(createBgControlButton(messageCard, "终止", false));
        }
        header.add(rightGroup, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setOpaque(false);
        content.add(header, BorderLayout.NORTH);
        if (expanded) {
            // 与 fitCardHeight 同源的正文宽度（工具卡通栏 GetGridBag：卡宽 - 侧衬）；首布局前
            // waterfall 还没宽度，给个常规值兜底——之后 resize 会按新宽度重测重排
            int panelWidth = waterfallPanel.getWidth();
            int textWidth = Math.max(0, (panelWidth > 0 ? panelWidth : 400) - CARD_SIDE_INSETS);
            JPanel middle = new JPanel(new BorderLayout(0, 6));
            middle.setOpaque(false);
            // 参数全文区（计划外）：摘要一行放不下完整 JSON，展开看全部；空参数不挂
            String argsText = message.toolArgs();
            if (argsText != null && !argsText.isBlank()) {
                JLabel argsCaption = new JLabel("参数");
                argsCaption.setFont(new Font("微软雅黑", Font.BOLD, 11));
                argsCaption.setForeground(Ui.TEXT_SECONDARY);
                JTextArea argsArea = Ui.displayTextArea();
                argsArea.setFont(new Font("Monospaced", Font.PLAIN, TOOL_RESULT_FONT_SIZE));
                // 没设过前景色的文本组件默认黑字，深色主题下必须显式给（见踩坑 #19）
                argsArea.setForeground(Ui.TEXT);
                argsArea.setText(argsText);
                argsArea.setLineWrap(true);
                argsArea.setWrapStyleWord(false);
                JScrollPane argsScroll = new JScrollPane(argsArea,
                        JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                        JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
                argsScroll.setBorder(BorderFactory.createEmptyBorder());
                argsScroll.setOpaque(false);
                argsScroll.getViewport().setOpaque(false);
                argsScroll.setViewportBorder(BorderFactory.createEmptyBorder());
                argsScroll.getVerticalScrollBar().setUnitIncrement(16);
                Ui.styleScrollPane(argsScroll);
                // 高度帽与展开高度公式同一常量（ARGS_TEXT_CAP），实际显示差异由按需滚动条兜住
                argsScroll.setPreferredSize(new Dimension(0, Math.min(
                        measureToolResultHeight(argsText, textWidth), ARGS_TEXT_CAP)));
                JPanel argsBlock = new JPanel(new BorderLayout(0, 4));
                argsBlock.setOpaque(false);
                argsBlock.add(argsCaption, BorderLayout.NORTH);
                argsBlock.add(argsScroll, BorderLayout.CENTER);
                middle.add(argsBlock, BorderLayout.NORTH);
            }
            JTextArea result = Ui.displayTextArea();
            result.setFont(new Font("Monospaced", Font.PLAIN, TOOL_RESULT_FONT_SIZE));
            // 没设过前景色的文本组件默认黑字，深色主题下必须显式给（见踩坑 #19）
            result.setForeground(Ui.TEXT);
            result.setText(toolResultText(message, messageCard));
            result.setLineWrap(true);
            result.setWrapStyleWord(false);
            JScrollPane scroll = new JScrollPane(result,
                    JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                    JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false); // 滚动容器背景两处一起设，深色下边框内衬不露白（踩坑 #19）
            scroll.getViewport().setOpaque(false);
            scroll.setViewportBorder(BorderFactory.createEmptyBorder());
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            Ui.styleScrollPane(scroll);
            middle.add(scroll, BorderLayout.CENTER);

            JPanel copyRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
            copyRow.setOpaque(false);
            // bg 回显卡片超长折叠：预览态/展开态都在复制行左侧给出切换（与 fitCardHeight 同一帽）。
            // 快照在场时不挂：结果区已按 TOOL_RESULT_CAP 全高展开，"收起"按了也没有可见变化
            boolean hasPeek = messageCard.peekResult != null;
            boolean bgCollapsed = !hasPeek && resultCap(messageCard, message.text(), textWidth) != TOOL_RESULT_CAP;
            boolean bgExpanded = !hasPeek && expandedBgResults.contains(toolKey(message))
                    && message.text() != null
                    && measureToolResultHeight(message.text(), textWidth) > TOOL_RESULT_CAP;
            if (bgCollapsed || bgExpanded) {
                copyRow.add(createBgResultExpandButton(messageCard), 0);
            }
            copyRow.add(createCopyButton("复制参数", () -> message.toolArgs() == null ? "" : message.toolArgs()));
            copyRow.add(createCopyButton("复制结果", () -> message.text() == null ? "" : message.text()));
            middle.add(copyRow, BorderLayout.SOUTH);
            content.add(middle, BorderLayout.CENTER);
        }
        return content;
    }

    /**
     * 工具卡结果区的高度帽：bg 回显卡片（运行中/完成/已终止）超长时默认收成预览
     * （BG_RESULT_PREVIEW_CAP，"展开全部"后恢复 TOOL_RESULT_CAP 的完整滚动区），
     * 其余卡片恒为 TOOL_RESULT_CAP。与 fitCardHeight 共用，显示与测量必须一致。
     * "查看输出"的瞬时快照在场时直接给完整滚动区——快照是用户主动要看的东西，
     * 收成 200px 预览帽就违背了点击本意（用户报"看着费劲"），与终态结果同一顶帽。
     */
    private int resultCap(MessageCard card, String resultText, int textWidth) {
        Message m = card.message;
        if (card.peekResult != null) {
            return TOOL_RESULT_CAP;
        }
        boolean bg = Message.STATUS_BG_RUNNING.equals(m.toolStatus())
                || Message.STATUS_BG_DONE.equals(m.toolStatus())
                || Message.STATUS_BG_KILLED.equals(m.toolStatus());
        if (!bg || expandedBgResults.contains(toolKey(m))) {
            return TOOL_RESULT_CAP;
        }
        return measureToolResultHeight(resultText, textWidth) > BG_RESULT_PREVIEW_CAP + 40
                ? BG_RESULT_PREVIEW_CAP : TOOL_RESULT_CAP;
    }

    /** bg 回显结果的"展开全部/收起"：翻 expandedBgResults 后重擦卡片（帽随之切换） */
    private JButton createBgResultExpandButton(MessageCard card) {
        boolean expanded = expandedBgResults.contains(toolKey(card.message));
        JButton button = Ui.button(expanded ? "收起" : "展开全部");
        button.setFont(new Font("微软雅黑", Font.PLAIN, 11));
        button.addActionListener(e -> {
            if (!expandedBgResults.remove(toolKey(card.message))) {
                expandedBgResults.add(toolKey(card.message));
            }
            rebuildCard(card);
        });
        return button;
    }

    /** 用户消息"展开全文/收起"（长内容折叠）：短消息返回 null 不挂；点击翻 expandedUserTexts
     *  后重擦卡片（预览滚动 ↔ 自然高度） */
    private JButton createExpandTextButton(MessageCard card) {
        int panelWidth = waterfallPanel.getWidth();
        int userWidth = Math.max(USER_CARD_MIN_WIDTH, Math.min(USER_CARD_MAX_WIDTH,
                (panelWidth > 0 ? panelWidth : 600) * 2 / 3));
        int textWidth = userWidth - CARD_SIDE_INSETS;
        int textHeight = measureTextHeight(card.message.text(),
                prefs.contentFontSize(), textWidth);
        if (textHeight <= USER_TEXT_CAP) {
            return null;
        }
        boolean expanded = expandedUserTexts.contains(card.message);
        JButton button = Ui.button(expanded ? "收起" : "展开全文");
        button.setFont(new Font("微软雅黑", Font.PLAIN, 11));
        button.addActionListener(e -> {
            if (!expandedUserTexts.remove(card.message)) {
                expandedUserTexts.add(card.message);
            }
            rebuildCard(card);
        });
        return button;
    }

    /** 工具卡展开状态键：callId（会话/重启间按它记忆），无 callId 的旧消息退化为时间戳 */
    private static String toolKey(Message message) {
        return message.callId() != null ? message.callId() : "t" + message.time();
    }

    /** 摘掉卡片内容（滚出视口）：组件全部丢弃，解析与测量数据留在 MarkdownPane 里 */
    private void drainCard(MessageCard messageCard) {
        if (!messageCard.materialized) {
            return;
        }
        messageCard.materialized = false;
        messageCard.card.removeAll();
        if (messageCard.markdown != null) {
            messageCard.markdown.dematerialize();
            messageCard.thinking.dematerialize(); // 数据留在面板里，滚动容器随组件丢弃
        }
        messageCard.content = null;
        messageCard.toolArgsLabel = null;
        messageCard.regenerate = null;
        messageCard.menu = null;
    }

    /** 工具卡结构变化（待确认 ↔ 运行中 ↔ 终态）时重擦重建内容并重测高度；用户贴着底部就保持贴底 */
    private void rebuildCard(MessageCard card) {
        if (!messageCards.contains(card)) {
            return;
        }
        boolean follow = isNearBottom();
        drainCard(card);
        fillCard(card);
        fitCardHeight(messageCards.indexOf(card));
        if (follow) {
            scrollToBottom();
        }
    }

    /**
     * 窗口化（P2-2）：短会话全量渲染；超过阈值的长会话只物化视口附近（上下各留余量）的卡片，
     * 最后一张恒物化（流式追加与"重新生成"都挂在它上面）。滚动/重排后调用，按当前视口位置收敛。
     */
    private static final int MATERIALIZE_THRESHOLD = 60;
    private static final int MATERIALIZE_MARGIN = 2;
    /** GridBag 每行卡片下方的间距（rowConstraints 里的 insets.bottom），估算视口区间用 */
    private static final int ROW_GAP = 12;

    private void updateMaterialization() {
        int n = messageCards.size();
        if (n <= MATERIALIZE_THRESHOLD) {
            for (MessageCard card : messageCards) {
                fillCard(card);
            }
            return;
        }
        Rectangle visible = waterfallScroll.getViewport().getViewRect();
        int start = 0;
        int top = 0;
        while (start < n && top + rowBlockHeight(start) <= visible.y) {
            top += rowBlockHeight(start);
            start++;
        }
        int end = start;
        int bottom = top;
        while (end < n && bottom < visible.y + visible.height) {
            bottom += rowBlockHeight(end);
            end++;
        }
        int from = Math.max(0, start - MATERIALIZE_MARGIN);
        int to = Math.min(n - 1, end + MATERIALIZE_MARGIN);
        for (int i = 0; i < n; i++) {
            boolean want = i >= from && i <= to || i == n - 1;
            if (want) {
                fillCard(messageCards.get(i));
            } else {
                drainCard(messageCards.get(i));
            }
        }
    }

    /** 一张卡片在瀑布流里占的高度（卡高 + 行间距），供视口区间估算 */
    private int rowBlockHeight(int index) {
        return messageCards.get(index).card.getPreferredSize().height + ROW_GAP;
    }

    /** 卡片右上角的"…"消息操作按钮：默认隐藏，悬停卡片时出现 */
    private JButton createMenuButton() {
        JButton menu = Ui.button("…");
        menu.setFont(new Font("微软雅黑", Font.BOLD, 12));
        menu.setPreferredSize(new Dimension(28, 20));
        menu.setToolTipText("消息操作");
        menu.setVisible(false);
        return menu;
    }

    /** 悬停显示"…"、移出隐藏。进出子组件（文本区、按钮）也会触发父容器的 exited，用指针位置兜底 */
    private void attachHoverMenu(MessageCard messageCard) {
        JPanel card = messageCard.card;
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (messageCard.menu != null) {
                    setMenuVisible(messageCard.menu, true);
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (messageCard.menu == null || isPointerInside(card)) {
                    return; // 卡片已摘空，或只是滑进了卡片内部的子组件
                }
                setMenuVisible(messageCard.menu, false);
            }
        });
    }

    /** 指针当前是否仍在组件范围内（按屏幕坐标判断） */
    private boolean isPointerInside(Component component) {
        PointerInfo info = MouseInfo.getPointerInfo();
        if (info == null) {
            return false;
        }
        try {
            Point location = component.getLocationOnScreen();
            return new Rectangle(location, component.getSize()).contains(info.getLocation());
        } catch (IllegalComponentStateException e) {
            return false; // 组件已被移除或隐藏，悬停状态自然失效
        }
    }

    private void setMenuVisible(JButton menuButton, boolean visible) {
        boolean show = visible && !isGenerating(displayedConvId);
        if (menuButton.isVisible() == show) {
            return;
        }
        menuButton.setVisible(show);
        if (show) {
            Container card = menuButton.getParent();
            card.doLayout(); // 浮层坐标在布局器里，先摆好再画
            card.repaint();
        }
    }

    /** "…"菜单：AI 卡片提供分叉（单条删除已移除，用户卡片不挂菜单） */
    private void showForkMenu(JButton anchor, MessageCard owner) {
        JPopupMenu popup = new JPopupMenu();
        Ui.stylePopupMenu(popup);
        JMenuItem fork = Ui.menuItem("分叉对话");
        fork.addActionListener(e -> forkConversation(owner));
        popup.add(fork);
        popup.show(anchor, 0, anchor.getHeight() + 2);
    }

    /** 分叉：以这条 AI 回复为分叉点开新会话（含这条回复，从该状态继续），原会话不动 */
    private void forkConversation(MessageCard card) {
        if (isGenerating(displayedConvId) || app == null) {
            return;
        }
        String forked = app.forkSession(displayedConvId, card.message.messageId());
        if (forked != null) {
            // core 的 fork 只复制消息/标题/工作区，不带模型与偏好：沿用输入区当前选择
            //（此刻显示的还是源会话的选择），先盖再切，否则分叉的首轮同样落到全局默认
            stampInputOptions(forked);
            reloadSessions();
            loadSession(forked);
        }
    }

    /** 瀑布流一行的 GridBag 约束：用户卡片靠右上且不定宽，AI 卡片水平撑满 */
    private GridBagConstraints rowConstraints(boolean user) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = waterfallRowCount;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 12, 0);
        if (user) {
            gbc.anchor = GridBagConstraints.NORTHEAST;
            gbc.fill = GridBagConstraints.NONE;
        } else {
            gbc.anchor = GridBagConstraints.CENTER;
            gbc.fill = GridBagConstraints.HORIZONTAL;
        }
        return gbc;
    }

    /** AI 卡片右下角的复制按钮，拷贝 Supplier 给的文本（Markdown 原文），点击后短暂提示"已复制" */
    private JButton createCopyButton(Supplier<String> source) {
        return createCopyButton("复制", source);
    }

    /** 复制按钮（工具卡 P1-4 的"复制参数/复制结果"与 AI 卡的"复制"共用），点击后短暂提示"已复制" */
    private JButton createCopyButton(String label, Supplier<String> source) {
        JButton copyButton = Ui.button(label);
        copyButton.setFont(new Font("微软雅黑", Font.PLAIN, 11));
        copyButton.setPreferredSize(new Dimension(56, 22));
        copyButton.setToolTipText("复制到剪贴板");
        copyButton.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(source.get()), null);
            copyButton.setText("已复制");
            Timer reset = new Timer(1200, ev -> copyButton.setText(label));
            reset.setRepeats(false);
            reset.start();
        });
        return copyButton;
    }

    /** 重新生成按钮：只在最后一张 AI 卡片上可见（refreshRegenerateButtons 控制显隐） */
    private JButton createRegenerateButton() {
        JButton button = Ui.button("重新生成");
        button.setFont(new Font("微软雅黑", Font.PLAIN, 11));
        button.setPreferredSize(new Dimension(76, 22));
        button.setToolTipText("删除这条回复并让 AI 重新回答");
        button.addActionListener(e -> requestRegenerate());
        return button;
    }

    /** 权限确认卡（P0-4）的"允许/拒绝"：写入 decision 后重建卡片（待确认态消失，回到运行中/终态）。
     *  等待放行的后端线程读同一个 future，卡片只管写入，不管执行 */
    private JButton createApprovalButton(MessageCard card, String text, boolean approved) {
        JButton button = approved ? Ui.primaryButton(text) : Ui.dangerButton(text);
        button.setFont(new Font("微软雅黑", Font.BOLD, 11));
        button.setPreferredSize(new Dimension(52, 22));
        button.addActionListener(e -> {
            CompletableFuture<Boolean> decision = card.approval;
            if (decision == null || decision.isDone()) {
                return; // 已被另一击/外层清理决掉：按钮理论上随重建消失了，兜底不双写
            }
            decision.complete(approved);
            refreshSidebarBadges(); // 审批决出，"待确认"标注熄灭
            rebuildCard(card);
        });
        return button;
    }

    /** 后台运行中卡片的"查看输出/终止"（B 阶段）：动作在后台线程走 BackGroundTaskControl，
     *  结果回 EDT 收尾。终止成功后的落库、上屏与续轮由控制实现方（Main）按契约编排，卡片只发起 */
    private JButton createBgControlButton(MessageCard card, String text, boolean peek) {
        JButton button = peek ? Ui.button(text) : Ui.dangerButton(text);
        button.setFont(new Font("微软雅黑", Font.BOLD, 11));
        button.setPreferredSize(new Dimension(peek ? 76 : 52, 22));
        button.addActionListener(e -> {
            String conversationId = displayedConvId; // 物化卡片必属当前显示会话
            String callId = card.message.callId();
            CompletableFuture.runAsync(() -> {
                if (peek) {
                    String snap = backGroundTaskControl.output(conversationId, callId);
                    SwingUtilities.invokeLater(() -> {
                        card.peekResult = snap == null || snap.isBlank() ? "(暂无输出)" : snap.strip();
                        expandedToolCalls.add(toolKey(card.message)); // 有快照就顺手展开
                        if (messageCards.contains(card)) {
                            rebuildCard(card);
                        }
                    });
                } else if (!backGroundTaskControl.kill(conversationId, callId)) {
                    System.err.println("后台任务终止未成功: " + callId);
                    // 卡片维持"后台运行中"，终止按钮仍在，可重试；落库由 kill 返回 true 的实现方编排
                }
            });
        });
        return button;
    }

    /** 工具卡结果区文本：终态结果 + （后台运行中时的）瞬时输出快照段。快照仅存内存，
     *  随终态回填（onBackGroundTaskDone/Killed 置空）或卡片按仓库重建自然丢弃 */
    private static String toolResultText(Message message, MessageCard card) {
        if (card.peekResult == null) {
            return message.text();
        }
        return message.text() + "\n—— 输出快照（" + TIME_FORMAT.format(Instant.now())
                + "，瞬时数据）——\n" + card.peekResult;
    }

    /** 只有最后一张 AI 卡片显示重新生成（且生成中隐藏），其余 AI 卡片的按钮一律藏掉；悬停菜单同步藏起 */
    private void refreshRegenerateButtons() {
        boolean generating = isGenerating(displayedConvId);
        int last = messageCards.size() - 1;
        for (int i = 0; i < messageCards.size(); i++) {
            MessageCard card = messageCards.get(i);
            if (card.regenerate != null) {
                card.regenerate.setVisible(!generating && i == last);
            }
            if (generating && card.menu != null) {
                card.menu.setVisible(false);
            }
        }
    }

    /** 重新生成：先把最后一张 AI 卡片从界面移除（仓库删除由后端在回调里做），再通知后端重新请求 */
    private void requestRegenerate() {
        if (isGenerating(displayedConvId) || messageCards.isEmpty() || messageCards.get(messageCards.size() - 1).user) {
            return;
        }
        MessageCard last = messageCards.remove(messageCards.size() - 1);
        waterfallPanel.remove(last.card);
        waterfallRowCount = Math.max(0, waterfallRowCount - 1);
        refreshRegenerateButtons();
        waterfallPanel.revalidate();
        if (regenerateHandler != null && activeId != null) {
            stampInputOptions(activeId); // 重新生成与发送同一套语义：先按输入区当前选择盖戳
            regenerateHandler.accept(activeId);
        }
    }

    private static String displayTitle(String title) {
        return title == null || title.isBlank() ? "新对话" : title;
    }

    /** 主区：空态提示 + 纵向瀑布流排列的消息卡片，卡片多时可滚动 */
    private void initMainArea() {
        innerPanel = new JPanel(new BorderLayout(10, 10));
        waterfallPanel = new JPanel();
        waterfallScroll = new JScrollPane(waterfallPanel,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        emptyHint = new JLabel("在下方输入，或从左侧选一段历史对话", SwingConstants.CENTER);
        innerPanel.setBackground(Ui.BG);
        waterfallPanel.setBackground(Ui.BG);
        waterfallPanel.setLayout(new GridBagLayout());

        emptyHint.setFont(new Font("微软雅黑", Font.BOLD, 15));
        emptyHint.setForeground(Ui.TEXT_SECONDARY);
        emptyHint.setAlignmentX(Component.CENTER_ALIGNMENT);

        // 首次布局或窗口拉伸导致宽度变化时，重新按折行结果测一遍各卡片高度
        waterfallPanel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fitAllCardHeights();
            }
        });

        waterfallScroll.setBorder(BorderFactory.createEmptyBorder(24, SIDE_MARGIN, 8, SIDE_MARGIN));
        waterfallScroll.setBackground(Ui.BG);
        waterfallScroll.getViewport().setBackground(Ui.BG);
        waterfallScroll.getVerticalScrollBar().setUnitIncrement(16);
        Ui.styleScrollPane(waterfallScroll);
        // 滚动即换窗：长会话只物化视口附近的卡片（P2-2）。
        // 监听视口而不是滚动条：滚动条事件到达时视口位置还没同步过来（慢一拍），视口的
        // change 事件在 viewPosition 更新之后触发，getViewRect 才是准的
        waterfallScroll.getViewport().addChangeListener(e -> updateMaterialization());
        innerPanel.add(waterfallScroll, BorderLayout.CENTER);
        // 上边栏只剩会话内搜索条（默认隐藏；原工作区显示条已随侧栏按工作区分组移除——
        // 工作区唯一可见处是侧栏分组头，加号还能直接在该工作区新建）
        searchBar = buildSearchBar();
        searchBar.setVisible(false);
        innerPanel.add(searchBar, BorderLayout.NORTH);
    }

    /** 会话内搜索（Ctrl+F）：搜索条挂在主区顶部，默认隐藏 */
    private JPanel buildSearchBar() {
        searchField = new JTextField();
        Ui.styleInput(searchField);
        searchField.setPreferredSize(new Dimension(220, 28));
        searchCountLabel = new JLabel("");
        searchCountLabel.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        searchCountLabel.setForeground(Ui.TEXT_SECONDARY);
        JButton prevButton = Ui.button("上一个");
        JButton nextButton = Ui.button("下一个");
        JButton closeButton = Ui.button("收起");
        for (JButton button : new JButton[]{prevButton, nextButton, closeButton}) {
            button.setFont(new Font("微软雅黑", Font.PLAIN, 12));
            button.setPreferredSize(new Dimension(64, 26));
        }
        prevButton.addActionListener(e -> jumpSearch(-1));
        nextButton.addActionListener(e -> jumpSearch(1));
        closeButton.addActionListener(e -> closeSearch());
        // 输入即搜；Esc 收起走字段自己的键绑定（焦点绑定先于窗口级 Esc 停止绑定生效）
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                runSearch();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                runSearch();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                runSearch();
            }
        });
        searchField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "closeSearch");
        searchField.getActionMap().put("closeSearch", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                closeSearch();
            }
        });
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    e.consume();
                    jumpSearch(e.isShiftDown() ? -1 : 1);
                }
            }
        });

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 6));
        bar.setBackground(Ui.BG);
        bar.add(searchField);
        bar.add(searchCountLabel);
        bar.add(prevButton);
        bar.add(nextButton);
        bar.add(closeButton);
        return bar;
    }

    /** 打开会话内搜索条（Ctrl+F 入口） */
    public void openSearch() {
        searchBar.setVisible(true);
        searchField.requestFocusInWindow();
        searchField.selectAll();
        runSearch();
        innerPanel.revalidate();
        innerPanel.repaint();
    }

    /** 打开并直接填入搜索词（回归工具用；等价于手动输入触发实时搜索） */
    public void openSearch(String query) {
        openSearch();
        searchField.setText(query);
    }

    /** 收起会话内搜索条 */
    public void closeSearch() {
        searchBar.setVisible(false);
        clearSearchFlash();
        searchMatches = new ArrayList<>();
        searchCursor = -1;
        searchCountLabel.setText("");
        innerPanel.revalidate();
        innerPanel.repaint();
        inputTextArea.requestFocusInWindow();
    }

    /** 按当前搜索词重建匹配列表（消息级、忽略大小写），有结果就跳到第一处 */
    private void runSearch() {
        String query = searchField.getText().strip().toLowerCase();
        searchMatches = new ArrayList<>();
        searchCursor = -1;
        if (!query.isEmpty()) {
            for (int i = 0; i < messageCards.size(); i++) {
                if (searchableText(messageCards.get(i)).contains(query)) {
                    searchMatches.add(i);
                }
            }
        }
        searchCountLabel.setText(query.isEmpty() || searchMatches.isEmpty()
                ? (query.isEmpty() ? "" : "无结果")
                : "共 " + searchMatches.size() + " 处");
        if (!searchMatches.isEmpty()) {
            searchCursor = 0;
            jumpToMatch();
        }
    }

    /** 搜索文本：工具卡=名字+参数+结果，用户卡=原文，AI 卡=Markdown 原文 */
    private String searchableText(MessageCard card) {
        Message message = card.message;
        if (card.tool) {
            return (message.toolName() + " " + message.toolArgs() + " " + message.text()).toLowerCase();
        }
        if (card.user) {
            return message.text() == null ? "" : message.text().toLowerCase();
        }
        return card.markdown == null ? "" : card.markdown.getText().toLowerCase();
    }

    private void jumpSearch(int direction) {
        if (searchMatches.isEmpty()) {
            return;
        }
        searchCursor = (searchCursor + direction + searchMatches.size()) % searchMatches.size();
        jumpToMatch();
    }

    private void jumpToMatch() {
        int index = searchMatches.get(searchCursor);
        if (index >= messageCards.size()) {
            runSearch(); // 消息增删导致下标失效：按当前搜索词重算
            return;
        }
        MessageCard card = messageCards.get(index);
        searchCountLabel.setText((searchCursor + 1) + " / " + searchMatches.size());
        // 骨架占位就有 bounds，滚过去；视口变化会触发窗口化重物化
        card.card.scrollRectToVisible(new Rectangle(0, 0, card.card.getWidth(), card.card.getHeight()));
        clearSearchFlash();
        ((Ui.RoundPanel) card.card).borderColor = Ui.ACCENT;
        card.card.repaint();
        flashedCard = card;
        searchFlashTimer = new Timer(700, ev -> clearSearchFlash());
        searchFlashTimer.setRepeats(false);
        searchFlashTimer.start();
    }

    private void clearSearchFlash() {
        if (searchFlashTimer != null) {
            searchFlashTimer.stop();
        }
        if (flashedCard != null) {
            ((Ui.RoundPanel) flashedCard.card).borderColor = null;
            flashedCard.card.repaint();
            flashedCard = null;
        }
    }

    /** 把卡片调整为按当前宽度折行后的实际高度；用户气泡限宽后靠右上 */
    private void fitCardHeight(int index) {
        MessageCard messageCard = messageCards.get(index);
        int panelWidth = waterfallPanel.getWidth();
        if (panelWidth <= 0) {
            return; // 尚未完成首次布局，componentResized 触发后会再测
        }
        int userWidth = Math.max(USER_CARD_MIN_WIDTH,
                Math.min(USER_CARD_MAX_WIDTH, panelWidth * 2 / 3));
        int textWidth = messageCard.user ? userWidth - CARD_SIDE_INSETS : panelWidth - CARD_SIDE_INSETS;
        int height;
        if (messageCard.tool) {
            if (expandedToolCalls.contains(toolKey(messageCard.message))) {
                // 展开：头部 + 结果文本（超长封顶，卡片内滚动；bg 回显超长默认收成预览帽）+
                // 参数全文区（有参数才挂，超长封顶内部滚动）+ 复制行；框架 = 上下内衬 20 +
                // 时间行 ~18 + 内容竖缝 12 + 余量（比 AI 卡小：没有角色标签行）。
                // 结果文本量"实际显示"的全文（含"查看输出"快照段）：快照只画不量会把滚动区
                // 挤成卡高下限，用户报告的"查看输出窗口矮"正是这条测量路径漏了快照
                String resultText = toolResultText(messageCard.message, messageCard);
                int resultHeight = Math.min(measureToolResultHeight(resultText, textWidth)
                        + TOOL_HEADER_HEIGHT, resultCap(messageCard, resultText, textWidth));
                int argsHeight = 0;
                String argsText = messageCard.message.toolArgs();
                if (argsText != null && !argsText.isBlank()) {
                    argsHeight = Math.min(measureToolResultHeight(argsText, textWidth), ARGS_TEXT_CAP)
                            + ARGS_CAPTION_HEIGHT;
                }
                int textHeight = resultHeight + argsHeight + TOOL_COPY_ROW_HEIGHT;
                height = Math.max(CARD_MIN_HEIGHT_AI, textHeight + TOOL_FRAME_EXPANDED);
            } else {
                height = TOOL_COLLAPSED_HEIGHT; // 单行：一行头部，不挂时间行（时间展开后可见）
            }
        } else {
            int textHeight;
            if (messageCard.user) {
                textHeight = measureTextHeight(messageCard.message.text(),
                        prefs.contentFontSize(), textWidth);
                if (textHeight > USER_TEXT_CAP && !expandedUserTexts.contains(messageCard.message)) {
                    textHeight = USER_TEXT_CAP; // 长内容折叠预览（"展开全文"后恢复自然高度）
                }
            } else {
                textHeight = messageCard.markdown.preferredHeightAt(textWidth)
                        + thinkingHeight(messageCard, textWidth);
            }
            int minHeight = messageCard.user ? CARD_MIN_HEIGHT_USER : CARD_MIN_HEIGHT_AI;
            int frameHeight = messageCard.user ? CARD_FRAME_HEIGHT_USER : CARD_FRAME_HEIGHT_AI;
            height = Math.max(minHeight, textHeight + frameHeight);
        }
        // AI 卡片首选宽保持 0、靠 fill 拉伸；用户卡片把宽度写进首选值供 fill=NONE 使用。
        // 都不能把面板宽度写回首选宽：JViewport 会按首选宽撑大面板，resize 再触发 fit，形成正反馈。
        if (messageCard.user) {
            messageCard.card.setPreferredSize(new Dimension(userWidth, height));
        } else {
            messageCard.card.setPreferredSize(new Dimension(0, height));
        }
        messageCard.card.setMaximumSize(null);
        waterfallPanel.revalidate();
    }

    /** 独立思考区给卡片贡献的高度：区块本体 + 与正文的间距；无思考内容 = 0（与显示同一套测量） */
    private static int thinkingHeight(MessageCard card, int textWidth) {
        if (card.thinking == null) {
            return 0;
        }
        int block = card.thinking.blockHeightAt(textWidth);
        return block > 0 ? block + THINK_GAP : 0;
    }

    private void fitAllCardHeights() {
        for (int i = 0; i < messageCards.size(); i++) {
            fitCardHeight(i);
        }
        waterfallPanel.revalidate();
        updateMaterialization(); // 宽度变了，视口里的卡片可能换了一批
        if (pendingScrollToBottom) {
            pendingScrollToBottom = false;
            scrollToBottom(); // 高度都量完了再滚，value/max 才是准的
        }
    }

    /** 按给定宽度折行后量出文本高度（宽度先落 8px 档位，命中 MeasureCache 则免测）。
     * 用一次性克隆的 JTextPane 测量，绝不能用显示中组件的 View：
     * setSize 会污染它的视图状态，首选宽度会变成十几亿像素，把整个瀑布流撑爆。 */
    private int measureTextHeight(String text, int fontSize, int width) {
        int w = MeasureCache.bucketWidth(width);
        int[] cached = MeasureCache.get(text, fontSize, w, false);
        if (cached != null) {
            return cached[0];
        }
        JTextPane measurer = new JTextPane();
        measurer.setFont(new Font("微软雅黑", Font.PLAIN, fontSize));
        measurer.setText(text);
        View view = measurer.getUI().getRootView(measurer);
        view.setSize(w, Integer.MAX_VALUE);
        int height = (int) view.getPreferredSpan(View.VERTICAL);
        MeasureCache.put(text, fontSize, w, false, new int[]{height});
        return height;
    }

    /** 工具卡结果区的高度测量：与显示一致用 Monospaced 12 的 JTextArea 量（按正文字号量会多出一截空白）。
     *  MeasureCache 键里字号传负数当独立键位（与正文字号测量不互踢） */
    private int measureToolResultHeight(String text, int width) {
        int w = MeasureCache.bucketWidth(width);
        int[] cached = MeasureCache.get(text, -TOOL_RESULT_FONT_SIZE, w, false);
        if (cached != null) {
            return cached[0];
        }
        JTextArea measurer = new JTextArea();
        measurer.setFont(new Font("Monospaced", Font.PLAIN, TOOL_RESULT_FONT_SIZE));
        measurer.setText(text);
        measurer.setLineWrap(true);
        measurer.setWrapStyleWord(false);
        View view = measurer.getUI().getRootView(measurer);
        view.setSize(w, Integer.MAX_VALUE);
        int height = (int) view.getPreferredSpan(View.VERTICAL);
        MeasureCache.put(text, -TOOL_RESULT_FONT_SIZE, w, false, new int[]{height});
        return height;
    }

    /** 新卡片加入后把瀑布流滚到底部 */
    private void scrollToBottom() {
        EventQueue.invokeLater(() -> {
            JScrollBar bar = waterfallScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
            // 再刷一次，等 revalidate 引发的二次布局完成
            EventQueue.invokeLater(() -> bar.setValue(bar.getMaximum()));
        });
    }

    /** 用户当前是否在瀑布流底部附近：流式追加只有本来就在底部才自动跟随，不劫持阅读位置 */
    private boolean isNearBottom() {
        JScrollBar bar = waterfallScroll.getVerticalScrollBar();
        return bar.getMaximum() - bar.getVisibleAmount() - bar.getValue() < 60;
    }

    /** 流式句柄实现：增量先攒在缓冲里，Swing Timer 按 120ms 节流重渲染；finish 时落库 */
    private final class AiStreamImpl implements AiStream, LiveStream {
        private final String conversationId;
        private final Message message;
        /** 可能为 null（目标会话不在前台）：切回会话时经 rebind 挂上新卡片 */
        private MessageCard card;
        private final StringBuilder full = new StringBuilder();
        private final StringBuilder pending = new StringBuilder();
        private final Timer flushTimer = new Timer(120, e -> flush());
        private boolean finished;
        /** 独立思考缓冲：全文 + 脏标记 + 闭合状态。计时靠两个事件点：
         *  第一段思考增量到达（起点）、思考闭合（终点） */
        private final StringBuilder thinking = new StringBuilder();
        private boolean thinkingDirty;
        /** 没开始思考前视为已结束：空思考区整块隐藏，隐式收尾也不误触发 */
        private boolean thinkingClosed = true;
        private long thinkingStartNanos = -1;
        private Double thinkingSeconds;

        private AiStreamImpl(String conversationId, Message message, MessageCard card) {
            this.conversationId = conversationId;
            this.message = message;
            this.card = card;
            this.full.append(message.text() == null ? "" : message.text());
            flushTimer.setRepeats(false);
        }

        @Override
        public String conversationId() {
            return conversationId;
        }

        @Override
        public Message message() {
            return message;
        }

        @Override
        public void rebind(MessageCard newCard) {
            this.card = newCard;
            // 新卡片是按投影画的，只含已落盘的那截正文；句柄里攒的增量要整段重灌。
            // pending 多半已被上一张卡消费光，不显式补满的话 flush 会以“没有脏数据”提前返回，
            // 表现就是切回生成中的会话后正文停在快照时刻不动。
            pending.setLength(0);
            pending.append(full);
            thinkingDirty = true;
            flush();
        }

        @Override
        public void appendChunk(String delta) {
            if (finished || delta == null || delta.isEmpty()) {
                return;
            }
            closeThinking(); // 正文开始到达 = 思考结束的隐式信号（后端没调 finishThinking 也能收起）
            full.append(delta);
            pending.append(delta);
            if (!flushTimer.isRunning()) {
                flushTimer.start(); // EDT 上的 Swing Timer，到期统一渲染这一批
            }
        }

        @Override
        public void appendThinking(String delta) {
            if (finished || delta == null || delta.isEmpty()) {
                return;
            }
            if (thinkingStartNanos < 0) {
                thinkingStartNanos = System.nanoTime(); // 第一段思考增量 = 计时起点，同时展开思考区
                thinkingClosed = false;
            }
            thinking.append(delta);
            thinkingDirty = true;
            if (!flushTimer.isRunning()) {
                flushTimer.start();
            }
        }

        @Override
        public void finishThinking() {
            if (finished) {
                return;
            }
            closeThinking();
        }

        /** 收起思考区并定格时长（折叠头部变"已思考 N 秒"）；有改动就排一次节流渲染 */
        private void closeThinking() {
            if (thinkingClosed) {
                return;
            }
            thinkingClosed = true;
            if (thinkingStartNanos > 0) {
                thinkingSeconds = (System.nanoTime() - thinkingStartNanos) / 1_000_000_000.0;
            }
            thinkingDirty = true;
            if (!flushTimer.isRunning()) {
                flushTimer.start();
            }
        }

        @Override
        public void setText(String value) {
            if (finished) {
                return;
            }
            full.setLength(0);
            full.append(value == null ? "" : value);
            pending.setLength(0);
            pending.append(full);
            flush();
        }

        @Override
        public void finish() {
            LOG.debug("ai stream card finish");
            if (finished) {
                return;
            }
            finished = true;
            closeThinking(); // 先兜底收尾思考区（此刻 flushTimer 还在跑，不靠它重新点火）
            flushTimer.stop();
            liveStreams.remove(this);
            flush();
            String thinkingText = thinking.length() == 0 ? null : thinking.toString();
            if (card != null) {
                // 只更新卡片持有的记录，切回会话时能按最终正文重建；落库由 core 负责
                card.message = new Message(message.role(), full.toString(), message.time(),
                        message.toolName(), message.toolArgs(), message.toolStatus(), message.callId(),
                        thinkingText, message.messageId());
            }
        }

        /** 把缓冲内容渲染到卡片并按新高度重排；会话已切走、卡片不在显示中或还没挂上时静默丢弃 */
        private void flush() {
            if (card == null || (!thinkingDirty && pending.length() == 0)) {
                return;
            }
            boolean bodyDirty = pending.length() > 0;
            thinkingDirty = false;
            pending.setLength(0);
            int index = messageCards.indexOf(card);
            if (!conversationId.equals(displayedConvId) || index < 0) {
                return;
            }
            boolean follow = isNearBottom(); // 高度马上要变，先记录用户是否本来就在底部
            // 思考增量直接进独立思考区（内部走追加快路径，不打断阅读）；正文脏了才重排 Markdown
            card.thinking.apply(thinking.toString(), thinkingClosed, thinkingSeconds);
            if (bodyDirty) {
                card.markdown.setContent(full.toString());
            }
            fitCardHeight(index);
            if (follow) {
                scrollToBottom();
            }
        }
    }

    /** 底部：输入区（圆角，聚焦变主题色描边）+ 状态/用量两枚分立胶囊（并排居中） */
    private void initRealtimePill() {
        statusPill = buildPill();
        statusLabel = new JLabel("就绪");
        stylePillLabel(statusLabel);
        statusPill.add(statusLabel);

        usagePill = buildPill();
        usageLabel = new JLabel("");
        stylePillLabel(usageLabel);
        usagePill.add(usageLabel);
        usagePill.setVisible(false); // 还没有任何用量数据前不占位；setUsageInfo 首次到达后常驻

        JPanel pillWrapper = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        pillWrapper.setBackground(Ui.BG);
        pillWrapper.add(statusPill);
        pillWrapper.add(usagePill);

        JPanel southPanel = new JPanel(new BorderLayout(0, 10));
        southPanel.setBackground(Ui.BG);
        southPanel.setBorder(BorderFactory.createEmptyBorder(10, SIDE_MARGIN, 8, SIDE_MARGIN));
        southPanel.add(inputBox, BorderLayout.CENTER);
        southPanel.add(pillWrapper, BorderLayout.SOUTH);

        innerPanel.add(southPanel, BorderLayout.SOUTH);
    }

    private Ui.RoundPanel buildPill() {
        Ui.RoundPanel pill = Ui.panel(16, Ui.PILL_BG, null);
        pill.setLayout(new FlowLayout(FlowLayout.CENTER, 0, 0));
        pill.setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 14));
        return pill;
    }

    private static void stylePillLabel(JLabel label) {
        label.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        label.setForeground(Ui.TEXT_SECONDARY);
    }

    /** 输入框回车：清空输入框，把 (会话, 文本) 交给 inputHandler；用户卡片由 core 的事件回来渲染 */
    private void submitInput() {
        String text = inputTextArea.getText().strip();
        if (text.isEmpty() || isGenerating(displayedConvId)) {
            return;
        }
        if (app == null) {
            showNotice(null, "核心未就绪，消息未发送。");
            return;
        }
        if (inputHandler == null) {
            showNotice(null, "发送通道未接线，消息未发送。");
            return;
        }
        String sessionId = activeId;
        if (sessionId == null) {
            // 空白页 = 纯前端草稿：到这一刻才建会话（失败时保留输入，改完工作区能直接重发）
            AgentApp.CreateSessionResult created = app.createSession(draftWorkspace);
            if (created == null) {
                showNotice(null, "新建对话失败：工作区不可用。");
                return;
            }
            sessionId = created.sessionId();
            // 先盖戳再切：此刻下拉还是草稿页上的选择，切过去时 showSession 按投影恢复，
            // 新会话字段为空会被刷成全局回落值（模型下拉则不动，与实际请求用的模型不一致）
            stampInputOptions(sessionId);
            loadSession(sessionId); // 建完立刻切过去，草稿态随之收掉
        } else {
            // 发送时盖戳（设计如此）：下拉与会话记忆本已同步，这一步补的是没盖过戳的会话
            // （注入/旧版本建的），否则首轮请求会悄悄走核心的全局回落值
            stampInputOptions(sessionId);
        }
        pendingSubmit.put(sessionId, text);
        inputTextArea.setText("");
        inputHandler.accept(sessionId, text);
    }

    /**
     * 把输入区当前选择（模型/方案、思考强度、权限模式）盖到会话上：发送/重新生成前调。
     *
     * <p>输入区的三个下拉只在有 activeId 时才随选择回写（{@code pushModel/pushEffort/pushMode}），
     * 空白页阶段改下拉只改了界面。而 core 起链时读的是会话上的字段，字段为空就回落全局默认
     * （模型=第一个方案的默认模型、强度/模式=设置里的默认值）——请求会与下拉显示不一致；
     * 随后 {@code showSession} 又按投影把下拉刷成那份回落值，看起来像"选好的被改掉了"。
     *
     * <p>新建会话必须先盖再 {@code loadSession}（投影恢复会把空字段刷成回落值）；已有会话在
     * 发送前盖，补的是注入/旧版本会话缺失的记忆。模型失效（设置里已删/改名）时 setModel
     * 返回 false，会话保持原样，由核心回落默认。
     */
    private void stampInputOptions(String sessionId) {
        if (app == null || sessionId == null) {
            return;
        }
        String model = getSelectedModel();
        String profile = getSelectedModelProfile();
        if (model != null && profile != null) {
            app.setModel(sessionId, profile, model);
        }
        app.setReasoningEffort(sessionId, ViewAdapter.coreEffort(getSelectedEffort()));
        app.setAgentMode(sessionId, ViewAdapter.coreMode(getSelectedMode()));
    }

    /**
     * core 确认了这条用户消息（UserMessageConfirmed）：留底可以扔了。
     * 事件与确认之间用户可能又切了会话，这里只按会话 id 清。
     */
    public void onUserMessageConfirmed(String sessionId) {
        if (sessionId != null) {
            pendingSubmit.remove(sessionId);
        }
    }

    /**
     * core 拒绝了这条提交（UserMessageRejected：会话忙 / 会话没了）：把原文放回输入框。
     * 发送时输入框已清空，不放回去等于把用户打的字吞了。会话语义上仍可继续发，
     * 所以只回填不弹窗打断；不是当前显示会话就存进它的草稿，切回去还在。
     */
    public void onUserMessageRejected(String sessionId, String reason) {
        String text = sessionId == null ? null : pendingSubmit.remove(sessionId);
        if (text != null && !text.isEmpty()) {
            draftsByConversation.put(sessionId, text);
            if (sessionId.equals(displayedConvId) && inputTextArea.getText().isBlank()) {
                inputTextArea.setText(text);
                inputTextArea.requestFocusInWindow();
            }
        }
        showNotice(sessionId, "消息未发送：" + (reason == null || reason.isBlank() ? "核心拒绝" : reason));
    }

    /**
     * 修饰回车的换行：往光标处手工插一个 \n（须在 EDT，本方法只会从 keyPressed 分支调）。
     * 插入会经 DocumentListener 走既有的 saveDraft + refitInputHeight，与打字母同路径。
     */
    private void insertNewlineAtCaret() {
        try {
            ((StyledDocument) inputTextArea.getDocument())
                    .insertString(inputTextArea.getCaretPosition(), "\n", null);
        } catch (BadLocationException ex) {
            // 光标位置理论上不会越界（caret 始终停留在有效区间）；真越界吞掉保输入线程安全
        }
    }

    private void initInputArea() {
        inputBox = Ui.panel(20, Ui.CARD_BG, Ui.BORDER_STRONG);
        inputTextArea = new JTextPane();
        sendButton = Ui.primaryButton("发送");
        stopButton = Ui.button("停止");
        inputTextArea.setEditable(true);
        inputTextArea.setOpaque(false);
        inputTextArea.setFont(new Font("微软雅黑", Font.PLAIN, 16));
        // 卡片是深色圆角底，文字与光标必须显式设浅色（见踩坑 #19）
        inputTextArea.setForeground(Ui.TEXT);
        inputTextArea.setCaretColor(Ui.TEXT);
        inputTextArea.setToolTipText("回车发送；Shift/ Ctrl+回车换行");
        // 纯回车发送；Shift/ Ctrl 的回车由我们自己往光标处插 \n——修饰回车的默认 binding
        // 不可靠（探针实测连默认 insert-break 都可能不触发，Ctrl+回车更是没默认 binding），
        // 所以不赌 L&F 的默认行为；typed 的 '\n' 一并吃掉防默认 insertContent 双插
        inputTextArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() != KeyEvent.VK_ENTER) {
                    return;
                }
                e.consume();
                if (e.isShiftDown() || e.isControlDown()) {
                    insertNewlineAtCaret();
                    return;
                }
                submitInput();
            }

            @Override
            public void keyTyped(KeyEvent e) {
                if (e.getKeyChar() == '\n' || e.getKeyChar() == '\r') {
                    e.consume(); // 换行只能来自 keyPressed 的手工插入，typed 的别再插一份
                }
            }
        });
        // 草稿按会话暂存：输入内容一变就写当前会话的键，切会话由 showSession 取回；
        // 同一事件顺带重算输入框高度（随内容长高/回落/触帽）
        inputTextArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                saveDraft();
                refitInputHeight();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                saveDraft();
                refitInputHeight();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                saveDraft();
                refitInputHeight();
            }

            private void saveDraft() {
                if (displayedConvId != null) {
                    draftsByConversation.put(displayedConvId, inputTextArea.getText());
                }
            }
        });
        inputTextArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                inputBox.borderColor = Ui.ACCENT;
                inputBox.repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                inputBox.borderColor = Ui.BORDER_STRONG;
                inputBox.repaint();
            }
        });

        stopButton.setVisible(false);
        stopButton.setPreferredSize(new Dimension(70, 34));
        stopButton.setToolTipText("中断本次生成");
        stopButton.addActionListener(e -> {
            setGenerating(false);
            if (stopHandler != null) {
                stopHandler.run();
            }
        });
        sendButton.setPreferredSize(new Dimension(70, 34));
        sendButton.setToolTipText("发送（回车）");
        sendButton.addActionListener(e -> submitInput());
        JPanel buttonHolder = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttonHolder.setOpaque(false);
        buttonHolder.add(sendButton);
        buttonHolder.add(stopButton);

        // 输入框右下角一排：模型选择 + 思考强度 + 发送/停止。
        // 模型下拉跨方案：所有配置方案的目录模型都列出（ModelOption 带所属方案），
        // 统一显示「model（profile）」，跨方案同名模型不混淆
        modelCombo = new JComboBox<>();
        for (ProfileView profile : app == null ? List.<ProfileView>of() : app.profiles()) {
            for (ModelView model : profile.models()) {
                modelCombo.addItem(new ModelOption(profile.name(), model.name()));
            }
        }
        // 初选：第一项（没有活动方案概念，选中项本身即"本轮用哪套配置"的状态）
        if (modelCombo.getItemCount() > 0) {
            modelCombo.setSelectedIndex(0);
        }
        modelCombo.setPreferredSize(new Dimension(MODEL_COMBO_MIN_WIDTH, 26)); // 实际宽度由 fitModelComboWidth 按内容与窗口算
        effortCombo = new JComboBox<>(new String[]{"关闭", "低", "中", "高", "超高"});
        effortCombo.setSelectedIndex(3);
        effortCombo.setPreferredSize(new Dimension(90, 26));
        effortCombo.setToolTipText("思考强度");
        effortCombo.addActionListener(e -> pushEffort());
        Ui.styleComboBox(modelCombo);
        Ui.styleComboBox(effortCombo);
        // 渲染器在 styleComboBox 之后挂（它会给非 ModelOption 项换默认渲染）
        modelCombo.setRenderer(renderModelOption());
        // 模型元数据里的"默认推理等级"接出：选中模型变化时思考强度带出该模型的默认值
        //（元数据没设 = 跟随当前选择，不动）
        modelCombo.addActionListener(e -> {
            updateModelComboTooltip(); // 悬停提示跟着选中项走（长名字看全名）
            syncEffortToModelDefault();
            pushModel();
        });
        syncEffortToModelDefault(); // 初值也带一次（上面 setSelectedItem 早于监听器注册）
        updateModelComboTooltip();

        // 输入框左下角：权限模式（计划=只读 / 编辑=允许改文件 / 完全访问=不受限）
        modeCombo = new JComboBox<>(new String[]{"计划模式", "编辑模式", "完全访问", "纯聊天"});
        modeCombo.setSelectedIndex(1);
        modeCombo.setPreferredSize(new Dimension(132, 26));
        modeCombo.setToolTipText("权限模式：计划=只读规划；编辑=允许改文件；完全访问=不受限；纯聊天=不挂工具");
        modeCombo.addActionListener(e -> pushMode());
        Ui.styleComboBox(modeCombo);

        // 一排两端：左下角权限模式，右下角模型 + 思考强度 + 发送/停止
        JPanel controlsRow = new JPanel(new BorderLayout(6, 0));
        controlsRow.setOpaque(false);
        controlsRow.add(modeCombo, BorderLayout.WEST);
        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        rightControls.setOpaque(false);
        rightControls.add(modelCombo);
        rightControls.add(effortCombo);
        rightControls.add(buttonHolder);
        controlsRow.add(rightControls, BorderLayout.EAST);

        inputBox.setLayout(new BorderLayout(6, 0));
        inputBox.setBorder(BorderFactory.createEmptyBorder(10, 14, 8, 10));
        // 输入文字装进裸滚动容器（不走 display 协议展示设施——input 需要光标把视口拉到光标处的
        // 默认行为，不会像展示型组件把外层瀑布流"拽屏"，见踩坑 #20）：高度自适应 refitInputHeight，
        // 到上限后纵向按需滚动条接管，超长打字可见（用户报"长内容看不见新增字符"的修复）
        inputScroll = new JScrollPane(inputTextArea,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.setOpaque(false); // 滚动容器背景两处一起设，深色下边框内衬不露白（踩坑 #19）
        inputScroll.getViewport().setOpaque(false);
        inputScroll.setViewportBorder(BorderFactory.createEmptyBorder());
        inputScroll.getVerticalScrollBar().setUnitIncrement(16);
        Ui.styleScrollPane(inputScroll);
        inputScroll.setPreferredSize(new Dimension(0, INPUT_MIN_HEIGHT));
        inputBox.add(inputScroll, BorderLayout.CENTER);
        inputBox.add(controlsRow, BorderLayout.SOUTH);
        // 改窗口宽度时折行位置变了，高度要按新宽度重算；模型栏宽度也按新窗口预算重算
        inputBox.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                refitInputHeight();
                fitModelComboWidth();
            }
        });
        fitModelComboWidth(); // 输入框还没布局（宽 0）时按内容算一次，首个 componentResized 再按窗口预算收窄
    }

    /**
     * 输入框高度跟随内容（计划外）：多行先增高，到 INPUT_MAX_HEIGHT 停止增高——视口比正文窄,
     * 纵向滚动条按需出场，光标打字自动把视口拉到自己位置（JTextPane + 滚动容器的默认行为）。
     * 高度用与用户卡片同款的 measureTextHeight 测（折行宽=输入框宽-左右内衬，MeasureCache 命中
     * 免重测），+墨迹余量防 emoji 裁底；空文本回落 INPUT_MIN_HEIGHT。在 EDT 上调用。
     */
    private void refitInputHeight() {
        if (inputScroll == null) {
            return; // initInputArea 尚未跑完（首布局的 componentResized 先到）
        }
        int boxWidth = inputBox.getWidth();
        int textWidth = Math.max(0, (boxWidth > 0 ? boxWidth : 480) - INPUT_SIDE_INSETS);
        int textHeight = measureTextHeight(inputTextArea.getText(), 16, textWidth);
        int height = Math.max(INPUT_MIN_HEIGHT, Math.min(INPUT_MAX_HEIGHT, textHeight + INPUT_INK_SLACK));
        inputScroll.setPreferredSize(new Dimension(0, height));
        inputBox.revalidate();
        inputBox.repaint();
    }

    /** 输入文字（回归工具 Shot 断言用；读改都走 setText/getText 的常规语义） */
    public JTextPane getInputTextArea() {
        return inputTextArea;
    }

    /** 输入区滚动容器的当前首选高（回归工具 Shot 断言自适应增高/触帽/回落用） */
    public int getInputPreferredHeight() {
        return inputScroll == null ? INPUT_MIN_HEIGHT : inputScroll.getPreferredSize().height;
    }

    /**
     * 模型下拉项：所属配置方案名 + 模型名。下拉跨方案列出所有配置的模型，方案名用于
     * 区分同名模型和跨方案路由（Main 拿 profile 名决定请求走哪套连接，见 streamReply wip 注释）。
     */
    public record ModelOption(String profileName, String modelName) {
        @Override
        public String toString() {
            return modelName + "（" + profileName + "）"; // 兜底文本：渲染器之外的场景（可编辑编辑器等）
        }
    }

    /** 输入区当前选中的模型名（对话级设置；跨方案选择也返回裸模型名） */
    public String getSelectedModel() {
        return modelCombo.getSelectedItem() instanceof ModelOption option ? option.modelName() : null;
    }

    /** 输入区当前选中模型所属的配置方案名（跨方案路由用） */
    public String getSelectedModelProfile() {
        return modelCombo.getSelectedItem() instanceof ModelOption option ? option.profileName() : null;
    }

    /**
     * 模型下拉渲染器工厂：统一显示「model（profile）」，跨方案同名模型不混淆。
     * 样式镜像 Ui.styleComboBox 的默认渲染（它整体会换 renderer，这里在其之后覆盖挂载）。
     */
    private javax.swing.ListCellRenderer<Object> renderModelOption() {
        return new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                                   int index, boolean selected, boolean focus) {
                String text = value instanceof ModelOption option
                        ? option.modelName() + "（" + option.profileName() + "）"
                        : String.valueOf(value);
                javax.swing.JLabel label = (javax.swing.JLabel) super.getListCellRendererComponent(
                        list, text, index, selected, focus);
                label.setFont(Ui.FONT_PLAIN);
                label.setForeground(Ui.TEXT);
                label.setBackground(selected ? Ui.MENU_SELECTED : Ui.MENU_BG);
                label.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
                return label;
            }
        };
    }

    /** 输入区当前选中的思考强度 */
    public ReasoningEffortEnum getSelectedEffort() {
        return EFFORT_OPTIONS[effortCombo.getSelectedIndex()];
    }

    /**
     * 模型下拉宽度自适应（用户报"模型名 + 方案名太长，输入框下的模型栏看不全"）：
     * 按**所有条目**的最宽文本量（不是选中项——避免切模型时整排控件跟着抖），
     * 夹在 MIN/MAX 之间；窗口窄到一行放不下时按行内剩余宽度继续收窄，
     * 保住左侧权限模式与右侧发送/停止不被挤掉。装不下的名字靠悬停提示看全名。
     * 只在重建与窗口缩放时算；在 EDT 上调用。
     */
    private void fitModelComboWidth() {
        if (modelCombo == null || inputBox == null) {
            return;
        }
        FontMetrics metrics = modelCombo.getFontMetrics(modelCombo.getFont());
        int widest = 0;
        for (int i = 0; i < modelCombo.getItemCount(); i++) {
            widest = Math.max(widest, metrics.stringWidth(String.valueOf(modelCombo.getItemAt(i))));
        }
        int desired = Math.max(MODEL_COMBO_MIN_WIDTH,
                Math.min(MODEL_COMBO_MAX_WIDTH, widest + MODEL_COMBO_CHROME));
        int available = Integer.MAX_VALUE;
        if (inputBox.getWidth() > 0 && modeCombo != null) {
            Insets insets = inputBox.getInsets();
            // BorderLayout 的 6px 水平缝夹在权限模式与右侧组之间
            int row = inputBox.getWidth() - insets.left - insets.right
                    - modeCombo.getPreferredSize().width - 6;
            available = row - MODEL_COMBO_ROW_RESERVED;
        }
        int width = Math.max(MODEL_COMBO_MIN_WIDTH, Math.min(desired, available));
        if (modelCombo.getPreferredSize().width != width) {
            modelCombo.setPreferredSize(new Dimension(width, 26));
            modelCombo.revalidate();
        }
    }

    /** 模型下拉的悬停提示：完整「模型（方案）」——宽度自适应到上限仍装不下时，靠它看全名 */
    private void updateModelComboTooltip() {
        if (modelCombo == null) {
            return;
        }
        Object selected = modelCombo.getSelectedItem();
        modelCombo.setToolTipText(selected instanceof ModelOption option
                ? "本次对话使用的模型：" + option.modelName() + "（方案：" + option.profileName() + "）"
                : "本次对话使用的模型（所有配置方案的模型；跨方案选择随选随用）");
    }

    /**
     * 模型目录元数据 → 思考强度下拉：该模型设了默认推理等级就带出，设了空/非法回落
     * （normalizedReasoning 统一收口）则维持当前选择不重置——"跟随对话"。
     * 初次构建也调用一次：模型下拉初选完成时监听器尚未注册（注册在 setSelectedItem 之后）。
     */
    private void syncEffortToModelDefault() {
        ModelView meta = ViewAdapter.findModel(app == null ? List.<ProfileView>of() : app.profiles(),
                getSelectedModel());
        if (meta == null || meta.reasoning() == null || meta.reasoning().isBlank()) {
            return;
        }
        ReasoningEffortEnum effort;
        try {
            effort = ReasoningEffortEnum.valueOf(meta.reasoning());
        } catch (IllegalArgumentException notAnEffort) {
            return; // 配置里写了非法枚举名：维持当前选择（与"跟随对话"同一表现）
        }
        for (int i = 0; i < EFFORT_OPTIONS.length; i++) {
            if (EFFORT_OPTIONS[i] == effort) {
                effortCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    /** 输入区当前选中的权限模式（左下角） */
    public AgentMode getSelectedMode() {
        return MODE_OPTIONS[modeCombo.getSelectedIndex()];
    }

    // ---------- 输入区选项回写：只发命令，不碰会话对象 ----------

    private void pushModel() {
        if (restoringOptions || app == null || activeId == null) {
            return;
        }
        String model = getSelectedModel();
        String profile = getSelectedModelProfile();
        if (model != null && profile != null) {
            app.setModel(activeId, profile, model);
        }
    }

    private void pushEffort() {
        if (restoringOptions || app == null || activeId == null) {
            return;
        }
        app.setReasoningEffort(activeId, ViewAdapter.coreEffort(getSelectedEffort()));
    }

    private void pushMode() {
        if (restoringOptions || app == null || activeId == null) {
            return;
        }
        app.setAgentMode(activeId, ViewAdapter.coreMode(getSelectedMode()));
    }

    private void initSidebar() {
        sidebar = new Sidebar(this, sidebarCallbacks);
        sidebar.setBadgeLookup(this::badgeFor);
    }

    /** 侧栏条目的状态标注：待确认审批 > 生成中（待确认本身就意味着链还开着） */
    private Sidebar.Badge badgeFor(String conversationId) {
        for (LiveStream stream : liveStreams) {
            if (stream instanceof ToolCallImpl toolCall && toolCall.hasPendingApproval()
                    && stream.conversationId().equals(conversationId)) {
                return Sidebar.Badge.APPROVAL;
            }
        }
        return generatingConversations.contains(conversationId) ? Sidebar.Badge.GENERATING : null;
    }

    /** 状态标注可能变了（生成态增删 / 审批挂起或决出 / 句柄终结）：侧栏重刷一次。须在 EDT 上调用 */
    private void refreshSidebarBadges() {
        if (sidebar != null) {
            sidebar.refresh();
        }
    }

    /** 拖动分隔条时联动侧栏内容：拖到贴边自动收起，往右拖开自动展开 */
    private void listenSidebarDragging() {
        splitPane.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            int location = splitPane.getDividerLocation();
            if (!sidebar.isExpanded() && location >= 100) {
                sidebar.setExpanded(true);
            } else if (sidebar.isExpanded() && location < Sidebar.COLLAPSED_WIDTH + 8) {
                sidebar.setExpanded(false);
            }
            // 分隔条位置持久化（与窗口 bounds 同一套防抖落盘）
            prefs.setSidebarDivider(location);
            boundsSaveTimer.start();
        });
    }

    private void openSettings() {
        if (app == null) {
            showNotice(null, "核心未就绪，暂不能修改设置。");
            return;
        }
        SettingsDialog dialog = new SettingsDialog(this, app, prefs);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            retheme(); // 主题/字号等变化后按新设置整体重建（内部含 showSession）
        }
    }
}
