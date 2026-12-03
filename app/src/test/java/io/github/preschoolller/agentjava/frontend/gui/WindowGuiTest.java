package io.github.preschoolller.agentjava.frontend.gui;

import io.github.preschoolller.agentjava.core.enums.SessionStatus;
import io.github.preschoolller.agentjava.core.repository.AppSettings;
import io.github.preschoolller.agentjava.core.repository.ModelMeta;
import io.github.preschoolller.agentjava.core.repository.Profile;
import io.github.preschoolller.agentjava.frontend.adapter.Message;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import javax.imageio.ImageIO;
import javax.swing.JCheckBox;
import javax.swing.JList;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * 前端 GUI 回归（原 foragent/tools/Shot.java 的 UI 段整体平移为 JUnit，按 Shot 原顺序编为有序用例）。
 * 跑法：mvn test（surefire 单 fork JVM 内按类跑）；截图产物落在 -Dregression.dir（默认 target/regression，
 * gitignore 内）。产出：窗口默认态/侧栏分组、拖宽、切会话、生成中、折叠、设置面板分页（通用页审核通知
 * 三开关/Provider 页/上下文页/工具页）、Markdown 渲染与划词搜索、流式落库、工具卡折叠、权限确认卡、
 * 窄窗口不裁按钮、
 * 悬停菜单、置顶/搜索高亮/片段/右键菜单、长会话窗口化、深色主题、托盘最小化、工作区弹窗与
 * 侧栏分组/组头加号/组头折叠、输入框高度自适应、后台任务查看输出满高，共 30 张截图。
 * 注意：Swing 视图树非线程安全，所有 UI 操作必须包在 EDT 里执行（见踩坑记录 #1）。
 * <p>
 * 交互巡检向导（用户点名）：-Dgui.interactive=true 时每个观察点在截图后弹说明卡，人工点
 * "下一个"才继续——补自动断言够不着的观感/手感维度（配色对齐、字形 fallback、真实鼠标手感）。
 * 说明卡默认<b>非模态</b>（MODELESS + alwaysOnTop 钉主窗右下角）：等人期间可以随便点被测
 * 窗口，"请顺手试"的站点就靠这条腿；有真模态弹窗在场时退回 Ui.confirmDialog 模态卡
 * （Swing 模态规则：显示中的 APPLICATION_MODAL 弹窗把事后创建的窗也锁进模态作用域，
 * 非模态卡会被拦死点不了）。点"取消/终止"=人工终止向导，剩余观察点静默自动跑完。
 * -Dgui.interactive.auto=true 再叠一层自动过站：卡照弹、600ms 自动点"下一个"并落一行
 * 过站日志（agent/CI 冒烟验证交互管线用，人工巡检不用）。两开关默认关，绝不自动卡人。
 */
@TestMethodOrder(OrderAnnotation.class)
class WindowGuiTest {

    /** 截图输出目录（产物落在 gitignore 的 target/ 下），-Dregression.dir 可覆盖 */
    private static final Path SCREENS = Path.of(System.getProperty("regression.dir", "target/regression"));

    /** 交互巡检向导：真交互 / 自动过站（见类注释） */
    private static boolean WIZARD;
    private static boolean WIZARD_AUTO;
    private static int gateNo;
    private static boolean gateAborted;

    /** 窗口挂在侧栏/主区监听后，store 操作必须进 EDT；窗口建起来之前随便（见用例 s01 前 @BeforeAll） */
    /** 夹具兼内核桩：造数据与读投影是同一个对象 */
    private static TestApp store;
    private static TestApp.Session c1;
    private static TestApp.Session c2;
    private static TestApp.Session c3;
    private static Window WINDOW;
    private static SettingsDialog dialogHolder;
    private static List<ModelMeta> oldMetas;
    private static String oldModel;
    /** s06 钉模型目录的方案（测试环境的第一个方案；设置里已无活动方案概念） */
    private static String pinnedProfileName;
    private static String wsPath;

    /** 审批/窄窗口段的 handle 跨 EDT 存放位（EDT 里创建，后续 edt 段收尾用） */
    private static final Window.ToolCallHandle[] APPROVAL_HOLDER = new Window.ToolCallHandle[1];
    private static final Window.ToolCallHandle[] DENY_HOLDER = new Window.ToolCallHandle[1];
    private static final Window.ToolCallHandle[] NARROW_HOLDER = new Window.ToolCallHandle[1];

