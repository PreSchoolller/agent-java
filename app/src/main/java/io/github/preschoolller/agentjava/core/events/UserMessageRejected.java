package io.github.preschoolller.agentjava.core.events;

public record UserMessageRejected(String sessionId,
                                  String reason, long seq) implements StateEvent {
}