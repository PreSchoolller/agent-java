package io.github.preschoolller.agentjava.core;

import io.github.preschoolller.agentjava.core.events.CloseReason;
import io.github.preschoolller.agentjava.core.events.HostRequestClosed;
import io.github.preschoolller.agentjava.core.events.HostRequestOpened;
import io.github.preschoolller.agentjava.core.interfaces.HostRequests;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

public class HostRequestsImpl implements HostRequests, HostRequestRegistry {

    private final Map<String, RequestAnswer> requests = new ConcurrentHashMap<>();

    private static final Logger LOG = LoggerFactory.getLogger(HostRequestsImpl.class);

    private final EventPublisher eventPublisher;

    HostRequestsImpl(EventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Override
    public List<Request> pending() {
        long now = System.currentTimeMillis();
        return requests.values().stream()
                .map(RequestAnswer::request)
                .filter(request -> request.deadlineEpochMs() > now)
                .toList();
    }

    @Override
    public void answer(String requestId, Answer answer) {
        RequestAnswer requestAnswer = requests.remove(requestId);
        if (requestAnswer == null) {
            return;
        }
        if (requestAnswer.request.deadlineEpochMs() < System.currentTimeMillis()) {
            LOG.warn("Request {} has expired", requestId);
            requestAnswer.answerConsumer.accept(new Cancel("timed out"));
            eventPublisher.publish(seq -> new HostRequestClosed(requestId,
                    requestAnswer.request.sessionId(), CloseReason.TIMEOUT, seq));
            return;
        }
        requestAnswer.answerConsumer.accept(answer);
    }

    @Override
    public void cancelRequest(String requestId) {
        LOG.info("cancel request {} received", requestId);
        RequestAnswer requestAnswer = requests.remove(requestId);
        if (requestAnswer == null) {
            return;
        }
        requestAnswer.answerConsumer.accept(new HostRequests.Cancel("user cancelled"));
    }

    @Override
    public Lease makeRequest(Consumer<Answer> answerConsumer, Function<String, Request> requestIdForRequest) {
        String requestId = UUID.randomUUID().toString();
        if (requestIdForRequest == null || answerConsumer == null) {
            throw new IllegalArgumentException("at least one parameter is null");
        }
        Request request = requestIdForRequest.apply(requestId);
        if (request == null || !requestId.equals(request.requestId())) {
            throw new IllegalArgumentException("request id not match");
        }
        if (request.deadlineEpochMs() < System.currentTimeMillis()) {
            throw new IllegalStateException("request deadline expired");
        }
        requests.putIfAbsent(requestId, new RequestAnswer(request, answerConsumer));
        eventPublisher.publish(seq -> new HostRequestOpened(request.sessionId(), request, seq));
        return new LeaseImpl(requestId);
    }

    /**
     * 撤销 HostRequests.Request，若不存在 no-op；若存在则 answer cancel("close")；
     *
     * @param requestId 要撤销的 HostRequests.Request id
     * @param reason 撤销原因，非 null 则代发 HostRequestClosed 事件
     */
    private void close(String requestId, CloseReason reason) {
        RequestAnswer requestAnswer = requests.remove(requestId);
        if (requestAnswer == null) {
            return;
        }
        if (reason != null) {
            eventPublisher.publish(seq -> new HostRequestClosed(requestId,
                    requestAnswer.request.sessionId(), reason, seq));
        }
        requestAnswer.answerConsumer.accept(new HostRequests.Cancel("close"));
    }

    record RequestAnswer(Request request, Consumer<Answer> answerConsumer) {}

    private final class LeaseImpl implements Lease {
        private final String requestId;
        private CloseReason closeReason = CloseReason.CANCELLED;

        private LeaseImpl(String requestId) {
            this.requestId = requestId;
        }

        @Override
        public void setCloseReason(CloseReason reason) {
            closeReason = reason;
        }

        @Override
        public void close() {
            HostRequestsImpl.this.close(requestId, closeReason);
        }
    }
}