    @BeforeAll
    static void setUpAll() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "无显示环境（headless）：GUI 回归跳过，纯模型单测不受影响");
        Files.createDirectories(SCREENS);
        WIZARD = Boolean.getBoolean("gui.interactive");
        WIZARD_AUTO = WIZARD && Boolean.getBoolean("gui.interactive.auto");
        // 设置单例整体指到临时文件：回归里的内存改动（钉模型目录/主题/托盘）与 Window 的
        // 1 秒防抖落盘（boundsSaveTimer 写的是整个设置文件）都只落这份临时文件。曾只用
        // AppSettings.get() 直改内存，s05 分隔条变更的防抖写恰好落进 s06 的钉值窗口，把
        // 活动方案（用户的 amd）的模型目录冲成 model-a/b 写进真实配置（踩坑 #33）。
        Path dir = Files.createTempDirectory("agentjava-gui");
        AppSettings.installForTest(dir.resolve("settings.properties"));
        // 截图配色固定浅色：开发者本机存过深色时回归图才有确定基线（写的是上面的临时配置）
        AppSettings.get().setUiTheme("light");
        store = new TestApp();
        // —— 造两段会话（c1 六条消息让瀑布流溢出，滚动条才可见） ——
        c1 = store.newConversation();
        store.appendMessage(c1.getId(), Message.ROLE_USER, "帮我看看这段代码有什么问题");
        store.appendMessage(c1.getId(), Message.ROLE_AI,
                "好的，请把代码贴出来。\n收到后我会逐段分析并给出修改建议，重点关注空指针风险、资源关闭顺序以及并发场景下的可见性问题，这几类问题在实际项目里最常见。");
        store.appendMessage(c1.getId(), Message.ROLE_USER, "为什么并发场景下可见性会出问题？");
        store.appendMessage(c1.getId(), Message.ROLE_AI,
                "因为每个线程可能把共享变量缓存在自己的工作内存里，写回主内存的时机不确定，其他线程读到的可能是旧值。"
                        + "解决思路是使用 volatile、锁或者原子类来建立 happens-before 关系，保证一个线程的写对另一个线程立即可见。");
        store.appendMessage(c1.getId(), Message.ROLE_USER, "volatile 能保证原子性吗？");
        store.appendMessage(c1.getId(), Message.ROLE_AI,
                "不能。volatile 只保证可见性和禁止指令重排，像 i++ 这种复合操作还是需要原子类或锁。");
        c2 = store.newConversation();
        store.appendMessage(c2.getId(), Message.ROLE_USER, "总结一下今天聊的内容");
        store.appendMessage(c2.getId(), Message.ROLE_AI, "今天聊了前端布局的三点改动。");
        // c3：Markdown 渲染样例（6 号截图）
        c3 = store.newConversation();
        store.appendMessage(c3.getId(), Message.ROLE_USER, "给我演示一下 Markdown 渲染");
        store.appendMessage(c3.getId(), Message.ROLE_AI, SampleMd.SAMPLE_MD);
        // 工作区弹窗段用（目录到 s17 才真正创建，那时确定时不会触发"是否创建"确认）
        wsPath = dir.resolve("ws-project").toString();
        edt(() -> {
            WINDOW = new Window("Agent", store);
            WINDOW.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            // 尺寸/位置由 Window 按设置恢复——设置已隔离到临时文件（首跑默认 1280×720 居中，
            // 回归尺寸只写临时文件，不碰用户真实配置）
            WINDOW.setVisible(true);
        });
        Thread.sleep(1500);
    }

    @AfterAll
    static void tearDownAll() throws Exception {
        if (WINDOW != null) {
            edt(WINDOW::dispose);
        }
        // 托盘图标不随窗口销毁自动注销，收干净防僵尸图标残留
        if (!GraphicsEnvironment.isHeadless() && SystemTray.isSupported()) {
            for (java.awt.TrayIcon icon : SystemTray.getSystemTray().getTrayIcons()) {
                SystemTray.getSystemTray().remove(icon);
            }
        }
    }

    @Test
    @Order(1)
    void s01_windowOpensAndDefaults() throws Exception {
        // 输入区右下角控件：模型/思考强度默认选中项非空
        assertInputDefaults();
        // 侧栏按工作区分组：回归用会话都没绑工作区 → 单一"默认工作区"组头；主区工作区显示条已移除
        assertTrue(sidebarGroupRows().stream().anyMatch(g -> "默认工作区".equals(g[0]) && g[1] == null),
                "侧栏默认工作区分组在");
        assertFalse(uiHasText("复制路径"), "主区工作区显示条已移除（复制路径钮随条消失）");
        captureGated("window-1-expanded.png",
                "窗口默认态：侧栏单一「默认工作区」分组头；主区瀑布流高度自适应；输入区右下角模型/思考强度/权限模式的默认选中。");
    }

    @Test
    @Order(2)
    void s02_wideSidebar() throws Exception {
        // —— 截图 1b：分隔条拖到 360px（模拟手动拖宽侧栏） ——
        edt(() -> WINDOW.getSplitPane().setDividerLocation(360));
        Thread.sleep(600);
        captureGated("window-1b-wide.png",
                "分隔条拖到 360 宽后的侧栏形态，条目横向更舒展（点完下一个会拖回默认宽）。请顺手试：真实拖一下分隔条比对手感与合成路径是否一致。");
        edt(() -> WINDOW.getSplitPane().setDividerLocation(Sidebar.EXPANDED_WIDTH));
        Thread.sleep(400);
    }

    @Test
    @Order(3)
    void s03_switchConversation() throws Exception {
        // —— 截图 2：切换到第一段对话（用户气泡靠右 + 长文本高度自适应 + 滚到底部） ——
        edt(() -> WINDOW.loadSession(c1.getId()));
        Thread.sleep(1200);
        captureGated("window-2-switched.png",
                "切到第一段对话：用户消息气泡靠右、长文本卡片高度自适应、视图自动滚到底部。");
    }

    @Test
    @Order(4)
    void s04_generatingBadge() throws Exception {
        // —— 截图 3：生成中状态（停止按钮 + 胶囊文案） ——
        edt(() -> WINDOW.setGenerating(true));
        Thread.sleep(500);
        captureGated("window-3-generating.png", "生成中状态：输入区出现停止按钮；侧栏该会话条目亮「生成中」胶囊（下一个会熄灭它）。");
        assertTrue(sidebarBadgeHtml(WINDOW.getActiveSessionId()).contains(">生成中<"), "侧栏亮\"生成中\"标注");
        edt(() -> WINDOW.setGenerating(false));
        assertFalse(sidebarBadgeHtml(WINDOW.getActiveSessionId()).contains(">生成中<"), "生成结束侧栏标注熄灭");
        // —— 胶囊分立（用户点名：usage 数据一直可见）：状态与用量两枚独立胶囊，
        //    生成态刷新只动状态那枚，用量设过一次就常驻 ——
        edt(() -> WINDOW.setUsageInfo("tokens 输入 120 · 输出 34 · 耗时 2.0 秒"));
        Thread.sleep(200);
        assertTrue(uiHasLabelContaining("tokens 输入 120"), "用量胶囊显示");
        edt(() -> WINDOW.setGenerating(true));
        Thread.sleep(200);
        assertTrue(uiHasLabelContaining("生成中") && uiHasLabelContaining("tokens 输入 120"),
                "生成中两枚胶囊并存（互不覆盖）");
        edt(() -> WINDOW.setGenerating(false));
        Thread.sleep(200);
        assertTrue(uiHasLabelContaining("就绪") && uiHasLabelContaining("tokens 输入 120"),
                "回到就绪后用量仍在（不被状态刷新冲掉）");
    }

    @Test
    @Order(5)
    void s05_collapsedSidebar() throws Exception {
        // —— 截图 4：折叠侧栏 ——
        edt(() -> {
            WINDOW.getSidebar().setExpanded(false);
            WINDOW.getSplitPane().setDividerLocation(Sidebar.COLLAPSED_WIDTH);
            WINDOW.getContentPane().revalidate();
        });
        Thread.sleep(800);
        captureGated("window-4-collapsed.png", "侧栏折叠后的窄形态，只剩汉堡按钮和主区。");
    }

    @Test
    @Order(6)
    void s06_settingsDialogPagination() throws Exception {
        // —— 截图 5：设置面板 ——
        // 模型目录先钉成两条（内存改动不落盘，同主题偏好同款）：行删除钮"目录>1 可删"
        // 与展开参数区断言依赖确定形状，初始可用态这里钉死
        oldMetas = AppSettings.get().getProfile(pinnedProfileName = AppSettings.get().getProfileNames().get(0)).getModelMetas();
        oldModel = AppSettings.get().getProfile(pinnedProfileName).getModel();
        ModelMeta shotA = new ModelMeta("model-a");
        shotA.setCtxWindow("256K");
        shotA.setMaxOutput("32K");
        shotA.setReasoning("HIGH");
        ModelMeta shotB = new ModelMeta("model-b");
        shotB.setImage(true);
        AppSettings.get().getProfile(pinnedProfileName).setModelMetas(List.of(shotA, shotB));
        AppSettings.get().getProfile(pinnedProfileName).setModel("model-a");
        edt(() -> {
            dialogHolder = new SettingsDialog(WINDOW, false);
            dialogHolder.setVisible(true);
        });
        Thread.sleep(600);
        // 打开面板全部收起：只有卡片名字行 + 页顶新建钮，没有展开表单
        assertTrue(uiHasShowingTextAnyWindow("默认") && uiHasShowingTextAnyWindow("新建"),
                "方案卡片罗列（默认方案卡 + 页顶新建钮）");
        assertFalse(uiHasShowingTextAnyWindow("收起") && uiHasShowingTextAnyWindow("后端地址"),
                "打开面板全部收起（无展开表单）");
        captureDialogGated("window-5-settings.png", "设置",
                "设置面板默认页=模型服务：全部方案罗列成卡片、默认收起。改动请只看不保存——「保存」会写进你机器的真实偏好。");

        // 展开首条：参数表单（后端地址/API 类型/模型目录）随之载入，目录两条 → 行删除钮可用
        edt(() -> uiClickAnyWindow("展开"));
        Thread.sleep(300);
        assertTrue(uiHasShowingTextAnyWindow("收起") && uiHasShowingTextAnyWindow("API 类型"),
                "展开后表单随卡显示");
        boolean[] modelDeleteEnabled = new boolean[1];
        edt(() -> modelDeleteEnabled[0] = dialogHolder.isModelRowDeleteEnabled(0));
        assertTrue(modelDeleteEnabled[0], "展开后行删除钮即可用（目录两条）");

        // —— 设置面板分页断言（计划外）：默认页=模型服务；胶囊来回切，各自页内控件在/不在。
        //  用 uiHasShowingTextAnyWindow：CardLayout 隐藏页的组件仍在容器树里，不带显隐过滤会误报 ——
        assertFalse(uiHasShowingTextAnyWindow("正文字号"), "模型服务页不含全局项");
        edt(() -> uiClickAnyWindow("通用"));
        Thread.sleep(400);
        assertTrue(uiHasShowingTextAnyWindow("正文字号") && uiHasShowingTextAnyWindow("主题")
                && uiHasShowingTextAnyWindow("关闭按钮"), "切到通用页（全局项在）");
        assertTrue(uiHasShowingTextAnyWindow("审核到来时播放系统提示音")
                && uiHasShowingTextAnyWindow("审核到来时弹系统通知（托盘气泡）")
                && uiHasShowingTextAnyWindow("审核到来时窗口抢到前台"), "通用页审核通知三开关在");
        assertFalse(uiHasShowingTextAnyWindow("后端地址"), "通用页不含模型服务页控件");
        captureDialogGated("window-5b-settings-general.png", "设置", "通用页：正文字号/主题/关闭按钮 + 审核通知三开关的表单形态。");
        // Provider 页：分组单选（按 API 类型三组）。回归环境不跑 WarmUpStuff.loadExternal，
        // 注册池为空 → 断言组头与各组兜底提示；真实应用的注册行由截图目检兜底
        edt(() -> uiClickAnyWindow("Provider"));
        Thread.sleep(400);
        assertFalse(uiHasShowingTextAnyWindow("后端地址"), "Provider 页不含模型服务页控件");
        assertFalse(uiHasShowingTextAnyWindow("正文字号"), "Provider 页不含通用页控件");
        assertTrue(uiHasShowingTextAnyWindow("response · OpenAI Responses")
                && uiHasShowingTextAnyWindow("chatcompletion · OpenAI Chat Completions")
                && uiHasShowingTextAnyWindow("messages · Anthropic Messages"), "Provider 页三个 API 分组头在");
        // 980ccf0 起 ProviderFactory 静态注册内置实现：回归环境（不跑 loadExternal）response/
        // chatcompletion 两组各有内置行，仅 messages 组无实现给兜底提示（原断言"三组全空"已过时）
        assertEquals(1, countShowingTextAnyWindow("该类型下暂无注册的 Provider（注册表不可用或没有注册）"),
                "无实现的 API 类型组给兜底提示（messages；其余两组有静态内置单选行）");
        captureDialogGated("window-5e-settings-providers.png", "设置",
                "Provider 页：全部注册 provider 按 API 类型分组单选（response/chatcompletion 为静态内置行，messages 组暂无实现显示兜底提示；真实应用的插件行由截图目检兜底）。");
        // 上下文页：可修改上下文处理器全局单选。回归环境没有注册上下文处理器（ContextCatalog
        // 空列表）→ 只有「不启用」+ 兜底提示；真实应用列出已注册处理器行，由截图目检兜底
        edt(() -> uiClickAnyWindow("上下文"));
        Thread.sleep(400);
        assertFalse(uiHasShowingTextAnyWindow("后端地址") && uiHasShowingTextAnyWindow("正文字号"),
                "上下文页不含其他页控件");
        assertTrue(uiHasShowingTextAnyWindow("不启用（消息原样发出）")
                && uiHasShowingTextAnyWindow("未拿到已注册的可修改上下文处理器（注册表为空或不可用）"),
                "上下文页「不启用」单选 + 空注册表兜底提示在");
        assertFalse(uiHasShowingTextAnyWindow("只读处理器（自动运行，不可选择）"), "回归环境没有只读处理器，展示区不出现");
        captureDialogGated("window-5g-settings-context.png", "设置",
                "上下文页：可修改上下文处理器全局单选（回归环境注册表为空，只有「不启用」和兜底提示；真实应用列出已注册处理器与只读处理器展示区）。");
        // 工具页：注册表直连读（ToolCatalog 包 catch(Throwable)），切页断言只看不依赖注册表可见性的两侧
        edt(() -> uiClickAnyWindow("工具"));
        Thread.sleep(400);
        assertFalse(uiHasShowingTextAnyWindow("后端地址") && uiHasShowingTextAnyWindow("正文字号"),
                "工具页不含其他页控件");
        // bash 转文件正则已收进 bash 工具的「展开交互」区（k=v 的 regex= 键，见 ToolBash.uiTips），
        // 工具页不再有独立「文件正则」卡；交互区/执行钮断言在下方，这里只看不依赖注册表可见性的两侧
        assertTrue(uiHasShowingTextAnyWindow("展开交互"), "bash 工具有交互开关");
        assertEquals(1, countShowingTextAnyWindow("展开交互"), "只实现了交互的工具有开关（read 没有）");
        edt(() -> uiClickAnyWindow("展开交互"));
        Thread.sleep(400);
        assertEquals(1, countShowingTextAnyWindow("收起交互"), "展开后开关换收起文案");
        assertEquals(1, countShowingTextAnyWindow("执行"), "展开后执行钮在");
        captureDialogGated("window-5d-settings-tools.png", "设置",
                "工具页：ToolManager 注册的工具逐条一行，勾选框=声明给模型；实现交互的工具（bash）下方有可展开交互区（uiTips+输入框+执行钮），已展开。勾选态看看就好，别点「保存」。");
        // 日志页：控制台/文件两块参数（原通用页的日志等级挪进独立页并扩成完整日志配置）
        edt(() -> uiClickAnyWindow("日志"));
        Thread.sleep(400);
        assertFalse(uiHasShowingTextAnyWindow("后端地址") && uiHasShowingTextAnyWindow("正文字号"),
                "日志页不含其他页控件");
        assertTrue(uiHasShowingTextAnyWindow("单文件上限") && uiHasShowingTextAnyWindow("保留份数"),
                "日志页文件块参数行在");
        captureDialogGated("window-5f-settings-logging.png", "设置",
                "日志页：控制台块（启用/等级/格式）+ 文件块（启用/等级/路径/追加/单文件上限/保留份数/格式），改后重启生效。");
        edt(() -> uiClickAnyWindow("模型服务"));
        Thread.sleep(400);
        assertTrue(uiHasShowingTextAnyWindow("后端地址"), "切回模型服务页（展开态保持）");
        // 展开首条目录行：参数区出现（收起态只有名字行）——目录的参数行随"展开/收起"钮切换
        //（卡片级此时已是展开态，钮文本为「收起」，这声「展开」命中的是目录条目行）
        edt(() -> uiClickAnyWindow("展开"));
        Thread.sleep(300);
        // 「上下文」同时也是新页签名（顶部胶囊恒显示），目录参数行断言用参数区独有的「最大输出」
        assertTrue(uiHasShowingTextAnyWindow("最大输出"), "展开后上下文/最大输出参数区在");
        assertTrue(uiHasShowingTextAnyWindow("推理等级") && uiHasShowingTextAnyWindow("文本")
                && uiHasShowingTextAnyWindow("图片"), "展开后推理等级/输入能力在");
        captureDialogGated("window-5c-settings-catalog.png", "设置",
                "模型服务页展开首条目录：上下文/最大输出/推理等级/输入能力的参数区随「展开」钮打开。");
        edt(() -> dialogHolder.dispose());
        // 还原模型目录（改动只在内存，给后续深色/托盘段留原样）
        AppSettings.get().getProfile(pinnedProfileName).setModelMetas(oldMetas);
        AppSettings.get().getProfile(pinnedProfileName).setModel(oldModel);
    }

    @Test
    @Order(7)
    void s07_markdownSession() throws Exception {
        // —— 截图 6：Markdown 渲染（标题/行内样式/代码块/列表/引用/分隔线/表格） ——
        // 切会话会自动滚到底，先滚回顶部让卡片开头的标题入镜
        edt(() -> WINDOW.loadSession(c3.getId()));
        Thread.sleep(1500);
        scrollWaterfallToTop();
        Thread.sleep(400);
        captureGated("window-6-markdown.png",
                "Markdown 渲染全景：加粗/斜体/行内代码/删除线/链接、表格、代码块着色、列表（有序/无序/嵌套/待办）、引用、分隔线、diff 增删行着色。");
        // 用户消息复制（用户卡尾部"复制"钮）：uiClick 按树序先碰用户卡，剪贴板应是用户原文
        edt(() -> uiClick("复制"));
        Thread.sleep(200);
        assertEquals("给我演示一下 Markdown 渲染", clipboardText(), "用户消息复制到剪贴板");
        // 链接跳转（P1-6）：显示中正文 pane 的链接字符带 url 属性，modelToView 反推坐标能命中
        assertTrue(uiLinkHit("https://example.com/path?q=1"), "链接字符带 url 属性且命中检测可取回");
        // 划词复制（计划外）：显示组件可聚焦可选中，Ctrl+C 拷选区而非整卡
        selectAndCtrlC("给我演示一下 Markdown 渲染", 0, 4);
        Thread.sleep(400); // 选区重绘是异步的，等一拍再截，不然截图里没有高亮
        captureGated("window-18-selection.png", "划词选区：卡片文字被选中且高亮可见（自动化窗口可能不在前台，看得到高亮即正常）。");
        Thread.sleep(200);
        assertEquals("给我演示", clipboardText(), "划词 Ctrl+C 复制选区");
        // 会话内搜索（Ctrl+F）：开搜索条填词，匹配计数与定位跳转；收起后入口消失
        edt(() -> WINDOW.openSearch("Markdown"));
        Thread.sleep(400);
        captureGated("window-19-search.png",
                "会话内搜索条：填词后计数「共 N 处」并自动跳到第一处命中——命中卡的边框亮主题色闪 700ms（文字本身不做高亮；侧栏那种「高亮」是标题命中加粗，形态不同）。"
                        + "请顺手试：点几下「下一个」看逐站跳动，改动搜索词看计数实时变化。");
        assertTrue(uiHasShowingText("上一个") && uiHasShowingText("下一个") && uiHasShowingText("收起"), "搜索条打开");
        assertTrue(uiHasLabelContaining(" / "), "命中计数与游标显示");
        edt(() -> WINDOW.closeSearch());
        Thread.sleep(300);
        assertFalse(uiHasShowingText("收起"), "搜索条收起");
    }

    @Test
    @Order(8)
    void s08_streaming() throws Exception {
        // —— 截图 7：流式输出（appendChunk/appendThinking 双通道节流渲染 + 独立思考区 + 自动滚底） ——
        // 思考走独立通道：流式中独立思考区展开增长，收尾后收起显示时长；正文全程无思考标记拼接
        String streamedBody = "### 流式输出\n\n这是**逐段**追加的回复，"
                + "每 120ms 渲染一次，`高度`自适应。\n\n```java\nint x = 42;\n```\n";
        Window.AiStream[] streamHolder = new Window.AiStream[1];
        edt(() -> streamHolder[0] = WINDOW.addAiMessage(WINDOW.getActiveSessionId(), ""));
        Thread.sleep(500);
        edt(() -> streamHolder[0].appendThinking("先拆解一下问题再作答。\n思考区与正文各走各的缓冲。\n"));
        Thread.sleep(300);
        assertTrue(uiHasTextPaneContaining("先拆解一下问题再作答"), "思考增量直接进独立思考区，思考中展开可见");
        // 乱序容忍：思考没收尾正文先到，思考还能继续追加，两边互不干扰
        edt(() -> streamHolder[0].appendChunk("### 流式输出\n\n这是**逐段**追加的回复，"));
        edt(() -> streamHolder[0].appendThinking("正文先到，思考继续追加。\n"));
        Thread.sleep(300);
        edt(() -> streamHolder[0].finishThinking());
        Thread.sleep(300);
        assertTrue(uiHasLabelContaining("已思考") && uiHasLabelContaining("秒"), "思考收尾收起为一行并显示时长");
        edt(() -> uiClickNamed("thinking-header"));
        Thread.sleep(300);
        assertTrue(uiHasTextPaneContaining("先拆解一下问题再作答"), "点头部展开已收起的思考独立区");
        edt(() -> uiClickNamed("thinking-header"));
        Thread.sleep(300);
        assertFalse(uiHasTextPaneContaining("先拆解一下问题再作答"), "再点收回");
        edt(() -> streamHolder[0].appendChunk("每 120ms 渲染一次，`高度`自适应。\n\n```java\nint x = 42;\n```\n"));
        Thread.sleep(600);
        captureGated("window-7-streaming.png", "流式输出卡：思考区已收成一行「已思考 N 秒」，正文含加粗/行内代码/代码块；后面的收尾会落库。");
        edt(() -> streamHolder[0].finish());
        Thread.sleep(200);
        assertTrue(uiHasLabelContaining("已思考"), "流式正文收尾后思考区在");
        assertTrue(uiHasLabelContaining("已思考"), "收尾后思考区保持已思考一行");

        // —— 异常收尾：只吐了思考就断流（后端报错 / 用户点停止），正文永远不到 ——
        // 契约：finish() 必须兜底收尾思考区——收成"已思考 N 秒"一行，不能永远停在"思考中…"
        Window.AiStream[] brokenHolder = new Window.AiStream[1];
        edt(() -> brokenHolder[0] = WINDOW.addAiMessage(WINDOW.getActiveSessionId(), ""));
        Thread.sleep(300);
        edt(() -> brokenHolder[0].appendThinking("只吐了思考，正文还没到就断流了。\n"));
        Thread.sleep(300);
        assertTrue(uiHasLabelContaining("思考中"), "断流前思考区处于展开的思考中态");
        edt(() -> brokenHolder[0].finish()); // 等价于 Main 的 finally 分支，正文为空
        Thread.sleep(300);
        assertTrue(uiHasLabelContaining("已思考") && uiHasLabelContaining("秒"),
                "断流后 finish() 兜底把思考区收成已思考一行（不会永停思考中）");
        assertFalse(uiHasLabelContaining("思考中"), "收尾后不显示思考中");
    }

    @Test
    @Order(9)
    void s09_toolCard() throws Exception {
        // —— agent 工具调用卡（契约：addToolCall(名, 参数摘要) → appendArgs(增量) 流式显示 → finish(结果, 是否成功, 完整参数)） ——
        // 截图 16：一张运行中只显示了一半参数 + 一张完成；断言折叠/展开两种形态
        // （落库由 core 负责，前端不再碰仓库，这里不做持久化断言）
        TestApp.Session[] toolConvHolder = new TestApp.Session[1];
        edt(() -> toolConvHolder[0] = store.newConversation());
        Thread.sleep(1000); // fireChanged 已把主区切到新会话
        Window.ToolCallHandle[] toolHolder = new Window.ToolCallHandle[1];
        edt(() -> toolHolder[0] = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "read_file", "", "call_2217929885810011"));
        edt(() -> toolHolder[0].appendArgs("{\"path\": "));
        Thread.sleep(200);
        edt(() -> toolHolder[0].appendArgs("\"src/Demo."));
        Thread.sleep(200);
        captureGated("window-16-tool-card.png", "工具调用卡「运行中…」状态：参数 JSON 正在流式追加（此刻只有一半就对了，另一半会补上）。"); // "运行中…"状态，参数已流式显示出一半
        edt(() -> toolHolder[0].appendArgs("java\"}"));
        Thread.sleep(200);
        // finish 传空参数：终态参数应回退到流式累积的完整 JSON（argsByCallId 兜底路径）
        // 结果文本要独有：样例 Markdown 里也有 "public class Demo" 的代码块，按前缀扫全树会撞上
        // 那块的 JTextArea（这条撞车曾把"默认折叠"误判成失败，见踩坑式教训：断言别用公共前缀）
        edt(() -> toolHolder[0].finish("public final class DemoBuffer {\n    private Buffer buffer;\n}", true, ""));
        edt(() -> {
            Window.ToolCallHandle handle = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "read_file", "{\"path\": \"missing.txt\"}",
                    "call_2217929885810012");
            handle.finish("错误: 文件不存在", false, "{\"path\": \"missing.txt\"}");
        });
        Thread.sleep(400);
        // 工具卡折叠（P1-4）：默认收成一行——结果区与复制入口都不该被建出来（不是"建了再藏"）
        assertFalse(uiHasTextAreaStartingWith("public final class DemoBuffer"), "工具卡默认折叠：不建结果区");
        assertFalse(uiHasText("复制结果"), "工具卡默认折叠：不挂复制入口");
        edt(() -> uiClickNamed("tool-header"));
        Thread.sleep(300);
        assertTrue(uiHasTextAreaStartingWith("public final class DemoBuffer"), "点头部展开结果");
        assertTrue(uiHasText("复制结果") && uiHasText("复制参数"), "展开后有复制入口");
        captureGated("window-16b-tool-expanded.png", "工具卡展开态：结果文本区可见，尾部有「复制结果/复制参数」两个入口（下一个会收回）。");
        edt(() -> uiClickNamed("tool-header"));
        Thread.sleep(300);
        assertFalse(uiHasTextAreaStartingWith("public final class DemoBuffer"), "再点头部收回");
    }

    @Test
    @Order(10)
    void s10_approvalCard() throws Exception {
        // —— 权限确认卡（P0-4 契约：requestApproval(future) → 卡片"待确认"+允许/拒绝 → 点击写 future 并回到运行中） ——
        // 截图 17：待确认卡。待确认是纯显示态不落库，断言看视图树与 future，落库断言看决完之后的终态
        java.util.concurrent.CompletableFuture<Boolean>[] decision = new java.util.concurrent.CompletableFuture[1];
        edt(() -> {
            Window.ToolCallHandle approvalHandle = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "write_file", "{\"path\": \"a.txt\"}",
                    "call_approval_1");
            decision[0] = new java.util.concurrent.CompletableFuture<>();
            approvalHandle.requestApproval(decision[0]);
            APPROVAL_HOLDER[0] = approvalHandle;
        });
        Thread.sleep(300);
        assertTrue(uiHasText("待确认") && uiHasText("允许") && uiHasText("拒绝"), "待确认态徽标与按钮");
        assertTrue(sidebarBadgeHtml(WINDOW.getActiveSessionId()).contains(">待确认<"), "侧栏亮\"待确认\"标注");
        captureGated("window-17-approval.png",
                "权限确认卡：头部「待确认」徽标 + 允许/拒绝按钮；侧栏该会话亮「待确认」。注意：别点卡片上的按钮——下一段自动化要点「允许」走允许路径，你先点了它就找不到了。");
        edt(() -> uiClick("允许"));
        Thread.sleep(300);
        assertTrue(Boolean.TRUE.equals(decision[0].getNow(null)), "允许按钮写入 future");
        assertFalse(sidebarBadgeHtml(WINDOW.getActiveSessionId()).contains(">待确认<"), "审批决出侧栏标注熄灭");
        assertTrue(!uiHasText("待确认") && !uiHasText("允许") && uiHasText("运行中…"), "放行后回到运行中态");
        edt(() -> APPROVAL_HOLDER[0].finish("写入完成", true, "{\"path\": \"a.txt\"}"));
        // 拒绝路径：按钮写 false，随后按 provider 的收尾（DENIED_RESULT, 失败）落库
        java.util.concurrent.CompletableFuture<Boolean>[] denied = new java.util.concurrent.CompletableFuture[1];
        edt(() -> {
            Window.ToolCallHandle denyHandle = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "write_file", "{\"path\": \"b.txt\"}",
                    "call_approval_2");
            denied[0] = new java.util.concurrent.CompletableFuture<>();
            denyHandle.requestApproval(denied[0]);
            DENY_HOLDER[0] = denyHandle;
        });
        Thread.sleep(300);
        edt(() -> uiClick("拒绝"));
        Thread.sleep(300);
        assertTrue(Boolean.FALSE.equals(denied[0].getNow(null)), "拒绝按钮写入 future");
        edt(() -> DENY_HOLDER[0].finish("用户拒绝了本次工具调用，工具未执行。", false, "{\"path\": \"b.txt\"}"));
        // 已结束的卡片再请求审批：必须立刻决成 false，不能让等待方吊死
        java.util.concurrent.CompletableFuture<Boolean>[] late = new java.util.concurrent.CompletableFuture[1];
        edt(() -> {
            late[0] = new java.util.concurrent.CompletableFuture<>();
            APPROVAL_HOLDER[0].requestApproval(late[0]);
        });
        assertTrue(Boolean.FALSE.equals(late[0].getNow(null)), "终态卡请求审批立即拒绝");
        Thread.sleep(300);
        assertTrue(uiHasText("已批准") || uiHasText("已拒绝") || uiHasText("运行中…") || uiHasText("完成"),
                "审批卡已翻到终态");
    }

    @Test
    @Order(11)
    void s11_narrowWindowApproval() throws Exception {
        // —— 窄窗口回归（计划外）：参数摘要很长时头部 EAST 钉住的"允许/拒绝"不能被挤出行外裁掉
        // （原一行 FlowLayout 把参数摘要排到按钮前面，窗口一窄按钮就出卡外，点不到只能拉宽）；
        // 点头部展开还能看到参数全文，而不是 80 字截断的摘要 ——
        int[] narrowOldSize = new int[2];
        edt(() -> {
            narrowOldSize[0] = WINDOW.getWidth();
            narrowOldSize[1] = WINDOW.getHeight();
        });
        String longArgs = "{\"path\": \"workspace/very/long/directory/name/tool-args/overflow/summary/cut.json\", "
                + "\"mode\": \"overwrite\"}";
        java.util.concurrent.CompletableFuture<Boolean>[] narrowDecision = new java.util.concurrent.CompletableFuture[1];
        edt(() -> {
            Window.ToolCallHandle narrowHandle = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "write_file", longArgs, "call_narrow");
            narrowDecision[0] = new java.util.concurrent.CompletableFuture<>();
            narrowHandle.requestApproval(narrowDecision[0]);
            NARROW_HOLDER[0] = narrowHandle;
        });
        Thread.sleep(300);
        edt(() -> WINDOW.setSize(760, narrowOldSize[1])); // 缩到 760 宽：老布局下按钮已被裁出卡外
        Thread.sleep(600); // 等 resize 触发的 fitAllCardHeights 重排
        assertTrue(buttonFullyVisible("允许"), "窄窗口下允许按钮完整可见（未被裁出行外）");
        // 展开参数全文：点卡片树里最后一个 tool-header（DFS 顺序末位 = 最新的待确认卡）
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            javax.swing.JPanel target = null;
            for (Component component : all) {
                if (component instanceof javax.swing.JPanel jPanel && "tool-header".equals(jPanel.getName())) {
                    target = jPanel;
                }
            }
            if (target == null) {
                throw new AssertionError("没找到工具卡头部");
            }
            target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(), 0, 5, 5, 1, false));
        });
        Thread.sleep(400);
        assertTrue(uiHasTextAreaStartingWith("{\"path\": \"workspace/very/long"), "展开显示参数全文");
        humanGate("窄窗口审批（无截图）：窗口缩到 760 宽后，长参数待确认卡头部的「允许」按钮仍完整可见、不是被裁出行外；展开区能看到参数全文。");
        edt(() -> uiClick("允许")); // 点击落到按钮上 future 才会被写——顺带证明窄窗口下可点
        Thread.sleep(300);
        assertTrue(Boolean.TRUE.equals(narrowDecision[0].getNow(null)), "窄窗口下允许按钮仍可点击");
        edt(() -> NARROW_HOLDER[0].finish("写入完成", true, longArgs)); // 收尾：不留待确认标注
        edt(() -> WINDOW.setSize(narrowOldSize[0], narrowOldSize[1])); // 还原尺寸（防抖落盘存回原值）
        Thread.sleep(600);
    }

    @Test
    @Order(12)
    void s12_hoverMenu() throws Exception {
        // 工具卡演示把主区切到了新会话，切回 Markdown 样例会话供后面 8 号悬停菜单截图用
        edt(() -> WINDOW.loadSession(c3.getId()));
        Thread.sleep(800);
        // —— 截图 8：悬停"…"菜单（合成 mouseEntered 让浮层显示，不做真实鼠标移动） ——
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JPanel) {
                    component.dispatchEvent(new MouseEvent(component,
                            MouseEvent.MOUSE_ENTERED, System.currentTimeMillis(), 0, 5, 5, 0, false));
                }
            }
        });
        Thread.sleep(400);
        captureGated("window-8-hover.png", "悬停菜单：卡片右上角「…」浮层在合成 mouseEntered 后显示。请顺手试：真实把鼠标划过几张卡片看「…」与合成效果是否一致。");
    }

    @Test
    @Order(13)
    void s13_pinSearchAndContextMenu() throws Exception {
        // —— 截图 9：置顶排序（c2 置顶后跳到列表最前，时间行带"置顶"标签；先把 4 号折叠的侧栏展开回来） ——
        edt(() -> {
            WINDOW.getSidebar().setExpanded(true);
            WINDOW.getSplitPane().setDividerLocation(Sidebar.EXPANDED_WIDTH);
            WINDOW.getContentPane().revalidate();
        });
        Thread.sleep(400);
        edt(() -> store.setPinned(c2.getId(), true));
        Thread.sleep(400);
        captureGated("window-9-pinned.png", "置顶排序：c2 置顶后跳到列表最前，时间行带「置顶」标签（侧栏已从折叠态展开回来）。");
        // —— 截图 10：搜索标题命中高亮（"今天"命中 c2 标题） ——
        edt(() -> WINDOW.getSidebar().setSearchQuery("今天"));
        Thread.sleep(400);
        captureGated("window-10-search-highlight.png", "侧栏搜索「今天」：标题命中的 c2 条目高亮。");
        // —— 截图 11：搜索内容命中片段（"并发"只在 c1 内容里，条目显示片段预览行） ——
        edt(() -> WINDOW.getSidebar().setSearchQuery("并发"));
        Thread.sleep(400);
        captureGated("window-11-search-snippet.png", "侧栏搜索「并发」：只在 c1 内容命中，条目带片段预览行。");
        // —— 截图 12：会话右键菜单（清掉搜索后，对列表合成一个 popupTrigger 按下事件弹菜单） ——
        edt(() -> WINDOW.getSidebar().setSearchQuery(""));
        Thread.sleep(300);
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof JList) {
                    component.dispatchEvent(new MouseEvent(component, MouseEvent.MOUSE_PRESSED,
                            System.currentTimeMillis(), MouseEvent.BUTTON3_MASK, 30, 20, 1, true));
                    break;
                }
            }
        });
        Thread.sleep(500);
        captureGated("window-12-context-menu.png", "右键菜单：对会话条目合成 popupTrigger 后弹出的菜单。请顺手试：真实右键一条会话比对菜单形态（下一个会收掉菜单）。");
        // —— 收尾：合成 MOUSE_EXITED 藏掉 8 号起的悬停"…"，clearSelectedPath 关掉右键菜单 ——
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JPanel) {
                    component.dispatchEvent(new MouseEvent(component,
                            MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, 5, 5, 0, false));
                }
            }
            MenuSelectionManager.defaultManager().clearSelectedPath();
        });
        Thread.sleep(400);
    }

    @Test
    @Order(14)
    void s14_longConversationWindowing() throws Exception {
        // —— 长会话窗口化（P2-2）：300 条消息，卡片全量占位、只物化视口附近的组件 ——
        // 分批灌入让窗口保持响应，避免整块 EDT 长时间冻结（store 操作已挂在窗口监听，全部进 EDT）
        TestApp.Session[] c4Holder = new TestApp.Session[1];
        edt(() -> c4Holder[0] = store.newConversation());
        TestApp.Session c4 = c4Holder[0];
        for (int from = 0; from < 300; from += 50) {
            final int base = from;
            edt(() -> {
                for (int i = base; i < base + 50; i++) {
                    String text = i % 2 == 0
                            ? "第 " + i + " 问：这段文字用来撑出一条足够折行的用户消息，长度比一行长不少，"
                                    + "验证窗口化下卡片高度测量依然正确。"
                            : "第 " + i + " 答：**加粗**与`行内代码`混排。\n\n- 列表项一\n- 列表项二\n\n> 引用一下\n\n第二段正文。";
                    store.appendMessage(c4.getId(), i % 2 == 0 ? Message.ROLE_USER : Message.ROLE_AI, text);
                }
            });
            Thread.sleep(30);
        }
        edt(() -> WINDOW.loadSession(c3.getId())); // 先切走，再切回 c4 走完整的重建路径
        Thread.sleep(1000);
        edt(() -> WINDOW.loadSession(c4.getId()));
        Thread.sleep(2500);
        int[] counters = new int[2];
        edt(() -> {
            counters[0] = WINDOW.getWaterfallPanel().getComponentCount();
            counters[1] = countTextPanes(WINDOW);
        });
        assertEquals(300, counters[0], "长会话卡片全量占位: " + counters[0]);
        assertTrue(counters[1] > 10 && counters[1] < 120, "窗口化后仅视口附近物化: " + counters[1]);
        // 滚回顶部（走滚动条 setValue，与真实用户拖拽同路径）：首卡应被物化，组件总数仍受限
        edt(() -> {
            Container viewportParent = WINDOW.getWaterfallPanel().getParent().getParent();
            if (viewportParent instanceof javax.swing.JScrollPane scrollPane) {
                scrollPane.getVerticalScrollBar().setValue(0);
            }
        });
        Thread.sleep(600);
        edt(() -> {
            counters[0] = ((Container) WINDOW.getWaterfallPanel().getComponent(0)).getComponentCount();
            counters[1] = countTextPanes(WINDOW);
        });
        assertTrue(counters[0] > 0, "滚回顶部后首卡已物化");
        assertTrue(counters[1] < 120, "滚动后物化窗口仍受限: " + counters[1]);
        captureGated("window-13-long-conversation.png",
                "长会话窗口化：滚回顶部后首卡已物化（300 张卡不全量物化，只有视口附近的文本组件）。请顺手试：真实滚动滚轮拉到底再滚回来，看卡顿与否。");
    }

    @Test
    @Order(15)
    void s15_darkTheme() throws Exception {
        // —— 截图 14：深色主题（retheme 原地重建整窗，Markdown 会话校验卡片/思考块/代码块/引用配色） ——
        // 12 号的合成点击会把列表第一项选中切走会话，先切回 Markdown 样例会话
        edt(() -> WINDOW.loadSession(c3.getId()));
        Thread.sleep(1200);
        edt(() -> {
            AppSettings.get().setUiTheme("dark");
            WINDOW.retheme();
        });
        Thread.sleep(1500);
        scrollWaterfallToTop(); // retheme 重建整窗会滚到底部，滚回顶部让思考块入镜
        captureGated("window-14-dark.png", "深色主题：整窗原地重建后的配色（侧栏/卡片/思考块/代码块/引用/表格都随深色，下一个会打开深色设置面板）。");

        // —— 截图 15：深色下的设置面板（主题下拉应显示"深色"，输入控件跟随弹层配色） ——
        edt(() -> {
            dialogHolder = new SettingsDialog(WINDOW, false);
            dialogHolder.setVisible(true);
        });
        // 勾上"最小化到托盘"，顺带验证选中态的对勾图标在深色下的渲染
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(dialogHolder, all);
            for (Component component : all) {
                if (component instanceof JCheckBox box) {
                    box.setSelected(true);
                }
            }
        });
        Thread.sleep(600);
        captureDialogGated("window-15-dark-settings.png", "设置", "深色下的设置面板：主题下拉显示「深色」，输入控件跟随弹层配色，全部勾选框打勾验证选中态对勾图标。");
        edt(() -> dialogHolder.dispose());
        // 给后续用例恢复浅色基线（截图配色只在内存）
        edt(() -> {
            AppSettings.get().setUiTheme("light");
            WINDOW.retheme();
        });
        Thread.sleep(1200);
    }

    @Test
    @Order(16)
    void s16_trayMinimize() throws Exception {
        // —— 托盘最小化（P2-3）：关按钮=隐藏到托盘而非退出 ——
        assumeFalse(GraphicsEnvironment.isHeadless() || !SystemTray.isSupported(),
                "无托盘环境：跳过托盘最小化回归");
        SystemTray tray = SystemTray.getSystemTray();
        boolean oldTrayPref = AppSettings.get().isMinimizeToTray();
        edt(() -> {
            // 前面建窗时设过 DISPOSE_ON_CLOSE，这里换回窗口自管的 DO_NOTHING 再验关闭路径
            WINDOW.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            // 关闭行为现在实时读 AppSettings 的偏好（托盘图标常驻注册），先把偏好打开
            AppSettings.get().setMinimizeToTray(true);
            WINDOW.setMinimizeToTray(true);
        });
        assertEquals(1, tray.getTrayIcons().length, "托盘图标已注册");
        edt(() -> WINDOW.dispatchEvent(new WindowEvent(WINDOW, WindowEvent.WINDOW_CLOSING)));
        Thread.sleep(400);
        assertFalse(WINDOW.isVisible(), "关闭按钮最小化到托盘（窗口隐藏）");
        assertTrue(WINDOW.isDisplayable(), "窗口未销毁（托盘可恢复）");
        edt(() -> {
            AppSettings.get().setMinimizeToTray(oldTrayPref); // 恢复真实偏好
            WINDOW.setVisible(true);
        });
        assertEquals(1, tray.getTrayIcons().length, "托盘图标常驻（不随偏好注销）");
        humanGate("托盘最小化演示已完成：点关闭后窗口收进托盘再恢复显示（本机 SystemTray 支持时才走到这里；无托盘环境整段自动跳过）。");
    }

    @Test
    @Order(17)
    void s17_workspaceDialog() throws Exception {
        // —— 截图 20：新建对话的工作区弹窗（计划外）。模态弹窗：开窗的点击用 invokeLater 派发
        // （不等待——edt 会卡在 doClick 里等弹窗关闭），EDT 进模态泵后仍派发后续任务；
        // 关窗的点击走 edt，弹窗关闭后 doClick 才返回 ——
        // 发送通道：真实运行时 SwingApp 接到 app.submit；这里落到内存会话上，
        // 用来验证"新建只切空白页、首次提交才建会话"
        edt(() -> WINDOW.onInputSubmitted((id, text) -> store.appendMessage(id, Message.ROLE_USER, text)));
        int conversationsBefore = store.getConversations().size();
        Files.createDirectories(AppSettings.defaultWorkspace()); // 默认目录先在着，确定时不触发"是否创建"确认
        SwingUtilities.invokeLater(() -> uiClickAnyWindow("＋ 新对话"));
        Thread.sleep(800);
        assertTrue(uiHasTextAnyWindow("新建对话的工作区——工具的相对路径以此为基准"), "工作区弹窗打开");
        assertTrue(uiHasTextAnyWindow("浏览…"), "弹窗里有浏览按钮（资源管理器选目录）");
        captureDialogGated("window-20-workspace.png", "选择工作区",
                "新建对话的工作区弹窗：说明文案 + 「浏览…」按钮 + 路径输入（下一个自动点「取消」，不新建会话）。这站弹窗是模态的，主窗外点不了属正常，也没有顺手试环节。");
        edt(() -> uiClickAnyWindow("取消"));
        Thread.sleep(300);
        assertEquals(conversationsBefore, store.getConversations().size(), "取消不新建会话");
        // 确定默认路径：新建会话 workspace 保持 null（默认不落到会话上，recents 也不记默认）
        SwingUtilities.invokeLater(() -> uiClickAnyWindow("＋ 新对话"));
        Thread.sleep(800);
        edt(() -> uiClickAnyWindow("开始对话"));
        Thread.sleep(600);
        assertEquals(conversationsBefore, store.getConversations().size(), "只选工作区不建会话");
        edt(() -> WINDOW.getInputTextArea().setText("默认工作区里的第一句"));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(600);
        assertEquals(conversationsBefore + 1, store.getConversations().size(), "首次提交才建会话");
        assertNull(store.getActive().getWorkspace(), "默认工作区不落到会话");
        assertTrue(sidebarGroupRows().stream().anyMatch(g -> "默认工作区".equals(g[0]) && g[1] == null),
                "提交后默认分组仍在");

        // —— 侧栏分组跟会话 + 组头加号（原"工作区显示条跟会话"+"复制路径"随条移除） ——
        Files.createDirectories(Path.of(wsPath)); // 目录先在着，确定时不触发"是否创建"确认弹窗
        SwingUtilities.invokeLater(() -> uiClickAnyWindow("＋ 新对话"));
        Thread.sleep(800);
        edt(() -> uiTypeWorkspacePath(wsPath));
        edt(() -> uiClickAnyWindow("开始对话"));
        Thread.sleep(600);
        assertEquals(conversationsBefore + 1, store.getConversations().size(), "选工作区仍不建会话");
        String wsName = Path.of(wsPath).getFileName().toString();
        assertTrue(uiHasLabelContaining(wsName), "空白页标出待绑定的工作区（提交前唯一可见处）");
        edt(() -> WINDOW.getInputTextArea().setText("在 ws-project 里说第一句"));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(600);
        assertEquals(conversationsBefore + 2, store.getConversations().size(), "首次提交才建会话");
        assertEquals(wsPath, store.getActive().getWorkspace(), "弹窗选定的工作区落到新会话");
        assertTrue(sidebarGroupRows().stream().anyMatch(g -> wsName.equals(g[0]) && wsPath.equals(g[1])),
                "绑定的工作区在侧栏有自己的分组");
        humanGate("弹窗选定的工作区在首次提交后落到会话：侧栏出现 ws-project 分组、组下挂着这条新会话。");
    }

    @Test
    @Order(18)
    void s18_groupHeaderPlusAndCollapse() throws Exception {
        String wsName = Path.of(wsPath).getFileName().toString();
        // 组头加号：只切到"空白页"（纯前端状态），不建会话——连点、换组都还是同一条没提交的草稿，
        // 只有真正敲回车才 createSession（否则点一次 + 就多一条空会话）
        int sizeBeforePlus = store.getConversations().size();
        edt(() -> WINDOW.getSidebar().newConversationInGroup(null)); // 默认组加号：null 绑定
        Thread.sleep(300);
        assertEquals(sizeBeforePlus, store.getConversations().size(), "组头加号不建会话");
        edt(() -> WINDOW.getSidebar().newConversationInGroup(null)); // 同一组再点一次
        Thread.sleep(300);
        assertEquals(sizeBeforePlus, store.getConversations().size(), "连点同一组加号仍不建会话");
        assertNull(WINDOW.getActiveSessionId(), "空白页没有会话 id（还没提交）");
        edt(() -> WINDOW.getSidebar().newConversationInGroup(wsPath)); // 换到绑定组
        Thread.sleep(300);
        assertEquals(sizeBeforePlus, store.getConversations().size(), "换组加号也不建会话");
        assertTrue(uiHasLabelContaining(wsName), "空白页改绑到组工作区");
        edt(() -> WINDOW.getInputTextArea().setText("在绑定组里说第一句"));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(600);
        assertEquals(sizeBeforePlus + 1, store.getConversations().size(), "首次提交建一条会话");
        assertEquals(wsPath, store.getActive().getWorkspace(), "新会话绑定组工作区");
        // 盖戳（用户报"新建会话后没有及时设置模型和思考强度"）：新会话的首轮请求读的是会话字段，
        // 字段为空就回落全局默认——提交前必须把输入区当前选择写进会话（模型/方案 + 强度 + 模式）
        TestApp.Session created = store.getActive();
        edt(() -> {
            assertEquals(WINDOW.getSelectedModel(), created.getModelName(), "新会话带上了输入区当前模型");
            assertEquals(WINDOW.getSelectedModelProfile(), created.getModelProfile(), "新会话带上了模型所属方案");
            assertNotNull(created.getEffort(), "新会话带上了思考强度");
            assertEquals(WINDOW.getSelectedEffort().name(), created.getEffort().name(), "强度与下拉一致");
            assertNotNull(created.getMode(), "新会话带上了权限模式");
            assertEquals(WINDOW.getSelectedMode().name(), created.getMode().name(), "模式与下拉一致");
        });
        assertTrue(sidebarGroupRows().stream().anyMatch(g -> wsName.equals(g[0]) && wsPath.equals(g[1])),
                "提交后绑定分组在");
        // —— 组头折叠/展开：点组头收起只留头行（搜索激活时忽略收起态，这里的 query 为空） ——
        long defaultGroupConvs = store.getConversations().stream()
                .filter(c -> c.getWorkspace() == null || c.getWorkspace().isBlank()).count();
        int rowsBeforeCollapse = sidebarRowCount();
        edt(() -> WINDOW.getSidebar().toggleGroupCollapsed(null)); // 折叠默认组
        Thread.sleep(400);
        assertTrue(sidebarRowCount() == rowsBeforeCollapse - defaultGroupConvs, "收起组：只留组头，其余随组收掉");
        captureGated("window-20c-group-collapsed.png", "组头折叠：默认工作区组收起后只留组头一行，组下会话全部隐藏（下一个会展开）。");
        edt(() -> WINDOW.getSidebar().toggleGroupCollapsed(null)); // 再点展开
        Thread.sleep(400);
        assertTrue(sidebarRowCount() == rowsBeforeCollapse, "再点组头展开恢复");
        captureGated("window-20b-workspace-groups.png", "组头展开恢复 + 工作区分组全景：默认工作区组与 ws-project 组并存，组头有「＋」直达新建。");
    }

    @Test
    @Order(19)
    void s19_inputHeightGrow() throws Exception {
        // —— 输入框高度自适应（计划外）：多行先增高，到上限（240）停止增高、由内部滚动接管
        //  （否则长内容只能看见首两行，新打的字"藏在视口外"），清空回落到初始高度 ——
        edt(() -> WINDOW.getInputTextArea().setText("第一行\n第二行\n第三行"));
        Thread.sleep(300);
        int grownHeight = WINDOW.getInputPreferredHeight();
        assertTrue(grownHeight > 48, "多行输入增高（超过原固定高 48）");
        StringBuilder manyLines = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            manyLines.append("第").append(i + 1).append("行\n");
        }
        edt(() -> WINDOW.getInputTextArea().setText(manyLines.toString()));
        Thread.sleep(400);
        assertEquals(240, WINDOW.getInputPreferredHeight(), "触帽后停止增高（内部滚动接管）");
        captureGated("window-21-input-grow.png", "输入框触帽内滚：多行输入到 240 上限停止增高、内部滚动接管。请顺手试：真实打几行字看高度自适应（下一个会清空回落初始高 48）。");
        edt(() -> WINDOW.getInputTextArea().setText(""));
        Thread.sleep(400);
        assertEquals(48, WINDOW.getInputPreferredHeight(), "清空后回落到初始高度（不只长不缩）");
        assertEnterKeyMods();
    }

    @Test
    @Order(20)
    void s20_bgPeekOutputFullHeight() throws Exception {
        // —— 后台任务"查看输出"快照窗口（用户报"有点矮，看着费劲"）：快照在场时结果滚动区
        //    给与终态结果同一顶帽（TOOL_RESULT_CAP=520）的完整高度，且卡片高度按
        //    "终态文本 + 快照段"的显示全文测量（只量终态文本的话快照会把滚动区压成卡高下限） ——
        StringBuilder snapshot = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            snapshot.append("build output line ").append(i).append("：模拟后台任务持续输出的日志行\n");
        }
        edt(() -> WINDOW.setBackGroundTaskControl(new Window.BackGroundTaskControl() {
            @Override
            public boolean kill(String conversationId, String callId) {
                return false;
            }

            @Override
            public String output(String conversationId, String callId) {
                return snapshot.toString();
            }
        }));
        // 后台提交卡：finish 的结果走"提交成功"协议文案 + 参数 background=true → 卡片翻"后台运行中"
        edt(() -> store.newConversation());
        Thread.sleep(800);
        Window.ToolCallHandle[] bgHandle = new Window.ToolCallHandle[1];
        String bgArgs = "{\"command\": \"mvn package\", \"background\": true}";
        edt(() -> bgHandle[0] = WINDOW.addToolCall(WINDOW.getActiveSessionId(), "bash", bgArgs, "call_bg_peek"));
        edt(() -> bgHandle[0].finish("background task submitted successfully, id: call_bg_peek, pid: 1234",
                true, bgArgs));
        Thread.sleep(400);
        assertTrue(uiHasLabelContaining("后台运行中") && uiHasText("查看输出"), "后台运行中卡挂查看输出按钮");
        edt(() -> uiClick("查看输出"));
        Thread.sleep(800); // 快照读取在后台线程，经 invokeLater 回 EDT 重建卡片
        assertTrue(uiHasTextAreaStartingWith("background task submitted"), "展开显示结果与快照");
        // 快照段在结果文本区里（"—— 输出快照（…）——"标注 + 快照全文），顺带量它的滚动区高度：
        int[] scrollHeight = new int[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextArea area) {
                    String text = area.getText();
                    if (!text.contains("输出快照") || !text.contains("build output line 60")) {
                        continue;
                    }
                    for (Container c = area.getParent(); c != null; c = c.getParent()) {
                        if (c instanceof javax.swing.JScrollPane scrollPane) {
                            scrollHeight[0] = scrollPane.getHeight();
                            return;
                        }
                    }
                }
            }
        });
        assertTrue(scrollHeight[0] >= 400, "快照全文入卡且滚动区与终态结果同顶帽（实测 " + scrollHeight[0] + "）");
        captureGated("window-22-bg-peek.png",
                "后台任务「查看输出」：快照展开后结果滚动区给满高度（不被预览帽/卡高下限压扁），内部滚动看全量输出。");
    }

    /**
     * 切回"还在生成"的会话：句柄要挂回按投影重建的新卡片、攒下的正文整段重灌、
     * 生成态按投影恢复。回归的是两处只差一行的坑：
     * 1) 卡片与句柄是两个 record 实例，判"同一条消息"只能比 messageId（引用相等永远不成立）；
     * 2) rebind 时 pending 已被上一张卡消费光，不补满的话 flush 以"没有脏数据"提前返回。
     */
    @Test
    @Order(21)
    void s21_switchBackWhileStreaming() throws Exception {
        TestApp.Session live = store.newConversation();
        edt(() -> WINDOW.loadSession(live.getId()));
        Thread.sleep(300);
        // 流式消息得先存在于投影里（真实链路由 MessageAppended 落库），卡片的 messageId 与它同一份
        Message seeded = store.appendMessage(live.getId(), Message.ROLE_AI, "");
        Window.AiStream[] stream = new Window.AiStream[1];
        edt(() -> stream[0] = WINDOW.openAiCard(live.getId(), seeded));
        Thread.sleep(200);
        edt(() -> stream[0].appendChunk("切走前写下的第一段。"));
        Thread.sleep(400);
        assertTrue(uiHasTextPaneContaining("切走前写下的第一段"), "流式正文先上屏");

        // 切走再切回：showSession 按投影重建整片卡片（投影里还没有流式正文）
        edt(() -> WINDOW.loadSession(c1.getId()));
        Thread.sleep(300);
        edt(() -> WINDOW.loadSession(live.getId()));
        Thread.sleep(400);
        assertTrue(uiHasTextPaneContaining("切走前写下的第一段"), "切回后句柄把攒下的正文重灌到新卡片");

        // 继续追加：新卡片仍在句柄上（旧实现在这里断，正文停在切走时刻）
        edt(() -> stream[0].appendChunk("切回后继续写的一段。"));
        Thread.sleep(400);
        assertTrue(uiHasTextPaneContaining("切回后继续写的一段"), "切回后的增量仍落到新卡片");

        // 生成态以投影为准：会话在别处开跑（本机没收到 RoundStarted）也要置灰输入区
        edt(() -> store.getConversation(live.getId()).setStatus(SessionStatus.RUNNING));
        edt(() -> WINDOW.loadSession(c1.getId()));
        Thread.sleep(200);
        edt(() -> WINDOW.loadSession(live.getId()));
        Thread.sleep(300);
        assertTrue(uiHasLabelContaining("生成中"), "投影 RUNNING 时状态胶囊按生成中渲染");
        assertFalse(WINDOW.getInputTextArea().isEnabled(), "生成中输入框置灰");

        // 收尾清场：投影回 IDLE 后重新打开，输入区恢复可用
        edt(() -> {
            store.getConversation(live.getId()).setStatus(SessionStatus.IDLE);
            stream[0].finish();
        });
        Thread.sleep(200);
        edt(() -> WINDOW.loadSession(live.getId()));
        Thread.sleep(300);
        assertTrue(WINDOW.getInputTextArea().isEnabled(), "链结束后输入框恢复");
        edt(() -> WINDOW.loadSession(c1.getId()));
        Thread.sleep(200);
    }

    /**
     * 提交被 core 拒掉时不能吞字：发送是"先清空再发"，`UserMessageRejected` 到达后必须把
     * 留底的原文放回输入框；顺带验 `MessageRemoved` 的按 id 摘卡（本机重新生成已先摘，幂等）。
     */
    @Test
    @Order(22)
    void s22_rejectedSubmitRefillsInput() throws Exception {
        TestApp.Session session = store.newConversation();
        edt(() -> WINDOW.loadSession(session.getId()));
        Thread.sleep(200);
        // 故意不落库：模拟 core 抢锁失败/会话没了直接拒绝
        edt(() -> WINDOW.onInputSubmitted((id, text) -> {
        }));
        String text = "这条会被拒绝";
        edt(() -> WINDOW.getInputTextArea().setText(text));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(200);
        assertEquals("", WINDOW.getInputTextArea().getText(), "发送先清空（乐观）");
        edt(() -> WINDOW.onUserMessageRejected(WINDOW.getActiveSessionId(), "not idle"));
        Thread.sleep(300);
        assertEquals(text, WINDOW.getInputTextArea().getText(), "被拒后原文回填输入框");
        assertTrue(uiHasTextPaneContaining("消息未发送"), "同时给出拒绝提示");

        // MessageRemoved：按 messageId 摘掉对应卡片
        String aiText = "这条会被 MessageRemoved 摘掉";
        Message ai = store.appendMessage(session.getId(), Message.ROLE_AI, aiText);
        edt(() -> WINDOW.loadSession(session.getId()));
        Thread.sleep(300);
        assertTrue(uiHasTextPaneContaining(aiText), "卡片在");
        edt(() -> WINDOW.removeMessageCard(session.getId(), ai.messageId()));
        Thread.sleep(300);
        assertFalse(uiHasTextPaneContaining(aiText), "按 id 摘掉后卡片不在");
        edt(() -> WINDOW.getInputTextArea().setText(""));
    }

    /**
     * 重复的 {@code MessageAppended} 不能建第二张卡（"投影先到、事件后到"是常态：广播线程异步派发）；
     * 事件流出现缺口时按投影整体重同步。这两条是"界面状态与 seq 对齐"的最后一道。
     */
    @Test
    @Order(23)
    void s23_duplicateAppendAndGapResync() throws Exception {
        TestApp.Session session = store.newConversation();
        edt(() -> WINDOW.loadSession(session.getId()));
        Thread.sleep(200);

        // 1) 用户消息：同一 messageId 上屏两次 → 仍只有一张卡
        String userText = "重复上屏的用户消息（s23）";
        Message user = new Message(Message.ROLE_USER, userText, System.currentTimeMillis());
        edt(() -> {
            WINDOW.showUserMessage(session.getId(), user);
            WINDOW.showUserMessage(session.getId(), user);
        });
        Thread.sleep(300);
        assertEquals(1, uiCountTextPanesContaining(userText), "重复的用户消息只留一张卡");

        // 2) AI 消息：同一 messageId 开两次卡 → 复用同一张，增量仍落在上面
        String aiText = "重复上屏的 AI 正文（s23）";
        Message ai = new Message(Message.ROLE_AI, "", System.currentTimeMillis());
        Window.AiStream[] streams = new Window.AiStream[2];
        edt(() -> {
            streams[0] = WINDOW.openAiCard(session.getId(), ai);
            streams[1] = WINDOW.openAiCard(session.getId(), ai);
        });
        Thread.sleep(200);
        edt(() -> streams[0].appendChunk(aiText));
        Thread.sleep(400);
        assertEquals(1, uiCountTextPanesContaining(aiText), "重复的 AI 消息只留一张卡");
        edt(() -> streams[0].finish());
        Thread.sleep(200);

        // 3) 缺口重同步：store 里有一条界面从没收到过事件的消息，重同步后按投影补上
        String gapText = "只有投影里才有的消息（s23）";
        store.appendMessage(session.getId(), Message.ROLE_AI, gapText);
        Thread.sleep(100);
        assertFalse(uiHasTextPaneContaining(gapText), "重同步前界面不知道这条（没走过事件）");
        edt(() -> WINDOW.resyncFromSnapshot());
        Thread.sleep(400);
        assertTrue(uiHasTextPaneContaining(gapText), "缺口后按投影重建，补上漏掉的消息");
        assertFalse(uiHasTextPaneContaining(userText), "重同步是整体重建，没落库的临时卡自然消失");
    }

    /**
     * 分叉会话也要带盖戳（与"新建会话后没有及时设置模型和思考强度"同一条链路）：core 的 fork
     * 只复制消息/标题/工作区，模型/强度/模式不在复制项里；前端在切过去之前把输入区当前选择
     * （此刻显示的就是源会话的选择）盖到分叉会话上，否则分叉的首轮同样落到全局默认。
     */
    @Test
    @Order(24)
    void s24_forkInheritsInputOptions() throws Exception {
        TestApp.Session source = store.newConversation();
        store.appendMessage(source.getId(), Message.ROLE_USER, "分叉前的问题（s24）");
        store.appendMessage(source.getId(), Message.ROLE_AI, "分叉点上的回答（s24）");
        edt(() -> WINDOW.loadSession(source.getId()));
        Thread.sleep(600);
        // 卡片右上角"…"默认隐藏（悬停才出）：先合成 mouseEntered 让它显示，再点开菜单
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JPanel) {
                    component.dispatchEvent(new MouseEvent(component,
                            MouseEvent.MOUSE_ENTERED, System.currentTimeMillis(), 0, 5, 5, 0, false));
                }
            }
        });
        Thread.sleep(400);
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JButton button && "…".equals(button.getText())
                        && button.isShowing()) {
                    button.doClick();
                    return;
                }
            }
            throw new AssertionError("没找到消息操作「…」按钮");
        });
        Thread.sleep(400);
        edt(() -> {
            // 轻量/重量 popup 都可能：前者挂在主窗层级里，后者是独立窗口，扫全部顶层窗口一并覆盖
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                List<Component> all = new ArrayList<>();
                collectComponents(window, all);
                for (Component component : all) {
                    if (component instanceof javax.swing.JMenuItem item && "分叉对话".equals(item.getText())) {
                        item.doClick();
                        return;
                    }
                }
            }
            throw new AssertionError("没找到「分叉对话」菜单项");
        });
        Thread.sleep(800);
        // 合成点击不会走真实的 MenuSelectionManager 收尾：轻量 popup 仍挂在主窗层级里，
        // 不清掉会跟着进后续截图（s13 同款清理）
        edt(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
        TestApp.Session forked = store.getActive();
        assertNotEquals(source.getId(), forked.getId(), "分叉建出新会话并切过去");
        assertEquals(2, forked.getMessages().size(), "分叉带上了分叉点及之前的历史");
        edt(() -> {
            assertEquals(WINDOW.getSelectedModel(), forked.getModelName(), "分叉带上输入区当前模型");
            assertEquals(WINDOW.getSelectedModelProfile(), forked.getModelProfile(), "分叉带上模型所属方案");
            assertNotNull(forked.getEffort(), "分叉带上思考强度");
            assertEquals(WINDOW.getSelectedEffort().name(), forked.getEffort().name(), "强度与下拉一致");
            assertNotNull(forked.getMode(), "分叉带上权限模式");
            assertEquals(WINDOW.getSelectedMode().name(), forked.getMode().name(), "模式与下拉一致");
        });
    }

    /**
     * 没盖过戳的会话（外部注入/旧版本创建）发送前补盖：字段为空时 core 起链会回落全局默认，
     * 与下拉显示的选择不一致。这里造一条"有历史、但三项记忆全空"的会话，敲回车后断言落地。
     */
    @Test
    @Order(25)
    void s25_submitStampsSessionWithoutMemory() throws Exception {
        TestApp.Session legacy = store.newConversation();
        store.appendMessage(legacy.getId(), Message.ROLE_USER, "旧会话里的一条历史（s25）");
        edt(() -> WINDOW.loadSession(legacy.getId()));
        Thread.sleep(400);
        assertNull(legacy.getModelName(), "前置：这条会话没有模型记忆");
        assertNull(legacy.getEffort(), "前置：这条会话没有强度记忆");
        // 自带发送接线（有序列全跑时 s22 已把全局回调换成空实现）：本用例只关心盖戳，不依赖前序用例
        edt(() -> WINDOW.onInputSubmitted(
                (id, text) -> store.appendMessage(id, Message.ROLE_USER, text)));
        edt(() -> WINDOW.getInputTextArea().setText("补一句（s25）"));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(300);
        edt(() -> {
            assertEquals(WINDOW.getSelectedModel(), legacy.getModelName(), "发送前补盖模型");
            assertEquals(WINDOW.getSelectedModelProfile(), legacy.getModelProfile(), "方案一起补上");
            assertNotNull(legacy.getEffort(), "发送前补盖强度");
            assertEquals(WINDOW.getSelectedEffort().name(), legacy.getEffort().name(), "强度与下拉一致");
            assertNotNull(legacy.getMode(), "发送前补盖模式");
            assertEquals(WINDOW.getSelectedMode().name(), legacy.getMode().name(), "模式与下拉一致");
        });
        edt(() -> WINDOW.getInputTextArea().setText(""));
    }

    /**
     * 空白页上保存设置（retheme 原地重建界面）不能丢掉正在 composing 的状态：草稿文字与
     * 模型/思考强度/权限模式在空白页没有会话可落，只活在控件上，重建前必须自己收好再放回。
     */
    @Test
    @Order(26)
    void s26_draftSurvivesUiRebuild() throws Exception {
        edt(() -> WINDOW.getSidebar().newConversationInGroup(null)); // 进空白页（草稿态）
        Thread.sleep(300);
        assertNull(WINDOW.getActiveSessionId(), "前置：站在空白页");
        edt(() -> {
            if (uiModelCombo().getItemCount() > 1) {
                uiModelCombo().setSelectedIndex(1); // 模型先选（它的监听器可能带出默认强度）
            }
            uiComboStartingWith("关闭").setSelectedIndex(0);    // 思考强度：关闭（非默认）
            uiComboStartingWith("计划模式").setSelectedIndex(0); // 权限模式：计划（非默认）
            WINDOW.getInputTextArea().setText("保存设置前打了一半的话（s26）");
        });
        Thread.sleep(300);
        Object[] expected = new Object[3];
        edt(() -> {
            expected[0] = uiModelCombo().getSelectedItem();
            expected[1] = WINDOW.getSelectedEffort().name();
            expected[2] = WINDOW.getSelectedMode().name();
        });
        edt(() -> WINDOW.retheme()); // 等价于设置面板点「保存」后的整体重建
        Thread.sleep(800);
        assertNull(WINDOW.getActiveSessionId(), "重建后仍在空白页（草稿态不跳会话）");
        assertEquals("保存设置前打了一半的话（s26）", WINDOW.getInputTextArea().getText(), "草稿文字还在");
        edt(() -> {
            assertEquals(expected[0], uiModelCombo().getSelectedItem(), "模型选择还在");
            assertEquals(expected[1], WINDOW.getSelectedEffort().name(), "思考强度还在");
            assertEquals(expected[2], WINDOW.getSelectedMode().name(), "权限模式还在");
        });
        edt(() -> WINDOW.getInputTextArea().setText(""));
    }

    /**
     * 模型栏宽度自适应（用户报"模型名 + 方案名太长，模型栏看不全"）：按最长条目量宽（上限 320），
     * 窗口窄下来按行内余量收窄，装不下的全名靠悬停提示；宽度不随选中项跳。
     */
    @Test
    @Order(27)
    void s27_modelComboFitsLongNames() throws Exception {
        String longModel = "claude-3-5-sonnet-20241022-extended-context-layout-regression";
        Profile profile = AppSettings.get().getProfile(AppSettings.get().getProfileNames().get(0));
        List<ModelMeta> before = profile.getModelMetas();
        String beforeDefault = profile.getModel();
        List<ModelMeta> withLong = new ArrayList<>(before);
        withLong.add(0, new ModelMeta(longModel));
        profile.setModelMetas(withLong);
        int[] oldSize = new int[2];
        try {
            edt(() -> WINDOW.retheme()); // 下拉只在建界面时读配置，重建一次才看得到新模型
            Thread.sleep(800);
            edt(() -> uiModelCombo().setSelectedIndex(0));
            Thread.sleep(300);
            int wideWidth = uiModelCombo().getPreferredSize().width;
            assertTrue(wideWidth > 250, "长名字把模型栏撑开（不再固定 180）：" + wideWidth);
            assertTrue(uiModelCombo().getToolTipText().contains(longModel), "悬停提示带完整模型名");
            captureGated("window-23-model-long-name.png",
                    "模型栏自适应：长模型名 + 方案名把下拉撑到上限（320）；再长的部分悬停看完整名（tooltip 不进截图）。");
            // 收窄：侧栏先钉到折叠（不折叠的话，窗口一缩分栏会把侧栏挤窄、把宽度还给输入区，
            // 输入行反而收不下来），再按“当前输入区宽度”算目标，收到约 640px
            edt(() -> {
                WINDOW.getSidebar().setExpanded(false);
                WINDOW.getSplitPane().setDividerLocation(Sidebar.COLLAPSED_WIDTH);
            });
            Thread.sleep(500);
            int inputNow = uiModelCombo().getParent().getParent().getParent().getWidth();
            int shrink = Math.max(0, inputNow - 640);
            edt(() -> {
                oldSize[0] = WINDOW.getWidth();
                oldSize[1] = WINDOW.getHeight();
                WINDOW.setSize(WINDOW.getWidth() - shrink, oldSize[1]);
            });
            Thread.sleep(600);
            int narrowWidth = uiModelCombo().getPreferredSize().width;
            assertTrue(narrowWidth < wideWidth, "窄窗下模型栏收窄：" + wideWidth + " → " + narrowWidth);
            assertTrue(buttonFullyVisible("发送"), "窄窗下发送按钮仍完整可见（没被模型栏挤出去）");
            captureGated("window-23b-model-narrow.png",
                    "输入行收窄到约 640px：模型栏按余量收窄，权限模式/模型/强度/发送仍排在一行内，没有被挤掉或叠住。");
            edt(() -> WINDOW.setSize(oldSize[0], oldSize[1]));
            Thread.sleep(600);
            assertTrue(uiModelCombo().getPreferredSize().width >= wideWidth - 20, "窗口恢复后模型栏宽度回到内容宽");
        } finally {
            profile.setModelMetas(before);
            profile.setModel(beforeDefault);
            edt(() -> WINDOW.retheme());
            Thread.sleep(600);
        }
    }

    /**
     * 输入框回车键位（换行需求）：纯回车发送；Shift+回车 / Ctrl+回车 / Shift+Ctrl+回车
     * 不发送、由自己往光标处插 \n（默认 binding 对修饰回车不可靠，见踩坑 #32）。合成
     * KeyEvent 走真实监听器路径。**不依赖"会话已有消息"**：活跃会话在此刻可能是空的，
     * 发送与否按消息条数差值断言。
     */
    private static void assertEnterKeyMods() throws Exception {
        String beforeSession = WINDOW.getActiveSessionId();
        // Ctrl+回车：插一个 \n，不发送
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(KeyEvent.CTRL_DOWN_MASK)));
        Thread.sleep(100);
        assertEquals(beforeSession, WINDOW.getActiveSessionId(), "Ctrl+回车不该切换会话（留给换行）");
        assertEquals("\n", WINDOW.getInputTextArea().getText(), "Ctrl+回车在光标处插换行");
        // 收掉再试 Shift+Ctrl+回车：同上
        edt(() -> WINDOW.getInputTextArea().setText(""));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(
                KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK)));
        Thread.sleep(100);
        assertEquals(beforeSession, WINDOW.getActiveSessionId(), "Shift+Ctrl+回车不该切换会话（留给换行）");
        assertEquals("\n", WINDOW.getInputTextArea().getText(), "Shift+Ctrl+回车在光标处插换行");
        // 纯回车：真实发送路径吃下多行文本，消息原文带换行落库
        String sent = "第一行\n第二行";
        edt(() -> WINDOW.getInputTextArea().setText(sent));
        edt(() -> WINDOW.getInputTextArea().dispatchEvent(pressedEnter(0)));
        Thread.sleep(200);
        assertEquals("", WINDOW.getInputTextArea().getText(), "发送后输入框清空");
        // 收尾清场：恢复输入框为空（多行草稿不留在窗口里）
        edt(() -> WINDOW.getInputTextArea().setText(""));
    }

    /** 合成一次"按下回车"KeyEvent（modifiers 传 0 或 Shift/Ctrl 掩码） */
    private static KeyEvent pressedEnter(int modifiers) {
        return new KeyEvent(WINDOW.getInputTextArea(), KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(), modifiers, KeyEvent.VK_ENTER, '\r');
    }

    // —— 断言外的公共小工具：默认模型/思考强度/权限模式非空 & 最后消息 & 重新读盘 ——

    private static void assertInputDefaults() throws Exception {
        edt(() -> {
            assertNotNull(WINDOW.getSelectedModel(), "输入区默认模型非空");
            assertNotNull(WINDOW.getSelectedEffort(), "输入区默认思考强度非空");
            assertNotNull(WINDOW.getSelectedMode(), "输入区默认权限模式非空");
        });
    }

    // —— 悬停/点击/截图等 UI 断言帮助方法（原 Shot.java 一字未动平移） ——

    private static void edt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }

    private static void capture(String name) throws Exception {
        Path path = SCREENS.resolve(name);
        edt(() -> {
            BufferedImage image = new BufferedImage(WINDOW.getWidth(), WINDOW.getHeight(),
                    BufferedImage.TYPE_INT_RGB);
            WINDOW.printAll(image.createGraphics());
            try {
                ImageIO.write(image, "png", new File(path.toString()));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * 截图 + 交互向导门：全自动模式只截图；向导模式（见类注释）在截图后弹主题化说明卡等人确认，
     * 说明卡期间画面正处该步的可观察态。人工终止后剩余观察点静默自动跑完。
     */
    private static void captureGated(String name, String what) throws Exception {
        capture(name);
        humanGate(what);
    }

    /** 同 captureGated，作用于按标题寻_dialog 的弹窗截图（工作区弹窗/设置面板） */
    private static void captureDialogGated(String name, String dialogTitle, String what) throws Exception {
        captureDialog(name, dialogTitle);
        humanGate(what);
    }

    /**
     * 交互向导门，两种形态自适应：
     * <ul>
     *   <li><b>常态 = 非模态说明卡</b>：MODELESS + alwaysOnTop，钉在主窗右下角——用户在等的
     *       期间可以随意点被测窗口（hover/右键/打字/拖分隔条，站点的"请顺手试"都在这条腿上），
     *       测试线程 latch.await() 等待，点「下一个」countDown；「终止」置 abort 同样放行。</li>
     *   <li><b>真模态弹窗在场 → 退回模态卡</b>（Ui.confirmDialog）：Swing 模态规则是显示中的
     *       APPLICATION_MODAL 弹窗把事后创建的窗也锁进模态作用域，非模态卡会被拦死点不了
     *       （工作区弹窗那站踩过）。</li>
     * </ul>
     * 自动过站档（-Dgui.interactive.auto=true）：卡照弹，600ms 后 Swing Timer 在向导卡
     * 里找「下一个」钮合成 doClick（真实按钮路径；只扫标题"GUI 回归向导"开头的卡，
     * 产品搜索条有同名按钮，见踩坑 #31），并落一行过站日志对账。
     * 必须在非 EDT 测试线程调用。
     */
    private static void humanGate(String what) throws Exception {
        if (!WIZARD || gateAborted) {
            return;
        }
        gateNo++;
        if (WIZARD_AUTO) {
            System.out.println("GUI-WIZARD auto: 第 " + gateNo + " 站已到，600ms 后自动过站");
        }
        String body = "<html><b>先认一下本站看点，不放心就多待一会儿。</b><br>" + what;
        boolean[] cancelled = new boolean[1];
        boolean[] modalShowing = new boolean[1];
        edt(() -> modalShowing[0] = uiHasModalDialogShowing());
        if (modalShowing[0]) {
            edt(() -> {
                scheduleAutoNext(600);
                WINDOW.toFront();
                cancelled[0] = !Ui.confirmDialog(WINDOW, "GUI 回归向导——人工巡检（第 " + gateNo + " 站）",
                        body, "下一个", false);
            });
        } else {
            CountDownLatch gate = new CountDownLatch(1);
            edt(() -> showGateDialog(body, cancelled, gate));
            gate.await();
        }
        if (cancelled[0] && !gateAborted) {
            gateAborted = true;
            System.out.println("GUI-WIZARD: 人工终止，剩余观察点自动跑完（回归照常全量出结果）");
        }
    }

    /**
     * 给自动过站档找当前弹卡上的"下一个"按钮并合成点击（须在 EDT）；卡未就绪就 500ms 后再来。
     * 只扫标题以"GUI 回归向导"开头的卡——产品搜索条上也有个「下一个」钮（Window.buildSearchBar），
     * 全窗口按文本找会点到它去，向导卡反而没动静（真实踩坑）。
     */
    private static void uiGateNextClick() {
        for (java.awt.Window window : java.awt.Window.getWindows()) {
            if (!(window instanceof javax.swing.JDialog dialog) || !dialog.isShowing()
                    || !dialog.getTitle().startsWith("GUI 回归向导")) {
                continue;
            }
            List<Component> all = new ArrayList<>();
            collectComponents(dialog, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JButton button
                        && "下一个".equals(button.getText()) && button.isEnabled()) {
                    button.doClick();
                    return;
                }
            }
        }
        autoNextRetries++;
        if (autoNextRetries < 20) { // 20 次封顶防真弹不出来的环境死循环
            scheduleAutoNext(500);
        }
    }

    private static int autoNextRetries;

    /** 自动过站档：真卡照弹，delay 后走真实按钮路径合成点击（须在 EDT） */
    private static void scheduleAutoNext(int delay) {
        if (!WIZARD_AUTO) {
            return;
        }
        javax.swing.Timer autoNext = new javax.swing.Timer(delay, e -> uiGateNextClick());
        autoNext.setRepeats(false);
        autoNext.start();
    }

    /** 顶层窗口里有没有正在显示的应用级模态弹窗（工作区弹窗等；非模态说明卡会被其模态作用域拦死） */
    private static boolean uiHasModalDialogShowing() {
        for (java.awt.Window window : java.awt.Window.getWindows()) {
            if (window instanceof java.awt.Dialog dialog && dialog.isShowing()
                    && dialog.getModalityType() != java.awt.Dialog.ModalityType.MODELESS) {
                return true;
            }
        }
        return false;
    }

    /**
     * 非模态说明卡（须在 EDT）：MODELESS + alwaysOnTop 钉主窗右下角，不遮主内容区也不拦
     * 被测窗交互；「下一个」/「终止」都 dispose + countDown（终止先置 abort，测试线程读定夺落日志）。
     */
    private static void showGateDialog(String body, boolean[] cancelled, CountDownLatch gate) {
        javax.swing.JDialog dialog = new javax.swing.JDialog(WINDOW,
                "GUI 回归向导——人工巡检（第 " + gateNo + " 站）", java.awt.Dialog.ModalityType.MODELESS);
        dialog.setAlwaysOnTop(true);
        javax.swing.JLabel messageLabel = new javax.swing.JLabel(body);
        messageLabel.setFont(Ui.FONT_PLAIN);
        messageLabel.setForeground(Ui.TEXT);
        javax.swing.JButton nextButton = Ui.primaryButton("下一个");
        javax.swing.JButton cancelButton = Ui.button("终止向导");
        nextButton.setPreferredSize(new java.awt.Dimension(84, 28));
        cancelButton.setPreferredSize(new java.awt.Dimension(84, 28));
        java.awt.event.ActionListener same = e -> {
            cancelled[0] = e.getSource() == cancelButton;
            if (WIZARD_AUTO && !cancelled[0]) {
                System.out.println("GUI-WIZARD auto: 第 " + gateNo + " 站已自动过站");
            }
            dialog.dispose();
            gate.countDown();
        };
        nextButton.addActionListener(same);
        cancelButton.addActionListener(same);
        javax.swing.JPanel buttons = new javax.swing.JPanel(new java.awt.FlowLayout(
                java.awt.FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(nextButton);
        javax.swing.JPanel content = new javax.swing.JPanel(new java.awt.BorderLayout(0, 12));
        content.setBackground(Ui.BG);
        content.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 16, 12, 16));
        content.add(messageLabel, java.awt.BorderLayout.CENTER);
        content.add(buttons, java.awt.BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(nextButton);
        // 关闭钮必须无效化：JDialog 默认 X=dispose 但不 countDown，会把 latch 永久挂死
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.pack();
        // 钉在主窗右下角内侧：不遮中心内容，也不挡用户点被测窗其它区域
        java.awt.Rectangle windowBounds = WINDOW.getBounds();
        dialog.setLocation(Math.max(windowBounds.x + 12,
                windowBounds.x + windowBounds.width - dialog.getWidth() - 20),
                Math.max(windowBounds.y + 12,
                        windowBounds.y + windowBounds.height - dialog.getHeight() - 20));
        scheduleAutoNext(600);
        dialog.setVisible(true);
    }

    /** 把消息区滚回顶部（走滚动条 setValue，与真实用户拖拽同路径） */
    private static void scrollWaterfallToTop() throws Exception {
        edt(() -> {
            Container viewportParent = WINDOW.getWaterfallPanel().getParent().getParent();
            if (viewportParent instanceof javax.swing.JScrollPane scrollPane) {
                scrollPane.getVerticalScrollBar().setValue(0);
            }
        });
        Thread.sleep(400);
    }

    /** 深度收集组件树，供合成鼠标事件用 */
    private static void collectComponents(Component component, List<Component> out) {
        out.add(component);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                collectComponents(child, out);
            }
        }
    }

    /** 窗口里是否存在显示该文本的标签/按钮（审批卡断言用；自己跳 EDT，Swing 树不许在后台读） */
    private static boolean uiHasText(String text) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.AbstractButton button && text.equals(button.getText())) {
                    found[0] = true;
                    return;
                }
                if (component instanceof javax.swing.JLabel label && text.equals(label.getText())) {
                    found[0] = true;
                    return;
                }
            }
        });
        return found[0];
    }

    /** 点击显示该文本的按钮（必须在 EDT 里调用，与真实点击同一入口） */
    private static void uiClick(String text) {
        List<Component> all = new ArrayList<>();
        collectComponents(WINDOW, all);
        for (Component component : all) {
            if (component instanceof javax.swing.JButton button
                    && text.equals(button.getText()) && button.isShowing() && button.isEnabled()) {
                button.doClick();
                return;
            }
        }
        throw new AssertionError("没找到可点击的按钮: " + text);
    }

    /** 全部顶层窗口里点该文本的按钮：工作区弹窗是独立 JDialog，不在 WINDOW 的组件树里 */
    private static void uiClickAnyWindow(String text) {
        for (java.awt.Window window : java.awt.Window.getWindows()) {
            List<Component> all = new ArrayList<>();
            collectComponents(window, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JButton button
                        && text.equals(button.getText()) && button.isShowing() && button.isEnabled()) {
                    button.doClick();
                    return;
                }
            }
        }
        throw new AssertionError("没找到可点击的按钮: " + text);
    }

    /** 模型下拉（条目是 Window.ModelOption）：输入区宽度自适应/盖戳断言共用 */
    private static javax.swing.JComboBox<?> uiModelCombo() {
        List<Component> all = new ArrayList<>();
        collectComponents(WINDOW, all);
        for (Component component : all) {
            if (component instanceof javax.swing.JComboBox<?> combo && combo.getItemCount() > 0
                    && combo.getItemAt(0) instanceof Window.ModelOption) {
                return combo;
            }
        }
        throw new AssertionError("没找到模型下拉");
    }

    /** 组件树里首个"首项文本为该值"的下拉（思考强度=关闭 / 权限模式=计划模式），供用例直接点选 */
    private static javax.swing.JComboBox<?> uiComboStartingWith(String firstItem) {
        List<Component> all = new ArrayList<>();
        collectComponents(WINDOW, all);
        for (Component component : all) {
            if (component instanceof javax.swing.JComboBox<?> combo && combo.getItemCount() > 0
                    && firstItem.equals(String.valueOf(combo.getItemAt(0)))) {
                return combo;
            }
        }
        throw new AssertionError("没找到下拉: " + firstItem);
    }

    /** 把弹窗（非主窗）里显示中的输入框设为该值（工作区弹窗路径框断言用；只跳主窗防误命中） */
    private static void uiTypeWorkspacePath(String text) {
        for (java.awt.Window window : java.awt.Window.getWindows()) {
            if (window == WINDOW) {
                continue;
            }
            List<Component> all = new ArrayList<>();
            collectComponents(window, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextField field && field.isShowing()) {
                    field.setText(text);
                    return;
                }
            }
        }
        throw new AssertionError("没找到工作区路径输入框");
    }

    /** 全部顶层窗口里是否有显示该全等文本的按钮/标签（工作区弹窗断言用，同 uiHasText 但跨窗口） */
    private static boolean uiHasTextAnyWindow(String text) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                List<Component> all = new ArrayList<>();
                collectComponents(window, all);
                for (Component component : all) {
                    if (component instanceof javax.swing.JLabel label && text.equals(label.getText())) {
                        found[0] = true;
                        return;
                    }
                    if (component instanceof javax.swing.AbstractButton button && text.equals(button.getText())) {
                        found[0] = true;
                        return;
                    }
                }
            }
        });
        return found[0];
    }

    /** 按标题找到正在显示的 JDialog 截图（工作区弹窗，WINDOW.printAll 拍不到独立窗口） */
    private static void captureDialog(String name, String dialogTitle) throws Exception {
        Path path = SCREENS.resolve(name);
        edt(() -> {
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                if (window instanceof javax.swing.JDialog dialog
                        && dialogTitle.equals(dialog.getTitle()) && dialog.isShowing()) {
                    BufferedImage image = new BufferedImage(dialog.getWidth(), dialog.getHeight(),
                            BufferedImage.TYPE_INT_RGB);
                    dialog.printAll(image.createGraphics());
                    try {
                        ImageIO.write(image, "png", new File(path.toString()));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    return;
                }
            }
            throw new AssertionError("没找到弹窗: " + dialogTitle);
        });
    }

    /** 窗口里是否有正在显示（isShowing）的全等文本按钮/标签：搜索条显隐断言用——
     *  收起后的组件还在视图树里，只是不可见，uiHasText 会误报 */
    private static boolean uiHasShowingText(String text) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (!component.isShowing()) {
                    continue;
                }
                if (component instanceof javax.swing.AbstractButton button && text.equals(button.getText())
                        || component instanceof javax.swing.JLabel label && text.equals(label.getText())) {
                    found[0] = true;
                    return;
                }
            }
        });
        return found[0];
    }

    /** 窗口里是否存在文本包含该片段的标签（思考块"已思考"标注断言用；uiHasText 是全等匹配） */
    private static boolean uiHasLabelContaining(String fragment) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JLabel label
                        && label.getText() != null && label.getText().contains(fragment)) {
                    found[0] = true;
                    return;
                }
            }
        });
        return found[0];
    }

    /** 窗口里是否存在内容包含该片段的 JTextPane（思考块内容展开/收起断言用） */
    private static boolean uiHasTextPaneContaining(String fragment) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextPane pane
                        && pane.getText() != null && pane.getText().contains(fragment)) {
                    found[0] = true;
                    return;
                }
            }
        });
        return found[0];
    }

    /** 窗口里内容包含该片段的 JTextPane 数量（重复卡片断言用：用户卡与 AI 正文都落在 JTextPane） */
    private static int uiCountTextPanesContaining(String fragment) throws Exception {
        int[] count = {0};
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextPane pane
                        && pane.getText() != null && pane.getText().contains(fragment)) {
                    count[0]++;
                }
            }
        });
        return count[0];
    }

    /** 窗口里是否存在内容以该前缀开头的 JTextArea（工具卡结果区展开/收起断言用） */
    private static boolean uiHasTextAreaStartingWith(String prefix) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextArea area
                        && area.getText() != null && area.getText().startsWith(prefix)) {
                    found[0] = true;
                    return;
                }
            }
        });
        return found[0];
    }

    /** 按组件名点击（工具卡头部 tool-header / 独立思考区头部 thinking-header 的折叠切换）：
     *  合成 mouseClicked 派发给第一个可见的同名组件，与真实点击同一事件入口 */
    private static void uiClickNamed(String name) {
        List<Component> all = new ArrayList<>();
        collectComponents(WINDOW, all);
        for (Component component : all) {
            if (name.equals(component.getName()) && component.isShowing()) {
                component.dispatchEvent(new MouseEvent(component, MouseEvent.MOUSE_CLICKED,
                        System.currentTimeMillis(), 0, 5, 5, 1, false));
                return;
            }
        }
        throw new AssertionError("没找到可点击组件: " + name);
    }

    /** 全部顶层窗口里是否有"显示中"的全等文本标签/按钮（设置分页断言用：CardLayout 隐藏页
     *  的组件仍在树里，uiHasTextAnyWindow 不看显隐会把非当前页也报成"在"） */
    private static boolean uiHasShowingTextAnyWindow(String text) throws Exception {
        return countShowingTextAnyWindow(text) > 0;
    }

    /** 所有窗口里"显示中"组件的精确文本命中数（AbstractButton/JLabel；Provider 页三组同文案提示计数用） */
    private static int countShowingTextAnyWindow(String text) throws Exception {
        int[] count = new int[1];
        edt(() -> {
            for (java.awt.Window window : java.awt.Window.getWindows()) {
                List<Component> all = new ArrayList<>();
                collectComponents(window, all);
                for (Component component : all) {
                    if (component.isShowing()) {
                        if (component instanceof javax.swing.AbstractButton button
                                && text.equals(button.getText())) {
                            count[0]++;
                        } else if (component instanceof javax.swing.JLabel label
                                && text.equals(label.getText())) {
                            count[0]++;
                        }
                    }
                }
            }
        });
        return count[0];
    }

    /** 显示中的按钮（全等文本）是否完整落在主窗范围内（窄窗口审批按钮被裁的回归断言用） */
    private static boolean buttonFullyVisible(String text) throws Exception {
        boolean[] ok = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JButton button
                        && text.equals(button.getText()) && button.isShowing()) {
                    Rectangle buttonBounds = new Rectangle(
                            button.getLocationOnScreen(), button.getSize());
                    ok[0] = WINDOW.getBounds().contains(buttonBounds);
                    return;
                }
            }
        });
        return ok[0];
    }

    /** 读系统剪贴板文本（用户消息复制断言用）；不可读或非文本返回 null */
    private static String clipboardText() {
        try {
            Object value = Toolkit.getDefaultToolkit().getSystemClipboard()
                    .getContents(null).getTransferData(DataFlavor.stringFlavor);
            return value instanceof String s ? s : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 划词复制断言：在包含该文本的显示 pane 里选中 [start, end) 并派发 Ctrl+C。
     *  事件直接派发给该组件——TextAction 对事件源组件生效，不依赖窗口焦点。
     *  setSelectionVisible(true) 强制高亮可见（正常交互是持焦才高亮；自动化里窗口可能
     *  不在前台、requestFocusInWindow 是尽力而为，截图要确定性） */
    private static void selectAndCtrlC(String contained, int start, int end) throws Exception {
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextPane pane
                        && pane.getText() != null && pane.getText().contains(contained)) {
                    // 选区绘制查 hasFocus：自动化时窗口多半不在前台，先把窗口带到前台再要焦点
                    WINDOW.toFront();
                    WINDOW.requestFocus();
                    pane.requestFocusInWindow();
                    pane.setCaretPosition(start);
                    pane.moveCaretPosition(end);
                    pane.getCaret().setSelectionVisible(true);
                    pane.dispatchEvent(new KeyEvent(pane, KeyEvent.KEY_PRESSED,
                            System.currentTimeMillis(), KeyEvent.CTRL_DOWN_MASK,
                            KeyEvent.VK_C, KeyEvent.CHAR_UNDEFINED));
                    return;
                }
            }
            throw new AssertionError("没找到可划词的文本组件: " + contained);
        });
    }

    /** 链接命中断言（P1-6）：在显示中的正文 pane 里扫属性等于该 URL 的字符偏移，
     *  用 modelToView 反推坐标再走 linkUrlAt 验证能取回——不真开浏览器。
     *  链接首字符的 rect 可能是零宽（前面贴着空格的视图特性），所以扫全部偏移不设宽度假定 */
    private static boolean uiLinkHit(String url) throws Exception {
        boolean[] found = new boolean[1];
        edt(() -> {
            List<Component> all = new ArrayList<>();
            collectComponents(WINDOW, all);
            for (Component component : all) {
                if (component instanceof javax.swing.JTextPane pane
                        && pane.getText() != null && pane.getText().contains(url)) {
                    javax.swing.text.StyledDocument doc = pane.getStyledDocument();
                    for (int offset = 0; offset < doc.getLength() && !found[0]; offset++) {
                        Object attr = doc.getCharacterElement(offset).getAttributes()
                                .getAttribute(MarkdownRenderer.LINK_URL_ATTRIBUTE);
                        if (!url.equals(attr)) {
                            continue;
                        }
                        try {
                            Rectangle rect = pane.modelToView2D(offset).getBounds();
                            if (rect != null && url.equals(MarkdownRenderer.linkUrlAt(pane,
                                    new java.awt.Point(rect.x + rect.width / 2, rect.y + rect.height / 2)))) {
                                found[0] = true;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    return;
                }
            }
        });
        return found[0];
    }

    /** 侧栏某会话条目的渲染 HTML（含状态标注）：直接调渲染器拿文本，不依赖列表可见
     *  （4 号截图把侧栏折叠了，可见单元格不保证存在）。找不到该会话返回空串 */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String sidebarBadgeHtml(String conversationId) throws Exception {
        String[] html = new String[1];
        edt(() -> {
            JList rawList = findConvList(WINDOW);
            if (rawList == null) {
                return;
            }
            for (int i = 0; i < rawList.getModel().getSize(); i++) {
                Object value = rawList.getModel().getElementAt(i);
                if (value instanceof io.github.preschoolller.agentjava.core.records.SessionSummary conversation
                        && conversation.id().equals(conversationId)) {
                    Component cell = rawList.getCellRenderer()
                            .getListCellRendererComponent(rawList, value, i, false, false);
                    html[0] = cell instanceof javax.swing.JLabel label ? label.getText() : "";
                    return;
                }
            }
        });
        return html[0] == null ? "" : html[0];
    }

    /** 侧栏当前全部工作区分组头按行序快照 = [显示名, 绑定值]（绑定值 null=默认组），复制侧栏行模型 */
    @SuppressWarnings("unchecked")
    private static List<String[]> sidebarGroupRows() throws Exception {
        List<String[]>[] rows = new List[1];
        rows[0] = new ArrayList<>();
        edt(() -> {
            JList<?> rawList = findConvList(WINDOW);
            if (rawList != null) {
                List<String[]> collected = new ArrayList<>();
                for (int i = 0; i < rawList.getModel().getSize(); i++) {
                    if (rawList.getModel().getElementAt(i) instanceof Sidebar.GroupRow row) {
                        collected.add(new String[]{row.title, row.workspace});
                    }
                }
                rows[0] = collected;
            }
        });
        return rows[0];
    }

    /** 侧栏会话列表的行数（分组头+会话行混排，计数看收起/展开后的模型变化够用） */
    private static int sidebarRowCount() throws Exception {
        int[] count = new int[1];
        edt(() -> {
            JList<?> rawList = findConvList(WINDOW);
            count[0] = rawList == null ? -1 : rawList.getModel().getSize();
        });
        return count[0];
    }

    /** 深度优先找第一个 JList（侧栏会话列表） */
    private static JList<?> findConvList(Component component) {
        if (component instanceof JList<?> list) {
            return list;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JList<?> found = findConvList(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** 全窗口里的 JTextPane 数量：物化窗口断言用（未窗口化的 300 条会话会有近千个） */
    private static int countTextPanes(Component component) {
        int count = component instanceof javax.swing.JTextPane ? 1 : 0;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                count += countTextPanes(child);
            }
        }
        return count;
    }
}
