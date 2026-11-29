package io.github.preschoolller.agentjava.core.events;

public record MessageRemoved(String sessionId, String messageId, long seq) implements StateEvent {
}
