package io.github.preschoolller.agentjava.frontend.gui;

import io.github.preschoolller.agentjava.core.interfaces.AgentApp;
import io.github.preschoolller.agentjava.core.records.McpServerView;
import io.github.preschoolller.agentjava.core.records.ProfileView;
import io.github.preschoolller.agentjava.frontend.adapter.McpServerDraft;
import io.github.preschoolller.agentjava.frontend.adapter.ModelDraft;
import io.github.preschoolller.agentjava.frontend.adapter.ProfileDraft;
import io.github.preschoolller.agentjava.frontend.catalog.ContextCatalog;
import io.github.preschoolller.agentjava.frontend.catalog.McpCatalog;
import io.github.preschoolller.agentjava.frontend.catalog.ProviderCatalog;
import io.github.preschoolller.agentjava.frontend.catalog.ToolCatalog;
import io.github.preschoolller.agentjava.frontend.prefs.AppPreferences;
import io.github.preschoolller.agentjava.frontend.prefs.AppSettingsPreferences;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SpinnerNumberModel;
import javax.swing.Timer;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ItemEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.concurrent.CompletableFuture;

/**
 * 设置面板（模态对话框）：业务配置走 {@link AgentApp}，界面偏好走 {@link AppPreferences}。
 *
 * <p>分界线：方案 / Provider / 上下文处理器 / 工具名单 / MCP / 插件输入属于运行时配置，
 * 换一个内核也必须能用，所以只认 {@code core.interfaces}；主题、字号、窗口位置、日志
 * 只影响本机这个前端，走前端自己的偏好接口。面板不 import 任何配置实现类。
 * 顶部标签页分六页（胶囊切页，当前页主题色实心）：
 * 「通用」= 全局对话体验（主题/正文字号/关闭按钮/审核通知）；
 * 「模型服务」= 全部配置方案罗列成卡片、展开折叠（方案名/摘要 + 重命名/删除在卡头，新建在页顶）：
 * 展开哪张卡，共享的参数表单就移进哪张卡（后端地址/Key/API 类型/默认模型/温度/最大 Tokens/系统提示词
 * + 模型目录：每个模型一条可展开行，编辑名字/上下文窗口/最大输出/默认推理等级/输入能力，随方案提交）；
 * 「Provider」= 全部注册 provider 按 API 类型分组单选（全局按 API 类型各选一个，不随方案；
 * 请求走模型所属方案 apiType 那组的选择，后端 resolveActiveProvider 优先消费）；
 * 「上下文」= 可修改（非 readOnly）上下文处理器全局单选（全局单选，不随方案；
 * 每轮请求前对历史消息做管理如截断/压缩，不启用=消息原样发出；处理器列表经 ContextCatalog 读桥取，
 * 只读处理器注册了就列在下方展示；实现了 uiTips 的处理器挂交互区——与工具页同一套 InteractiveTarget，
 * 持久化键=插件 name()，persistent 已泛化到任意插件类型）；
 * 「工具」= ToolManager 注册表的勾选名单（落运行时配置，后端消费）
 * + 每个支持交互的工具一条可展开交互区（uiTips 提示 + 输入框 + 执行钮 + 结果提示：
 *   输入经 uiInteractive 交给工具自行解释应用（bash 的 bash 选择/转文件正则都走这里，
 *   k=v 格式如 "bash=WSL;regex=(here-?doc|<<)"，键缺省=不动，键在值空=清除），工具处理后由前端立即
 *   setPersistentPluginInput + save 落盘——持久化是前端输入之后的事，后端只读消费）；
 * 「日志」= 控制台/文件两块输出参数（log.* 自定义键落盘，TinyLogConfigurationLoader 启动时
 * 映射成日志后端属性——换后端只改映射；改后重启生效）；
 * 「MCP」= MCP 服务器名单（每 server 一张可展开卡：名称/启用/传输方式 stdio|http + 按方式切换的
 * 命令/参数/环境变量或地址/请求头；卡头显示运行态，经 McpCatalog 读桥取——后端 MCP Client
 * 注册 StatusSource 后回报，未接入显示"未运行"兜底；落运行时配置，后端经
 * getMcpServers 建连，发现的工具以 mcp__<服务名>__<工具名> 进工具页勾选名单）。
 * 白色圆角卡片承载，与主界面同一套风格；系统提示词是每套方案自己的值（随方案落库），
 * 随方案在模型服务页编辑。
 * 面板里的一切改动（含方案增删改名）都落在深拷贝的工作副本上：展开切换先 flush 表单值，
 * 点"保存"才整体提交，取消即丢弃。
 * 保存后整表提交方案（落盘 + 通知），后端在配置变更里感知；
 * 主窗口通过 isSaved() 判断是否需要按新设置（如正文字号）重建界面。
 */
public class SettingsDialog extends JDialog {

    /** 运行时配置的写入口；null = 内核未就绪（只读展示） */
    private final AgentApp app;
    /** 宿主界面偏好：主题/字号/窗口位置/日志 */
    private final AppPreferences prefs;
    /** 工作副本：面板里的新建/删除/改名/改参数都改它，取消直接丢弃 */
    private final LinkedHashMap<String, ProfileDraft> working;
    /** 当前展开编辑的方案名（null=全部收起；保存时表单值 flush 回这个方案） */
    private String selectedName;

    /** 配色主题：索引 0 浅色 / 1 深色，保存时写回偏好，由主窗口重建生效 */
    private final JComboBox<String> themeCombo = new JComboBox<>(new String[]{"跟随系统", "浅色", "深色"});
    /** 关闭按钮最小化到托盘（系统不支持托盘时勾了也只会直接退出） */
    private final JCheckBox trayCheckBox = new JCheckBox("最小化到托盘");
    /** 审核通知三开关（全局 UI 偏好，默认全开）：工具审批到来时的提醒通道 */
    private final JCheckBox approvalSoundCheckBox = new JCheckBox("审核到来时播放系统提示音");
    private final JCheckBox approvalSystemNotifyCheckBox = new JCheckBox("审核到来时弹系统通知（托盘气泡）");
    private final JCheckBox approvalBringToFrontCheckBox = new JCheckBox("审核到来时窗口抢到前台");
    /** 日志页：控制台块（开关/等级/格式），改后重启生效（tinylog 启动读一次配置） */
    private final JCheckBox logConsoleEnabledBox = new JCheckBox();
    private final JComboBox<String> logConsoleLevelCombo = new JComboBox<>(LOG_LEVEL_OPTIONS);
    private final JTextField logConsoleFormatField = new JTextField();
    /** 日志页：文件块（开关/等级/路径/追加/单文件上限/保留份数/格式） */
    private final JCheckBox logFileEnabledBox = new JCheckBox();
    private final JComboBox<String> logFileLevelCombo = new JComboBox<>(LOG_LEVEL_OPTIONS);
    private final JTextField logFilePathField = new JTextField();
    private final JCheckBox logFileAppendBox = new JCheckBox();
    private final JTextField logFileMaxSizeField = new JTextField();
    private final JSpinner logFileBackupsSpinner;
    private final JTextField logFileFormatField = new JTextField();
    /** 日志等级选项：与偏好落盘值一一对应（不用中文别名，省映射） */
    private static final String[] LOG_LEVEL_OPTIONS = {"trace", "debug", "info", "warn", "error"};
    private final JButton profileAddButton = Ui.button("新建");
    /** 模型服务页的页容器（方案卡片列表；增删改名/展开切换时整体重建） */
    private JPanel profilePagePanel;
    /** 共享的方案编辑表单（一套控件，展开哪张方案卡就移到哪张卡里；切换前 flush 进工作副本） */
    private JPanel profileFormPanel;
    private final JTextField backendUrlField = new JTextField();
    private final JTextField keyField = new JTextField();
    /** 后端 API 类型（协议分派由后端实现，当前仅 response 生效） */
    private final JComboBox<String> apiTypeCombo = new JComboBox<>();
    /** 默认模型下拉（选中项=输入区默认模型）；选项由模型目录条目名填充 */
    private final JComboBox<String> modelCombo = new JComboBox<>();
    private final JButton modelAddButton = Ui.button("添加");
    /** 模型目录工作副本：条目 UI 直接编辑这里的元数据，保存时整体写回方案（面板公共约定） */
    private List<ModelDraft> modelCatalog = new ArrayList<>();
    private JPanel catalogPanel;
    /** 每个条目的展开态（按元数据对象跟踪；目录重建不丢状态，换方案清空重来） */
    private final Map<ModelDraft, Boolean> expandedStates = new IdentityHashMap<>();
    /** 工具页的勾选框（按注册表顺序建；保存时按 clientProperty 里的工具名收集勾选结果） */
    private final List<JCheckBox> toolCheckBoxes = new ArrayList<>();
    /** 对话框初始宽度（可用屏宽 3/8 夹 [720, 960]）；构造开头算定，setSize 与工具页列宽共用 */
    private final int dialogWidth;
    /** 工具页名称列宽（初始宽度的三成，夹 [160, 320]）；构建工具页前算定 */
    private final int toolNameColumnWidth;
    /** Provider 页的单选钮（按 API 类型分组，组内互斥；保存时按 clientProperty 里的 provider 名收集） */
    private final Map<String, List<JRadioButton>> providerRadioGroups = new LinkedHashMap<>();
    private final Map<String, ButtonGroup> providerButtonGroups = new LinkedHashMap<>();
    /** Provider 单选区的容器（对话框打开时按注册表建一次，组内选择即最终落盘值） */
    private JPanel providerListPanel;
    /** 上下文页的单选钮（首枚固定"不启用"，其余按注册表；保存时按 clientProperty 里的处理器名收集） */
    private final List<JRadioButton> contextHandlerRadios = new ArrayList<>();
    /** MCP 页的工作副本：面板里的增删改都改它，保存才整体提交（方案页同一约定，取消即丢弃） */
    private final List<McpServerDraft> mcpWorking = new ArrayList<>();
    /** 每张 MCP 卡的展开态与表单控件（按条目对象跟踪；增删/换传输方式后整体重建） */
    private final Set<McpServerDraft> mcpExpanded = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<McpServerDraft, McpForm> mcpForms = new IdentityHashMap<>();
    /** MCP 页的页容器（卡片列表；增删/展开切换/换传输方式后整体重建） */
    private JPanel mcpPagePanel;
    private final JButton mcpAddButton = Ui.button("添加服务");
    /** 当前行删除按钮（随目录重建刷新；Shot 断言初始可用态用） */
    private final List<JButton> rowDeleteButtons = new ArrayList<>();
    private final JSpinner temperatureSpinner;
    private final JSpinner maxTokensSpinner;
    private final JSpinner fontSizeSpinner;
    private final JTextArea systemPromptArea = new JTextArea(6, 24);
    private boolean saved;

    /** 标签页 id：通用（全局对话体验）/ 模型服务（配置方案参数）/ Provider（单选实现）/ 上下文（处理器单选）/ 工具（注册表勾选名单）/ MCP（服务器名单）/ 日志；默认页=模型服务 */
    private static final String TAB_GENERAL = "general";
    private static final String TAB_PROFILE = "profile";
    private static final String TAB_PROVIDERS = "providers";
    private static final String TAB_CONTEXT = "context";
    private static final String TAB_TOOLS = "tools";
    private static final String TAB_MCP = "mcp";
    private static final String TAB_LOGGING = "logging";
    private String currentTab = TAB_PROFILE;
    private JPanel tabsPanel;
    private JPanel pagesPanel;
    private CardLayout pageLayout;

    public SettingsDialog(Frame owner) {
        this(owner, true);
    }

    public SettingsDialog(Frame owner, boolean modal) {
        this(owner, modal, appOf(owner), prefsOf(owner));
    }

    public SettingsDialog(Frame owner, AgentApp app, AppPreferences prefs) {
        this(owner, true, app, prefs);
    }

