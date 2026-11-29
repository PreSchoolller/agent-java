package io.github.preschoolller.agentjava.core.events;

public record RegenerateRejected(String sessionId, String reason, long seq) implements StateEvent {
}