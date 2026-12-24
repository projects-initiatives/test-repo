package org.healthmonitor.monitoring;

import java.net.ProtocolException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/** Limit actual bytes as they arrive, including chunked responses without Content-Length. */
final class LimitedBodySubscriber implements HttpResponse.BodySubscriber<String> {
    private final HttpResponse.BodySubscriber<String> body =
            HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
    private Flow.Subscription subscription;
    private int remaining;

    LimitedBodySubscriber(int limit) {
        remaining = limit;
    }

    @Override public CompletionStage<String> getBody() { return body.getBody(); }

    @Override public void onSubscribe(Flow.Subscription subscription) {
        this.subscription = subscription;
        body.onSubscribe(subscription);
    }

    @Override public void onNext(List<ByteBuffer> buffers) {
        for (var buffer : buffers) {
            if (buffer.remaining() > remaining) {
                body.onError(new ProtocolException("Response body too large"));
                subscription.cancel();
                return;
            }
            remaining -= buffer.remaining();
        }
        body.onNext(buffers);
    }

    @Override public void onError(Throwable error) { body.onError(error); }
    @Override public void onComplete() { body.onComplete(); }
}
