package io.github.preschoolller.agentjava.core.events;

public record UserMessageConfirmed(String sessionId,
                                   String messageId, long seq) implements StateEvent {
}