    public SettingsDialog(Frame owner, boolean modal, AgentApp app, AppPreferences prefs) {
        super(owner, "设置", modal);
        this.app = app;
        this.prefs = prefs;
        this.boundsSaveTimer = new Timer(1000, e -> prefs.save());
        boundsSaveTimer.setRepeats(false);
        for (String apiType : apiTypes()) {
            apiTypeCombo.addItem(apiType);
        }

        // 初始尺寸：优先还原上次记录（夹回屏内），没记录过按可用屏宽 3/8（1920 屏→720、
        // 2560 屏→960，下限 720 保说明列不挤、上限 960 免得卡片拉得过宽）；主窗口
        // applyPersistedBounds 同款语义。名称列宽随本次生效宽度走三成（夹 [160, 320]），
        // 构建时一次算定，窗口缩放不影响已渲染布局
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int defaultWidth = Math.max(720, Math.min(usable.width * 3 / 8, 960));
        int persistedWidth = prefs.settingsDialogWidth();
        this.dialogWidth = persistedWidth > 0
                ? Math.max(640, Math.min(persistedWidth, usable.width))
                : defaultWidth;
        this.toolNameColumnWidth = Math.max(160, Math.min(dialogWidth * 30 / 100, 320));

        working = new LinkedHashMap<>();
        if (app != null) {
            for (ProfileView view : app.profiles()) {
                working.put(view.name(), ProfileDraft.from(view));
            }
        }
        selectedName = null; // 打开面板全部收起，点开哪张卡再编辑哪个

        // MCP 页工作副本：深拷贝一份，取消不脏真配置（方案页同一约定）
        if (app != null) {
            for (McpServerView view : app.mcpServers()) {
                mcpWorking.add(McpServerDraft.from(view));
            }
        }
        mcpAddButton.setPreferredSize(new Dimension(76, 26));

        temperatureSpinner = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 2.0, 0.1));
        maxTokensSpinner = new JSpinner(new SpinnerNumberModel(64, 64, 1048576, 64));
        fontSizeSpinner = new JSpinner(new SpinnerNumberModel(prefs.contentFontSize(), 12, 22, 1));
        // token 数去掉千分位逗号：换用无分组 pattern 的 editor（直接改 format 不会刷新已渲染文本）
        maxTokensSpinner.setEditor(new JSpinner.NumberEditor(maxTokensSpinner, "#"));

        loadSelectedProfile();
        systemPromptArea.setLineWrap(true);
        systemPromptArea.setWrapStyleWord(true);
        systemPromptArea.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        systemPromptArea.setFont(new Font("微软雅黑", Font.PLAIN, 13));
        // 没设过前景/光标色的文本组件默认黑字黑光标，深色下隐形（见踩坑 #19）
        systemPromptArea.setBackground(Ui.INPUT_BG);
        systemPromptArea.setForeground(Ui.TEXT);
        systemPromptArea.setCaretColor(Ui.TEXT);
        themeCombo.setSelectedIndex(switch (prefs.uiTheme()) {
            case "dark" -> 2;
            case "system" -> 0;
            default -> 1;
        });
        trayCheckBox.setSelected(prefs.minimizeToTray());
        Ui.styleCheckBox(trayCheckBox);
        trayCheckBox.setToolTipText("系统不支持托盘时，关闭按钮仍会直接退出");
        approvalSoundCheckBox.setSelected(prefs.approvalSound());
        approvalSystemNotifyCheckBox.setSelected(prefs.approvalSystemNotify());
        approvalSystemNotifyCheckBox.setToolTipText("系统不支持托盘、或从托盘注销时，这一路不生效");
        approvalBringToFrontCheckBox.setSelected(prefs.approvalBringToFront());
        approvalBringToFrontCheckBox.setToolTipText("窗口已有焦点时不抢；最小化/托盘隐藏的会先还原到前台");
        for (JCheckBox box : new JCheckBox[]{approvalSoundCheckBox, approvalSystemNotifyCheckBox,
                approvalBringToFrontCheckBox}) {
            Ui.styleCheckBox(box);
        }
        // 日志页控件（TinyLog 加载配置时读一次，改后重启生效——初值直接放等级名/原始值，
        // 与写入值一一对应省映射；格式/路径字段等宽字体，占位符和路径里的符号多）
        logConsoleEnabledBox.setSelected(prefs.logConsoleEnabled());
        Ui.styleCheckBox(logConsoleEnabledBox);
        logConsoleEnabledBox.setToolTipText("关闭后日志不进控制台；控制台与文件两路都关时应用完全静默");
        styleLogCombo(logConsoleLevelCombo);
        logConsoleLevelCombo.setSelectedItem(prefs.logConsoleLevel());
        styleLogFormatField(logConsoleFormatField, "控制台格式模式，tinylog 占位符如 {date} {level} {thread} {message} {class}；"
                + "留空 = 默认格式（{date} [{thread}] {class}.{method}() 换行 {level}: {message}）");
        logFileEnabledBox.setSelected(prefs.logFileEnabled());
        Ui.styleCheckBox(logFileEnabledBox);
        logFileEnabledBox.setToolTipText("开启后日志写入文件；文件块的参数只在开启时生效");
        styleLogCombo(logFileLevelCombo);
        logFileLevelCombo.setSelectedItem(prefs.logFileLevel());
        styleLogFormatField(logFilePathField, "日志文件路径（绝对或相对）；留空 = ~/.agentjava/logs/agent.log");
        logFilePathField.setText(prefs.logFilePath() == null ? "" : prefs.logFilePath());
        logFileAppendBox.setSelected(prefs.logFileAppend());
        Ui.styleCheckBox(logFileAppendBox);
        logFileAppendBox.setToolTipText("续写不覆盖（默认）；关闭则每次启动清空重写日志文件");
        styleLogFormatField(logFileMaxSizeField, "单文件大小上限，超过即滚动切新文件（rolling file writer），"
                + "如 10mb / 512KB；留空 = 不轮转（单文件直写，文件会一直变大）");
        logFileMaxSizeField.setText(prefs.logFileMaxSize() == null ? "" : prefs.logFileMaxSize());
        logFileBackupsSpinner = new JSpinner(new SpinnerNumberModel(prefs.logFileBackups(), 1, 999, 1));
        // 数字去掉千分位逗号：换用无分组 pattern 的 editor（直接改 format 不会刷新已渲染文本，踩坑 #7）
        logFileBackupsSpinner.setEditor(new JSpinner.NumberEditor(logFileBackupsSpinner, "#"));
        Ui.styleSpinner(logFileBackupsSpinner);
        logFileBackupsSpinner.setToolTipText("滚动后保留的历史日志文件份数，超出删最旧");
        styleLogFormatField(logFileFormatField, "文件格式模式，tinylog 占位符同控制台格式；留空 = 默认格式");

        Ui.styleInput(backendUrlField);
        Ui.styleInput(keyField);
        Ui.styleSpinner(temperatureSpinner);
        Ui.styleSpinner(maxTokensSpinner);
        Ui.styleSpinner(fontSizeSpinner);
        Ui.styleComboBox(apiTypeCombo);
        apiTypeCombo.setToolTipText("后端 API 协议：response=OpenAI Responses、"
                + "chatcompletion=OpenAI Chat Completions、messages=Anthropic Messages；"
                + "该类型下用哪个 Provider 在「Provider」页选择");
        apiTypeCombo.setPreferredSize(new Dimension(150, 30));
        Ui.styleComboBox(themeCombo);
        themeCombo.setPreferredSize(new Dimension(150, 30));
        profileAddButton.setPreferredSize(new Dimension(58, 26));

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.BG);

        // 顶部标签页条：两组胶囊切页。选中=主题色实心+白字，未选中=透底+次要字（悬停浅底），
        // 配色现场读镜像，与 Ui.button 同一约定
        tabsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 8));
        tabsPanel.setBackground(Ui.BG);
        tabsPanel.setBorder(BorderFactory.createEmptyBorder(0, 18, 4, 18));
        tabsPanel.add(new TabButton("通用", TAB_GENERAL));
        tabsPanel.add(new TabButton("模型服务", TAB_PROFILE));
        tabsPanel.add(new TabButton("Provider", TAB_PROVIDERS));
        tabsPanel.add(new TabButton("上下文", TAB_CONTEXT));
        tabsPanel.add(new TabButton("工具", TAB_TOOLS));
        tabsPanel.add(new TabButton("MCP", TAB_MCP));
        tabsPanel.add(new TabButton("日志", TAB_LOGGING));

        // 两页内容（CardLayout 切换）：每页各自套滚动容器，短页不继承长页的滚动空间。
        // 页高取两者较大者：切换标签时对话框尺寸不变，行也不被挤压重排
        pageLayout = new CardLayout();
        pagesPanel = new JPanel(pageLayout);
        pagesPanel.setOpaque(false);
        pagesPanel.add(wrapPage(buildGeneralPage()), TAB_GENERAL);
        pagesPanel.add(wrapPage(buildProfilePage()), TAB_PROFILE);
        pagesPanel.add(wrapPage(buildProvidersPage()), TAB_PROVIDERS);
        pagesPanel.add(wrapPage(buildContextPage()), TAB_CONTEXT);
        pagesPanel.add(wrapPage(buildToolsPage()), TAB_TOOLS);
        pagesPanel.add(wrapPage(buildMcpPage()), TAB_MCP);
        pagesPanel.add(wrapPage(buildLoggingPage()), TAB_LOGGING);
        pageLayout.show(pagesPanel, currentTab);

        JButton saveButton = Ui.primaryButton("保存");
        JButton cancelButton = Ui.button("取消");
        saveButton.setPreferredSize(new Dimension(76, 32));
        cancelButton.setPreferredSize(new Dimension(76, 32));
        saveButton.addActionListener(e -> save());
        cancelButton.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
        buttons.setBackground(Ui.BG);
        buttons.add(cancelButton);
        buttons.add(saveButton);

        root.add(tabsPanel, BorderLayout.NORTH);
        root.add(pagesPanel, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);

        // 尺寸/位置：记录过的原样还原（高度下限 560 防历史小值，位置主体出屏则回落居中）；
        // 没记录过高度按内容首选（保底 700 换页不跳尺寸），小屏按屏高九成截断——超出部分
        // 由各页的滚动容器接管。宽度用上面算好的（记录过=用户习惯，没记录=屏宽比例）
        pack();
        int screenHeight = Toolkit.getDefaultToolkit().getScreenSize().height;
        int persistedHeight = prefs.settingsDialogHeight();
        int height = persistedHeight > 0
                ? Math.min(Math.max(persistedHeight, 560), screenHeight * 9 / 10)
                : Math.min(Math.max(getHeight(), 700), screenHeight * 9 / 10);
        setSize(dialogWidth, height);
        setMinimumSize(new Dimension(640, 560)); // 防拖到表单挤烂的最小尺寸
        int persistedX = prefs.settingsDialogX();
        int persistedY = prefs.settingsDialogY();
        if (persistedX >= 0 && persistedY >= 0
                && usable.contains(persistedX + getWidth() / 2, persistedY + getHeight() / 2)) {
            setLocation(persistedX, persistedY);
        } else {
            setLocationRelativeTo(owner);
        }
        // 尺寸/位置变更记内存 + 防抖落盘（主窗口 rememberBounds 同款）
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

    /** 防抖落盘计时器：拖动/缩放停止 1 秒后才真正 save（主窗口同款，避免拖一次写多次盘） */
    private final Timer boundsSaveTimer;

    private void rememberBounds() {
        prefs.setSettingsDialogWidth(getWidth());
        prefs.setSettingsDialogHeight(getHeight());
        prefs.setSettingsDialogX(getX());
        prefs.setSettingsDialogY(getY());
        boundsSaveTimer.start();
    }

    /** 通用页：全局对话体验（主题/正文字号/关闭按钮托盘/日志等级） */
    private JPanel buildGeneralPage() {
        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBackground(Ui.BG);
        groups.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel chatCard = Ui.card(Ui.CARD_BG);
        chatCard.setLayout(new GridBagLayout());
        int chatRow = 0;
        chatRow = addRow(chatCard, chatRow, "主题", themeCombo);
        chatRow = addRow(chatCard, chatRow, "正文字号", fontSizeSpinner);
        addRow(chatCard, chatRow, "关闭按钮", trayCheckBox);
        // 日志配置挪进了独立的「日志」页（控制台/文件两块参数）
        // 系统提示词是每套配置方案自己的值（随方案落库），随方案在模型服务页编辑
        groups.add(chatCard);

        groups.add(Box.createVerticalStrut(10)); // 卡片间距：与日志页/工具页一致

        // 审核通知卡：工具审批到来时的三通道提醒（开关独立，落全局 UI 偏好不随方案走）
        JPanel approveCard = Ui.card(Ui.CARD_BG);
        approveCard.setLayout(new GridBagLayout());
        int approveRow = 0;
        approveRow = addRow(approveCard, approveRow, "提示音", approvalSoundCheckBox);
        approveRow = addRow(approveCard, approveRow, "系统通知", approvalSystemNotifyCheckBox);
        addRow(approveCard, approveRow, "窗口置顶", approvalBringToFrontCheckBox);
        groups.add(approveCard);
        groups.add(Box.createVerticalGlue()); // 吸掉多余高度，避免卡片被拉高
        return groups;
    }

    /**
     * 日志页：控制台/文件两块输出参数（偏好里的 log.* 自定义键，TinyLogConfigurationLoader
     * 启动时映射成 tinylog 属性——以后换日志后端只改映射，这页与落盘格式不动）。
     * 改后需重启生效：日志后端启动时读一次配置（等级是日志管道的建型参数，运行期切换会中途
     * 改变滚动行为，调试场景也需要"整段会话同一等级"来排查），提示行钉在页顶。
     */
    private JPanel buildLoggingPage() {
        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBackground(Ui.BG);
        groups.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        // 控制台卡：页顶提示行 + 三个参数行。提示用固定 330px 宽的 HTML 折行（踩坑 #17 的
        // Swing HTML），但必须装在卡内 GridBag（weightx=1 + fill=HORIZONTAL）里——直接挂在
        // BoxLayout 下会被拉到整页宽，330px 宽度失效、右缘把 "log.*" 拦腰截断（实测）
        JPanel consoleCard = Ui.card(Ui.CARD_BG);
        consoleCard.setLayout(new GridBagLayout());
        JLabel hint = new JLabel("<html><div style='width:330px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>日志配置由日志后端在启动时读取一次，修改后需重启应用生效。"
                + "配置以 log.* 自定义键落盘，由 TinyLogConfigurationLoader 映射成日志后端属性。</span></div></html>");
        hint.setFont(Ui.FONT_PLAIN);
        hint.setForeground(Ui.TEXT_SECONDARY);
        GridBagConstraints hintGbc = new GridBagConstraints();
        hintGbc.insets = new Insets(10, 14, 2, 14);
        hintGbc.anchor = GridBagConstraints.NORTHWEST;
        hintGbc.gridx = 0;
        hintGbc.gridy = 0;
        hintGbc.gridwidth = 2;
        hintGbc.weightx = 1;
        hintGbc.fill = GridBagConstraints.HORIZONTAL;
        consoleCard.add(hint, hintGbc);
        int row = 1;
        row = addHintedRow(consoleCard, row, "启用", logConsoleEnabledBox,
                "把日志输出到控制台；控制台与文件两路都关时应用完全静默");
        row = addHintedRow(consoleCard, row, "等级", logConsoleLevelCombo,
                "只输出该等级及以上的日志，从低到高：trace &lt; debug &lt; info &lt; warn &lt; error");
        row = addHintedRow(consoleCard, row, "格式", logConsoleFormatField,
                "tinylog 占位符模板，例：{date: HH:mm:ss.SSS} [{level}] {message}；留空=默认格式");
        groups.add(consoleCard);

        // 卡片间距：BoxLayout 直 add 两张卡会贴死，与方案卡列表的 strut(8) 同款拉开
        groups.add(Box.createVerticalStrut(10));

        // 文件卡
        JPanel fileCard = Ui.card(Ui.CARD_BG);
        fileCard.setLayout(new GridBagLayout());
        row = 0;
        row = addHintedRow(fileCard, row, "启用", logFileEnabledBox,
                "把日志写入文件（重启不丢）；本卡其余参数只在开启时生效");
        row = addHintedRow(fileCard, row, "等级", logFileLevelCombo,
                "文件自己的输出等级，与控制台互不影响；从低到高：trace &lt; debug &lt; info &lt; warn &lt; error");
        row = addHintedRow(fileCard, row, "路径", logFilePathField,
                "绝对或相对路径，例：logs/agent.log；留空=~/.agentjava/logs/agent.log");
        row = addHintedRow(fileCard, row, "追加写入", logFileAppendBox,
                "开启=接着上次继续写（默认）；关闭=每次启动清空文件重写");
        row = addHintedRow(fileCard, row, "单文件上限", logFileMaxSizeField,
                "单文件超过该大小就滚动切新文件，例：10mb、512KB；留空=不轮转（文件一直变大）");
        row = addHintedRow(fileCard, row, "保留份数", logFileBackupsSpinner,
                "滚动后保留的历史文件份数（agent.0.log、agent.1.log…），超出删最旧");
        addHintedRow(fileCard, row, "格式", logFileFormatField,
                "同控制台的占位符模板；留空=默认格式");
        groups.add(fileCard);
        groups.add(Box.createVerticalGlue()); // 吸掉多余高度，避免卡片被拉高
        return groups;
    }

    /** 日志页的等级下拉：统一样式与尺寸（两块各一个，配置一致） */
    private void styleLogCombo(JComboBox<String> combo) {
        Ui.styleComboBox(combo);
        combo.setPreferredSize(new Dimension(100, 30));
    }

    /** 日志页的格式/路径字段：等宽字体（占位符与路径里的符号多），宽度交给 GridBag 加权列 */
    private void styleLogFormatField(JTextField field, String tooltip) {
        Ui.styleInput(field);
        field.setFont(new Font("Monospaced", Font.PLAIN, 13));
        field.setToolTipText(tooltip);
    }

    /**
     * 模型服务页：全部配置方案罗列成卡片（方案名 + 摘要 + 重命名/删除），支持展开折叠——
     * 展开哪张卡，共享的编辑表单（buildProfileFormPanel，含系统提示词，随方案存取）就移进
     * 哪张卡；切换展开前表单值 flush 回工作副本，保存时再统一落盘。页顶「新建」按钮全局一份。
     */
    private JPanel buildProfilePage() {
        JPanel page = new JPanel();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBackground(Ui.BG);
        page.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel addRowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        addRowPanel.setOpaque(false);
        profileAddButton.addActionListener(e -> addProfile());
        addRowPanel.add(profileAddButton);
        JLabel addHint = new JLabel("新建方案（复制当前展开方案的参数）");
        addHint.setFont(Ui.FONT_PLAIN);
        addHint.setForeground(Ui.TEXT_SECONDARY);
        addRowPanel.add(addHint);
        page.add(addRowPanel);
        page.add(Box.createVerticalStrut(6));

        profilePagePanel = new JPanel();
        profilePagePanel.setOpaque(false);
        profilePagePanel.setLayout(new BoxLayout(profilePagePanel, BoxLayout.Y_AXIS));
        page.add(profilePagePanel);
        page.add(Box.createVerticalGlue());
        profileFormPanel = buildProfileFormPanel();
        rebuildProfilePage();
        return page;
    }

    /** 重建方案卡片列表（增删改名/展开切换后调用；共享表单随展开卡重新挂载） */
    private void rebuildProfilePage() {
        profilePagePanel.removeAll();
        for (String name : working.keySet()) {
            profilePagePanel.add(buildProfileCard(name));
            profilePagePanel.add(Box.createVerticalStrut(8));
        }
        profilePagePanel.revalidate();
        profilePagePanel.repaint();
    }

    /** 一张方案卡：头部行（展开/收起 + 方案名 + 摘要 + 重命名/删除）；展开态下部挂共享编辑表单 */
    private JPanel buildProfileCard(String name) {
        JPanel card = Ui.card(Ui.CARD_BG);
        card.setLayout(new GridBagLayout());
        boolean expanded = name.equals(selectedName);

        JButton toggle = Ui.button(expanded ? "收起" : "展开");
        toggle.setPreferredSize(new Dimension(58, 26));
        // 钉死最小尺寸：JButton 默认最小宽=纯文本宽（"展开"24px），而 GridBag 在卡片首选宽
        // 超过容器时会整卡改按 getMinimumSize 摆（ArrangeGrid：parent.width < getMinSize
        // 则 getLayoutInfo(MINSIZE)），长方案名/长 URL 的卡会把同排按钮全压成文本小钮；
        // min=pref 后最小尺寸分支里按钮仍是 58x26，压缩由可折行的摘要列吸收
        toggle.setMinimumSize(new Dimension(58, 26));
        toggle.addActionListener(e -> expandProfile(name));
        JLabel nameLabel = new JLabel(name);
        nameLabel.setFont(new Font("微软雅黑", Font.BOLD, 13));
        nameLabel.setForeground(Ui.TEXT);
        ProfileDraft profile = working.get(name);
        JLabel summary = new JLabel(profile == null ? "" : profile.getApiType() + " · " + profile.getBackendUrl());
        summary.setFont(Ui.FONT_PLAIN);
        summary.setForeground(Ui.TEXT_SECONDARY);
        summary.setToolTipText(profile == null ? "" : profile.getBackendUrl());

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 14, 8, 6);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.gridx = 0;
        gbc.gridy = 0;
        card.add(toggle, gbc);
        gbc.gridx = 1;
        gbc.insets = new Insets(8, 0, 8, 6);
        card.add(nameLabel, gbc);
        gbc.gridx = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(summary, gbc);
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(8, 6, 8, 0);
        gbc.gridx = 3;
        JButton renameButton = Ui.button("重命名");
        renameButton.addActionListener(e -> renameProfile(name));
        card.add(renameButton, gbc);
        gbc.gridx = 4;
        gbc.insets = new Insets(8, 6, 8, 14);
        JButton deleteButton = Ui.button("删除");
        deleteButton.setEnabled(working.size() > 1);
        deleteButton.addActionListener(e -> deleteProfile(name));
        card.add(deleteButton, gbc);

        if (expanded) {
            gbc.gridx = 0;
            gbc.gridy = 1;
            gbc.gridwidth = 5;
            gbc.weightx = 1;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            card.add(profileFormPanel, gbc);
        }
        return card;
    }

    /** 展开/收起一张方案卡：收起旧的先 flush（未保存修改不丢），展开新的把表单刷成它的值 */
    private void expandProfile(String name) {
        if (name.equals(selectedName)) {
            flushFormIntoSelected();
            selectedName = null;
        } else {
            flushFormIntoSelected();
            selectedName = name;
            loadSelectedProfile();
        }
        rebuildProfilePage();
    }

    /** 共享编辑表单：一套方案的全部参数（原模型服务页表单原样平移，随展开卡移动） */
    private JPanel buildProfileFormPanel() {
        JPanel form = Ui.card(Ui.CARD_BG);
        form.setLayout(new GridBagLayout());
        int row = 0;
        row = addRow(form, row, "后端地址", backendUrlField);
        row = addRow(form, row, "Key", keyField);
        row = addRow(form, row, "API 类型", apiTypeCombo);
        row = addRow(form, row, "默认模型", defaultModelRow());
        // 模型目录独立一行：条目自带展开参数区（上下文窗口/最大输出/推理等级/输入能力），
        // 目录长出竖向滚动由页级容器接管
        row = addRow(form, row, "模型目录", catalogBlock());
        row = addRow(form, row, "温度", temperatureSpinner);
        row = addRow(form, row, "最大 Tokens", maxTokensSpinner);
        // 系统提示词占满卡片剩余高：多行文本区装在满高滚动容器里（原对话体验卡的排法平移过来）
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 14, 6, 14);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        form.add(fieldLabel("系统提示词"), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.weighty = 1;
        gbc.fill = GridBagConstraints.BOTH;
        JScrollPane promptScroll = new JScrollPane(systemPromptArea);
        promptScroll.setBorder(Ui.inputBorder(Ui.BORDER_STRONG));
        // JScrollPane 自己的背景会从圆角边框的内衬里露出来（浅色下是白看不出，深色下一圈白边）
        promptScroll.setBackground(Ui.INPUT_BG);
        promptScroll.getViewport().setBackground(Ui.INPUT_BG);
        Ui.styleScrollPane(promptScroll);
        form.add(promptScroll, gbc);
        return form;
    }

    /**
     * Provider 页：全部注册的 provider 按 API 类型分组罗列，组内单选，各类型的选择独立落
     * 运行时配置（全局，不随方案——请求走模型所属方案的 apiType 那组）。组内未指定时预选
     * 字典序第一个，与后端回落行为对齐。列表经 ProviderCatalog 读桥取（同 ToolCatalog 模式，
     * 失败退空列表给提示）。
     */
    private JPanel buildProvidersPage() {
        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBackground(Ui.BG);
        groups.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel card = Ui.card(Ui.CARD_BG);
        card.setLayout(new GridBagLayout());
        JLabel hint = new JLabel("<html><div style='width:330px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>各 API 类型下注册的 Provider 分组单选；"
                + "请求走方案当前 API 类型那一组的选择，未指定时后端取该组第一个（字典序）</span></div></html>");
        hint.setFont(Ui.FONT_PLAIN);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(10, 14, 6, 14);
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(hint, gbc);

        providerListPanel = new JPanel();
        providerListPanel.setOpaque(false);
        providerListPanel.setLayout(new BoxLayout(providerListPanel, BoxLayout.Y_AXIS));
        gbc.insets = new Insets(0, 0, 0, 0);
        gbc.gridy = 1;
        card.add(providerListPanel, gbc);
        buildProviderGroups();
        groups.add(card);
        groups.add(Box.createVerticalGlue());
        return groups;
    }

    /** 建 Provider 分组单选区：每个 API 类型一组（组头=类型名，组内单选互斥），打开时建一次 */
    private void buildProviderGroups() {
        for (String apiType : apiTypes()) {
            JPanel groupPanel = new JPanel(new GridBagLayout());
            groupPanel.setOpaque(false);
            JLabel head = new JLabel(apiLabel(apiType));
            head.setFont(new Font("微软雅黑", Font.BOLD, 12));
            head.setForeground(Ui.TEXT);
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(8, 14, 2, 14);
            gbc.anchor = GridBagConstraints.WEST;
            gbc.weightx = 1;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            gbc.gridx = 0;
            gbc.gridy = 0;
            groupPanel.add(head, gbc);

            List<ProviderCatalog.ProviderInfo> providers = ProviderCatalog.registered(apiType);
            List<JRadioButton> radios = new ArrayList<>();
            ButtonGroup buttonGroup = new ButtonGroup();
            if (providers.isEmpty()) {
                JLabel empty = new JLabel("该类型下暂无注册的 Provider（注册表不可用或没有注册）");
                empty.setFont(Ui.FONT_PLAIN);
                empty.setForeground(Ui.TEXT_SECONDARY);
                gbc.insets = new Insets(2, 30, 4, 14);
                gbc.gridy = 1;
                groupPanel.add(empty, gbc);
            } else {
                // 预选=该类型落盘的名字（全局，不随方案）；未指定/失效回落字典序最小（与后端解析一致）
                String stored = activeProviderName(apiType);
                String preselect = providers.get(0).name();
                for (ProviderCatalog.ProviderInfo info : providers) {
                    if (info.name().equals(stored)) {
                        preselect = stored;
                        break;
                    }
                }
                gbc.insets = new Insets(2, 30, 2, 14);
                int row = 1;
                for (ProviderCatalog.ProviderInfo info : providers) {
                    JRadioButton radio = new JRadioButton(info.name());
                    radio.putClientProperty("providerName", info.name());
                    radio.putClientProperty("apiType", apiType);
                    radio.setToolTipText(info.className() + "：该 API 类型下发送请求的 provider 实现");
                    Ui.styleRadioButton(radio);
                    radio.setSelected(info.name().equals(preselect));
                    buttonGroup.add(radio);
                    radios.add(radio);
                    gbc.gridy = row++;
                    groupPanel.add(radio, gbc);
                }
            }
            providerRadioGroups.put(apiType, radios);
            providerButtonGroups.put(apiType, buttonGroup);
            providerListPanel.add(groupPanel);
        }
    }

    /** API 类型常量的展示名（组头用） */
    private static String apiLabel(String apiType) {
        return switch (apiType) {
            case "response" -> "response · OpenAI Responses";
            case "chatcompletion" -> "chatcompletion · OpenAI Chat Completions";
            case "messages" -> "messages · Anthropic Messages";
            default -> apiType;
        };
    }

    /**
     * 上下文页：可修改（非 readOnly）上下文处理器全局单选（运行时配置的 activeContextHandler，
     * 不随方案）。每轮请求前由后端 ContextHandlerManager.handle 调用选中处理器对历史消息做
     * 管理（截断/压缩等）；「不启用」=消息原样发出。列表经 ContextCatalog 读桥取（同
     * ProviderCatalog 模式，失败退空列表给兜底提示）。实现了 uiTips 的处理器挂可展开交互区
     * （与工具页同一套 InteractiveTarget，持久化键=插件 name()）；只读处理器不可选择，
     * 注册了就列在下方展示（记录行为始终开启）。
     */
    private JPanel buildContextPage() {
        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBackground(Ui.BG);
        groups.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel card = Ui.card(Ui.CARD_BG);
        card.setLayout(new GridBagLayout());
        JLabel hint = new JLabel("<html><div style='width:330px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>可修改的上下文处理器全局单选：每次请求前对历史消息做管理"
                + "（截断/压缩等），「不启用」=消息原样发出。只读处理器不参与选择（记录行为始终"
                + "开启），注册了就列在下方</span></div></html>");
        hint.setFont(Ui.FONT_PLAIN);
        // 全页单列 GridBag 行（踩坑 #4/#17：本页只有 GridBag 一种布局——此前把单选钮/交互区塞进
        // 嵌套 BoxLayout 面板再整块放进 GridBag 单元格，对齐补偿与首选高全不可控，GUI 回归实测
        // 整页挤成一团、兜底行溢出卡外；HTML 提示行必须 weightx=1 + fill HORIZONTAL 才按宽度契约折行）
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(10, 14, 6, 14);
        card.add(hint, gbc);

        // 首枚固定「不启用」（clientProperty 空串=清除落盘值）；已注册处理器逐一枚举。
        // 预选=落盘的名字；落盘名字不在列表里（插件被删/注册表不可用时列表为空）回落"不启用"，
        // 与 Provider 页"失效回落"同一规则——只是这里回落到关闭而不是默认启用
        List<ContextCatalog.HandlerInfo> handlers = ContextCatalog.modifiable();
        ButtonGroup buttonGroup = new ButtonGroup();
        int row = 1;
        String stored = activeContextHandler();
        row = addContextRadio(card, row, buttonGroup, "不启用（消息原样发出）", "",
                "不使用任何可修改的上下文处理器，历史消息每次全量发出",
                stored == null || stored.isBlank());
        for (ContextCatalog.HandlerInfo info : handlers) {
            // 工具页同款（enabledToolCheckBox）：描述写进单选文字的 HTML 里直接可见，
            // 不藏进悬停提示；类名+完整描述（含换行原文）仍在 tooltip 供细看
            row = addContextRadio(card, row, buttonGroup, handlerLabelText(info.name(), info.description()),
                    info.name(), info.className() + "：" + info.description(), info.name().equals(stored));
        }
        // 可修改处理器的交互区（uiTips 实现了的才有）：与工具页同一套，持久化按插件 name() 泛化
        for (ContextCatalog.HandlerInfo info : handlers) {
            if (info.interactiveTips() != null) {
                row = addCardInteractiveRows(card, row, contextTarget(info));
            }
        }
        if (handlers.isEmpty()) {
            // 注册表为空或不可用（裸类路径回归/没有注册处理器）：提示兜底，不改落盘语义。
            // 纯文本单行（不用 HTML 折行）：与 Provider 页空提示同款，GUI 回归的文字断言才够得着
            JLabel empty = new JLabel("未拿到已注册的可修改上下文处理器（注册表为空或不可用）");
            empty.setFont(Ui.FONT_PLAIN);
            empty.setForeground(Ui.TEXT_SECONDARY);
            row = addContextRow(card, row, empty, new Insets(4, 14, 8, 14), false);
        }
        // 只读处理器展示区：不可选择（单选列表不含它们），记录行为始终开启；实现了 uiTips 的
        // 同样挂交互区（persistent 泛化后读写路径与可修改处理器完全一致）
        List<ContextCatalog.HandlerInfo> readOnly = ContextCatalog.readOnly();
        if (!readOnly.isEmpty()) {
            JLabel roHeader = new JLabel("只读处理器（自动运行，不可选择）");
            roHeader.setFont(Ui.FONT_PLAIN);
            roHeader.setForeground(Ui.TEXT_SECONDARY);
            row = addContextRow(card, row, roHeader, new Insets(10, 14, 2, 14), false);
            for (ContextCatalog.HandlerInfo info : readOnly) {
                // 与可修改单选钮同一种行内样式（名字等宽粗体 + 描述次要色同行），两区看起来是一套
                JLabel roLabel = new JLabel(handlerLabelText(info.name(), info.description()));
                roLabel.setFont(Ui.FONT_PLAIN);
                roLabel.setToolTipText(info.className());
                row = addContextRow(card, row, roLabel, new Insets(4, 14, 4, 14), true);
                if (info.interactiveTips() != null) {
                    row = addCardInteractiveRows(card, row, contextTarget(info));
                }
            }
        }
        groups.add(card);
        groups.add(Box.createVerticalGlue());
        return groups;
    }

    /** 上下文页单列 GridBag 行的统一入口：weightx=1 让短控件也锚左，fill 决定是否横向占满卡宽 */
    private int addContextRow(JPanel card, int row, Component comp, Insets insets, boolean fill) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 1;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = fill ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
        gbc.insets = insets;
        card.add(comp, gbc);
        return row + 1;
    }

    /** 上下文页单选行：登记进 buttonGroup/contextHandlerRadios（save 按 clientProperty 收集），返回下一行号 */
    private int addContextRadio(JPanel card, int row, ButtonGroup group, String label,
                                String handlerName, String tooltip, boolean selected) {
        JRadioButton radio = new JRadioButton(label);
        radio.putClientProperty("handlerName", handlerName);
        radio.setToolTipText(tooltip);
        Ui.styleRadioButton(radio);
        radio.setSelected(selected);
        group.add(radio);
        contextHandlerRadios.add(radio);
        // fill=HORIZONTAL：HTML 文字按 div 宽度契约折行的前提（踩坑 #17）
        return addContextRow(card, row, radio, new Insets(0, 14, 2, 14), true);
    }

    /**
     * 把"展开/收起交互"开关+交互区挂进单列 GridBag 卡（上下文页用；工具页是双列走
     * addInteractiveRows）。两行：开关钮、默认隐藏的交互区（fill HORIZONTAL 占满卡宽——
     * 踩坑 #17，提示文字别受硬裁）。不挂归属名行：调用点保证交互区紧跟在带名字的行
     * （可修改的单选钮 / 只读的名行）之后，再给一行名字就是重复。
     */
    private int addCardInteractiveRows(JPanel card, int row, InteractiveTarget target) {
        // Ui.button 是自绘工厂（无 selected 视觉），展开态换文字；不用 ▸▾ 箭头——
        // 微软雅黑缺字形渲染成方框（踩坑 #5），设置面板内「展开/收起」纯文字是既有惯例
        JButton toggle = Ui.button("展开交互");
        toggle.setToolTipText("展开 " + target.name() + " 的交互区（uiTips 描述的功能，输入交给插件自行解释）");
        toggle.setPreferredSize(new Dimension(96, 24));
        toggle.setMinimumSize(toggle.getPreferredSize());
        JPanel section = buildInteractiveSection(target);
        section.setVisible(false);
        toggle.addActionListener(e -> {
            boolean open = !Boolean.TRUE.equals(toggle.getClientProperty("open"));
            toggle.putClientProperty("open", open);
            toggle.setText(open ? "收起交互" : "展开交互");
            section.setVisible(open);
            card.revalidate();
            card.repaint();
        });
        row = addContextRow(card, row, toggle, new Insets(4, 14, 2, 14), false);
        row = addContextRow(card, row, section, new Insets(0, 14, 8, 14), true);
        return row;
    }

    /**
     * 工具页：ToolManager 注册表逐条勾选（前端只存名单，后端经运行时配置
     * 消费——声明给模型哪些工具由后端接线）。注册表经 ToolCatalog 反射读取（前端 catalog 不
     * 直接 import backend.tool，见 ToolCatalog 类注释）；拿不到时给兜底提示。
     */
    private JPanel buildToolsPage() {
        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBackground(Ui.BG);
        groups.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel toolsCard = Ui.card(Ui.CARD_BG);
        toolsCard.setLayout(new GridBagLayout());
        List<ToolCatalog.ToolInfo> tools = ToolCatalog.registered();
        int row = 0;
        for (ToolCatalog.ToolInfo info : tools) {
            row = addToolRow(toolsCard, row, info);
        }
        if (tools.isEmpty()) {
            // 注册表没拿到（裸类路径回归/没有注册工具）：提示兜底，不改任何落盘语义
            JLabel hint = new JLabel("未拿到工具列表（后端工具类不可用或没有注册工具）；此前已配置的名单保持不变");
            hint.setFont(Ui.FONT_PLAIN);
            hint.setForeground(Ui.TEXT_SECONDARY);
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(10, 14, 10, 14);
            gbc.anchor = GridBagConstraints.WEST;
            gbc.gridx = 0;
            gbc.gridy = row;
            gbc.gridwidth = 2;
            toolsCard.add(hint, gbc);
        }
        groups.add(toolsCard);
        groups.add(Box.createVerticalGlue()); // 吸掉多余高度，避免卡片被拉高
        return groups;
    }

    /** 超出 maxWidth 时截断并补省略号（按字体实测宽度逐字收缩，避免把多字节字符截一半） */
    private static String ellipsize(FontMetrics metrics, String text, int maxWidth) {
        if (text == null || metrics.stringWidth(text) <= maxWidth) {
            return text;
        }
        String s = text;
        while (s.length() > 1 && metrics.stringWidth(s + "…") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s.stripTrailing() + "…";
    }

    /** 工具一行：等宽工具名 + 勾选框（勾选框文字=说明文字）。长说明按固定 330px 宽的 HTML 分段
     *  折行（踩坑 #17 的 Swing HTML；span 颜色现场读 Ui 镜像，随主题重建生效），不进自动宽排量
     *  防布局正反馈（踩坑 #3：JLabel 首选宽=单行全文宽，会把整页撑爆/裁边）。
     *  支持 ui 交互的工具（ToolCatalog 给了 interactiveTips）在下方再挂可展开交互区 */
    private int addToolRow(JPanel card, int row, ToolCatalog.ToolInfo info) {
        JLabel name = new JLabel();
        name.setFont(new Font("Monospaced", Font.BOLD, 13));
        name.setForeground(Ui.TEXT);
        // 名称列按初始宽度的比例宽（见构造开头的 toolNameColumnWidth）；超长截断加省略号，悬停 tooltip 显示完整名
        FontMetrics metrics = name.getFontMetrics(name.getFont());
        String display = ellipsize(metrics, info.name(), toolNameColumnWidth);
        name.setText(display);
        name.setToolTipText(display.equals(info.name()) ? null : info.name());
        name.setPreferredSize(new Dimension(toolNameColumnWidth, name.getPreferredSize().height));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 14, 6, 14);
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        card.add(name, gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(enabledToolCheckBox(info), gbc);
        row++;
        if (info.interactiveTips() != null) {
            row = addInteractiveRows(card, row, toolTarget(info));
        }
        return row;
    }

    /** 工具的交互目标（uiInteractive/persistentInput 走 ToolCatalog 写桥） */
    private static InteractiveTarget toolTarget(ToolCatalog.ToolInfo info) {
        return new InteractiveTarget(info.name(), info.interactiveTips(),
                ToolCatalog.persistentInput(info.name()), ToolCatalog::uiInteractive);
    }

    /** 上下文处理器的交互目标（走 ContextCatalog 写桥，持久化键同为插件 name()） */
    private static InteractiveTarget contextTarget(ContextCatalog.HandlerInfo info) {
        return new InteractiveTarget(info.name(), info.interactiveTips(),
                ContextCatalog.persistentInput(info.name()), ContextCatalog::uiInteractive);
    }

    // —— MCP 页：服务器名单的增删改（落运行时配置，后端经 getMcpServers 建连） ——

    /**
     * MCP 页：每个 server 一张可展开卡片（名称/启用/传输方式 + 按传输方式切换的字段：
     * stdio=命令/参数/环境变量，http=地址/请求头）。工作副本编辑（mcpWorking），保存才整体提交。
     * 卡头摘要旁显示运行状态（McpCatalog 读桥；后端未接入时显示"未运行"兜底，页面照常可编辑）。
     * 发现的工具不在这里列——它们注册进 ToolManager 后自动出现在「工具」页勾选名单里。
     */
    private JPanel buildMcpPage() {
        JPanel page = new JPanel();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBackground(Ui.BG);
        page.setBorder(BorderFactory.createEmptyBorder(6, 18, 4, 18));

        JPanel addRowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        addRowPanel.setOpaque(false);
        mcpAddButton.addActionListener(e -> addMcpServer());
        addRowPanel.add(mcpAddButton);
        JLabel addHint = new JLabel("添加 MCP 服务器；保存后后端按名单建连，发现的工具以 "
                + "mcp__<服务名>__<工具名> 进「工具」页勾选名单");
        addHint.setFont(Ui.FONT_PLAIN);
        addHint.setForeground(Ui.TEXT_SECONDARY);
        addRowPanel.add(addHint);
        page.add(addRowPanel);
        page.add(Box.createVerticalStrut(6));

        mcpPagePanel = new JPanel();
        mcpPagePanel.setOpaque(false);
        mcpPagePanel.setLayout(new BoxLayout(mcpPagePanel, BoxLayout.Y_AXIS));
        page.add(mcpPagePanel);
        page.add(Box.createVerticalGlue());
        rebuildMcpPage();
        return page;
    }

    /** 重建 MCP 卡片列表（增删/展开切换/换传输方式后调用；空名单给引导提示） */
    private void rebuildMcpPage() {
        mcpPagePanel.removeAll();
        for (McpServerDraft server : mcpWorking) {
            mcpPagePanel.add(buildMcpCard(server));
            mcpPagePanel.add(Box.createVerticalStrut(8));
        }
        if (mcpWorking.isEmpty()) {
            JLabel hint = new JLabel("还没有配置 MCP 服务器——点「添加服务」开始。");
            hint.setFont(Ui.FONT_PLAIN);
            hint.setForeground(Ui.TEXT_SECONDARY);
            JPanel hintCard = Ui.card(Ui.CARD_BG);
            hintCard.setLayout(new FlowLayout(FlowLayout.LEFT, 14, 10));
            hintCard.add(hint);
            mcpPagePanel.add(hintCard);
            mcpPagePanel.add(Box.createVerticalStrut(8));
        }
        mcpPagePanel.revalidate();
        mcpPagePanel.repaint();
    }

    /** 一张 MCP 卡：头部行（展开/收起 + 服务名 + 摘要 + 运行状态 + 删除）；展开态下部挂编辑表单 */
    private JPanel buildMcpCard(McpServerDraft server) {
        JPanel card = Ui.card(Ui.CARD_BG);
        card.setLayout(new GridBagLayout());
        boolean expanded = mcpExpanded.contains(server);

        JButton toggle = Ui.button(expanded ? "收起" : "展开");
        toggle.setPreferredSize(new Dimension(58, 26));
        // 钉死最小尺寸：长命令/长 URL 的卡会触发 GridBag"整卡切最小尺寸"暗分支（踩坑 #34），
        // 按钮被压成文本小钮；min=pref 后压缩由可折行的摘要列吸收
        toggle.setMinimumSize(new Dimension(58, 26));
        toggle.addActionListener(e -> {
            if (expanded) {
                flushMcpForm(server);
                mcpExpanded.remove(server);
                mcpForms.remove(server);
            } else {
                flushAllMcpForms();
                mcpExpanded.add(server);
            }
            rebuildMcpPage();
        });

        JLabel nameLabel = new JLabel(server.getName().isBlank() ? "（未命名）" : server.getName());
        nameLabel.setFont(new Font("微软雅黑", Font.BOLD, 13));
        nameLabel.setForeground(Ui.TEXT);

        JLabel summary = new JLabel(mcpSummary(server));
        summary.setFont(Ui.FONT_PLAIN);
        summary.setForeground(Ui.TEXT_SECONDARY);
        summary.setToolTipText(mcpSummary(server));

        JLabel status = mcpStatusLabel(server);
        status.setFont(Ui.FONT_PLAIN);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 14, 8, 6);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.gridx = 0;
        gbc.gridy = 0;
        card.add(toggle, gbc);
        gbc.gridx = 1;
        gbc.insets = new Insets(8, 0, 8, 6);
        card.add(nameLabel, gbc);
        gbc.gridx = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(summary, gbc);
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.gridx = 3;
        gbc.insets = new Insets(8, 6, 8, 6);
        card.add(status, gbc);
        gbc.gridx = 4;
        gbc.insets = new Insets(8, 6, 8, 14);
        JButton deleteButton = Ui.button("删除");
        deleteButton.addActionListener(e -> deleteMcpServer(server));
        card.add(deleteButton, gbc);

        if (expanded) {
            gbc.gridx = 0;
            gbc.gridy = 1;
            gbc.gridwidth = 5;
            gbc.weightx = 1;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            card.add(buildMcpForm(server), gbc);
        }
        return card;
    }

    /** 卡头摘要：停用标记 + 传输方式与地址/命令（长内容靠 tooltip 兜底） */
    private String mcpSummary(McpServerDraft server) {
        String body = McpServerDraft.TRANSPORT_STDIO.equals(server.getTransport())
                ? "stdio · " + (server.getCommand().isBlank() ? "（未填命令）" : server.getCommand())
                : "http · " + (server.getUrl().isBlank() ? "（未填地址）" : server.getUrl());
        return (server.isEnabled() ? "" : "（停用）") + body;
    }

    /** 卡头运行状态：McpCatalog 快照按名字对上就显示（已连接·N 工具 / 错误摘要），对不上"未运行" */
    private JLabel mcpStatusLabel(McpServerDraft server) {
        String text = "未运行";
        for (McpCatalog.ServerRuntime runtime : McpCatalog.runtime()) {
            if (runtime.name().equals(server.getName())) {
                switch (runtime.state()) {
                    case "connected" -> text = "已连接 · " + runtime.tools().size() + " 工具";
                    case "connecting" -> text = "连接中…";
                    case "error" -> text = "报错" + (runtime.detail() == null || runtime.detail().isBlank()
                            ? "" : "：" + runtime.detail());
                    default -> text = "已停止";
                }
                break;
            }
        }
        JLabel label = new JLabel(text);
        label.setForeground(Ui.TEXT_SECONDARY);
        label.setToolTipText("运行状态由后端 MCP Client 回报；后端未接入时恒为「未运行」");
        return label;
    }

    /** MCP 卡的表单控件集（flushMcpForm 按它回读进工作副本条目） */
    private record McpForm(JTextField nameField, JCheckBox enabledBox, JComboBox<String> transportCombo,
                           JComboBox<String> protocolCombo,
                           JTextField commandField, JTextField argsField, JTextField envField,
                           JTextField urlField, JTextField headersField) {
    }

    /**
     * 编辑表单（每张卡各建一套，展开时挂进卡内）。首行是运行态说明（只读），随后
     * 名称/启用/传输方式，再按传输方式挂 stdio 或 http 的字段；换传输方式即重建整页
     * （字段集不同，重建是唯一可靠的行增删方式——GridBag 动态抽行麻烦且易踩布局暗分支）。
     */
    private JPanel buildMcpForm(McpServerDraft server) {
        JTextField nameField = new JTextField(server.getName());
        Ui.styleInput(nameField);
        JCheckBox enabledBox = new JCheckBox("启用（保存后后端对此 server 建连）");
        enabledBox.setSelected(server.isEnabled());
        Ui.styleCheckBox(enabledBox);
        JComboBox<String> transportCombo = new JComboBox<>(McpServerDraft.TRANSPORTS.toArray(new String[0]));
        Ui.styleComboBox(transportCombo);
        transportCombo.setSelectedItem(server.getTransport());
        transportCombo.setPreferredSize(new Dimension(150, 30));
        JComboBox<String> protocolCombo = new JComboBox<>(McpServerDraft.PROTOCOLS.toArray(new String[0]));
        Ui.styleComboBox(protocolCombo);
        protocolCombo.setSelectedItem(server.getProtocol());
        protocolCombo.setPreferredSize(new Dimension(150, 30));

        JTextField commandField = new JTextField(server.getCommand());
        Ui.styleInput(commandField);
        JTextField argsField = new JTextField(String.join(", ", server.getArgs()));
        Ui.styleInput(argsField);
        JTextField envField = new JTextField(joinPairs(server.getEnv()));
        Ui.styleInput(envField);
        JTextField urlField = new JTextField(server.getUrl());
        Ui.styleInput(urlField);
        JTextField headersField = new JTextField(joinPairs(server.getHeaders()));
        Ui.styleInput(headersField);

        JPanel form = Ui.card(Ui.CARD_BG);
        form.setLayout(new GridBagLayout());
        int row = 0;
        // 运行态说明：McpCatalog 快照（后端 MCP Client 注册数据源后显示"已连接·N 工具/报错"）
        row = addHintedRow(form, row, "运行状态", mcpStatusLabel(server),
                "后端按名单建连后回报；未接入时恒为「未运行」。工具发现后进「工具」页勾选名单，不在本页列出。");
        row = addRow(form, row, "名称", nameField);
        row = addRow(form, row, "启用", enabledBox);
        row = addHintedRow(form, row, "传输方式", transportCombo,
                "stdio=本机子进程（IDE 之外的常规 MCP server，如 npx 拉起）；"
                        + "http=远程 Streamable HTTP 端点（IDEA 内置 server 用这个）。切换后本页字段跟着换");
        row = addHintedRow(form, row, "协议代", protocolCombo,
                "legacy=旧协议必须 initialize 握手（现主流，IDEA 内置 server 是这类），默认不用改；"
                        + "modern=2026-07-28 新协议无握手。连不上且报「Server not initialized」类错误时换一档排查");
        if (McpServerDraft.TRANSPORT_STDIO.equals(transportCombo.getSelectedItem())) {
            row = addHintedRow(form, row, "命令", commandField,
                    "可执行文件，如 npx 或 C:\\Program Files\\JetBrains\\IntelliJ IDEA\\bin\\idea64.exe");
            row = addHintedRow(form, row, "参数", argsField,
                    "逗号分隔，如 stdioMcpServer, -y, @modelcontextprotocol/server-filesystem");
            row = addHintedRow(form, row, "环境变量", envField,
                    "KEY=VALUE 逗号分隔，如 IJ_MCP_SERVER_PORT=64342, IJ_MCP_SERVER_PROJECT_PATH=D:/proj");
        } else {
            row = addHintedRow(form, row, "地址", urlField,
                    "Streamable HTTP 端点，如 http://127.0.0.1:64342/stream（IDEA 设置 | 工具 | MCP Server 可复制）");
            row = addHintedRow(form, row, "请求头", headersField,
                    "KEY=VALUE 逗号分隔；IDEA 多项目同开时用 IJ_MCP_SERVER_PROJECT_PATH=<项目路径> 路由，单项目可省");
        }

        // 换传输方式：先把整张表单回读进条目（含新的传输方式值），再重建整页换字段集
        transportCombo.addItemListener(e -> {
            if (e.getStateChange() == ItemEvent.SELECTED) {
                flushMcpForm(server);
                rebuildMcpPage();
            }
        });

        mcpForms.put(server, new McpForm(nameField, enabledBox, transportCombo, protocolCombo,
                commandField, argsField, envField, urlField, headersField));
        return form;
    }

    /** 表单回读进工作副本条目（收起/换传输/保存前调用；条目不在表单注册表=未展开，跳过） */
    private void flushMcpForm(McpServerDraft server) {
        McpForm form = mcpForms.get(server);
        if (form == null) {
            return;
        }
        server.setName(form.nameField().getText());
        server.setEnabled(form.enabledBox().isSelected());
        Object transport = form.transportCombo().getSelectedItem();
        if (transport instanceof String s && McpServerDraft.TRANSPORTS.contains(s)) {
            server.setTransport(s);
        }
        Object protocol = form.protocolCombo().getSelectedItem();
        if (protocol instanceof String s && McpServerDraft.PROTOCOLS.contains(s)) {
            server.setProtocol(s);
        }
        server.setCommand(form.commandField().getText());
        server.setArgs(splitList(form.argsField().getText()));
        server.setEnv(splitPairs(form.envField().getText()));
        server.setUrl(form.urlField().getText());
        server.setHeaders(splitPairs(form.headersField().getText()));
    }

    /** 全部展开卡的表单回读（加卡/保存前调用，保证工作副本是最新的） */
    private void flushAllMcpForms() {
        for (McpServerDraft server : mcpExpanded) {
            flushMcpForm(server);
        }
    }

    /** 新建一条 MCP 服务器（名字自动避让成唯一值），展开进入编辑 */
    private void addMcpServer() {
        flushAllMcpForms();
        McpServerDraft server = new McpServerDraft();
        server.setName(uniqueMcpName("新服务"));
        mcpWorking.add(server);
        mcpExpanded.add(server);
        rebuildMcpPage();
    }

    /** 删除一条（工作副本层面，取消对话框即整体还原） */
    private void deleteMcpServer(McpServerDraft server) {
        mcpWorking.remove(server);
        mcpForms.remove(server);
        mcpExpanded.remove(server);
        rebuildMcpPage();
    }

    /** 名字避让：base 被占用就追加 -2/-3/…，保证名单内唯一 */
    private String uniqueMcpName(String base) {
        String candidate = base;
        int suffix = 2;
        boolean exists = true;
        while (exists) {
            exists = false;
            for (McpServerDraft server : mcpWorking) {
                if (server.getName().equals(candidate)) {
                    exists = true;
                    break;
                }
            }
            if (exists) {
                candidate = base + "-" + suffix++;
            }
        }
        return candidate;
    }

    /** 逗号分隔文本 → 列表（去空白、丢空项；空文本=空列表） */
    private static List<String> splitList(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String item : raw.split(",")) {
            if (!item.isBlank()) {
                result.add(item.strip());
            }
        }
        return result;
    }

    /** "KEY=VALUE" 逗号分隔文本 → 有序表（缺 = 的残项丢弃；键空白丢弃） */
    private static Map<String, String> splitPairs(String raw) {
        Map<String, String> result = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String item : raw.split(",")) {
            int eq = item.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = item.substring(0, eq).strip();
            String value = item.substring(eq + 1).strip();
            if (!key.isEmpty()) {
                result.put(key, value);
            }
        }
        return result;
    }

    /** 有序表 → "KEY=VALUE" 逗号分隔文本（表单回显用） */
    private static String joinPairs(Map<String, String> pairs) {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : pairs.entrySet()) {
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return result.toString();
    }

    /**
     * 交互区数据源：工具页与上下文页共用（persistent 泛化——持久化与交互按插件 name() 走
     * 同一套配置键值，后端 PluginBase.getPersistentInput 消费，不区分插件类型）。
     * interactive=uiInteractive 写桥（工具走 ToolCatalog、上下文处理器走 ContextCatalog）。
     */
    private record InteractiveTarget(String name, String tips, String savedInput,
                                     BiFunction<String, String, String> interactive) {
    }

    /**
     * 支持交互的工具在勾选行下挂两行：「展开交互」开关钮（跨第 2 列，展开态换「收起交互」）+
     * 默认隐藏的交互区（跨整卡两列——踩坑 #17 的教训，提示文字别塞进单列受硬裁）。
     */
    private int addInteractiveRows(JPanel card, int row, InteractiveTarget target) {
        // Ui.button 是自绘工厂（无 selected 视觉），展开态换文字；不用 ▸▾ 箭头——
        // 微软雅黑缺字形渲染成方框（踩坑 #5），设置面板内「展开/收起」纯文字是既有惯例
        JButton toggle = Ui.button("展开交互");
        toggle.setToolTipText("展开 " + target.name() + " 的交互区（uiTips 描述的功能，输入交给插件自行解释）");
        toggle.setPreferredSize(new Dimension(96, 24));
        toggle.setMinimumSize(toggle.getPreferredSize());
        JPanel section = buildInteractiveSection(target);
        section.setVisible(false);
        toggle.addActionListener(e -> {
            boolean open = !Boolean.TRUE.equals(toggle.getClientProperty("open"));
            toggle.putClientProperty("open", open);
            toggle.setText(open ? "收起交互" : "展开交互");
            section.setVisible(open);
            card.revalidate();
            card.repaint();
        });
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 14, 6, 14);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        card.add(toggle, gbc);
        gbc.insets = new Insets(0, 14, 8, 14);
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.gridx = 0;
        gbc.gridy = row + 1;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(section, gbc);
        return row + 2;
    }

    /**
     * 交互区：uiTips 提示（HTML 固定宽折行，踩坑 #17）+ 输入框（预填落盘的持久化输入）+
     * 执行钮 + 结果提示。输入允许空串——各插件自己定语义（如 bash 的空输入=触发重选）。
     */
    private JPanel buildInteractiveSection(InteractiveTarget target) {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setOpaque(false);
        section.setBorder(BorderFactory.createEmptyBorder(0, 24, 0, 6));

        JLabel tips = new JLabel("<html><div style='width:430px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>"
                + escapeHtml(target.tips()).replace("\n", "<br/>")
                + "</span></div></html>");
        tips.setFont(Ui.FONT_PLAIN);
        tips.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        section.add(tips);
        section.add(Box.createVerticalStrut(5));

        JTextField inputField = new JTextField();
        Ui.styleInput(inputField);
        inputField.setFont(new Font("Monospaced", Font.PLAIN, 13));
        inputField.setText(target.savedInput() == null ? "" : target.savedInput());
        JButton execButton = Ui.button("执行");
        execButton.setToolTipText("把输入交给插件的交互入口（可能拉起进程，最坏 10 秒）；插件处理后输入会被保存");
        execButton.setPreferredSize(new Dimension(58, 26));
        execButton.setMinimumSize(execButton.getPreferredSize());
        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setOpaque(false);
        inputRow.add(inputField, BorderLayout.CENTER);
        inputRow.add(execButton, BorderLayout.EAST);
        inputRow.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        section.add(inputRow);
        section.add(Box.createVerticalStrut(4));

        JLabel result = new JLabel();
        result.setFont(Ui.FONT_PLAIN);
        result.setVisible(false);
        result.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
        section.add(result);

        execButton.addActionListener(e -> runInteractive(target, inputField, execButton, result));
        return section;
    }

    /**
     * 后台执行插件交互（uiInteractive 可能拉起进程探测，最坏 10 秒，不占 EDT）：期间执行钮
     * 和输入框置灰、结果标签先给"执行中…"；反馈回来按是否被插件实际处理分色显示。插件实际
     * 处理了输入（非接口默认哨兵 "not implemented"、调用未失败）才由前端落盘
     * （setPersistentPluginInput + save——持久化是前端的事这个契约的落地处，键=插件 name()，
     * 后端 PluginBase.getPersistentInput 同名消费）。
     */
    private void runInteractive(InteractiveTarget target, JTextField inputField, JButton execButton, JLabel result) {
        String input = inputField.getText();
        execButton.setEnabled(false);
        inputField.setEnabled(false);
        result.setVisible(true);
        result.setText("<html><div style='width:430px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>执行中…（可能拉起进程，最坏 10 秒）</span></div></html>");
        CompletableFuture.runAsync(() -> {
            String feedback = target.interactive().apply(target.name(), input);
            boolean processed = feedback != null && !"not implemented".equals(feedback);
            if (processed) { // 没实现的输入不占配置槽；存了插件侧也会在自己的解释器里忽略，但保持干净
                if (app != null) {
                    app.setPluginInput(target.name(), input);
                }
            }
            javax.swing.SwingUtilities.invokeLater(() -> {
                execButton.setEnabled(true);
                inputField.setEnabled(true);
                String text;
                String color;
                if (feedback == null) {
                    text = "执行失败：工具不可用（后端工具类加载失败），输入未保存";
                    color = Ui.hex(Ui.DANGER);
                } else if (!processed) {
                    text = escapeHtml(feedback) + "（输入未保存）";
                    color = Ui.hex(Ui.DANGER);
                } else {
                    text = escapeHtml(feedback) + "（输入已保存）";
                    color = Ui.hex(Ui.TEXT_SECONDARY);
                }
                result.setText("<html><div style='width:430px'><span style='color:" + color + "'>"
                        + text + "</span></div></html>");
            });
        });
    }

    /** 勾选框：文字是说明文字（次要色），勾选态=工具名单（未配置=全启用） */
    private JCheckBox enabledToolCheckBox(ToolCatalog.ToolInfo info) {
        String description = escapeHtml(info.description().replace("\n", " "));
        JCheckBox box = new JCheckBox("<html><div style='width:330px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>" + description + "</span></div></html>");
        box.setSelected(isToolEnabled(info.name()));
        box.putClientProperty("toolName", info.name());
        box.setToolTipText(info.name() + "：声明给模型可选的工具");
        Ui.styleCheckBox(box);
        toolCheckBoxes.add(box);
        return box;
    }

    /** 拼进 HTML 前转义说明文字（工具描述里会有 < > & 和引号） */
    private static String escapeHtml(String raw) {
        return raw.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * 上下文页处理器行的行内文字（可修改单选钮与只读名行共用）：名字等宽粗体 + 描述次要色，
     * 同一行内 HTML 固定 330px 折行（踩坑 #17 宽度契约；描述里的换行折叠成空格）。
     */
    private static String handlerLabelText(String name, String description) {
        String desc = escapeHtml(description.replace("\n", " ").strip());
        return "<html><div style='width:330px'><span style='font-family:monospace;font-weight:bold;color:"
                + Ui.hex(Ui.TEXT) + "'>" + escapeHtml(name) + "</span>&nbsp;&nbsp;<span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>" + desc + "</span></div></html>";
    }

    /** 单页套滚动容器（原 groupsScroll 同款）：装不下出竖向滚动条、行永不挤压重排；
     *  滚动面板和视口一起设底色，透明轨道不露默认灰（踩坑 #19） */
    private JScrollPane wrapPage(JPanel page) {
        JScrollPane scroll = new JScrollPane(new TrackablePage(page));
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBackground(Ui.BG);
        scroll.getViewport().setBackground(Ui.BG);
        Ui.styleScrollPane(scroll);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    /**
     * 页面外层：宽度始终跟随视口（横向永不裁）。跟随后多余宽度由卡片里的
     * GridBag 压缩到加权列上：自动换行的文本区按视口宽重排，下拉/输入框填充
     * 可用宽，内容不会画到视口外。
     * 高度不跟随：页面超高照常出竖向滚动条（横向滚动条策略 NEVER 也不可见）。
     */
    private static final class TrackablePage extends JPanel implements Scrollable {
        private final JComponent content;

        TrackablePage(JComponent content) {
            super(new BorderLayout());
            this.content = content;
            add(content, BorderLayout.CENTER);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle rect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle rect, int orientation, int direction) {
            return rect.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false; // 高度不跟随：超高出竖向滚动条
        }
    }

    /** 切换标签页：CardLayout 换页 + 两枚胶囊重画（选中态在 paint 里现场比对 currentTab） */
    private void switchTab(String tabId) {
        if (currentTab.equals(tabId)) {
            return;
        }
        currentTab = tabId;
        pageLayout.show(pagesPanel, tabId);
        tabsPanel.repaint();
    }

    /**
     * 顶部标签页按钮：选中主题色实心胶囊+白字（悬停加深），未选中透底+次要字+悬停浅底。
     * paint 现场读 Ui 镜像配色（本对话框每次打开新建，不涉及换主题重建的路径）
     */
    private final class TabButton extends JButton {
        private final String tabId;
        private boolean hover;

        TabButton(String text, String tabId) {
            super(text);
            this.tabId = tabId;
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder());
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setFont(new Font("微软雅黑", Font.BOLD, 12));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
            addActionListener(e -> switchTab(tabId));
            // 胶囊宽度随字长：文字宽 + 左右 24 内衬（不写死，两个页名字长度不等）
            setPreferredSize(new Dimension(getFontMetrics(getFont()).stringWidth(text) + 24, 28));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean selected = tabId.equals(currentTab);
            if (selected) {
                g2.setColor(hover ? Ui.ACCENT_PRESSED : Ui.ACCENT);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            } else if (hover) {
                g2.setColor(Ui.BUTTON_HOVER_BG);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
            }
            g2.dispose();
            setForeground(selected ? Color.WHITE : Ui.TEXT_SECONDARY);
            super.paintComponent(g);
        }
    }

    public boolean isSaved() {
        return saved;
    }

    /** 回归取值口（Shot）：行删除按钮当前可用态——打开面板即应等于"目录条数 > 1" */
    public boolean isModelRowDeleteEnabled(int index) {
        if (index < 0 || index >= rowDeleteButtons.size()) {
            return false;
        }
        return rowDeleteButtons.get(index).isEnabled();
    }

    /** 默认模型下拉（输入区默认项，原 combo 语义不变）。选项由模型目录条目名填充 */
    private JComponent defaultModelRow() {
        Ui.styleComboBox(modelCombo);
        modelCombo.setPreferredSize(new Dimension(160, 30));
        modelCombo.setToolTipText("输入区默认模型（模型目录里的一个）");
        return modelCombo;
    }

    /** 模型目录块：竖排条目 + 末尾"添加"行；结构变化（增删/展开切换）走整体重建 */
    private JPanel catalogBlock() {
        catalogPanel = new JPanel();
        catalogPanel.setLayout(new BoxLayout(catalogPanel, BoxLayout.Y_AXIS));
        catalogPanel.setOpaque(false);
        modelAddButton.setPreferredSize(new Dimension(72, 28));
        modelAddButton.setToolTipText("添加模型（入列即展开参数区）");
        modelAddButton.addActionListener(e -> addModel());
        rebuildCatalogPanel();
        return catalogPanel;
    }

    /** 目录整体重建：条目按工作副本顺序生成；行删除钮">1 可删"只在这里算（踩坑 #25 同款：
     *  状态只留一个写者，删除钮可用态没有第二处修改点） */
    private void rebuildCatalogPanel() {
        if (catalogPanel == null) {
            // 构造期顺序：loadSelectedProfile 先于目录 UI 建（catalogBlock）——此时数据副本
            // 已就位，目录 UI 由 catalogBlock 建块时再重建一次；直接 return 避免 NPE
            return;
        }
        rowDeleteButtons.clear();
        catalogPanel.removeAll();
        for (ModelDraft meta : modelCatalog) {
            catalogPanel.add(buildModelEntryPanel(meta));
        }
        JPanel addRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        addRow.setOpaque(false);
        addRow.add(modelAddButton);
        catalogPanel.add(addRow);
        catalogPanel.revalidate();
        catalogPanel.repaint();
    }

    /** 单条模型条目：收起=名字 + 展开/删除；展开=参数区（上下文/最大输出/推理等级/输入能力） */
    private JPanel buildModelEntryPanel(ModelDraft meta) {
        boolean expanded = Boolean.TRUE.equals(expandedStates.get(meta));

        // 名字编辑：失焦提交（空名/重名回滚），提交后默认模型下拉跟随刷新
        JTextField nameField = new JTextField(meta.getName());
        Ui.styleInput(nameField);
        nameField.setPreferredSize(new Dimension(140, 28));
        nameField.setToolTipText("模型名（发给后端的 model 参数）");
        nameField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                String value = nameField.getText().strip();
                if (value.isEmpty() || value.equals(meta.getName()) || modelNameExists(value)) {
                    nameField.setText(meta.getName()); // 空名/重名回滚（重名会让默认下拉出现两个同名项）
                    return;
                }
                boolean wasDefault = oldNameMatchesDefault(meta.getName());
                meta.setName(value);
                refreshDefaultModelCombo(wasDefault ? value : (String) modelCombo.getSelectedItem());
            }
        });

        JButton expandButton = Ui.button(expanded ? "收起" : "展开");
        expandButton.setPreferredSize(new Dimension(56, 24));
        expandButton.setToolTipText(expanded ? "收起参数区" : "展开参数区");
        expandButton.addActionListener(e -> {
            expandedStates.put(meta, !expanded);
            rebuildCatalogPanel();
        });

        JButton deleteButton = Ui.button("删除");
        deleteButton.setPreferredSize(new Dimension(56, 24));
        deleteButton.setToolTipText("删除该模型");
        deleteButton.setEnabled(modelCatalog.size() > 1);
        rowDeleteButtons.add(deleteButton);
        deleteButton.addActionListener(e -> deleteModelEntry(meta));

        JPanel panel = Ui.panel(10, Ui.INPUT_BG, null);
        panel.setLayout(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 4, 2, 4);
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(nameField, gbc);
        JPanel headerButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        headerButtons.setOpaque(false);
        headerButtons.add(expandButton);
        headerButtons.add(deleteButton);
        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.EAST;
        panel.add(headerButtons, gbc);

        if (expanded) {
            // 参数区：上下文窗口（纯数字，键入期就拦非数字）、最大输出（自由文本，失焦落条目）、
            // 默认推理等级（下拉即改）、输入能力（勾选即改）；元数据即工作副本，保存时整体写回方案
            JTextField ctxField = new JTextField(meta.getCtxWindow());
            Ui.styleInput(ctxField);
            ctxField.setToolTipText("上下文窗口，纯数字 token 数（如 128000）；留空=未设置。");
            // 只放行数字：消费方按整数读上下文窗口
            // 键入期拦掉比失焦报错省一轮来回；粘贴整段含非数字时整体不进
            if (ctxField.getDocument() instanceof AbstractDocument doc) {
                doc.setDocumentFilter(new DocumentFilter() {
                    // ASCII 数字才算（Character.isDigit 会放行全角数字，与 setter 的 \d 校验口径不一致）
                    private boolean digits(String text) {
                        return text != null && !text.isEmpty() && text.chars().allMatch(c -> c >= '0' && c <= '9');
                    }

                    @Override
                    public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr)
                            throws BadLocationException {
                        if (digits(string)) {
                            super.insertString(fb, offset, string, attr);
                        }
                    }

                    @Override
                    public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                            throws BadLocationException {
                        if (digits(text)) {
                            super.replace(fb, offset, length, text, attrs);
                        }
                    }
                });
            }
            ctxField.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent event) {
                    // setter 只收纯数字/空白：拒收的（旧落盘自由文本等）回滚显示，原值不洗
                    meta.setCtxWindow(ctxField.getText());
                    ctxField.setText(meta.getCtxWindow());
                }
            });
            JTextField maxOutField = new JTextField(meta.getMaxOutput());
            Ui.styleInput(maxOutField);
            maxOutField.setToolTipText("最大输出 token 数，如 32K；留空=未设置（存档，消费方接入后生效）");
            maxOutField.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent event) {
                    meta.setMaxOutput(maxOutField.getText().strip());
                }
            });
            JComboBox<String> reasoningCombo = new JComboBox<>(
                    new String[]{"跟随对话", "关闭", "低", "中", "高", "超高"});
            reasoningCombo.setSelectedIndex(reasoningIndexOf(meta.getReasoning()));
            // 主题化下拉（漏了就是 Metal 原生样式：灰边+默认箭头钮，深色下一块刺眼白）
            Ui.styleComboBox(reasoningCombo);
            reasoningCombo.setPreferredSize(new Dimension(96, 28));
            reasoningCombo.setToolTipText("选中该模型时输入区思考强度自动带出");
            reasoningCombo.addActionListener(e -> meta.setReasoning(
                    reasoningCombo.getSelectedIndex() == 0 ? "" : REASONING_NAMES[reasoningCombo.getSelectedIndex() - 1]));
            JCheckBox textBox = new JCheckBox("文本", meta.isText());
            Ui.styleCheckBox(textBox);
            textBox.addActionListener(e -> meta.setText(textBox.isSelected()));
            JCheckBox imageBox = new JCheckBox("图片", meta.isImage());
            Ui.styleCheckBox(imageBox);
            imageBox.addActionListener(e -> meta.setImage(imageBox.isSelected()));

            // 参数区独占一行（gridwidth 跨列），内部纵向叠三行各自独立 GridBag：
            // 同一个 GridBag 里排语义不同的三行时列宽取各行 max、权重跨行耦合
            //（"最大输出"输入框被勾选行撑爆只剩 1 字），各行独立预算才互不挤
            JPanel params = new JPanel();
            params.setOpaque(false);
            params.setLayout(new BoxLayout(params, BoxLayout.Y_AXIS));

            JPanel windowRow = new JPanel(new GridBagLayout());
            windowRow.setOpaque(false);
            GridBagConstraints pgbc = new GridBagConstraints();
            pgbc.insets = new Insets(3, 0, 0, 8);
            pgbc.anchor = GridBagConstraints.WEST;
            pgbc.gridx = 0;
            pgbc.gridy = 0;
            pgbc.weightx = 0;
            pgbc.fill = GridBagConstraints.NONE;
            windowRow.add(catalogLabel("上下文"), pgbc);
            pgbc.gridx = 1;
            pgbc.weightx = 1;
            pgbc.fill = GridBagConstraints.HORIZONTAL;
            windowRow.add(ctxField, pgbc);
            pgbc.gridx = 2;
            pgbc.weightx = 0;
            pgbc.fill = GridBagConstraints.NONE;
            windowRow.add(catalogLabel("最大输出"), pgbc);
            pgbc.gridx = 3;
            pgbc.weightx = 1;
            pgbc.fill = GridBagConstraints.HORIZONTAL;
            windowRow.add(maxOutField, pgbc);
            params.add(windowRow);

            JPanel reasoningRow = new JPanel(new GridBagLayout());
            reasoningRow.setOpaque(false);
            pgbc.gridx = 0;
            pgbc.weightx = 0;
            pgbc.fill = GridBagConstraints.NONE;
            reasoningRow.add(catalogLabel("推理等级"), pgbc);
            pgbc.gridx = 1;
            pgbc.insets = new Insets(3, 0, 0, 0);
            reasoningRow.add(reasoningCombo, pgbc);
            // 尾部吸重列：多余宽全给 glue，行内容靠左（否则 GridBag 把余宽平摊，三行起始 x 漂移）
            pgbc.gridx = 2;
            pgbc.weightx = 1;
            reasoningRow.add(Box.createHorizontalGlue(), pgbc);
            params.add(reasoningRow);

            JPanel capabilityRow = new JPanel(new GridBagLayout());
            capabilityRow.setOpaque(false);
            pgbc.anchor = GridBagConstraints.WEST;
            pgbc.gridx = 0;
            pgbc.weightx = 0;
            pgbc.fill = GridBagConstraints.NONE;
            // 输入能力独占一行：勾选框行（文本+图片≈188px）在窄预算下 FlowLayout 子项
            // 永不收缩会顶出右缘被裁（图片勾选框"断言在但看不见"，踩坑 #23）
            capabilityRow.add(catalogLabel("输入能力"), pgbc);
            pgbc.gridx = 1;
            capabilityRow.add(textBox, pgbc);
            pgbc.gridx = 2;
            capabilityRow.add(imageBox, pgbc);
            pgbc.gridx = 3;
            pgbc.weightx = 1;
            capabilityRow.add(Box.createHorizontalGlue(), pgbc);
            params.add(capabilityRow);

            gbc.gridx = 0;
            gbc.gridy = 1;
            gbc.gridwidth = GridBagConstraints.REMAINDER;
            gbc.weightx = 1;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            panel.add(params, gbc);
        }
        return panel;
    }

    /** 目录参数区的窄标签（fieldLabel 84px 固定宽对 4 字标签太肥，参数区两列放不下） */
    private JLabel catalogLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Ui.FONT_PLAIN);
        label.setForeground(Ui.TEXT);
        label.setPreferredSize(new Dimension(56, 20));
        return label;
    }

    /** 推理等级枚举名 → 下拉序号（"跟随对话"=0）；没设/非法 → 0 */
    private int reasoningIndexOf(String reasoning) {
        for (int i = 0; i < REASONING_NAMES.length; i++) {
            if (REASONING_NAMES[i].equals(reasoning)) {
                return i + 1;
            }
        }
        return 0;
    }

    /** ReasoningEffortEnum 枚举名与设置面板下拉一一对应（0 序号="跟随对话"=不下发推理等级） */
    private static final String[] REASONING_NAMES = {"NO", "LOW", "MEDIUM", "HIGH", "ULTRA"};

    /** 旧名是否就是默认模型（重命名提交后默认下拉跟着换名） */
    private boolean oldNameMatchesDefault(String oldName) {
        return oldName.equals(modelCombo.getSelectedItem());
    }

    /** 条目名重名检查（strip 比较；空串交给空名回滚分支） */
    private boolean modelNameExists(String name) {
        String target = name.strip();
        for (ModelDraft meta : modelCatalog) {
            if (meta.getName() != null && meta.getName().strip().equals(target)) {
                return true;
            }
        }
        return false;
    }

    /** 默认模型下拉重建（唯一写者）。preferred=期望选中名；不在目录里落到第一个 */
    private void refreshDefaultModelCombo(String preferred) {
        modelCombo.removeAllItems();
        for (ModelDraft meta : modelCatalog) {
            String name = meta.getName();
            if (name != null && !name.isBlank()) {
                modelCombo.addItem(name);
            }
        }
        String target = preferred != null && modelNameExists(preferred)
                ? preferred
                : modelCatalog.isEmpty() ? null : modelCatalog.get(0).getName();
        modelCombo.setSelectedItem(target);
        if (modelCombo.getSelectedItem() == null && modelCombo.getItemCount() > 0) {
            modelCombo.setSelectedIndex(0);
        }
    }

    private void addModel() {
        String name = promptText("添加模型", "模型名（服务端标识）", "",
                value -> {
                    if (value.isEmpty()) {
                        return "模型名不能为空";
                    }
                    return modelNameExists(value) ? "该模型已存在" : null;
                });
        if (name == null) {
            return;
        }
        ModelDraft meta = new ModelDraft(name);
        modelCatalog.add(meta);
        expandedStates.put(meta, true); // 新条目直接展开参数区（看得见"加上了"，选中项不变）
        refreshDefaultModelCombo((String) modelCombo.getSelectedItem());
        rebuildCatalogPanel();
    }

    private void deleteModelEntry(ModelDraft meta) {
        if (modelCatalog.size() <= 1) {
            return; // 行删除钮置灰是常态，这里是双保险
        }
        modelCatalog.remove(meta);
        expandedStates.remove(meta);
        refreshDefaultModelCombo((String) modelCombo.getSelectedItem());
        rebuildCatalogPanel();
    }

    /**
     * 主题化输入对话框（替代 JOptionPane 的 Metal 系统样式）：校验函数返回错误文案内联
     * 红字显示、不关窗，通过才收值；回车=确定，取消/关闭返回 null。
     */
    /** 主题化输入对话框（实现在 Ui.promptDialog，与侧栏重命名共用同一份） */
    private String promptText(String title, String message, String initial, Function<String, String> validator) {
        return Ui.promptDialog(this, title, message, initial, validator);
    }

    /** 主题化确认对话框：确定返回 true（实现在 Ui.confirmDialog，侧栏删除确认共用同一份） */
    private boolean confirmBox(String title, String message) {
        return Ui.confirmDialog(this, title, message, "确定", false);
    }

    /** 把选中方案的参数刷进各输入控件 */
    private void loadSelectedProfile() {
        ProfileDraft profile = working.get(selectedName);
        if (profile == null) {
            return;
        }
        backendUrlField.setText(profile.getBackendUrl());
        keyField.setText(profile.getKey());
        apiTypeCombo.setSelectedItem(profile.getApiType());
        modelCatalog = profile.getModels(); // 工作副本：条目直接编辑元数据，保存时整体写回
        expandedStates.clear(); // 换方案目录从收起态开始
        rebuildCatalogPanel();  // 目录重建（行删除钮可用态只在这里算）
        refreshDefaultModelCombo(profile.getModel());
        temperatureSpinner.setValue(profile.getTemperature());
        maxTokensSpinner.setValue(profile.getMaxTokens());
        systemPromptArea.setText(profile.getSystemPrompt());
    }

    /**
     * 表单值 flush 回当前展开的方案（工作副本）：展开切换前、新建复制前、保存前都调——
     * 共享表单一套控件，切走时把用户改动先落进对应方案的编辑副本，否则换方案的 setText 会洗掉它们。
     */
    private void flushFormIntoSelected() {
        ProfileDraft profile = working.get(selectedName);
        if (profile == null) {
            return; // 全部收起时无处可落（表单值保持原样，展开回来还在）
        }
        profile.setBackendUrl(backendUrlField.getText().strip());
        profile.setKey(keyField.getText().strip());
        profile.setApiType((String) apiTypeCombo.getSelectedItem());
        // 模型目录从条目工作副本收集（名字空白行忽略——重命名中间态兜底）；默认项不在目录里
        // 落到第一个（core 统一兜底），上下文/最大输出/推理等级/输入能力随元数据一起落盘
        List<ModelDraft> metas = new ArrayList<>();
        for (ModelDraft meta : modelCatalog) {
            if (meta.getName() != null && !meta.getName().isBlank()) {
                metas.add(meta.copy());
            }
        }
        profile.setModels(metas);
        String selected = (String) modelCombo.getSelectedItem();
        profile.setModel(selected != null && !selected.isBlank() && profile.containsModel(selected.strip())
                ? selected.strip() : profile.getModel());
        profile.setTemperature(((Number) temperatureSpinner.getValue()).doubleValue());
        profile.setMaxTokens(((Number) maxTokensSpinner.getValue()).intValue());
        profile.setSystemPrompt(systemPromptArea.getText());
    }

    /** 新建方案：复制当前展开方案（全部收起时复制第一个）的参数作为起点 */
    private void addProfile() {
        String name = promptText("新建方案", "方案名称（复制当前方案参数）", suggestProfileName(),
                value -> {
                    String trimmed = value.strip();
                    if (trimmed.isEmpty()) {
                        return "名称不能为空";
                    }
                    if (trimmed.contains(",")) {
                        return "名称不能包含英文逗号";
                    }
                    return working.containsKey(trimmed) ? "方案「" + trimmed + "」已存在" : null;
                });
        if (name == null) {
            return;
        }
        flushFormIntoSelected();
        String baseName = selectedName != null ? selectedName : working.keySet().iterator().next();
        working.put(name, working.containsKey(baseName)
                ? working.get(baseName).copy() : working.values().iterator().next().copy());
        selectedName = name;
        loadSelectedProfile();
        rebuildProfilePage();
    }

    private void renameProfile(String cardName) {
        String name = promptText("重命名方案", "新的方案名称", cardName,
                value -> {
                    String trimmed = value.strip();
                    if (trimmed.isEmpty()) {
                        return "名称不能为空";
                    }
                    if (trimmed.contains(",")) {
                        return "名称不能包含英文逗号";
                    }
                    if (!trimmed.equals(cardName) && working.containsKey(trimmed)) {
                        return "方案「" + trimmed + "」已存在";
                    }
                    return null;
                });
        if (name == null) {
            return;
        }
        LinkedHashMap<String, ProfileDraft> reordered = new LinkedHashMap<>();
        for (Map.Entry<String, ProfileDraft> entry : working.entrySet()) {
            reordered.put(entry.getKey().equals(cardName) ? name : entry.getKey(), entry.getValue());
        }
        working.clear();
        working.putAll(reordered);
        if (cardName.equals(selectedName)) {
            selectedName = name; // 展开中的方案改名：展开态跟过去
        }
        rebuildProfilePage();
    }

    private void deleteProfile(String cardName) {
        if (!confirmBox("删除方案", "删除方案「" + cardName + "」？")) {
            return;
        }
        working.remove(cardName);
        if (cardName.equals(selectedName)) {
            // 删的是展开中的方案：换第一张展开（表单刷成它的值）；没有剩余方案不可能（删除钮 size>1 才可用）
            selectedName = working.keySet().iterator().next();
            loadSelectedProfile();
        }
        rebuildProfilePage();
    }

    private String suggestProfileName() {
        for (int i = 2; ; i++) {
            String candidate = "方案" + i;
            if (!working.containsKey(candidate)) {
                return candidate;
            }
        }
    }

    private void save() {
        if (app == null) {
            Ui.messageDialog(this, "无法保存", "核心未就绪，配置没有写入口。");
            return;
        }
        // 当前展开方案的表单值先落回工作副本（全部收起时没有表单可落，方案保持原值）
        flushFormIntoSelected();
        // MCP 页：展开卡的表单值先落回工作副本，再校验名单（坏名单整次保存拦下，别静默洗配置）
        flushAllMcpForms();
        List<String> mcpNames = new ArrayList<>();
        for (McpServerDraft server : mcpWorking) {
            if (server.getName().isBlank()) {
                Ui.messageDialog(this, "保存受阻", "MCP 服务器有未命名的条目——每个服务都得有个名字"
                        + "（工具注册前缀 mcp__<服务名>__<工具名> 会用到它）。未保存任何改动。");
                return;
            }
            if (mcpNames.contains(server.getName())) {
                Ui.messageDialog(this, "保存受阻", "MCP 服务器名字「" + server.getName()
                        + "」重复了——名字是建连与工具注册的路由键，必须唯一。未保存任何改动。");
                return;
            }
            mcpNames.add(server.getName());
        }
        prefs.setContentFontSize(((Number) fontSizeSpinner.getValue()).intValue());
        prefs.setUiTheme(switch (themeCombo.getSelectedIndex()) {
            case 0 -> "system";
            case 2 -> "dark";
            default -> "light";
        });
        prefs.setMinimizeToTray(trayCheckBox.isSelected());
        prefs.setApprovalSound(approvalSoundCheckBox.isSelected());
        prefs.setApprovalSystemNotify(approvalSystemNotifyCheckBox.isSelected());
        prefs.setApprovalBringToFront(approvalBringToFrontCheckBox.isSelected());
        // 工具勾选：全部勾选=恢复"未配置"语义（未来新注册的工具自动启用）；全部不勾=显式空名单
        // （全不启用是合法配置，别当成未配置洗掉）。注册表没拿到（反射失败）时不动这项，
        // 避免用空勾选把已有配置洗净
        if (!toolCheckBoxes.isEmpty()) {
            List<String> checked = new ArrayList<>();
            for (JCheckBox box : toolCheckBoxes) {
                if (box.isSelected()) {
                    checked.add((String) box.getClientProperty("toolName"));
                }
            }
            app.setEnabledTools(checked.size() == toolCheckBoxes.size() ? null : checked);
        }
        // 日志页：先校验单文件上限（空白=不轮转；填了必须带 kb/mb/gb 单位），不过整次保存拦下
        // ——理由同文件正则：setter 里还有一道校验兜底，但那会"静默丢值关窗"，这里拦下才算把原因说清楚
        String logMaxSize = logFileMaxSizeField.getText();
        if (logMaxSize != null && !logMaxSize.isBlank() && !prefs.isValidLogFileSize(logMaxSize)) {
            Ui.messageDialog(this, "保存受阻", "「单文件上限」格式不对——填数字 + 单位（kb/mb/gb，如 10mb），"
                    + "或留空表示不轮转。未保存任何改动。");
            logFileMaxSizeField.requestFocusInWindow();
            return;
        }
        prefs.setLogConsoleEnabled(logConsoleEnabledBox.isSelected());
        prefs.setLogConsoleLevel((String) logConsoleLevelCombo.getSelectedItem());
        prefs.setLogConsoleFormat(logConsoleFormatField.getText());
        prefs.setLogFileEnabled(logFileEnabledBox.isSelected());
        prefs.setLogFileLevel((String) logFileLevelCombo.getSelectedItem());
        prefs.setLogFilePath(logFilePathField.getText());
        prefs.setLogFileAppend(logFileAppendBox.isSelected());
        prefs.setLogFileMaxSize(logMaxSize);
        prefs.setLogFileBackups(((Number) logFileBackupsSpinner.getValue()).intValue());
        prefs.setLogFileFormat(logFileFormatField.getText());
        // Provider 分组单选：每组收集选中名写回全局（按 API 类型各选一个，不随方案）。
        // 注册表没拿到的组（单选列表为空）跳过不动原值，避免把已有选择洗净
        for (Map.Entry<String, List<JRadioButton>> providerGroup : providerRadioGroups.entrySet()) {
            if (providerGroup.getValue().isEmpty()) {
                continue;
            }
            for (JRadioButton radio : providerGroup.getValue()) {
                if (radio.isSelected()) {
                    app.setActiveProviderName(providerGroup.getKey(), (String) radio.getClientProperty("providerName"));
                    break;
                }
            }
        }
        // 上下文页单选：选中名写回全局（运行时配置的 activeContextHandler，不随方案），
        // 「不启用」是空串（setter 清除）。列表没拿到（注册表不可用）时跳过不动原值，
        // 避免把已有选择洗净
        if (contextHandlerRadios.size() > 1) {
            for (JRadioButton radio : contextHandlerRadios) {
                if (radio.isSelected()) {
                    app.setActiveContextHandler((String) radio.getClientProperty("handlerName"));
                    break;
                }
            }
        }
        // 方案与 MCP 名单整体提交（校验已过）：实现方落盘并通知监听者，后端据此重建连接
        if (app != null) {
            List<ProfileView> submitted = new ArrayList<>();
            for (Map.Entry<String, ProfileDraft> entry : working.entrySet()) {
                submitted.add(entry.getValue().toView(entry.getKey()));
            }
            app.applyProfiles(submitted);
            List<McpServerView> servers = new ArrayList<>();
            for (McpServerDraft server : mcpWorking) {
                servers.add(server.toView());
            }
            app.setMcpServers(servers);
        }
        prefs.save(); // 界面偏好没有监听者，这里一次性落盘
        saved = true;
        dispose();
    }

    // ---------- 运行时配置的读口：app 为 null（内核未就绪）时退化为空值 ----------

    private static AgentApp appOf(Frame owner) {
        return owner instanceof Window window ? window.app() : null;
    }

    private static AppPreferences prefsOf(Frame owner) {
        return owner instanceof Window window ? window.preferences() : new AppSettingsPreferences();
    }

    private List<String> apiTypes() {
        return app == null ? List.of() : app.apiTypes();
    }

    private String activeProviderName(String apiType) {
        return app == null ? null : app.activeProviderName(apiType);
    }

    private String activeContextHandler() {
        return app == null ? "" : app.activeContextHandler();
    }

    /** 三态：名单为 null = 从未配置（全启用），空名单 = 全不启用 */
    private boolean isToolEnabled(String name) {
        List<String> enabled = app == null ? null : app.enabledTools();
        return enabled == null || enabled.contains(name);
    }

    private JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Ui.FONT_PLAIN);
        label.setForeground(Ui.TEXT);
        label.setPreferredSize(new Dimension(84, 20));
        return label;
    }

    private int addRow(JPanel card, int row, String label, JComponent editor) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 14, 6, 14);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        card.add(fieldLabel(label), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(editor, gbc);
        return row + 1;
    }

    /**
     * 带内联注释的参数行：编辑控件一行、灰字注释紧随其下一行。注释**跨整卡两列**（gridx=0 +
     * gridwidth=2，与页顶提示同款）而不是只占控件列——裸 JLabel 直接放 GridBag 第 1 列时
     * HTML 折行宽度不可靠，行尾会被硬裁（"debug &lt; i" 拦腰截断，实测）；跨整卡的两处页顶
     * 提示从未出过事。代价是注释从标签列起头，整卡宽的灰色注释读起来反而顺。
     * 注释用固定 330px 宽的 HTML 折行（踩坑 #17 的 Swing HTML），常驻可见比 tooltip 靠谱：
     * tooltip 悬停才出现，注释里放示例值方便照抄。
     */
    private int addHintedRow(JPanel card, int row, String label, JComponent editor, String hint) {
        row = addRow(card, row, label, editor);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 14, 6, 14);
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(hintLabel(hint), gbc);
        return row + 1;
    }

    /** 次要色的小注释行（HTML 固定 330px 折行，颜色现场读 Ui 镜像随主题） */
    private JLabel hintLabel(String text) {
        JLabel hint = new JLabel("<html><div style='width:330px'><span style='color:"
                + Ui.hex(Ui.TEXT_SECONDARY) + "'>" + text + "</span></div></html>");
        hint.setFont(Ui.FONT_PLAIN);
        hint.setForeground(Ui.TEXT_SECONDARY);
        return hint;
    }
}
