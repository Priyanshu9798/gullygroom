package com.gullygroom.operations;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Fail-closed adapter for an operator-managed, private HTTPS malware scanner. */
@Component
final class ConfiguredDocumentScanner implements DocumentScanner {
    private static final int MAX_REQUEST_BYTES = 5_000_000;
    private static final int MAX_RESPONSE_BYTES = 32;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(6);
    private static final Duration MAX_SIGNATURE_AGE = Duration.ofDays(7);

    private final String endpoint;
    private final String bearerToken;
    private final HttpClient client;

    ConfiguredDocumentScanner(
            @Value("${DOCUMENT_SCANNER_URL:}") String endpoint,
            @Value("${DOCUMENT_SCANNER_TOKEN:}") String bearerToken) {
        this.endpoint = endpoint == null ? "" : endpoint.trim();
        this.bearerToken = bearerToken == null ? "" : bearerToken;
        this.client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public Result scan(byte[] file) {
        if (file == null || file.length == 0 || file.length > MAX_REQUEST_BYTES || bearerToken.length() < 32) {
            return Result.UNAVAILABLE;
        }
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException ex) {
            return Result.UNAVAILABLE;
        }
        if (!isAllowedPrivateEndpoint(uri)) return Result.UNAVAILABLE;

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + bearerToken)
                .header("Content-Type", "application/octet-stream")
                .header("Accept", "text/plain")
                .header("Accept-Encoding", "identity")
                .POST(HttpRequest.BodyPublishers.ofByteArray(file))
                .build();
        try {
            HttpResponse<byte[]> response = client.send(request, info -> new BoundedBodySubscriber(MAX_RESPONSE_BYTES));
            if (response.statusCode() >= 500) return Result.UNAVAILABLE;
            if (response.statusCode() != 200) return Result.FAILED;
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (!contentType.toLowerCase(Locale.ROOT).startsWith("text/plain")) return Result.FAILED;
            String verdict = new String(response.body(), StandardCharsets.US_ASCII).trim();
            return switch (verdict) {
                case "CLEAN" -> cleanSignatureIsCurrent(response) ? Result.CLEAN : Result.UNAVAILABLE;
                case "INFECTED" -> Result.INFECTED;
                default -> Result.FAILED;
            };
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.UNAVAILABLE;
        } catch (IOException | RuntimeException ex) {
            return Result.UNAVAILABLE;
        }
    }

    private static boolean cleanSignatureIsCurrent(HttpResponse<?> response) {
        String engine = response.headers().firstValue("X-Scanner-Engine").orElse("").trim();
        String updated = response.headers().firstValue("X-Scanner-Signature-Updated").orElse("").trim();
        if (engine.isEmpty() || engine.length() > 128) return false;
        try {
            Instant timestamp = Instant.parse(updated);
            Instant now = Instant.now();
            return !timestamp.isAfter(now.plus(Duration.ofMinutes(5))) && !timestamp.isBefore(now.minus(MAX_SIGNATURE_AGE));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static boolean isAllowedPrivateEndpoint(URI uri) {
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            return false;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if ("http".equals(scheme)) return "localhost".equals(host) || isLoopbackIp(host);
        if (!"https".equals(scheme)) return false;
        if (host.endsWith(".internal") || host.endsWith(".private") || host.endsWith(".local")
                || host.endsWith(".svc") || host.endsWith(".lan")) return true;
        if (!host.matches("[0-9.]+|[0-9a-f:]+")) return false;
        try {
            InetAddress address = InetAddress.getByName(host);
            return address.isLoopbackAddress() || address.isSiteLocalAddress();
        } catch (IOException ex) {
            return false;
        }
    }

    private static boolean isLoopbackIp(String host) {
        if (!host.matches("[0-9.]+|[0-9a-f:]+")) return false;
        try { return InetAddress.getByName(host).isLoopbackAddress(); }
        catch (IOException ex) { return false; }
    }

    private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private Flow.Subscription subscription;

        private BoundedBodySubscriber(int limit) { this.limit = limit; }

        @Override public CompletionStage<byte[]> getBody() { return body; }

        @Override public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            value.request(1);
        }

        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer source : buffers) {
                ByteBuffer buffer = source.duplicate();
                if ((long) bytes.size() + buffer.remaining() > limit) {
                    subscription.cancel();
                    body.completeExceptionally(new IOException("Scanner response exceeded limit."));
                    return;
                }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }

        @Override public void onError(Throwable error) { body.completeExceptionally(error); }
        @Override public void onComplete() { body.complete(bytes.toByteArray()); }
    }
}
