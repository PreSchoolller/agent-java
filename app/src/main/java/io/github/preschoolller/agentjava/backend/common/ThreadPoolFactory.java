package io.github.preschoolller.agentjava.backend.common;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class ThreadPoolFactory {

    private static final int CORE_POOL_SIZE = Runtime.getRuntime().availableProcessors();
    private static final int CONCURRENT_SESSIONS = 5; // 能同时跑的对话数量，池满拒绝，或许以后可以作为配置项？？？
    private static final int bgTaskMax = CORE_POOL_SIZE;
    private static final int TOOL_CALL_CORE_POOL_SIZE = CORE_POOL_SIZE;
    private static final int TOOL_CALL_SIZE = 100;


    /**
     * 固定大小 CORE_POOL_SIZE ，限制后台进程数量，进不去明确告知后台任务创建失败
     */
    private static ThreadPoolExecutor bgTaskExecutor;
    private static ThreadPoolExecutor toolCallExecutor;
    private static ThreadPoolExecutor responseExecutor;
    private static ThreadPoolExecutor agentLoopExecutor;
    /**
     * 参数同 bgTaskExecutor
     */
    private static ThreadPoolExecutor bgTaskReadOutExecutor;
    /**
     * 参数同 toolCallExecutor
     */
    private static ThreadPoolExecutor readBashOutExecutor;
    private static ScheduledExecutorService timeoutScheduler;

    public static synchronized ThreadPoolExecutor getToolCallExecutor() {
        if (toolCallExecutor != null) {
            return toolCallExecutor;
        }
        toolCallExecutor = new ThreadPoolExecutor(
                TOOL_CALL_CORE_POOL_SIZE, TOOL_CALL_SIZE, 1000, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(TOOL_CALL_SIZE, true), new MyThreadFactory("toolcall-pool-1-thread-", true),
                new ThreadPoolExecutor.CallerRunsPolicy());
        return toolCallExecutor;
    }

    public static synchronized ThreadPoolExecutor getResponseExecutor() {
        if (responseExecutor != null) {
            return responseExecutor;
        }
        responseExecutor = new ThreadPoolExecutor(
                CONCURRENT_SESSIONS, CONCURRENT_SESSIONS, 1000, TimeUnit.SECONDS,
                new SynchronousQueue<>(), new MyThreadFactory("response-pool-1-thread-", true),
                new ThreadPoolExecutor.AbortPolicy());
        return responseExecutor;
    }

    public static synchronized ThreadPoolExecutor getAgentLoopExecutor() {
        if (agentLoopExecutor != null) {
            return agentLoopExecutor;
        }
        agentLoopExecutor = new ThreadPoolExecutor(
                CONCURRENT_SESSIONS, CONCURRENT_SESSIONS, 1000, TimeUnit.SECONDS,
                new SynchronousQueue<>(), new MyThreadFactory("agent-loop-1-thread-", true),
                new ThreadPoolExecutor.AbortPolicy());
        return agentLoopExecutor;
    }

    public static synchronized ThreadPoolExecutor getBgTaskExecutor() {
        if (bgTaskExecutor != null) {
            return bgTaskExecutor;
        }
        bgTaskExecutor = new ThreadPoolExecutor(
                bgTaskMax, bgTaskMax, 1000, TimeUnit.SECONDS,
                new SynchronousQueue<>(true), new MyThreadFactory("bgTask-pool-1-thread-", true),
                new ThreadPoolExecutor.AbortPolicy());
        return bgTaskExecutor;
    }

    public static synchronized ThreadPoolExecutor getBgTaskReadOutExecutor() {
        if (bgTaskReadOutExecutor != null) {
            return bgTaskReadOutExecutor;
        }
        bgTaskReadOutExecutor = new ThreadPoolExecutor(
                bgTaskMax, bgTaskMax, 1000, TimeUnit.SECONDS,
                new SynchronousQueue<>(true), new MyThreadFactory("bgTaskReadOut-pool-1-thread-", true),
                new ThreadPoolExecutor.AbortPolicy());
        return bgTaskReadOutExecutor;
    }

    public static synchronized ThreadPoolExecutor getReadBashOutExecutor() {
        if (readBashOutExecutor != null) {
            return readBashOutExecutor;
        }
        readBashOutExecutor = new ThreadPoolExecutor(
                TOOL_CALL_CORE_POOL_SIZE, TOOL_CALL_SIZE,
                1000, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(TOOL_CALL_SIZE, true), new MyThreadFactory("readBashOut-pool-1-thread-", true),
                new ThreadPoolExecutor.AbortPolicy());
        return readBashOutExecutor;
    }

    /** 工具执行超时的一次性调度：单线程足够，任务只做终态竞写，从不阻塞等待 */
    public static synchronized ScheduledExecutorService getTimeoutScheduler() {
        if (timeoutScheduler != null) {
            return timeoutScheduler;
        }
        timeoutScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "tool-timeout-1");
            thread.setDaemon(true);
            return thread;
        });
        return timeoutScheduler;
    }

    private static class MyThreadFactory implements ThreadFactory {

        private final AtomicInteger count = new AtomicInteger(0);

        private final String namePrefix;
        private final boolean daemon;


        private MyThreadFactory(String namePrefix, boolean daemon) {
            this.namePrefix = namePrefix;
            this.daemon = daemon;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread thread = new Thread(r);
            thread.setDaemon(daemon);
            thread.setName(namePrefix + count.incrementAndGet());
            return thread;
        }
    }
}
