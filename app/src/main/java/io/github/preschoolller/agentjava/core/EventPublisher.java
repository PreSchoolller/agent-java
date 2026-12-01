package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.core.events.StateEvent;

import java.util.function.Function;

public interface EventPublisher {

    /**
     * 为保证事件与持久化一致性，建议将内存改动在 function 中进行
     * 暂不支持在 function 中嵌套调用本方法
     *
     * @param function 给定 seq，返回 StateEvent
     * @return 构造出来的事件，如果为 null，不会发送
     * @throws IllegalArgumentException 当 StateEvent 对象内 seq 与给定值不一致
     * @throws IllegalStateException 当 function 中又调用了 publish
     */
    StateEvent publish(Function<Long, StateEvent> function);

    /**
     * 为保证广播事件与持久化一致性，在这里执行持久化读取：读取与边界 seq 在同一临界区，
     * 读到的是某一个完整版本。
     *
     * @param function 入参为已经包含的最后一条事件的 seq（还没有事件时为 -1），返回值原样传出
     * @return function 的返回值
     */
    <T> T read(Function<Long, T> function);
}
