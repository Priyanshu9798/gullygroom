package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConfiguredDocumentScannerTest {
    private static final String TOKEN = "synthetic-test-token-0123456789abcdef";
    private HttpServer server;
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<byte[]> submitted = new AtomicReference<>();

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/clean", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            submitted.set(exchange.getRequestBody().readAllBytes());
            exchange.getResponseHeaders().set("X-Scanner-Engine", "ClamAV synthetic");
            exchange.getResponseHeaders().set("X-Scanner-Signature-Updated", Instant.now().minusSeconds(60).toString());
            respond(exchange, 200, "CLEAN");
        });
        server.createContext("/stale", exchange -> {
            exchange.getResponseHeaders().set("X-Scanner-Engine", "ClamAV synthetic");
            exchange.getResponseHeaders().set("X-Scanner-Signature-Updated", Instant.now().minusSeconds(8 * 86400L).toString());
            respond(exchange, 200, "CLEAN");
        });
        server.createContext("/infected", exchange -> respond(exchange, 200, "INFECTED"));
        server.createContext("/unknown", exchange -> respond(exchange, 200, "UNKNOWN"));
        server.createContext("/down", exchange -> respond(exchange, 503, "unavailable"));
        server.createContext("/slow", exchange -> {
            try { Thread.sleep(6500); respond(exchange, 200, "CLEAN"); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            catch (java.io.IOException ignored) { /* Client timed out and closed its socket. */ }
        });
        server.createContext("/large", exchange -> respond(exchange, 200, "X".repeat(1024)));
        server.start();
    }

    @AfterEach void stop() { server.stop(0); }

    @Test void cleanRequiresAuthenticatedPrivateScannerAndExactVerdict() {
        byte[] bytes = "synthetic PDF bytes".getBytes(StandardCharsets.UTF_8);
        assertThat(scanner("/clean").scan(bytes)).isEqualTo(DocumentScanner.Result.CLEAN);
        assertThat(authorization.get()).isEqualTo("Bearer " + TOKEN);
        assertThat(submitted.get()).containsExactly(bytes);
    }

    @Test void infectedAndInvalidVerdictsNeverBecomeClean() {
        byte[] bytes = {1, 2, 3};
        assertThat(scanner("/infected").scan(bytes)).isEqualTo(DocumentScanner.Result.INFECTED);
        assertThat(scanner("/unknown").scan(bytes)).isEqualTo(DocumentScanner.Result.FAILED);
    }

    @Test void scannerOutageAndOversizedResponseFailClosed() {
        byte[] bytes = {1};
        assertThat(scanner("/down").scan(bytes)).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
        assertThat(scanner("/large").scan(bytes)).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
        assertThat(scanner("/stale").scan(bytes)).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
    }

    @Test void absentOrPublicScannerEndpointIsUnavailable() {
        assertThat(new ConfiguredDocumentScanner("", TOKEN).scan(new byte[] {1}))
                .isEqualTo(DocumentScanner.Result.UNAVAILABLE);
        assertThat(new ConfiguredDocumentScanner("https://scanner.example.com/scan", TOKEN).scan(new byte[] {1}))
                .isEqualTo(DocumentScanner.Result.UNAVAILABLE);
    }

    @Test void oversizedInputAndMissingBearerFailWithoutContactingScanner() {
        submitted.set(null);
        assertThat(scanner("/clean").scan(new byte[5_000_001])).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
        assertThat(new ConfiguredDocumentScanner("http://127.0.0.1:" + server.getAddress().getPort() + "/clean", "short")
                .scan(new byte[] {1})).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
        assertThat(submitted.get()).isNull();
    }

    @Test void slowScannerTimesOutFailClosed() {
        assertThat(scanner("/slow").scan(new byte[] {1})).isEqualTo(DocumentScanner.Result.UNAVAILABLE);
    }

    private ConfiguredDocumentScanner scanner(String path) {
        return new ConfiguredDocumentScanner("http://127.0.0.1:" + server.getAddress().getPort() + path, TOKEN);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws java.io.IOException {
        byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
        exchange.getResponseHeaders().set("Content-Type", "text/plain");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) { output.write(bytes); }
    }
}
